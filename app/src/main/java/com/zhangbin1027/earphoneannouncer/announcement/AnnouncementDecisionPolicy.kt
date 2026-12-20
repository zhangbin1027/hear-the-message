package com.zhangbin1027.earphoneannouncer.announcement

import com.zhangbin1027.earphoneannouncer.audio.EarphoneConnection
import com.zhangbin1027.earphoneannouncer.notification.NotificationParser
import com.zhangbin1027.earphoneannouncer.notification.ParsedNotification
import com.zhangbin1027.earphoneannouncer.tts.SpeechRequest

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
    data class Speak(val request: SpeechRequest) : AnnouncementDecision

    enum class SkipReason {
        DISABLED,
        NO_EARPHONE,
        QUIET_HOURS,
        COOLDOWN,
        INVALID_NOTIFICATION,
    }

    data class Skip(val reason: SkipReason) : AnnouncementDecision
}

/** Pure decision layer. It does not access Android services or persist notification content. */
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
    ): AnnouncementDecision {
        if (!enabled) return AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.DISABLED)
        if (earphoneConnection == EarphoneConnection.NONE) {
            return AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.NO_EARPHONE)
        }
        if (isQuietTime(nowMinute, quietHours)) {
            return AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.QUIET_HOURS)
        }

        val source = notification.sender?.takeIf { it.isNotBlank() }
            ?: notification.groupName?.takeIf { it.isNotBlank() }
        if (notification.isSummary || source == null) {
            return AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.INVALID_NOTIFICATION)
        }
        if (lastSpokenAtMs != null && nowMs - lastSpokenAtMs < cooldownMs) {
            return AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.COOLDOWN)
        }

        val suffix = if (notification.packageName == NotificationParser.WECHAT_PACKAGE) {
            "发来微信消息"
        } else {
            "发来消息"
        }
        return AnnouncementDecision.Speak(
            SpeechRequest(sender = source, utterance = "$source $suffix"),
        )
    }

}
