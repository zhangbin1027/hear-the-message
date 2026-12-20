package com.zhangbin1027.earphoneannouncer.announcement

import com.zhangbin1027.earphoneannouncer.audio.EarphoneConnection
import com.zhangbin1027.earphoneannouncer.notification.NotificationParser
import com.zhangbin1027.earphoneannouncer.notification.ParsedNotification
import org.junit.Assert.assertEquals
import org.junit.Test

class AnnouncementDecisionPolicyTest {
    private val wechat = ParsedNotification(
        packageName = NotificationParser.WECHAT_PACKAGE,
        sender = "联系人甲",
        groupName = null,
        content = "你好",
        isGroup = false,
        isSummary = false,
    )
    private val generic = wechat.copy(packageName = "com.example.mail")
    private val quiet = QuietHours(enabled = true, startMinute = 23 * 60, endMinute = 7 * 60)

    @Test
    fun earphoneAndNormalTime_producesWechatAnnouncement() {
        assertEquals(
            AnnouncementDecision.Speak(
                com.zhangbin1027.earphoneannouncer.tts.SpeechRequest("联系人甲", "联系人甲 发来微信消息"),
            ),
            decide(wechat, EarphoneConnection.BLUETOOTH),
        )
    }

    @Test
    fun genericApp_usesGenericAnnouncementText() {
        val decision = decide(generic, EarphoneConnection.WIRED)
        assertEquals(
            AnnouncementDecision.Speak(
                com.zhangbin1027.earphoneannouncer.tts.SpeechRequest("联系人甲", "联系人甲 发来消息"),
            ),
            decision,
        )
    }

    @Test
    fun noEarphone_isSkipped() {
        assertEquals(
            AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.NO_EARPHONE),
            decide(wechat, EarphoneConnection.NONE),
        )
    }

    @Test
    fun disabled_isSkipped() {
        assertEquals(
            AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.DISABLED),
            decide(wechat, EarphoneConnection.BLUETOOTH, enabled = false),
        )
    }

    @Test
    fun quietHours_supportOvernightInterval() {
        assertEquals(
            AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.QUIET_HOURS),
            decide(wechat, EarphoneConnection.BLUETOOTH, nowMinute = 23 * 60 + 30),
        )
        assertEquals(
            AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.QUIET_HOURS),
            decide(wechat, EarphoneConnection.BLUETOOTH, nowMinute = 6 * 60 + 59),
        )
        assertEquals(
            AnnouncementDecision.Speak(
                com.zhangbin1027.earphoneannouncer.tts.SpeechRequest("联系人甲", "联系人甲 发来微信消息"),
            ),
            decide(wechat, EarphoneConnection.BLUETOOTH, nowMinute = 12 * 60),
        )
    }

    @Test
    fun sameSenderWithinCooldown_isSkipped() {
        assertEquals(
            AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.COOLDOWN),
            decide(wechat, EarphoneConnection.BLUETOOTH, nowMs = 30_000L, lastSpokenAtMs = 1_000L),
        )
    }

    private fun decide(
        notification: ParsedNotification,
        connection: EarphoneConnection,
        enabled: Boolean = true,
        nowMinute: Int = 12 * 60,
        nowMs: Long = 31_000L,
        lastSpokenAtMs: Long? = null,
    ): AnnouncementDecision {
        return AnnouncementDecisionPolicy.decide(
            notification = notification,
            earphoneConnection = connection,
            enabled = enabled,
            nowMinute = nowMinute,
            quietHours = quiet,
            nowMs = nowMs,
            lastSpokenAtMs = lastSpokenAtMs,
        )
    }
}
