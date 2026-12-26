package com.zhangbin1027.earphoneannouncer.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppTabTest {
    @Test
    fun bottomNavigation_hasExactlyFourPrimaryTabsInOrder() {
        assertEquals(
            listOf("首页", "应用", "播报", "我的"),
            AppTab.entries.map { it.label },
        )
    }

    @Test
    fun permissions_isNotABottomNavigationTab() {
        assertFalse(AppTab.entries.any { it.label.contains("权限") })
        assertTrue(AppTab.entries.none { it.name == "PERMISSIONS" || it.name == "SETTINGS" })
    }

    @Test
    fun tabContentBottomPadding_clearsTheFloatingBottomBar() {
        // Floating bar ~72dp + system navigation inset + breathing room; must stay well above 140.
        assertTrue(TAB_CONTENT_BOTTOM_PADDING_DP >= 170)
        assertTrue(SECONDARY_CONTENT_BOTTOM_PADDING_DP >= 48)
        assertTrue(SECONDARY_CONTENT_BOTTOM_PADDING_DP < TAB_CONTENT_BOTTOM_PADDING_DP)
    }
}
