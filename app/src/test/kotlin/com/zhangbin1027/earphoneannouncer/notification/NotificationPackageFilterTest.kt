package com.zhangbin1027.earphoneannouncer.notification

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationPackageFilterTest {
    @Test
    fun defaultsToWechat() {
        val filter = NotificationPackageFilter()

        assertTrue(filter.isSelected(NotificationParser.WECHAT_PACKAGE))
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
