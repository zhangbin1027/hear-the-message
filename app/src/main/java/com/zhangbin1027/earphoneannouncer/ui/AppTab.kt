package com.zhangbin1027.earphoneannouncer.ui

import androidx.annotation.DrawableRes
import com.zhangbin1027.earphoneannouncer.R

/**
 * Bottom-navigation tabs for UI-1: 首页 / 应用 / 播报 / 我的.
 * Permissions is intentionally NOT a tab — it is a secondary page opened from 我的 or the
 * home prompt bar, so a half-finished permission setup never occupies a primary slot.
 */
enum class AppTab(val label: String, @DrawableRes val iconRes: Int) {
    HOME("首页", R.drawable.ic_tab_home),
    APPS("应用", R.drawable.ic_tab_apps),
    BROADCAST("播报", R.drawable.ic_tab_broadcast),
    MINE("我的", R.drawable.ic_tab_profile),
}

/**
 * Bottom content padding for every tab screen. The floating capsule bar (~72dp with margins)
 * sits above the system navigation bar; 184dp keeps the last card fully scrollable clear of it.
 */
const val TAB_CONTENT_BOTTOM_PADDING_DP = 184

/** Bottom content padding for secondary pages (no bottom bar): breathing room only. */
const val SECONDARY_CONTENT_BOTTOM_PADDING_DP = 56
