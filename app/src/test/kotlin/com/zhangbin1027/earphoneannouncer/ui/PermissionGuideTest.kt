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
    fun guide_hasFiveOrderedItemsWithLiveStatusAndTwoManualItems() {
        val items = permissionGuideItems(PermissionSnapshot(true, false, true))
        assertEquals(
            listOf(
                PermissionKind.LISTENER,
                PermissionKind.NOTIFICATIONS,
                PermissionKind.BATTERY,
                PermissionKind.AUTOSTART,
                PermissionKind.BACKGROUND_ACTIVITY,
            ),
            items.map { it.kind },
        )
        assertEquals(listOf(true, false, true, false, false), items.map { it.ready })
        assertEquals(
            listOf("已开启", "待开启", "已开启", "需手动确认", "需手动确认"),
            items.map { it.statusLabel },
        )
        assertEquals(listOf(false, false, false, true, true), items.map { it.manual })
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
        for (kind in listOf(
            PermissionKind.BATTERY,
            PermissionKind.AUTOSTART,
            PermissionKind.BACKGROUND_ACTIVITY,
        )) {
            val item = items.getValue(kind)
            assertTrue("$kind path should be flagged", item.pathUncertain)
            assertNotNull("$kind needs a fallback hint", item.fallbackHint)
            assertTrue(item.fallbackHint!!.contains("应用详情"))
        }

        // Autostart / background activity are never auto-detected on MagicOS.
        for (kind in listOf(PermissionKind.AUTOSTART, PermissionKind.BACKGROUND_ACTIVITY)) {
            val item = items.getValue(kind)
            assertTrue(item.manual)
            assertFalse(item.ready)
            assertNull(item.confirmedAtMs)
        }
    }

    @Test
    fun manualConfirmation_showsUserConfirmedWithMinuteTime_andNeverAutoChecks() {
        val confirmedAt = 1_800_000_000_000L
        val snapshot = allReady.copy(
            manualConfirmations = ManualPermissionConfirmations()
                .withConfirmed(ManualPermissionKind.AUTOSTART, confirmedAt),
        )
        val items = permissionGuideItems(snapshot).associateBy { it.kind }

        val autostart = items.getValue(PermissionKind.AUTOSTART)
        assertEquals(confirmedAt, autostart.confirmedAtMs)
        assertTrue(autostart.statusLabel.startsWith("用户已确认"))
        assertTrue(
            Regex("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}").containsMatchIn(autostart.statusLabel),
        )
        // Manual items never become auto-detected "ready" (no auto green check).
        assertFalse(autostart.ready)
        assertTrue(autostart.manual)

        // Background activity remains unconfirmed independently.
        val background = items.getValue(PermissionKind.BACKGROUND_ACTIVITY)
        assertNull(background.confirmedAtMs)
        assertEquals("需手动确认", background.statusLabel)
        assertFalse(background.ready)
    }

    @Test
    fun revokingManualConfirmation_returnsToNeedsManualConfirm() {
        val confirmed = ManualPermissionConfirmations()
            .withConfirmed(ManualPermissionKind.BACKGROUND_ACTIVITY, 1_800_000_000_000L)
        val revoked = confirmed.without(ManualPermissionKind.BACKGROUND_ACTIVITY)
        assertNull(revoked.confirmedAt(ManualPermissionKind.BACKGROUND_ACTIVITY))
        assertEquals("需手动确认", manualConfirmStatusLabel(null))
        assertNull(
            permissionGuideItems(allReady.copy(manualConfirmations = revoked))
                .first { it.kind == PermissionKind.BACKGROUND_ACTIVITY }
                .confirmedAtMs,
        )
    }

    @Test
    fun reConfirmingManualPermission_updatesTimestamp() {
        val first = 1_800_000_000_000L
        val second = first + 3_600_000L
        val confirmations = ManualPermissionConfirmations()
            .withConfirmed(ManualPermissionKind.AUTOSTART, first)
            .withConfirmed(ManualPermissionKind.AUTOSTART, second)
        assertEquals(second, confirmations.confirmedAt(ManualPermissionKind.AUTOSTART))
        val label = manualConfirmStatusLabel(confirmations.confirmedAt(ManualPermissionKind.AUTOSTART))
        assertTrue(label.contains(formatManualConfirmTime(second)))
        assertFalse(label.contains(formatManualConfirmTime(first)))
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
        // Manual confirmations never affect the detectable-permission banner.
        assertNull(
            permissionBanner(
                allReady.copy(
                    manualConfirmations = ManualPermissionConfirmations()
                        .withConfirmed(ManualPermissionKind.AUTOSTART, 1_800_000_000_000L),
                ),
            ),
        )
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
        assertEquals(PermissionAction.BACKGROUND_ACTIVITY, actionFor(PermissionKind.BACKGROUND_ACTIVITY))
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
