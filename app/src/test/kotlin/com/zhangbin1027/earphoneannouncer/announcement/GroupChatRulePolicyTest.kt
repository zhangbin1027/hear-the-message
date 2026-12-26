package com.zhangbin1027.earphoneannouncer.announcement

import com.zhangbin1027.earphoneannouncer.audio.EarphoneConnection
import com.zhangbin1027.earphoneannouncer.notification.NotificationParser
import com.zhangbin1027.earphoneannouncer.notification.ParsedNotification
import com.zhangbin1027.earphoneannouncer.settings.AppAnnouncementMode
import com.zhangbin1027.earphoneannouncer.settings.GroupChatRule
import com.zhangbin1027.earphoneannouncer.tts.SpeechRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupChatRulePolicyTest {
    private val group = ParsedNotification(
        packageName = NotificationParser.WECHAT_PACKAGE,
        sender = "张三",
        groupName = "项目群",
        content = "张三: @我 这个需求看下",
        isGroup = true,
        isSummary = false,
    )
    private val groupNoMention = group.copy(content = "张三: 大家晚上好")
    private val groupNoContent = group.copy(content = null)
    private val direct = ParsedNotification(
        packageName = NotificationParser.WECHAT_PACKAGE,
        sender = "李四",
        groupName = null,
        content = "私聊内容",
        isGroup = false,
        isSummary = false,
    )

    @Test
    fun mutedGroup_skipsGroupMessagesOnly() {
        val rule = GroupChatRule(announceGroupMessages = false)
        val result = GroupChatRulePolicy.evaluate(group, rule)
        assertEquals(GroupRuleOutcome.SKIP_MUTED, result.outcome)

        val directResult = GroupChatRulePolicy.evaluate(direct, rule)
        assertEquals(GroupRuleOutcome.ALLOW, directResult.outcome)

        assertEquals(
            AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.GROUP_MUTED),
            decide(group, groupRule = rule),
        )
        assertEquals(
            AnnouncementDecision.Speak(SpeechRequest("李四", "李四 发来微信消息")),
            decide(direct, groupRule = rule),
        )
    }

    @Test
    fun mentionOnly_speaksWhenMentionMarkerPresent() {
        val rule = GroupChatRule(mentionOnly = true)
        val result = GroupChatRulePolicy.evaluate(group, rule)
        assertEquals(GroupRuleOutcome.ALLOW, result.outcome)
        assertEquals(GroupMentionState.MENTIONED, result.mention)
        assertEquals(
            AnnouncementDecision.Speak(SpeechRequest("张三", "张三 发来微信消息")),
            decide(group, groupRule = rule),
        )
    }

    @Test
    fun mentionOnly_detectsSomeoneAtMeMarker() {
        val marked = group.copy(content = "[有人@我] 张三: 看下群公告")
        assertEquals(GroupMentionState.MENTIONED, GroupMentionPolicy.detect(marked.content))
        assertEquals(
            GroupRuleOutcome.ALLOW,
            GroupChatRulePolicy.evaluate(marked, GroupChatRule(mentionOnly = true)).outcome,
        )
    }

    @Test
    fun mentionOnly_skipsGroupMessageWithoutMention() {
        val rule = GroupChatRule(mentionOnly = true)
        val result = GroupChatRulePolicy.evaluate(groupNoMention, rule)
        assertEquals(GroupRuleOutcome.SKIP_NOT_MENTIONED, result.outcome)
        assertEquals(GroupMentionState.NOT_MENTIONED, result.mention)
        assertEquals(
            AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.GROUP_NOT_MENTIONED),
            decide(groupNoMention, groupRule = rule),
        )
    }

    @Test
    fun mentionOnly_unknownContentDegradesToNormalAnnouncement() {
        // No text to inspect: cannot judge, so degrade honestly (announce, never fake a filter).
        val rule = GroupChatRule(mentionOnly = true)
        val result = GroupChatRulePolicy.evaluate(groupNoContent, rule)
        assertEquals(GroupRuleOutcome.ALLOW, result.outcome)
        assertEquals(GroupMentionState.UNKNOWN, result.mention)
        assertEquals(
            AnnouncementDecision.Speak(SpeechRequest("张三", "张三 发来微信消息")),
            decide(groupNoContent, groupRule = rule),
        )
    }

    @Test
    fun mentionOnlyOff_doesNotFilterByMention() {
        val result = GroupChatRulePolicy.evaluate(groupNoMention, GroupChatRule())
        assertEquals(GroupRuleOutcome.ALLOW, result.outcome)
        assertEquals(null, result.mention)
        assertTrue(decide(groupNoMention) is AnnouncementDecision.Speak)
    }

    @Test
    fun mentionOnly_doesNotAffectDirectMessages() {
        val rule = GroupChatRule(mentionOnly = true)
        assertEquals(GroupRuleOutcome.ALLOW, GroupChatRulePolicy.evaluate(direct, rule).outcome)
        assertEquals(
            AnnouncementDecision.Speak(SpeechRequest("李四", "李四 发来微信消息")),
            decide(direct, groupRule = rule),
        )
    }

    @Test
    fun senderOnly_forcesSourceOnlyForGroupsEvenInSourceAndContentMode() {
        val rule = GroupChatRule(senderOnly = true)
        val decision = decide(
            group,
            mode = AppAnnouncementMode.SOURCE_AND_CONTENT,
            groupRule = rule,
        )
        assertEquals(
            AnnouncementDecision.Speak(SpeechRequest("张三", "张三 发来微信消息")),
            decision,
        )
    }

    @Test
    fun senderOnly_doesNotChangeDirectMessageContentMode() {
        val rule = GroupChatRule(senderOnly = true)
        val decision = decide(
            direct,
            mode = AppAnnouncementMode.SOURCE_AND_CONTENT,
            groupRule = rule,
        )
        assertEquals(
            AnnouncementDecision.Speak(SpeechRequest("李四", "李四 发来微信消息，私聊内容")),
            decision,
        )
    }

    @Test
    fun senderOnly_neverReadsContentOnSpeakerFallback() {
        val decision = decide(
            group,
            connection = EarphoneConnection.NONE,
            mode = AppAnnouncementMode.SOURCE_AND_CONTENT,
            allowSpeaker = true,
            groupRule = GroupChatRule(senderOnly = true),
        )
        val speak = decision as AnnouncementDecision.Speak
        assertTrue(speak.viaSpeaker)
        assertFalse("content must never leak on speaker", speak.request.utterance.contains("需求"))
        assertEquals("张三 发来微信消息", speak.request.utterance)
    }

    private fun decide(
        notification: ParsedNotification,
        connection: EarphoneConnection = EarphoneConnection.BLUETOOTH,
        mode: AppAnnouncementMode = AppAnnouncementMode.SOURCE_ONLY,
        allowSpeaker: Boolean = false,
        groupRule: GroupChatRule = GroupChatRule(),
    ): AnnouncementDecision = AnnouncementDecisionPolicy.decide(
        notification = notification,
        earphoneConnection = connection,
        enabled = true,
        nowMinute = 12 * 60,
        quietHours = QuietHours(),
        nowMs = 31_000L,
        lastSpokenAtMs = null,
        mode = mode,
        allowSpeakerWhenNoEarphone = allowSpeaker,
        groupChatRule = groupRule,
    )
}
