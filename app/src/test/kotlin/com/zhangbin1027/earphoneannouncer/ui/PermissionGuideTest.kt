package com.zhangbin1027.earphoneannouncer.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PermissionGuideTest {
    private val allReady = PermissionSnapshot(
        listenerEnabled = true,
        notificationsEnabled = true,
        batteryUnrestricted = true,
    )

    @Test
    fun guide_hasFourOrderedItemsWithLiveStatus() {
        val items = permissionGuideItems(PermissionSnapshot(true, false, true))
        assertEquals(
            listOf(
                PermissionKind.LISTENER,
                PermissionKind.NOTIFICATIONS,
                PermissionKind.BATTERY,
                PermissionKind.AUTOSTART,
            ),
            items.map { it.kind },
        )
        assertEquals(listOf(true, false, true, false), items.map { it.ready })
        assertEquals(listOf("已开启", "待开启", "已开启", "需手动确认"), items.map { it.statusLabel })
        items.forEach { assertTrue("${it.kind} needs steps", it.steps.size >= 3) }
    }

    @Test
    fun guide_marksUncertainMagicOsPathsWithFallbackEntry() {
        val items = permissionGuideItems(allReady).associateBy { it.kind }

        // Known MagicOS paths stay unflagged.
        assertFalse(items.getValue(PermissionKind.LISTENER).pathUncertain)
        assertNull(items.getValue(PermissionKind.LISTENER).fallbackHint)
        assertFalse(items.getValue(PermissionKind.NOTIFICATIONS).pathUncertain)

        // Version-dependent paths are flagged and carry a fallback hint (app details page).
        for (kind in listOf(PermissionKind.BATTERY, PermissionKind.AUTOSTART)) {
            val item = items.getValue(kind)
            assertTrue("$kind path should be flagged", item.pathUncertain)
            assertNotNull("$kind needs a fallback hint", item.fallbackHint)
            assertTrue(item.fallbackHint!!.contains("应用详情"))
        }

        // Autostart is never auto-detected on MagicOS.
        assertTrue(items.getValue(PermissionKind.AUTOSTART).manual)
        assertFalse(items.getValue(PermissionKind.AUTOSTART).ready)
    }

    @Test
    fun banner_isNullOnlyWhenAllDetectablePermissionsAreReady() {
        assertNull(permissionBanner(allReady))
        for (snapshot in listOf(
            PermissionSnapshot(false, true, true),
            PermissionSnapshot(true, false, true),
            PermissionSnapshot(true, true, false),
            PermissionSnapshot(false, false, false),
        )) {
            assertNotNull(permissionBanner(snapshot))
        }
    }

    @Test
    fun banner_prioritizesMissingListenerPermission() {
        val banner = permissionBanner(PermissionSnapshot(false, false, true))!!
        assertTrue(banner.listenerMissing)
        assertTrue(banner.title.contains("通知使用权"))
        assertTrue(banner.message.contains("另有 1 项"))
    }

    @Test
    fun banner_listsRemainingMissingPermissionsWhenListenerIsOn() {
        val banner = permissionBanner(PermissionSnapshot(true, false, false))!!
        assertFalse(banner.listenerMissing)
        assertTrue(banner.title.contains("还有 2 项"))
        assertTrue(banner.message.contains("通知显示"))
        assertTrue(banner.message.contains("电池优化白名单"))
    }

    @Test
    fun actionFor_mapsEachGuideItemToItsSettingsAction() {
        assertEquals(PermissionAction.NOTIFICATION_LISTENER, actionFor(PermissionKind.LISTENER))
        assertEquals(PermissionAction.NOTIFICATIONS, actionFor(PermissionKind.NOTIFICATIONS))
        assertEquals(PermissionAction.BATTERY, actionFor(PermissionKind.BATTERY))
        assertEquals(PermissionAction.AUTOSTART, actionFor(PermissionKind.AUTOSTART))
    }

    @Test
    fun backgroundFreezeCheck_mentionsManualAutostartAndDiagnostics() {
        val check = backgroundFreezeCheck
        assertTrue(check.title.contains("后台冻结自检"))
        assertTrue(check.steps.size >= 4)
        assertTrue(check.steps.any { it.contains("自启动") && it.contains("后台活动") })
        assertTrue(check.steps.any { it.contains("诊断信息") && it.contains("复制全部日志") })
        assertTrue(check.steps.any { it.contains("delayMs") })
        assertTrue(check.signHints.any { it.contains("后台冻结") })
    }
}
