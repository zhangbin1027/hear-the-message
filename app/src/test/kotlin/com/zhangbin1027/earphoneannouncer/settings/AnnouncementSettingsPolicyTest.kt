package com.zhangbin1027.earphoneannouncer.settings

import com.zhangbin1027.earphoneannouncer.announcement.QuietHours
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnnouncementSettingsPolicyTest {
    @Test
    fun defaults_areConservativeAndUsable() {
        val defaults = AnnouncementSettings()
        assertTrue(defaults.enabled)
        assertEquals(1.0f, defaults.speechRate)
        assertEquals(30_000L, defaults.cooldownMs)
        assertFalse(defaults.quietHours.enabled)
        assertFalse(defaults.allowSpeakerWhenNoEarphone)
        assertEquals("pause music is the default handling", MusicHandlingMode.PAUSE, defaults.musicHandling)
        assertEquals(23 * 60, defaults.quietHours.startMinute)
        assertEquals(7 * 60, defaults.quietHours.endMinute)
    }

    @Test
    fun sanitize_keepsMusicHandlingModeAsPersisted() {
        val duck = AnnouncementSettingsPolicy.sanitize(
            AnnouncementSettings(musicHandling = MusicHandlingMode.DUCK),
        )
        assertEquals(MusicHandlingMode.DUCK, duck.musicHandling)
        val pause = AnnouncementSettingsPolicy.sanitize(
            AnnouncementSettings(musicHandling = MusicHandlingMode.PAUSE),
        )
        assertEquals(MusicHandlingMode.PAUSE, pause.musicHandling)
    }

    @Test
    fun speechRateAndCooldown_areClampedToSupportedBounds() {
        assertEquals(0.5f, AnnouncementSettingsPolicy.sanitizeSpeechRate(-1f))
        assertEquals(2.0f, AnnouncementSettingsPolicy.sanitizeSpeechRate(4f))
        assertEquals(0L, AnnouncementSettingsPolicy.sanitizeCooldownMs(-1L))
        assertEquals(300_000L, AnnouncementSettingsPolicy.sanitizeCooldownMs(999_999L))
    }

    @Test
    fun quietMinutes_areClampedToDayRange() {
        assertEquals(0, AnnouncementSettingsPolicy.sanitizeMinute(-1))
        assertEquals(1_439, AnnouncementSettingsPolicy.sanitizeMinute(9_999))
    }

    @Test
    fun enabledEqualStartAndEnd_meansAllDayQuiet() {
        assertTrue(
            AnnouncementSettingsPolicy.isAllDayQuiet(
                QuietHours(enabled = true, startMinute = 600, endMinute = 600),
            ),
        )
        assertFalse(
            AnnouncementSettingsPolicy.isAllDayQuiet(
                QuietHours(enabled = false, startMinute = 600, endMinute = 600),
            ),
        )
    }

    @Test
    fun ui2Defaults_areOffOrConservative() {
        val defaults = AnnouncementSettings()
        assertEquals(SenderRuleMode.OFF, defaults.senderRuleMode)
        assertTrue(defaults.senderList.isEmpty())
        assertEquals(GroupChatRule(), defaults.groupChatRule)
        assertTrue(defaults.groupChatRule.announceGroupMessages)
        assertFalse(defaults.groupChatRule.mentionOnly)
        assertFalse(defaults.groupChatRule.senderOnly)
        assertFalse(defaults.mergeAnnouncements)
    }

    @Test
    fun sanitizeSenderName_trimsCollapsesWhitespaceAndCapsLength() {
        assertEquals("张三", AnnouncementSettingsPolicy.sanitizeSenderName("  张三  "))
        assertEquals("张 三", AnnouncementSettingsPolicy.sanitizeSenderName("张   三"))
        assertEquals("", AnnouncementSettingsPolicy.sanitizeSenderName("   "))
        assertEquals(
            AnnouncementSettingsPolicy.MAX_SENDER_NAME_CHARS,
            AnnouncementSettingsPolicy.sanitizeSenderName("名".repeat(100)).length,
        )
    }

    @Test
    fun sanitizeSenderList_dropsBlanksDedupesAndCapsCount() {
        val cleaned = AnnouncementSettingsPolicy.sanitizeSenderList(
            listOf(" 张三 ", "张三", "", "   ", "李四"),
        )
        assertEquals(setOf("张三", "李四"), cleaned)
        val huge = (1..(AnnouncementSettingsPolicy.MAX_SENDER_NAMES + 50)).map { "人$it" }
        assertEquals(
            AnnouncementSettingsPolicy.MAX_SENDER_NAMES,
            AnnouncementSettingsPolicy.sanitizeSenderList(huge).size,
        )
    }

    @Test
    fun sanitize_keepsSenderGroupAndMergeSettingsAndNormalizesList() {
        val result = AnnouncementSettingsPolicy.sanitize(
            AnnouncementSettings(
                senderRuleMode = SenderRuleMode.WHITELIST,
                senderList = setOf(" 张三 ", "", "李四"),
                groupChatRule = GroupChatRule(
                    announceGroupMessages = true,
                    mentionOnly = true,
                    senderOnly = true,
                ),
                mergeAnnouncements = true,
            ),
        )
        assertEquals(SenderRuleMode.WHITELIST, result.senderRuleMode)
        assertEquals(setOf("张三", "李四"), result.senderList)
        assertTrue(result.groupChatRule.mentionOnly)
        assertTrue(result.groupChatRule.senderOnly)
        assertTrue(result.mergeAnnouncements)
    }

    @Test
    fun sanitize_repairsNumericSettingsAndKeepsValidTimeBounds() {
        val result = AnnouncementSettingsPolicy.sanitize(
            AnnouncementSettings(
                speechRate = 10f,
                cooldownMs = -1L,
                quietHours = QuietHours(enabled = true, startMinute = 0, endMinute = 1_439),
            ),
        )
        assertEquals(2.0f, result.speechRate)
        assertEquals(0L, result.cooldownMs)
        assertEquals(0, result.quietHours.startMinute)
        assertEquals(1_439, result.quietHours.endMinute)
    }
}
