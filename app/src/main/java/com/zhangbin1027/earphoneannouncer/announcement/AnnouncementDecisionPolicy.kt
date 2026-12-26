package com.zhangbin1027.earphoneannouncer.announcement

import com.zhangbin1027.earphoneannouncer.audio.AudioRoute
import com.zhangbin1027.earphoneannouncer.audio.EarphoneConnection
import com.zhangbin1027.earphoneannouncer.notification.NotificationParser
import com.zhangbin1027.earphoneannouncer.notification.ParsedNotification
import com.zhangbin1027.earphoneannouncer.settings.AppAnnouncementMode
import com.zhangbin1027.earphoneannouncer.settings.GroupChatRule
import com.zhangbin1027.earphoneannouncer.settings.SenderRuleMode
import com.zhangbin1027.earphoneannouncer.tts.SpeechRequest

/** Upper bound for the in-memory content digest used by SOURCE_AND_CONTENT. */
const val MAX_SPOKEN_CONTENT_CHARS = 40

/** A configurable daily quiet interval expressed as minutes after midnight. */
data class QuietHours(
    val enabled: Boolean = false,
    val startMinute: Int = 0,
    val endMinute: Int = 0,
) {
    init {
        require(startMinute in 0 until MINUTES_PER_DAY)
        require(endMinute in 0 until MINUTES_PER_DAY)
    }

    companion object {
        const val MINUTES_PER_DAY = 24 * 60
    }
}

sealed interface AnnouncementDecision {
    data class Speak(
        val request: SpeechRequest,
        val viaSpeaker: Boolean = false,
    ) : AnnouncementDecision

    /** Local chime only. No notification text is turned into speech or stored. */
    data class Chime(
        val sender: String,
        val viaSpeaker: Boolean = false,
    ) : AnnouncementDecision

    enum class SkipReason {
        DISABLED,
        NO_EARPHONE,
        QUIET_HOURS,
        COOLDOWN,
        INVALID_NOTIFICATION,
        UNKNOWN_ROUTE,
        SYSTEM_DND,
        SENDER_BLACKLISTED,
        SENDER_NOT_WHITELISTED,
        GROUP_MUTED,
        GROUP_NOT_MENTIONED,
    }

    data class Skip(val reason: SkipReason) : AnnouncementDecision
}

/**
 * Pure decision layer. It does not access Android services or persist notification content.
 * Output gating is driven by the real [AudioRoute] (not just a cached connection flag): when
 * [allowSpeakerWhenNoEarphone] is off, any speaker route is blocked even if a headset is
 * connected but audio is routed elsewhere; when it is on, speaker output degrades to
 * sender-only while master switch, quiet hours, cooldown and app selection still apply.
 */
object AnnouncementDecisionPolicy {
    fun isQuietTime(nowMinute: Int, quietHours: QuietHours): Boolean {
        require(nowMinute in 0 until QuietHours.MINUTES_PER_DAY)
        if (!quietHours.enabled) return false
        if (quietHours.startMinute == quietHours.endMinute) return true
        return if (quietHours.startMinute < quietHours.endMinute) {
            nowMinute >= quietHours.startMinute && nowMinute < quietHours.endMinute
        } else {
            nowMinute >= quietHours.startMinute || nowMinute < quietHours.endMinute
        }
    }

    fun decide(
        notification: ParsedNotification,
        earphoneConnection: EarphoneConnection,
        enabled: Boolean,
        nowMinute: Int,
        quietHours: QuietHours,
        nowMs: Long,
        lastSpokenAtMs: Long?,
        cooldownMs: Long = com.zhangbin1027.earphoneannouncer.tts.DEFAULT_SAME_SENDER_COOLDOWN_MS,
        mode: AppAnnouncementMode = AppAnnouncementMode.SOURCE_ONLY,
        allowSpeakerWhenNoEarphone: Boolean = false,
        audioRoute: AudioRoute? = null,
        systemDndActive: Boolean = false,
        senderRuleMode: SenderRuleMode = SenderRuleMode.OFF,
        senderList: Set<String> = emptySet(),
        groupChatRule: GroupChatRule = GroupChatRule(),
    ): AnnouncementDecision {
        if (!enabled) return AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.DISABLED)
        if (systemDndActive) {
            return AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.SYSTEM_DND)
        }
        if (isQuietTime(nowMinute, quietHours)) {
            return AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.QUIET_HOURS)
        }

        val source = notification.sender?.takeIf { it.isNotBlank() }
            ?: notification.groupName?.takeIf { it.isNotBlank() }
        if (notification.isSummary || source == null) {
            return AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.INVALID_NOTIFICATION)
        }
        // Sender name list (black/white) and group-chat rules run before cooldown so blocked
        // notifications never consume a sender's cooldown window.
        when (SenderRulePolicy.evaluate(notification, senderRuleMode, senderList)) {
            SenderRuleOutcome.BLOCKED_BLACKLIST ->
                return AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.SENDER_BLACKLISTED)
            SenderRuleOutcome.BLOCKED_NOT_WHITELISTED ->
                return AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.SENDER_NOT_WHITELISTED)
            SenderRuleOutcome.ALLOW -> Unit
        }
        when (GroupChatRulePolicy.evaluate(notification, groupChatRule).outcome) {
            GroupRuleOutcome.SKIP_MUTED ->
                return AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.GROUP_MUTED)
            GroupRuleOutcome.SKIP_NOT_MENTIONED ->
                return AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.GROUP_NOT_MENTIONED)
            GroupRuleOutcome.ALLOW -> Unit
        }
        if (lastSpokenAtMs != null && nowMs - lastSpokenAtMs < cooldownMs) {
            return AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.COOLDOWN)
        }

        if (audioRoute?.isUnknown == true) {
            return AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.UNKNOWN_ROUTE)
        }
        val headsetRoute = audioRoute?.isHeadset == true ||
            (audioRoute == null && earphoneConnection != EarphoneConnection.NONE)
        if (!allowSpeakerWhenNoEarphone && !headsetRoute) {
            return AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.NO_EARPHONE)
        }

        val viaSpeaker = audioRoute?.isSpeaker == true ||
            (audioRoute == null && earphoneConnection == EarphoneConnection.NONE)
        // SOUND_ONLY never turns into speech (chime only, no content read), regardless of the
        // group "sender only" rule. Otherwise: group "sender only" forces SOURCE_ONLY for group
        // messages even when the app mode is SOURCE_AND_CONTENT, and speaker playback (audible
        // to bystanders) degrades SOURCE_AND_CONTENT to sender only as well.
        val groupSenderOnly = notification.isGroup && groupChatRule.senderOnly
        val effectiveMode = when {
            mode == AppAnnouncementMode.SOUND_ONLY -> AppAnnouncementMode.SOUND_ONLY
            groupSenderOnly -> AppAnnouncementMode.SOURCE_ONLY
            viaSpeaker && mode == AppAnnouncementMode.SOURCE_AND_CONTENT -> AppAnnouncementMode.SOURCE_ONLY
            else -> mode
        }

        // SOUND_ONLY never builds an utterance, so the message body cannot leak into TTS or logs.
        if (effectiveMode == AppAnnouncementMode.SOUND_ONLY) {
            return AnnouncementDecision.Chime(sender = source, viaSpeaker = viaSpeaker)
        }

        val isWechat = notification.packageName == NotificationParser.WECHAT_PACKAGE
        if (notification.isFallback) {
            // Sender could not be parsed: still announce a generic prompt, never the body.
            val utterance = if (isWechat) "微信发来消息" else "$source 发来消息"
            return AnnouncementDecision.Speak(
                request = SpeechRequest(sender = source, utterance = utterance),
                viaSpeaker = viaSpeaker,
            )
        }

        val suffix = if (isWechat) {
            "发来微信消息"
        } else {
            "发来消息"
        }
        val content = if (effectiveMode == AppAnnouncementMode.SOURCE_AND_CONTENT) {
            notification.content
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?.take(MAX_SPOKEN_CONTENT_CHARS)
        } else {
            null
        }
        val utterance = if (content == null) "$source $suffix" else "$source $suffix，$content"
        return AnnouncementDecision.Speak(
            request = SpeechRequest(sender = source, utterance = utterance),
            viaSpeaker = viaSpeaker,
        )
    }
}
