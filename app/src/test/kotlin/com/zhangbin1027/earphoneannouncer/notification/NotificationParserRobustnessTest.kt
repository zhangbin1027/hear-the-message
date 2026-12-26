package com.zhangbin1027.earphoneannouncer.notification

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * Quality-A parser robustness: malformed, empty, overlong and special-character fields must
 * never crash the parser, never yield an unbounded sender/content and never turn junk into a
 * bogus announcement source.
 */
class NotificationParserRobustnessTest {
    private fun wechat(
        title: String? = null,
        text: String? = null,
        bigText: String? = null,
        subText: String? = null,
        conversationTitle: String? = null,
    ) = NotificationSnapshot(
        packageName = NotificationParser.WECHAT_PACKAGE,
        title = title,
        text = text,
        bigText = bigText,
        subText = subText,
        conversationTitle = conversationTitle,
    )

    private fun generic(title: String? = null, text: String? = null) = NotificationSnapshot(
        packageName = "com.example.mail",
        title = title,
        text = text,
    )

    @Test
    fun blankPackageName_returnsNull() {
        assertNull(NotificationParser.parse(NotificationSnapshot(packageName = "")))
        assertNull(NotificationParser.parse(NotificationSnapshot(packageName = "   ")))
    }

    @Test
    fun wechatAllFieldsBlank_degradesToFallbackWithoutCrash() {
        val parsed = NotificationParser.parse(wechat())
        assertNotNull(parsed)
        parsed!!
        assertTrue(parsed.isFallback)
        assertEquals(NotificationParser.WECHAT_FALLBACK_SENDER, parsed.sender)
        assertNull(parsed.content)
        assertFalse(parsed.isSummary)
        assertTrue(parsed.hasSource)
    }

    @Test
    fun wechatWhitespaceOnlyFields_degradesToFallback() {
        val parsed = NotificationParser.parse(wechat(title = "   ", text = " \n\t ", bigText = "\r\n"))
        assertNotNull(parsed)
        assertTrue(parsed!!.isFallback)
        assertNull(parsed.content)
    }

    @Test
    fun genericBlankOrWhitespaceTitle_hasNoSourceAndNoBogusSender() {
        val blank = NotificationParser.parse(generic())!!
        assertNull(blank.sender)
        assertNull(blank.groupName)
        assertFalse(blank.hasSource)
        assertNull(blank.content)
        assertFalse(blank.isSummary)

        val spaced = NotificationParser.parse(generic(title = "  \n ", text = "  "))!!
        assertNull(spaced.sender)
        assertFalse(spaced.hasSource)
        assertNull(spaced.content)
    }

    @Test
    fun controlCharsZeroWidthAndNewlinesInTitle_areNormalizedToSingleLine() {
        val parsed = NotificationParser.parse(generic(title = "张\u0000三\n李\r四\u200B\u202E"))!!
        assertEquals("张 三 李 四", parsed.sender)
        assertFalse(parsed.sender!!.contains('\n'))
        assertFalse(parsed.sender!!.contains('\r'))
        assertFalse(parsed.sender!!.any { it.code < 0x20 })
    }

    @Test
    fun overlongTitle_isCappedToMaxSenderChars() {
        val parsed = NotificationParser.parse(generic(title = "名".repeat(5_000)))!!
        assertEquals(NotificationParser.MAX_SENDER_CHARS, parsed.sender!!.length)
        assertFalse(parsed.sender!!.isBlank())
    }

    @Test
    fun overlongBody_isCappedToMaxContentChars() {
        val parsed = NotificationParser.parse(generic(title = "张三", text = "字".repeat(10_000)))!!
        assertEquals("张三", parsed.sender)
        assertEquals(NotificationParser.MAX_CONTENT_CHARS, parsed.content!!.length)
    }

    @Test
    fun overlongSummarySenderInBody_isCapped() {
        val parsed = NotificationParser.parse(
            wechat(title = "微信", bigText = "名".repeat(500) + "发来2条消息"),
        )!!
        assertFalse(parsed.isFallback)
        assertNotNull(parsed.sender)
        assertTrue(parsed.sender!!.length <= NotificationParser.MAX_SENDER_CHARS)
    }

    @Test
    fun overlongGroupNameInConversationTitle_isCapped() {
        val parsed = NotificationParser.parse(
            wechat(
                title = "项目群",
                conversationTitle = "群".repeat(500),
                subText = "群聊",
                text = "张三: 大家好",
            ),
        )!!
        assertTrue(parsed.isGroup)
        assertNotNull(parsed.groupName)
        assertTrue(parsed.groupName!!.length <= NotificationParser.MAX_SENDER_CHARS)
    }

    @Test
    fun malformedColonForms_doNotBecomeBogusSenders() {
        val malformed = listOf("：", "张三：", ": 内容", "::::", ":", "：\n：")
        malformed.forEach { text ->
            val parsed = NotificationParser.parse(wechat(title = "微信", text = text))
            assertNotNull("wechat must degrade to fallback, never crash, for '$text'", parsed)
            parsed!!
            assertTrue("'$text' must not become a sender", parsed.isFallback)
            assertEquals(NotificationParser.WECHAT_FALLBACK_SENDER, parsed.sender)
            assertNull(parsed.content)
        }
    }

    @Test
    fun colonWithOnlyTrailingSpaces_degradesToFallbackWithoutBlankContent() {
        // Trailing whitespace is trimmed, leaving a dangling colon: no sender, no content.
        val parsed = NotificationParser.parse(wechat(title = "微信", text = "张三:   "))!!
        assertTrue(parsed.isFallback)
        assertEquals(NotificationParser.WECHAT_FALLBACK_SENDER, parsed.sender)
        assertNull(parsed.content)
    }

    @Test
    fun emojiAndLoneSurrogate_doNotCrashAndStayBounded() {
        val family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67\u200D\uD83D\uDC66"
        val parsed = NotificationParser.parse(generic(title = "$family 家庭群\uD83D", text = "👋 你好\uD83D"))!!
        assertNotNull(parsed.sender)
        assertTrue(parsed.sender!!.length <= NotificationParser.MAX_SENDER_CHARS)
        assertNotNull(parsed.content)

        val groupParsed = NotificationParser.parse(
            wechat(
                title = "$family 群",
                conversationTitle = "$family 群",
                subText = "群聊",
                text = "小明$family: 大家好",
            ),
        )!!
        assertTrue(groupParsed.isGroup)
        assertNotNull(groupParsed.sender)
        assertTrue(groupParsed.sender!!.length <= NotificationParser.MAX_SENDER_CHARS)
    }

    @Test
    fun pathologicalBracketAndWhitespaceRuns_doNotMisparseOrHang() {
        // Bracket runs previously risked heavy backtracking in the summary regex.
        val bracketRun = "[" + "a]".repeat(3_000)
        val parsed = NotificationParser.parse(wechat(title = "微信", bigText = bracketRun))
        assertNotNull(parsed)
        assertTrue(parsed!!.isFallback)
        assertNull(parsed.content)

        val spacesThenBrackets = " ".repeat(4_000) + "[表情]".repeat(800)
        val second = NotificationParser.parse(wechat(title = "微信", bigText = spacesThenBrackets))
        assertNotNull(second)
        assertTrue(second!!.sender == null || second.sender!!.length <= NotificationParser.MAX_SENDER_CHARS)

        // Summary-like long input with marker at the very end still bounded.
        val third = NotificationParser.parse(
            wechat(title = "微信", bigText = "长".repeat(3_000) + "[表情]发来2条消息"),
        )
        assertNotNull(third)
        assertTrue(third!!.sender == null || third.sender!!.length <= NotificationParser.MAX_SENDER_CHARS)
    }

    @Test
    fun manyDetailLines_contentStaysBounded() {
        val bigText = (1..300).joinToString("\n") { "张三: 消息内容$it" }
        val parsed = NotificationParser.parse(wechat(title = "微信", bigText = bigText))!!
        assertNotNull(parsed.sender)
        assertTrue(parsed.content != null && parsed.content!!.length <= NotificationParser.MAX_CONTENT_CHARS)
        // Only the bounded number of detail lines is inspected.
        assertTrue(parsed.content!!.split("；").size <= NotificationParser.MAX_DETAIL_LINES)
    }

    @Test
    fun groupMentionMarkerInWeirdText_isStillDetectableWithoutCrash() {
        val parsed = NotificationParser.parse(
            wechat(
                title = "项目群",
                conversationTitle = "项目群",
                subText = "群聊",
                text = "李四: @我\u0000看下",
            ),
        )!!
        assertTrue(parsed.isGroup)
        assertEquals("李四", parsed.sender)
        assertTrue(parsed.content!!.contains("@我"))
    }

    @Test
    fun randomFuzzSnapshots_neverThrowAndStayBounded() {
        val random = Random(20261226)
        val alphabet = listOf(
            "张", "三", "李", "四", "微信", "群聊", "群组", "发来", "条消息", "2", "：", ":", "[", "]",
            "表情", "@我", "有人@我", " ", "\n", "\r", "\t", "\u0000", "\u200B", "\uD83D", "👨‍👩‍👧", "…", "\\", "$",
        )
        fun randomText(maxParts: Int): String = buildString {
            repeat(random.nextInt(0, maxParts + 1)) { append(alphabet[random.nextInt(alphabet.size)]) }
        }
        repeat(400) { index ->
            val snapshot = if (index % 2 == 0) {
                NotificationSnapshot(
                    packageName = NotificationParser.WECHAT_PACKAGE,
                    title = if (random.nextBoolean()) randomText(12) else null,
                    titleBig = if (random.nextBoolean()) randomText(12) else null,
                    text = if (random.nextBoolean()) randomText(20) else null,
                    bigText = if (random.nextBoolean()) randomText(30) else null,
                    subText = if (random.nextBoolean()) randomText(4) else null,
                    tickerText = if (random.nextBoolean()) randomText(8) else null,
                    conversationTitle = if (random.nextBoolean()) randomText(8) else null,
                    isGroupSummary = random.nextInt(10) == 0,
                    templateClassName = if (random.nextInt(8) == 0) "android.app.Notification\$InboxStyle" else null,
                    messages = if (random.nextBoolean()) {
                        listOf(SnapshotMessage(sender = randomText(3), text = randomText(10)))
                    } else {
                        emptyList()
                    },
                    people = if (random.nextBoolean()) listOf(randomText(2)) else emptyList(),
                )
            } else {
                NotificationSnapshot(
                    packageName = "com.example.app$index",
                    title = if (random.nextBoolean()) randomText(10) else null,
                    text = if (random.nextBoolean()) randomText(15) else null,
                    bigText = if (random.nextBoolean()) randomText(20) else null,
                    isGroupSummary = random.nextInt(12) == 0,
                )
            }
            val parsed = NotificationParser.parse(snapshot)
            if (parsed != null) {
                parsed.sender?.let { sender ->
                    assertTrue("sender too long at fuzz #$index", sender.length <= NotificationParser.MAX_SENDER_CHARS)
                    assertFalse("sender must be single-line at fuzz #$index", sender.contains('\n') || sender.contains('\r'))
                    assertFalse("sender must have no control chars at fuzz #$index", sender.any { it.code < 0x20 })
                }
                parsed.groupName?.let { group ->
                    assertTrue(group.length <= NotificationParser.MAX_SENDER_CHARS)
                    assertFalse(group.contains('\n'))
                }
                parsed.content?.let { content ->
                    assertTrue("content too long at fuzz #$index", content.length <= NotificationParser.MAX_CONTENT_CHARS)
                }
            } else {
                // Only a blank package name may produce null; fuzz packages are never blank.
                throw AssertionError("fuzz #$index unexpectedly returned null")
            }
        }
    }
}
