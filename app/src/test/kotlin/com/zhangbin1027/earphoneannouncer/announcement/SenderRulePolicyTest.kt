package com.zhangbin1027.earphoneannouncer.announcement

import com.zhangbin1027.earphoneannouncer.audio.EarphoneConnection
import com.zhangbin1027.earphoneannouncer.notification.NotificationParser
import com.zhangbin1027.earphoneannouncer.notification.ParsedNotification
import com.zhangbin1027.earphoneannouncer.settings.SenderRuleMode
import org.junit.Assert.assertEquals
import org.junit.Test

class SenderRulePolicyTest {
    private val direct = ParsedNotification(
        packageName = NotificationParser.WECHAT_PACKAGE,
        sender = "张三",
        groupName = null,
        content = "你好",
        isGroup = false,
        isSummary = false,
    )
    private val other = direct.copy(sender = "李四")
    private val group = ParsedNotification(
        packageName = NotificationParser.WECHAT_PACKAGE,
        sender = "王五",
        groupName = "项目群",
        content = "大家好",
        isGroup = true,
        isSummary = false,
    )
    private val groupWithoutSender = group.copy(sender = null)

    @Test
    fun off_neverFiltersAnySender() {
        assertEquals(
            SenderRuleOutcome.ALLOW,
            SenderRulePolicy.evaluate(direct, SenderRuleMode.OFF, setOf("张三")),
        )
        assertEquals(
            SenderRuleOutcome.ALLOW,
            SenderRulePolicy.evaluate(other, SenderRuleMode.OFF, emptySet()),
        )
    }

    @Test
    fun blacklist_blocksListedSenderOnly() {
        assertEquals(
            SenderRuleOutcome.BLOCKED_BLACKLIST,
            SenderRulePolicy.evaluate(direct, SenderRuleMode.BLACKLIST, setOf("张三")),
        )
        assertEquals(
            SenderRuleOutcome.ALLOW,
            SenderRulePolicy.evaluate(other, SenderRuleMode.BLACKLIST, setOf("张三")),
        )
    }

    @Test
    fun blacklist_trimsUserEnteredNamesAndSenderName() {
        val spacedSender = direct.copy(sender = "  张三 ")
        assertEquals(
            SenderRuleOutcome.BLOCKED_BLACKLIST,
            SenderRulePolicy.evaluate(spacedSender, SenderRuleMode.BLACKLIST, setOf(" 张三 ")),
        )
    }

    @Test
    fun whitelist_allowsListedSenderOnly() {
        assertEquals(
            SenderRuleOutcome.ALLOW,
            SenderRulePolicy.evaluate(direct, SenderRuleMode.WHITELIST, setOf("张三")),
        )
        assertEquals(
            SenderRuleOutcome.BLOCKED_NOT_WHITELISTED,
            SenderRulePolicy.evaluate(other, SenderRuleMode.WHITELIST, setOf("张三")),
        )
    }

    @Test
    fun whitelist_emptyBlocksEveryone() {
        assertEquals(
            SenderRuleOutcome.BLOCKED_NOT_WHITELISTED,
            SenderRulePolicy.evaluate(direct, SenderRuleMode.WHITELIST, emptySet()),
        )
    }

    @Test
    fun blacklist_emptyListBlocksNobody() {
        assertEquals(
            SenderRuleOutcome.ALLOW,
            SenderRulePolicy.evaluate(direct, SenderRuleMode.BLACKLIST, emptySet()),
        )
    }

    @Test
    fun groupMessage_matchesSenderDisplayName() {
        assertEquals("王五", SenderRulePolicy.matchName(group))
        assertEquals(
            SenderRuleOutcome.BLOCKED_BLACKLIST,
            SenderRulePolicy.evaluate(group, SenderRuleMode.BLACKLIST, setOf("王五")),
        )
    }

    @Test
    fun groupMessageWithoutSender_fallsBackToGroupName() {
        assertEquals("项目群", SenderRulePolicy.matchName(groupWithoutSender))
        assertEquals(
            SenderRuleOutcome.BLOCKED_BLACKLIST,
            SenderRulePolicy.evaluate(groupWithoutSender, SenderRuleMode.BLACKLIST, setOf("项目群")),
        )
        assertEquals(
            SenderRuleOutcome.ALLOW,
            SenderRulePolicy.evaluate(groupWithoutSender, SenderRuleMode.BLACKLIST, setOf("王五")),
        )
    }

    @Test
    fun noParsedName_blacklistAllowsAndWhitelistBlocks() {
        val nameless = direct.copy(sender = null)
        assertEquals(
            SenderRuleOutcome.ALLOW,
            SenderRulePolicy.evaluate(nameless, SenderRuleMode.BLACKLIST, setOf("张三")),
        )
        assertEquals(
            SenderRuleOutcome.BLOCKED_NOT_WHITELISTED,
            SenderRulePolicy.evaluate(nameless, SenderRuleMode.WHITELIST, setOf("张三")),
        )
    }

    @Test
    fun decision_blacklistedSenderSkipsBeforeCooldown() {
        val decision = AnnouncementDecisionPolicy.decide(
            notification = direct,
            earphoneConnection = EarphoneConnection.BLUETOOTH,
            enabled = true,
            nowMinute = 12 * 60,
            quietHours = QuietHours(),
            nowMs = 31_000L,
            lastSpokenAtMs = null,
            senderRuleMode = SenderRuleMode.BLACKLIST,
            senderList = setOf("张三"),
        )
        assertEquals(
            AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.SENDER_BLACKLISTED),
            decision,
        )
    }

    @Test
    fun decision_whitelistNotListedSkips() {
        val decision = AnnouncementDecisionPolicy.decide(
            notification = other,
            earphoneConnection = EarphoneConnection.BLUETOOTH,
            enabled = true,
            nowMinute = 12 * 60,
            quietHours = QuietHours(),
            nowMs = 31_000L,
            lastSpokenAtMs = null,
            senderRuleMode = SenderRuleMode.WHITELIST,
            senderList = setOf("张三"),
        )
        assertEquals(
            AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.SENDER_NOT_WHITELISTED),
            decision,
        )
    }

    @Test
    fun decision_blacklistStillSpeaksOtherSendersNormally() {
        val decision = AnnouncementDecisionPolicy.decide(
            notification = other,
            earphoneConnection = EarphoneConnection.BLUETOOTH,
            enabled = true,
            nowMinute = 12 * 60,
            quietHours = QuietHours(),
            nowMs = 31_000L,
            lastSpokenAtMs = null,
            senderRuleMode = SenderRuleMode.BLACKLIST,
            senderList = setOf("张三"),
        )
        assertEquals(
            AnnouncementDecision.Speak(
                com.zhangbin1027.earphoneannouncer.tts.SpeechRequest("李四", "李四 发来微信消息"),
            ),
            decision,
        )
    }
}
