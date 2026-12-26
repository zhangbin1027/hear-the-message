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
        assertEquals(23 * 60, defaults.quietHours.startMinute)
        assertEquals(7 * 60, defaults.quietHours.endMinute)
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
