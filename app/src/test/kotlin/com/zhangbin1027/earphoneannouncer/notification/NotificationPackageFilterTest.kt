package com.zhangbin1027.earphoneannouncer.notification

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationPackageFilterTest {
    @Test
    fun blocksEveryPackageUntilFirstSettingsSnapshot() {
        val filter = NotificationPackageFilter()

        assertFalse(filter.hasReceivedFirstSnapshot())
        assertFalse(filter.isSelected(NotificationParser.WECHAT_PACKAGE))
        assertTrue(filter.selectedPackages().isEmpty())
    }

    @Test
    fun userDeselectedWechat_isNotReintroducedByDefault() {
        val filter = NotificationPackageFilter()
        filter.updateSelectedPackages(setOf("com.example.app"))

        assertTrue(filter.hasReceivedFirstSnapshot())
        assertFalse(filter.isSelected(NotificationParser.WECHAT_PACKAGE))
        assertTrue(filter.isSelected("com.example.app"))
    }

    @Test
    fun explicitEmptySelectionDisablesAllPackages() {
        val filter = NotificationPackageFilter()
        filter.updateSelectedPackages(emptySet())

        assertFalse(filter.isSelected(NotificationParser.WECHAT_PACKAGE))
        assertTrue(filter.selectedPackages().isEmpty())
    }

    @Test
    fun normalizesSelectedPackageNames() {
        val filter = NotificationPackageFilter()
        filter.updateSelectedPackages(setOf(" com.example.app ", "", "  "))

        assertTrue(filter.isSelected("com.example.app"))
        assertFalse(filter.isSelected(NotificationParser.WECHAT_PACKAGE))
    }
}
