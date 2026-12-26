package com.zhangbin1027.earphoneannouncer.ui

import com.zhangbin1027.earphoneannouncer.announcement.QuietHours
import com.zhangbin1027.earphoneannouncer.audio.AudioRoute
import com.zhangbin1027.earphoneannouncer.audio.AudioRouteKind
import com.zhangbin1027.earphoneannouncer.audio.EarphoneConnection
import com.zhangbin1027.earphoneannouncer.diagnostics.DiagnosticsState
import com.zhangbin1027.earphoneannouncer.settings.AppAnnouncementMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UiPolicyTest {
    private val headsetRoute = AudioRoute(
        kind = AudioRouteKind.HEADSET,
        connection = EarphoneConnection.BLUETOOTH,
        deviceName = "HUAWEI FreeClip 2",
    )
    private val speakerRoute = AudioRoute(
        kind = AudioRouteKind.SPEAKER,
        connection = EarphoneConnection.NONE,
    )

    @Test
    fun selfCheck_allGreenWhenEveryLiveSignalIsHealthy() {
        val items = selfCheckItems(
            snapshot = PermissionSnapshot(true, true, true),
            diagnostics = DiagnosticsState(
                listenerConnected = true,
                foregroundServiceRunning = true,
                ttsReady = true,
                ttsInitAttempts = 1,
            ),
            route = headsetRoute,
            allowSpeaker = false,
            selectedCount = 3,
        )
        assertEquals(
            listOf("listener_permission", "listener_connection", "keep_alive", "tts", "route", "selected_apps"),
            items.map { it.key },
        )
        assertTrue(items.all { it.ok == true })
        assertEquals("就绪（第 1 次尝试）", items.first { it.key == "tts" }.value)
        assertEquals("3 个应用", items.first { it.key == "selected_apps" }.value)
        assertEquals("HUAWEI FreeClip 2", items.first { it.key == "route" }.value)
    }

    @Test
    fun selfCheck_reportsRealFailuresInsteadOfFakingPasses() {
        val items = selfCheckItems(
            snapshot = PermissionSnapshot(listenerEnabled = false, notificationsEnabled = true, batteryUnrestricted = false),
            diagnostics = DiagnosticsState(
                listenerConnected = false,
                foregroundServiceRunning = false,
                ttsReady = false,
                ttsInitAttempts = 2,
            ),
            route = speakerRoute,
            allowSpeaker = false,
            selectedCount = 0,
        )
        assertFalse(items.first { it.key == "listener_permission" }.ok!!)
        assertFalse(items.first { it.key == "listener_connection" }.ok!!)
        assertFalse(items.first { it.key == "keep_alive" }.ok!!)
        assertFalse(items.first { it.key == "tts" }.ok!!)
        assertEquals("未就绪（已尝试 2 次）", items.first { it.key == "tts" }.value)
        assertFalse(items.first { it.key == "route" }.ok!!)
        assertEquals("扬声器（未连接耳机）", items.first { it.key == "route" }.value)
        assertFalse(items.first { it.key == "selected_apps" }.ok!!)
        assertEquals("未勾选任何应用", items.first { it.key == "selected_apps" }.value)
    }

    @Test
    fun selfCheck_speakerRoutePassesOnlyWhenUserAllowedSpeaker() {
        val diagnostics = DiagnosticsState(
            listenerConnected = true,
            foregroundServiceRunning = true,
            ttsReady = true,
            ttsInitAttempts = 1,
        )
        val blocked = selfCheckItems(
            PermissionSnapshot(true, true, true),
            diagnostics,
            speakerRoute,
            allowSpeaker = false,
            selectedCount = 1,
        )
        assertFalse(blocked.first { it.key == "route" }.ok!!)
        val allowed = selfCheckItems(
            PermissionSnapshot(true, true, true),
            diagnostics,
            speakerRoute,
            allowSpeaker = true,
            selectedCount = 1,
        )
        assertTrue(allowed.first { it.key == "route" }.ok!!)
    }

    @Test
    fun selfCheck_unknownRouteAndUnknownSelectionStayUnknown() {
        val items = selfCheckItems(
            snapshot = PermissionSnapshot(true, true, true),
            diagnostics = DiagnosticsState(ttsReady = false, ttsInitAttempts = 0),
            route = AudioRoute(AudioRouteKind.UNKNOWN, EarphoneConnection.NONE),
            allowSpeaker = true,
            selectedCount = null,
        )
        assertFalse(items.first { it.key == "route" }.ok!!)
        assertEquals("未知路由", items.first { it.key == "route" }.value)
        assertNull(items.first { it.key == "selected_apps" }.ok)
        assertEquals("读取中", items.first { it.key == "selected_apps" }.value)
        assertEquals("未启动", items.first { it.key == "tts" }.value)
    }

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
