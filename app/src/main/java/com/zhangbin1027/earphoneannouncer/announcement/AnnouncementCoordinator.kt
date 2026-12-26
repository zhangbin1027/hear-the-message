package com.zhangbin1027.earphoneannouncer.announcement

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.zhangbin1027.earphoneannouncer.audio.AudioRoute
import com.zhangbin1027.earphoneannouncer.audio.AudioRouteKind
import com.zhangbin1027.earphoneannouncer.audio.EarphoneConnection
import com.zhangbin1027.earphoneannouncer.diagnostics.AnnouncementDiagnostics
import com.zhangbin1027.earphoneannouncer.diagnostics.DiagnosticCode
import com.zhangbin1027.earphoneannouncer.diagnostics.toDiagnosticCode
import com.zhangbin1027.earphoneannouncer.notification.ParsedNotification
import com.zhangbin1027.earphoneannouncer.settings.AnnouncementSettings
import com.zhangbin1027.earphoneannouncer.settings.AnnouncementSettingsState
import com.zhangbin1027.earphoneannouncer.settings.AppAnnouncementSettings
import com.zhangbin1027.earphoneannouncer.tts.SpeechAdmission
import com.zhangbin1027.earphoneannouncer.tts.SpeechRequest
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
    private val audioRoute: StateFlow<AudioRoute>? = null,
    private val systemDndActive: () -> Boolean = { false },
    /** Single source of truth for announcement settings; shared with the runtime. */
    private val settingsState: AnnouncementSettingsState = AnnouncementSettingsState(),
    /** Single source of truth for per-app selection/modes; shared with the runtime. */
    private val appSettingsProvider: () -> AppAnnouncementSettings = { AppAnnouncementSettings() },
) : Closeable {
    private val lastSpokenAtMs = mutableMapOf<String, Long>()
    private val deduplicator = NotificationDeduplicator()
    private val mergeBuffer = MergeAnnouncementBuffer()
    private val mergeHandler = Handler(Looper.getMainLooper())
    /** Cooldown keys of every sender folded into a merged utterance, keyed by the merged key. */
    private val mergedExtraKeys = mutableMapOf<String, List<String>>()

    private val mergeTickRunnable = Runnable {
        when (val action = mergeBuffer.onTick(nowMs())) {
            null -> Unit
            is MergeAction.Wait -> scheduleMergeTick(action.flushAtMs)
            is MergeAction.Flush -> dispatchMerged(action.announcements, nowMs())
        }
    }

    /**
     * Applies one settings snapshot atomically to the single source of truth and pushes the
     * derived side effects into the TTS engine. Readers never see a half-applied snapshot.
     */
    fun applySettings(settings: AnnouncementSettings) {
        val mergeWasEnabled = settingsState.value.mergeAnnouncements
        settingsState.update(settings)
        val sanitized = settingsState.value
        ttsEngine.setEnabled(sanitized.enabled)
        ttsEngine.setSpeechRate(sanitized.speechRate)
        ttsEngine.setCooldownMs(sanitized.cooldownMs)
        ttsEngine.setAllowSpeaker(sanitized.allowSpeakerWhenNoEarphone)
        ttsEngine.setDuckMusic(sanitized.duckMusicWhileSpeaking)
        val mergeEnabled = sanitized.mergeAnnouncements
        if (!mergeEnabled && mergeBuffer.pendingCount > 0) {
            // Turning merge off must not swallow already-buffered announcements.
            mergeHandler.removeCallbacks(mergeTickRunnable)
            dispatchMerged(mergeBuffer.drainNow(), nowMs())
        } else if (mergeWasEnabled && !mergeEnabled) {
            mergeHandler.removeCallbacks(mergeTickRunnable)
        }
    }

    fun onNotification(
        notification: ParsedNotification,
        arrivedAtMs: Long = nowMs(),
    ) {
        val timestamp = nowMs()
        val decisionDelayMs = (timestamp - arrivedAtMs).coerceAtLeast(0L)
        val dedup = deduplicator.check(notification, timestamp)
        if (!dedup.shouldAnnounce) {
            val code = if (dedup.reason == DedupReason.SUMMARY) {
                DiagnosticCode.SUMMARY_SKIPPED
            } else {
                DiagnosticCode.DUPLICATE_SUPPRESSED
            }
            AnnouncementDiagnostics.record(
                code,
                "${notification.packageName} dedup=${dedup.reason.name} " +
                    "keyed=${notification.notificationKey != null} " +
                    "postTimeBucket=${notification.postTimeMs / NotificationDedupPolicy.DEFAULT_POST_TIME_WINDOW_MS}",
            )
            return
        }
        val bypassQueue = com.zhangbin1027.earphoneannouncer.tts.SpeechQueuePolicy
            .shouldBypassQueue(decisionDelayMs)
        val settings = settingsState.value
        val mode = appSettingsProvider().modeFor(notification.packageName)
        val route = audioRoute?.value
        val currentRoute = route?.displayName
        if (currentRoute != null) AnnouncementDiagnostics.setAudioRoute(currentRoute)
        val dndActive = systemDndActive()
        val cooldownKey = NotificationDedupPolicy.cooldownKey(notification)
        val decision = AnnouncementDecisionPolicy.decide(
            notification = notification,
            earphoneConnection = earphoneState.value,
            enabled = settings.enabled,
            nowMinute = nowMinute(),
            quietHours = settings.quietHours,
            nowMs = timestamp,
            lastSpokenAtMs = lastSpokenAtMs[cooldownKey],
            cooldownMs = settings.cooldownMs,
            mode = mode,
            allowSpeakerWhenNoEarphone = settings.allowSpeakerWhenNoEarphone,
            audioRoute = route,
            systemDndActive = dndActive,
            senderRuleMode = settings.senderRuleMode,
            senderList = settings.senderList,
            groupChatRule = settings.groupChatRule,
        )
        val contentLength = notification.content?.trim()?.takeIf { it.isNotBlank() }?.length ?: 0
        val decisionDetail = buildString {
            append(notification.packageName)
            append(" mode=").append(mode.name)
            append(" fallback=").append(notification.isFallback)
            append(" content=").append(if (contentLength > 0) "present(len=$contentLength)" else "empty")
            append(" delayMs=").append(decisionDelayMs)
            append(" bypassQueue=").append(bypassQueue)
            append(" route=").append(route?.kind?.name ?: "inferred")
            append(" connection=").append(earphoneState.value.name)
            append(" allowSpeaker=").append(settings.allowSpeakerWhenNoEarphone)
            append(" systemDnd=").append(dndActive)
            append(" senderRule=").append(settings.senderRuleMode.name)
            append(" group=").append(notification.isGroup)
            if (notification.isGroup && settings.groupChatRule.mentionOnly) {
                append(" mention=").append(GroupMentionPolicy.detect(notification.content).name)
            }
            when (decision) {
                is AnnouncementDecision.Speak -> append(" decision=SPEAK viaSpeaker=").append(decision.viaSpeaker)
                is AnnouncementDecision.Chime -> append(" decision=CHIME viaSpeaker=").append(decision.viaSpeaker)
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
            is AnnouncementDecision.Speak -> {
                if (decision.viaSpeaker) {
                    AnnouncementDiagnostics.record(
                        DiagnosticCode.SPEAKER_FALLBACK,
                        "${notification.packageName} route=SPEAKER senderOnly=true",
                    )
                }
                if (settings.mergeAnnouncements && !bypassQueue) {
                    enqueueIntoMergeWindow(
                        packageName = notification.packageName,
                        request = decision.request,
                        cooldownKey = cooldownKey,
                        viaSpeaker = decision.viaSpeaker,
                        timestamp = timestamp,
                    )
                } else {
                    enqueueSpeech(
                        packageName = notification.packageName,
                        request = decision.request,
                        cooldownKey = cooldownKey,
                        extraCooldownKeys = emptyList(),
                        arrivedAtMs = arrivedAtMs,
                        bypassQueue = bypassQueue,
                        nowMs = timestamp,
                    )
                }
            }
            is AnnouncementDecision.Chime -> {
                if (decision.viaSpeaker) {
                    AnnouncementDiagnostics.record(
                        DiagnosticCode.SPEAKER_FALLBACK,
                        "${notification.packageName} route=SPEAKER chime=true",
                    )
                }
                ttsEngine.playChime(
                    onStarted = {
                        // A chime counts as a spoken event, so the same-sender cooldown still applies.
                        recordSpeechStarted(cooldownKey, timestamp)
                    },
                    onResult = { started -> AnnouncementDiagnostics.setLastChimeResult(started) },
                )
            }
            is AnnouncementDecision.Skip -> {
                val code = if (
                    decision.reason == AnnouncementDecision.SkipReason.NO_EARPHONE &&
                    route?.kind == AudioRouteKind.SPEAKER
                ) {
                    DiagnosticCode.SKIPPED_SPEAKER_BLOCKED
                } else {
                    decision.reason.toDiagnosticCode()
                }
                AnnouncementDiagnostics.record(
                    code,
                    "${notification.packageName} reason=${decision.reason.name} " +
                        "route=${route?.kind?.name ?: "inferred"} " +
                        "connection=${earphoneState.value.name} " +
                        "allowSpeaker=${settings.allowSpeakerWhenNoEarphone} " +
                        "systemDnd=$dndActive",
                )
            }
        }
    }

    /** Called by TTS only after TextToSpeech.speak() returns SUCCESS. */
    fun recordSpeechStarted(cooldownKey: String, timestampMs: Long) {
        lastSpokenAtMs[cooldownKey] = timestampMs
        mergedExtraKeys.remove(cooldownKey)?.forEach { key -> lastSpokenAtMs[key] = timestampMs }
        cleanupExpired(timestampMs)
    }

    /** Adds an approved SPEAK decision to the merge window and schedules the flush. */
    private fun enqueueIntoMergeWindow(
        packageName: String,
        request: SpeechRequest,
        cooldownKey: String,
        viaSpeaker: Boolean,
        timestamp: Long,
    ) {
        val action = mergeBuffer.add(
            MergeItem(
                packageName = packageName,
                request = request,
                cooldownKey = cooldownKey,
                viaSpeaker = viaSpeaker,
            ),
            timestamp,
        )
        when (action) {
            is MergeAction.Wait -> {
                AnnouncementDiagnostics.record(
                    DiagnosticCode.MERGE_BUFFERED,
                    "$packageName pending=${mergeBuffer.pendingCount} " +
                        "windowMs=${MERGE_WINDOW_MS} firstWaitMs=${MERGE_FIRST_WAIT_MS} " +
                        "maxItems=${MAX_MERGE_ITEMS}",
                )
                scheduleMergeTick(action.flushAtMs)
            }
            is MergeAction.Flush -> {
                mergeHandler.removeCallbacks(mergeTickRunnable)
                dispatchMerged(action.announcements, timestamp)
            }
        }
    }

    private fun scheduleMergeTick(atMs: Long) {
        mergeHandler.removeCallbacks(mergeTickRunnable)
        val delayMs = (atMs - nowMs()).coerceAtLeast(0L)
        mergeHandler.postDelayed(mergeTickRunnable, delayMs)
    }

    /** Emits merged/single announcements through the normal TTS queue. Diagnostics stay metadata-only. */
    private fun dispatchMerged(announcements: List<MergedAnnouncement>, nowMs: Long) {
        announcements.forEach { announcement ->
            if (announcement.merged) {
                mergedExtraKeys[announcement.cooldownKey] = announcement.extraCooldownKeys
                AnnouncementDiagnostics.record(
                    DiagnosticCode.MERGE_FLUSHED,
                    "${announcement.packageName} count=${announcement.count} " +
                        "uniqueSenders=${announcement.extraCooldownKeys.size} merged=true " +
                        "windowMs=${MERGE_WINDOW_MS} maxItems=${MAX_MERGE_ITEMS} " +
                        "viaSpeaker=${announcement.viaSpeaker}",
                )
            } else {
                AnnouncementDiagnostics.record(
                    DiagnosticCode.MERGE_SINGLE_FLUSH,
                    "${announcement.packageName} count=1 merged=false " +
                        "windowMs=${MERGE_WINDOW_MS}",
                )
            }
            enqueueSpeech(
                packageName = announcement.packageName,
                request = announcement.request,
                cooldownKey = announcement.cooldownKey,
                extraCooldownKeys = announcement.extraCooldownKeys,
                arrivedAtMs = nowMs,
                bypassQueue = false,
                nowMs = nowMs,
            )
        }
    }

    private fun enqueueSpeech(
        packageName: String,
        request: SpeechRequest,
        cooldownKey: String,
        extraCooldownKeys: List<String>,
        arrivedAtMs: Long,
        bypassQueue: Boolean,
        nowMs: Long,
    ) {
        ttsEngine.enqueue(
            request = request,
            nowMs = nowMs,
            packageName = packageName,
            arrivedAtMs = arrivedAtMs,
            bypassQueue = bypassQueue,
            cooldownKey = cooldownKey,
            extraCooldownKeys = extraCooldownKeys,
        ) { admission ->
            val detail = if (admission == SpeechAdmission.ACCEPT) {
                packageName
            } else {
                "$packageName admission=$admission"
            }
            AnnouncementDiagnostics.record(admission.toDiagnosticCode(), detail)
        }
    }

    private fun cleanupExpired(now: Long) {
        val iterator = lastSpokenAtMs.entries.iterator()
        while (iterator.hasNext()) {
            if (now - iterator.next().value >= settingsState.value.cooldownMs) iterator.remove()
        }
    }

    /** Periodic background self-check: rebuild a dead/reclaimed TTS engine. */
    fun selfCheck() {
        ttsEngine.selfCheck()
    }

    override fun close() {
        mergeHandler.removeCallbacksAndMessages(null)
        mergeBuffer.clear()
        mergedExtraKeys.clear()
        ttsEngine.close()
        lastSpokenAtMs.clear()
        deduplicator.clear()
    }
}
