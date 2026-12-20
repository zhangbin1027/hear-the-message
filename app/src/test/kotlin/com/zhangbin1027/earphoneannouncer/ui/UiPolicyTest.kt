package com.zhangbin1027.earphoneannouncer.ui

import com.zhangbin1027.earphoneannouncer.announcement.QuietHours
import com.zhangbin1027.earphoneannouncer.settings.AppAnnouncementMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UiPolicyTest {
    @Test
    fun badge_prioritizesDisabledOverQuietHours() {
        assertEquals(AnnouncementBadge.OFF, announcementBadge(enabled = false, quietNow = true))
        assertEquals(AnnouncementBadge.OFF, announcementBadge(enabled = false, quietNow = false))
        assertEquals(AnnouncementBadge.QUIET, announcementBadge(enabled = true, quietNow = true))
        assertEquals(AnnouncementBadge.ON, announcementBadge(enabled = true, quietNow = false))
    }

    @Test
    fun quietNow_followsStoredQuietHours() {
        val night = QuietHours(enabled = true, startMinute = 23 * 60, endMinute = 7 * 60)
        assertTrue(isQuietNow(night, 23 * 60 + 30))
        assertTrue(isQuietNow(night, 6 * 60))
        assertFalse(isQuietNow(night, 12 * 60))
        assertFalse(isQuietNow(night.copy(enabled = false), 2 * 60))
    }

    @Test
    fun uniformMode_returnsNullWhenEmptyOrMixed() {
        val modes = mapOf(
            "com.tencent.mm" to AppAnnouncementMode.SOURCE_ONLY,
            "com.example.mail" to AppAnnouncementMode.SOURCE_AND_CONTENT,
        )
        assertNull(uniformModeFor(emptySet()) { AppAnnouncementMode.SOURCE_ONLY })
        assertNull(
            uniformModeFor(setOf("com.tencent.mm", "com.example.mail")) {
                modes[it] ?: AppAnnouncementMode.SOURCE_ONLY
            },
        )
        assertEquals(
            AppAnnouncementMode.SOURCE_AND_CONTENT,
            uniformModeFor(setOf("com.example.mail", "com.example.chat")) {
                modes[it] ?: AppAnnouncementMode.SOURCE_AND_CONTENT
            },
        )
    }

    @Test
    fun permissionReadyCount_countsOnlyDetectablePermissions() {
        assertEquals(0, permissionReadyCount(PermissionSnapshot(false, false, false)))
        assertEquals(2, permissionReadyCount(PermissionSnapshot(true, false, true)))
        assertEquals(3, permissionReadyCount(PermissionSnapshot(true, true, true)))
    }

    @Test
    fun modeDisplayNames_matchThreeWaySegments() {
        assertEquals("只播来源", AppAnnouncementMode.SOURCE_ONLY.displayName())
        assertEquals("来源+内容", AppAnnouncementMode.SOURCE_AND_CONTENT.displayName())
        assertEquals("仅提示音", AppAnnouncementMode.SOUND_ONLY.displayName())
    }
}
