package com.zhangbin1027.earphoneannouncer.announcement

import android.os.SystemClock
import com.zhangbin1027.earphoneannouncer.audio.EarphoneConnection
import com.zhangbin1027.earphoneannouncer.diagnostics.AnnouncementDiagnostics
import com.zhangbin1027.earphoneannouncer.diagnostics.DiagnosticCode
import com.zhangbin1027.earphoneannouncer.diagnostics.toDiagnosticCode
import com.zhangbin1027.earphoneannouncer.notification.ParsedNotification
import com.zhangbin1027.earphoneannouncer.settings.AnnouncementSettings
import com.zhangbin1027.earphoneannouncer.settings.AnnouncementSettingsPolicy
import com.zhangbin1027.earphoneannouncer.settings.AppAnnouncementMode
import com.zhangbin1027.earphoneannouncer.settings.AppAnnouncementSettings
import com.zhangbin1027.earphoneannouncer.tts.SpeechAdmission
import com.zhangbin1027.earphoneannouncer.tts.TtsSpeechEngine
import kotlinx.coroutines.flow.StateFlow
import java.io.Closeable
import java.time.LocalTime

/** Connects parsed notifications to the local TTS engine without persisting message content. */
class AnnouncementCoordinator(
    private val earphoneState: StateFlow<EarphoneConnection>,
    private val ttsEngine: TtsSpeechEngine,
    private val nowMs: () -> Long = { SystemClock.elapsedRealtime() },
    private val nowMinute: () -> Int = { LocalTime.now().toSecondOfDay() / 60 },
) : Closeable {
    private var enabled = false
    private var quietHours = QuietHours(
        startMinute = AnnouncementSettingsPolicy.DEFAULT_QUIET_START_MINUTE,
        endMinute = AnnouncementSettingsPolicy.DEFAULT_QUIET_END_MINUTE,
    )
    private var cooldownMs = AnnouncementSettingsPolicy.DEFAULT_COOLDOWN_MS
    private val lastSpokenAtMs = mutableMapOf<String, Long>()

    /** Per-package modes are fed from the same DataStore flow as the package filter. */
    @Volatile
    private var appModes: Map<String, AppAnnouncementMode> = emptyMap()

    fun setEnabled(value: Boolean) {
        enabled = value
        ttsEngine.setEnabled(value)
    }

    fun setQuietHours(value: QuietHours) {
        quietHours = value
    }

    fun setCooldownMs(value: Long) {
        cooldownMs = AnnouncementSettingsPolicy.sanitizeCooldownMs(value)
        ttsEngine.setCooldownMs(cooldownMs)
    }

    fun applySettings(settings: AnnouncementSettings) {
        val sanitized = AnnouncementSettingsPolicy.sanitize(settings)
        setEnabled(sanitized.enabled)
        ttsEngine.setSpeechRate(sanitized.speechRate)
        setQuietHours(sanitized.quietHours)
        setCooldownMs(sanitized.cooldownMs)
    }

    /** Makes the persisted three-way mode effective in the decision layer. */
    fun applyAppAnnouncementSettings(settings: AppAnnouncementSettings) {
        appModes = settings.modes.toMap()
    }

    fun onNotification(
        notification: ParsedNotification,
        arrivedAtMs: Long = nowMs(),
    ) {
        val timestamp = nowMs()
        val decisionDelayMs = (timestamp - arrivedAtMs).coerceAtLeast(0L)
        val bypassQueue = com.zhangbin1027.earphoneannouncer.tts.SpeechQueuePolicy
            .shouldBypassQueue(decisionDelayMs)
        val mode = appModes[notification.packageName] ?: AppAnnouncementMode.SOURCE_ONLY
        val decision = AnnouncementDecisionPolicy.decide(
            notification = notification,
            earphoneConnection = earphoneState.value,
            enabled = enabled,
            nowMinute = nowMinute(),
            quietHours = quietHours,
            nowMs = timestamp,
            lastSpokenAtMs = lastSpokenAtMs[notification.sender ?: notification.groupName],
            cooldownMs = cooldownMs,
            mode = mode,
        )
        val contentLength = notification.content?.trim()?.takeIf { it.isNotBlank() }?.length ?: 0
        val decisionDetail = buildString {
            append(notification.packageName)
            append(" mode=").append(mode.name)
            append(" fallback=").append(notification.isFallback)
            append(" content=").append(if (contentLength > 0) "present(len=$contentLength)" else "empty")
            append(" delayMs=").append(decisionDelayMs)
            append(" bypassQueue=").append(bypassQueue)
            when (decision) {
                is AnnouncementDecision.Speak -> append(" decision=SPEAK")
                is AnnouncementDecision.Chime -> append(" decision=CHIME")
                is AnnouncementDecision.Skip -> append(" decision=SKIP reason=").append(decision.reason.name)
            }
        }
        AnnouncementDiagnostics.record(DiagnosticCode.DECISION_RESULT, decisionDetail)
        if (bypassQueue && decision is AnnouncementDecision.Speak) {
            AnnouncementDiagnostics.record(
                DiagnosticCode.SPEAK_DIRECT_BYPASS,
                "${notification.packageName} delayMs=$decisionDelayMs",
            )
        }
        when (decision) {
            is AnnouncementDecision.Speak -> ttsEngine.enqueue(
                request = decision.request,
                nowMs = timestamp,
                packageName = notification.packageName,
                arrivedAtMs = arrivedAtMs,
                bypassQueue = bypassQueue,
            ) { admission ->
                val detail = if (admission == SpeechAdmission.ACCEPT) {
                    notification.packageName
                } else {
                    "${notification.packageName} admission=$admission"
                }
                AnnouncementDiagnostics.record(admission.toDiagnosticCode(), detail)
            }
            is AnnouncementDecision.Chime -> ttsEngine.playChime(
                onStarted = {
                    // A chime counts as a spoken event, so the same-sender cooldown still applies.
                    recordSpeechStarted(decision.sender, timestamp)
                },
                onResult = { started -> AnnouncementDiagnostics.setLastChimeResult(started) },
            )
            is AnnouncementDecision.Skip -> AnnouncementDiagnostics.record(
                decision.reason.toDiagnosticCode(),
                "${notification.packageName} reason=${decision.reason.name}",
            )
        }
    }

    /** Called by TTS only after TextToSpeech.speak() returns SUCCESS. */
    fun recordSpeechStarted(requestSender: String, timestampMs: Long) {
        lastSpokenAtMs[requestSender] = timestampMs
        cleanupExpired(timestampMs)
    }

    private fun cleanupExpired(now: Long) {
        val iterator = lastSpokenAtMs.entries.iterator()
        while (iterator.hasNext()) {
            if (now - iterator.next().value >= cooldownMs) iterator.remove()
        }
    }

    /** Periodic background self-check: rebuild a dead/reclaimed TTS engine. */
    fun selfCheck() {
        ttsEngine.selfCheck()
    }

    override fun close() {
        ttsEngine.close()
        lastSpokenAtMs.clear()
    }
}
