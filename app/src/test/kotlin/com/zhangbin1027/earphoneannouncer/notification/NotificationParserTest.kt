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
        assertEquals(ParseSource.EXTRA_TITLE, result.sourceField)
        assertFalse(result.isFallback)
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
        assertEquals(ParseSource.EXTRA_TEXT_PREFIX, result.sourceField)
        assertTrue(result.isGroup)
    }

    @Test
    fun wechatGroupChat_subTextMarkerWithoutConversationTitle_usesTitleAsGroupName() {
        val result = NotificationParser.parse(
            NotificationSnapshot(
                packageName = NotificationParser.WECHAT_PACKAGE,
                title = "项目讨论组",
                subText = "群聊",
                text = "联系人乙：请看附件",
            ),
        )

        requireNotNull(result)
        assertTrue(result.isGroup)
        assertEquals("项目讨论组", result.groupName)
        assertEquals("联系人乙", result.sender)
        assertEquals("请看附件", result.content)
        assertEquals(ParseSource.EXTRA_TEXT_PREFIX, result.sourceField)
    }

    @Test
    fun wechatGroupChat_withoutPrefix_usesMessagingStyleSender() {
        val result = NotificationParser.parse(
            NotificationSnapshot(
                packageName = NotificationParser.WECHAT_PACKAGE,
                title = "项目讨论组",
                conversationTitle = "项目讨论组",
                text = "大家好",
                messages = listOf(SnapshotMessage(sender = "群成员甲", text = "大家好")),
            ),
        )

        requireNotNull(result)
        assertTrue(result.isGroup)
        assertEquals("项目讨论组", result.groupName)
        assertEquals("群成员甲", result.sender)
        assertEquals("大家好", result.content)
        assertEquals(ParseSource.MESSAGING_STYLE_SENDER, result.sourceField)
    }

    @Test
    fun wechatGroupChat_withoutSender_stillUsesGroupNameAsSource() {
        val result = NotificationParser.parse(
            NotificationSnapshot(
                packageName = NotificationParser.WECHAT_PACKAGE,
                title = "项目讨论组",
                conversationTitle = "项目讨论组",
                text = "大家好",
            ),
        )

        requireNotNull(result)
        assertTrue(result.isGroup)
        assertTrue(result.hasSource)
        assertEquals("项目讨论组", result.groupName)
        assertNull(result.sender)
        assertEquals("大家好", result.content)
        assertEquals(ParseSource.EXTRA_CONVERSATION_TITLE, result.sourceField)
    }

    @Test
    fun wechatLegacySummaryWithoutParseableSender_degradesToFallbackInsteadOfSkipping() {
        val result = NotificationParser.parse(
            NotificationSnapshot(
                packageName = NotificationParser.WECHAT_PACKAGE,
                title = "微信",
                text = "[3条] 新消息",
            ),
        )

        requireNotNull(result)
        assertFalse(result.isSummary)
        assertTrue(result.isFallback)
        assertTrue(result.hasSource)
        assertEquals(NotificationParser.WECHAT_FALLBACK_SENDER, result.sender)
        assertNull(result.content)
        assertEquals(ParseSource.WECHAT_FALLBACK, result.sourceField)
    }

    @Test
    fun wechatSummaryBody_senderPatternWithEmojiMarker_extractsSenderFromText() {
        val result = NotificationParser.parse(
            NotificationSnapshot(
                packageName = NotificationParser.WECHAT_PACKAGE,
                title = "微信",
                text = "张三[表情]发来2条消息",
            ),
        )

        requireNotNull(result)
        assertFalse(result.isSummary)
        assertFalse(result.isFallback)
        assertEquals("张三", result.sender)
        assertNull(result.content)
        assertEquals(ParseSource.EXTRA_TEXT, result.sourceField)
        assertTrue(result.hasSource)
        val trace = result.attempts.joinToString("; ") { "${it.source}=${it.outcome}" }
        assertTrue(trace.contains("EXTRA_TITLE=miss=app_name"))
        assertTrue(trace.contains("EXTRA_BIG_TEXT=miss=empty"))
        assertTrue(trace.contains("EXTRA_TEXT=hit(summary_body)"))
    }

    @Test
    fun wechatSummaryBody_multipleMessagesAndMarkers_isNotSkipped() {
        val result = NotificationParser.parse(
            NotificationSnapshot(
                packageName = NotificationParser.WECHAT_PACKAGE,
                title = "微信",
                text = "李四[图片][表情]发来12条消息",
                isGroupSummary = true,
            ),
        )

        requireNotNull(result)
        assertFalse(result.isSummary)
        assertFalse(result.isFallback)
        assertEquals("李四", result.sender)
        assertNull(result.content)
        assertEquals(ParseSource.EXTRA_TEXT, result.sourceField)
    }

    @Test
    fun wechatSummaryBody_prefersBigTextOverText() {
        val result = NotificationParser.parse(
            NotificationSnapshot(
                packageName = NotificationParser.WECHAT_PACKAGE,
                title = "微信",
                text = "赵六: 别的",
                bigText = "王五[表情]发来3条消息",
            ),
        )

        requireNotNull(result)
        assertEquals("王五", result.sender)
        assertNull(result.content)
        assertEquals(ParseSource.EXTRA_BIG_TEXT, result.sourceField)
    }

    @Test
    fun wechatBodyColonFormat_extractsSenderAndKeepsContentInMemory() {
        val result = NotificationParser.parse(
            NotificationSnapshot(
                packageName = NotificationParser.WECHAT_PACKAGE,
                title = "微信",
                text = "张三: 你好",
            ),
        )

        requireNotNull(result)
        assertFalse(result.isFallback)
        assertEquals("张三", result.sender)
        assertEquals("你好", result.content)
        assertEquals(ParseSource.EXTRA_TEXT, result.sourceField)
        assertFalse(result.isSummary)
    }

    @Test
    fun wechatBodyColonFormat_fromBigText_usesFullWidthColon() {
        val result = NotificationParser.parse(
            NotificationSnapshot(
                packageName = NotificationParser.WECHAT_PACKAGE,
                title = "微信",
                bigText = "李四：明天见",
                text = "李四：明天见",
            ),
        )

        requireNotNull(result)
        assertEquals("李四", result.sender)
        assertEquals("明天见", result.content)
        assertEquals(ParseSource.EXTRA_BIG_TEXT, result.sourceField)
    }

    @Test
    fun wechatBodyTimeLikeText_doesNotBecomeColonSender() {
        val result = NotificationParser.parse(
            NotificationSnapshot(
                packageName = NotificationParser.WECHAT_PACKAGE,
                title = "微信",
                text = "明天10:30见",
            ),
        )

        requireNotNull(result)
        assertTrue(result.isFallback)
        assertEquals(NotificationParser.WECHAT_FALLBACK_SENDER, result.sender)
        assertNull(result.content)
        assertEquals(ParseSource.WECHAT_FALLBACK, result.sourceField)
    }

    @Test
    fun wechatTickerFallback_parsesSummarySenderFormat() {
        val result = NotificationParser.parse(
            NotificationSnapshot(
                packageName = NotificationParser.WECHAT_PACKAGE,
                title = "微信",
                text = "仅有一段没有格式的正文",
                tickerText = "张三[表情]发来2条消息",
            ),
        )

        requireNotNull(result)
        assertFalse(result.isFallback)
        assertEquals("张三", result.sender)
        assertNull(result.content)
        assertEquals(ParseSource.EXTRA_TICKER_TEXT, result.sourceField)
    }

    @Test
    fun wechatTickerFallback_parsesColonFormat() {
        val result = NotificationParser.parse(
            NotificationSnapshot(
                packageName = NotificationParser.WECHAT_PACKAGE,
                title = "微信",
                text = "仅有一段没有格式的正文",
                tickerText = "李四: 在吗",
            ),
        )

        requireNotNull(result)
        assertFalse(result.isFallback)
        assertEquals("李四", result.sender)
        assertEquals("在吗", result.content)
        assertEquals(ParseSource.EXTRA_TICKER_TEXT, result.sourceField)
    }

    @Test
    fun wechatOriginalFieldWinsOverBodyFormat() {
        val result = NotificationParser.parse(
            NotificationSnapshot(
                packageName = NotificationParser.WECHAT_PACKAGE,
                title = "联系人甲",
                text = "张三: 你好",
            ),
        )

        requireNotNull(result)
        assertEquals("联系人甲", result.sender)
        assertEquals("张三: 你好", result.content)
        assertEquals(ParseSource.EXTRA_TITLE, result.sourceField)
        assertFalse(result.isGroup)
    }

    @Test
    fun wechatGroupSummaryBody_usesGroupNameAndExtractsSenderFromBody() {
        val result = NotificationParser.parse(
            NotificationSnapshot(
                packageName = NotificationParser.WECHAT_PACKAGE,
                title = "项目讨论组",
                conversationTitle = "项目讨论组",
                text = "联系人乙[表情]发来2条消息",
            ),
        )

        requireNotNull(result)
        assertTrue(result.isGroup)
        assertEquals("项目讨论组", result.groupName)
        assertEquals("联系人乙", result.sender)
        assertNull(result.content)
        assertEquals(ParseSource.EXTRA_TEXT, result.sourceField)
        assertFalse(result.isSummary)
    }

    @Test
    fun wechatEmptyTitle_bodyColonFormat_extractsSender() {
        val result = NotificationParser.parse(
            NotificationSnapshot(
                packageName = NotificationParser.WECHAT_PACKAGE,
                title = "",
                text = "联系人丙: 你好",
            ),
        )

        requireNotNull(result)
        assertFalse(result.isFallback)
        assertEquals("联系人丙", result.sender)
        assertEquals("你好", result.content)
        assertEquals(ParseSource.EXTRA_TEXT, result.sourceField)
        assertTrue(result.hasSource)
    }

    @Test
    fun wechatTitleAppName_prefersTitleBigOverOtherSources() {
        val result = NotificationParser.parse(
            NotificationSnapshot(
                packageName = NotificationParser.WECHAT_PACKAGE,
                title = "微信",
                titleBig = "联系人甲",
                subText = "联系人乙",
                text = "晚点见",
                messages = listOf(SnapshotMessage(sender = "联系人丙", text = "晚点见")),
                people = listOf("联系人丁"),
            ),
        )

        requireNotNull(result)
        assertEquals("联系人甲", result.sender)
        assertEquals("晚点见", result.content)
        assertEquals(ParseSource.EXTRA_TITLE_BIG, result.sourceField)
        assertFalse(result.isFallback)
    }

    @Test
    fun wechatTitleAppName_fallsBackToExtraSubTextWhenTitleBigIsAppName() {
        val result = NotificationParser.parse(
            NotificationSnapshot(
                packageName = NotificationParser.WECHAT_PACKAGE,
                title = "微信",
                titleBig = "微信",
                subText = "联系人乙",
                text = "到了",
                messages = listOf(SnapshotMessage(sender = "联系人丙", text = "到了")),
                people = listOf("联系人丁"),
            ),
        )

        requireNotNull(result)
        assertEquals("联系人乙", result.sender)
        assertEquals(ParseSource.EXTRA_SUB_TEXT, result.sourceField)
        assertFalse(result.isFallback)
    }

    @Test
    fun wechatTitleAppName_fallsBackToConversationTitleAsSender() {
        val result = NotificationParser.parse(
            NotificationSnapshot(
                packageName = NotificationParser.WECHAT_PACKAGE,
                title = "微信",
                conversationTitle = "联系人丙",
                text = "收到",
                messages = listOf(SnapshotMessage(sender = "联系人丁", text = "收到")),
                people = listOf("联系人戊"),
            ),
        )

        requireNotNull(result)
        assertEquals("联系人丙", result.sender)
        assertFalse(result.isGroup)
        assertEquals(ParseSource.EXTRA_CONVERSATION_TITLE, result.sourceField)
        assertFalse(result.isFallback)
    }

    @Test
    fun wechatTitleAppName_fallsBackToMessagingStyleSender() {
        val result = NotificationParser.parse(
            NotificationSnapshot(
                packageName = NotificationParser.WECHAT_PACKAGE,
                title = "微信",
                text = "在吗",
                messages = listOf(SnapshotMessage(sender = "联系人丁", text = "在吗")),
                people = listOf("联系人戊"),
            ),
        )

        requireNotNull(result)
        assertEquals("联系人丁", result.sender)
        assertEquals("在吗", result.content)
        assertEquals(ParseSource.MESSAGING_STYLE_SENDER, result.sourceField)
        assertFalse(result.isFallback)
    }

    @Test
    fun wechatTitleAppName_fallsBackToPeopleList() {
        val result = NotificationParser.parse(
            NotificationSnapshot(
                packageName = NotificationParser.WECHAT_PACKAGE,
                title = "微信",
                text = "好",
                people = listOf("", "  ", "联系人戊"),
            ),
        )

        requireNotNull(result)
        assertEquals("联系人戊", result.sender)
        assertEquals("好", result.content)
        assertEquals(ParseSource.EXTRA_PEOPLE_LIST, result.sourceField)
        assertFalse(result.isFallback)
    }

    @Test
    fun wechatNoSenderAnywhere_degradesToFallbackInsteadOfSkipping() {
        val result = NotificationParser.parse(
            NotificationSnapshot(
                packageName = NotificationParser.WECHAT_PACKAGE,
                title = "微信",
                titleBig = "",
                subText = "",
                text = "只有正文",
            ),
        )

        requireNotNull(result)
        assertTrue(result.isFallback)
        assertTrue(result.hasSource)
        assertEquals("微信", result.sender)
        assertNull(result.content)
        assertEquals(ParseSource.WECHAT_FALLBACK, result.sourceField)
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
        assertEquals(ParseSource.EXTRA_TITLE, result.sourceField)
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
        assertFalse(result.isFallback)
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
        assertEquals(ParseSource.MESSAGING_STYLE_SENDER, result.sourceField)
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
        assertEquals(ParseSource.EXTRA_TITLE, result.sourceField)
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
        assertEquals(ParseSource.MESSAGING_STYLE_SENDER, result.sourceField)
        assertTrue(result.hasSource)
    }

    @Test
    fun wechatSummaryWithBigTextDetailLines_extractsContentFromDetails() {
        val result = NotificationParser.parse(
            NotificationSnapshot(
                packageName = NotificationParser.WECHAT_PACKAGE,
                title = "微信",
                text = "张三[表情]发来2条消息",
                bigText = "张三: 明天下午开会\n李四: 收到",
            ),
        )

        requireNotNull(result)
        assertFalse(result.isFallback)
        assertEquals("张三", result.sender)
        assertEquals("明天下午开会；收到", result.content)
        assertEquals(ParseSource.EXTRA_TEXT, result.sourceField)
    }

    @Test
    fun wechatSummaryWithSingleLineBigTextDetail_extractsContent() {
        val result = NotificationParser.parse(
            NotificationSnapshot(
                packageName = NotificationParser.WECHAT_PACKAGE,
                title = "微信",
                bigText = "张三: 晚点聊",
                text = "张三[表情]发来2条消息",
            ),
        )

        requireNotNull(result)
        assertEquals("张三", result.sender)
        assertEquals("晚点聊", result.content)
        assertEquals(ParseSource.EXTRA_TEXT, result.sourceField)
    }

    @Test
    fun wechatSummaryWithTickerDetail_extractsContentWhenBigTextHasNone() {
        val result = NotificationParser.parse(
            NotificationSnapshot(
                packageName = NotificationParser.WECHAT_PACKAGE,
                title = "微信",
                text = "张三[表情]发来2条消息",
                tickerText = "张三: 记得带伞",
            ),
        )

        requireNotNull(result)
        assertFalse(result.isFallback)
        assertEquals("张三", result.sender)
        assertEquals("记得带伞", result.content)
        assertEquals(ParseSource.EXTRA_TEXT, result.sourceField)
    }

    @Test
    fun wechatGroupSummaryWithBigTextDetailLines_extractsGroupAndContent() {
        val result = NotificationParser.parse(
            NotificationSnapshot(
                packageName = NotificationParser.WECHAT_PACKAGE,
                title = "项目讨论组",
                conversationTitle = "项目讨论组",
                text = "联系人乙[表情]发来2条消息",
                bigText = "联系人乙: 请看附件\n王五: 好的",
            ),
        )

        requireNotNull(result)
        assertTrue(result.isGroup)
        assertFalse(result.isFallback)
        assertEquals("项目讨论组", result.groupName)
        assertEquals("联系人乙", result.sender)
        assertEquals("请看附件；好的", result.content)
    }

    @Test
    fun wechatSummaryWithOnlySummaryLine_keepsContentNull() {
        val result = NotificationParser.parse(
            NotificationSnapshot(
                packageName = NotificationParser.WECHAT_PACKAGE,
                title = "微信",
                text = "张三[表情]发来2条消息",
                bigText = "张三[表情]发来2条消息",
                tickerText = "张三[表情]发来2条消息",
            ),
        )

        requireNotNull(result)
        assertEquals("张三", result.sender)
        assertNull(result.content)
    }

    @Test
    fun genericMessagingStyleWithoutTitleAndWithoutMessageSender_staysSourceless() {
        val result = NotificationParser.parse(
            NotificationSnapshot(
                packageName = "com.example.chat",
                title = "",
                messages = listOf(SnapshotMessage(sender = null, text = "只有正文")),
            ),
        )

        requireNotNull(result)
        assertNull(result.sender)
        assertFalse(result.hasSource)
        assertFalse(result.isFallback)
    }
}
