package com.zhangbin1027.earphoneannouncer.apps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InstalledAppPolicyTest {
    private val apps = listOf(
        AppListItem("com.example.zebra", "Zebra", isSystemApp = false),
        AppListItem("com.example.alpha", "Alpha", isSystemApp = false),
        AppListItem("com.android.settings", "设置", isSystemApp = true),
        AppListItem("com.zhangbin1027.earphoneannouncer", "耳机播报", isSystemApp = false),
    )

    @Test
    fun filtersOwnAndSystemAppsByDefault() {
        val result = InstalledAppPolicy.filterAndSort(
            apps = apps,
            selectedPackages = emptySet(),
            query = "",
            showSystemApps = false,
            ownPackageName = "com.zhangbin1027.earphoneannouncer",
        )

        assertEquals(listOf("com.example.alpha", "com.example.zebra"), result.map { it.packageName })
    }

    @Test
    fun canShowSystemAppsAndSearchByLabelOrPackage() {
        val byLabel = InstalledAppPolicy.filterAndSort(
            apps = apps,
            selectedPackages = emptySet(),
            query = "设置",
            showSystemApps = true,
            ownPackageName = "com.zhangbin1027.earphoneannouncer",
        )
        val byPackage = InstalledAppPolicy.filterAndSort(
            apps = apps,
            selectedPackages = emptySet(),
            query = "example.zeb",
            showSystemApps = false,
            ownPackageName = "com.zhangbin1027.earphoneannouncer",
        )

        assertEquals(listOf("com.android.settings"), byLabel.map { it.packageName })
        assertEquals(listOf("com.example.zebra"), byPackage.map { it.packageName })
    }

    @Test
    fun selectedAppsAreSortedBeforeUnselected() {
        val result = InstalledAppPolicy.filterAndSort(
            apps = apps,
            selectedPackages = setOf("com.example.zebra"),
            query = "",
            showSystemApps = false,
            ownPackageName = "com.zhangbin1027.earphoneannouncer",
        )

        assertEquals("com.example.zebra", result.first().packageName)
    }

    @Test
    fun cleansSelectionsForUninstalledPackages() {
        val result = InstalledAppPolicy.cleanSelectedPackages(
            selectedPackages = setOf("com.tencent.mm", "com.example.removed"),
            installedLaunchablePackages = setOf("com.tencent.mm", "com.example.current"),
        )

        assertEquals(setOf("com.tencent.mm"), result)
        assertTrue("removed package is not retained", "com.example.removed" !in result)
    }
}
