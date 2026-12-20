package com.zhangbin1027.earphoneannouncer.notification

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationParserTest {
    @Test
    fun wechatSingleChat_usesTitleAsSender() {
        val result = NotificationParser.parse(
            NotificationSnapshot(
                packageName = NotificationParser.WECHAT_PACKAGE,
                title = "联系人甲",
                text = "晚点见",
            ),
        )

        requireNotNull(result)
        assertEquals("联系人甲", result.sender)
        assertFalse(result.isGroup)
        assertFalse(result.isSummary)
    }

    @Test
    fun wechatSingleChat_timeWithColon_doesNotBecomeSender() {
        val result = NotificationParser.parse(
            NotificationSnapshot(
                packageName = NotificationParser.WECHAT_PACKAGE,
                title = "联系人甲",
                text = "明天10:30见",
            ),
        )

        requireNotNull(result)
        assertEquals("联系人甲", result.sender)
        assertEquals("明天10:30见", result.content)
        assertFalse(result.isGroup)
    }

    @Test
    fun wechatSingleChat_colonInBody_doesNotBecomeSender() {
        val result = NotificationParser.parse(
            NotificationSnapshot(
                packageName = NotificationParser.WECHAT_PACKAGE,
                title = "联系人甲",
                text = "注意：带身份证",
            ),
        )

        requireNotNull(result)
        assertEquals("联系人甲", result.sender)
        assertEquals("注意：带身份证", result.content)
        assertFalse(result.isGroup)
    }

    @Test
    fun wechatGroupChat_usesConversationTitleAndSenderPrefix() {
        val result = NotificationParser.parse(
            NotificationSnapshot(
                packageName = NotificationParser.WECHAT_PACKAGE,
                title = "项目讨论组",
                text = "联系人乙：请看附件",
                conversationTitle = "项目讨论组",
            ),
        )

        requireNotNull(result)
        assertEquals("项目讨论组", result.groupName)
        assertEquals("联系人乙", result.sender)
        assertEquals("请看附件", result.content)
        assertTrue(result.isGroup)
    }

    @Test
    fun wechatMergedNotification_isMarkedSummaryAndNotSpokenAsSender() {
        val result = NotificationParser.parse(
            NotificationSnapshot(
                packageName = NotificationParser.WECHAT_PACKAGE,
                title = "微信",
                text = "[3条] 新消息",
            ),
        )

        requireNotNull(result)
        assertTrue(result.isSummary)
        assertNull(result.sender)
    }

    @Test
    fun emptyTitle_withSenderPrefix_doesNotPromoteBodyToSender() {
        val result = NotificationParser.parse(
            NotificationSnapshot(
                packageName = NotificationParser.WECHAT_PACKAGE,
                title = "",
                text = "联系人丙: 你好",
            ),
        )

        requireNotNull(result)
        assertNull(result.sender)
        assertEquals("联系人丙: 你好", result.content)
        assertFalse(result.isGroup)
    }

    @Test
    fun genericApp_usesTitleAsSource() {
        val result = NotificationParser.parse(
            NotificationSnapshot(
                packageName = "com.example.mail",
                title = "发件人丁",
                text = "主题摘要",
            ),
        )

        requireNotNull(result)
        assertEquals("发件人丁", result.sender)
        assertEquals("主题摘要", result.content)
    }

    @Test
    fun emptyTitle_genericApp_doesNotTreatBodyAsSender() {
        val result = NotificationParser.parse(
            NotificationSnapshot(
                packageName = "com.example.chat",
                title = "",
                text = "仅有正文的通知",
            ),
        )

        requireNotNull(result)
        assertNull(result.sender)
        assertFalse(result.hasSource)
    }

    @Test
    fun packageFilter_gatesUntilFirstSnapshot_thenSupportsSelectionUpdate() {
        val filter = NotificationPackageFilter()
        // No built-in WeChat default before the first DataStore frame.
        assertFalse(filter.isSelected(NotificationParser.WECHAT_PACKAGE))
        assertFalse(filter.isSelected("com.example.mail"))

        filter.updateSelectedPackages(setOf("com.example.mail"))
        assertFalse(filter.isSelected(NotificationParser.WECHAT_PACKAGE))
        assertTrue(filter.isSelected("com.example.mail"))
    }

    @Test
    fun wechatMessagingStyle_usesMessageSenderWhenTitleIsAppName() {
        val result = NotificationParser.parse(
            NotificationSnapshot(
                packageName = NotificationParser.WECHAT_PACKAGE,
                title = "微信",
                templateClassName = "android.app.Notification\$MessagingStyle",
                messages = listOf(SnapshotMessage(sender = "联系人甲", text = "晚点见")),
            ),
        )

        requireNotNull(result)
        assertEquals("联系人甲", result.sender)
        assertEquals("晚点见", result.content)
        assertFalse(result.isSummary)
        assertTrue(result.hasSource)
    }

    @Test
    fun wechatMessagingStyle_explicitTitleStillWinsOverMessageSender() {
        val result = NotificationParser.parse(
            NotificationSnapshot(
                packageName = NotificationParser.WECHAT_PACKAGE,
                title = "联系人乙",
                messages = listOf(SnapshotMessage(sender = "联系人甲", text = "收到")),
            ),
        )

        requireNotNull(result)
        assertEquals("联系人乙", result.sender)
        assertEquals("收到", result.content)
    }

    @Test
    fun genericMessagingStyle_fallsBackToMessageSenderWhenTitleBlank() {
        val result = NotificationParser.parse(
            NotificationSnapshot(
                packageName = "com.example.chat",
                title = "",
                messages = listOf(SnapshotMessage(sender = "发件人丁", text = "附件已发送")),
            ),
        )

        requireNotNull(result)
        assertEquals("发件人丁", result.sender)
        assertEquals("附件已发送", result.content)
        assertTrue(result.hasSource)
    }

    @Test
    fun messagingStyleWithoutTitleAndWithoutMessageSender_staysSourceless() {
        val result = NotificationParser.parse(
            NotificationSnapshot(
                packageName = NotificationParser.WECHAT_PACKAGE,
                title = "",
                messages = listOf(SnapshotMessage(sender = null, text = "只有正文")),
            ),
        )

        requireNotNull(result)
        assertNull(result.sender)
        assertFalse(result.hasSource)
    }
}
