package com.zhangbin1027.earphoneannouncer.ui

import com.zhangbin1027.earphoneannouncer.announcement.AnnouncementDecisionPolicy
import com.zhangbin1027.earphoneannouncer.announcement.QuietHours
import com.zhangbin1027.earphoneannouncer.audio.EarphoneConnection
import com.zhangbin1027.earphoneannouncer.settings.AppAnnouncementMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.io.IOException

/** UI-only helpers derived from the existing persisted settings; no decision logic lives here. */
enum class AnnouncementBadge { ON, OFF, QUIET }

fun announcementBadge(enabled: Boolean, quietNow: Boolean): AnnouncementBadge = when {
    !enabled -> AnnouncementBadge.OFF
    quietNow -> AnnouncementBadge.QUIET
    else -> AnnouncementBadge.ON
}

fun isQuietNow(quietHours: QuietHours, nowMinute: Int): Boolean =
    AnnouncementDecisionPolicy.isQuietTime(nowMinute, quietHours)

/** Returns the shared mode of the selected apps, or null when nothing is selected or modes differ. */
fun uniformModeFor(
    selectedPackages: Set<String>,
    modeFor: (String) -> AppAnnouncementMode,
): AppAnnouncementMode? {
    if (selectedPackages.isEmpty()) return null
    return selectedPackages.mapTo(mutableSetOf(), modeFor).singleOrNull()
}

fun permissionReadyCount(snapshot: PermissionSnapshot): Int = listOf(
    snapshot.listenerEnabled,
    snapshot.notificationsEnabled,
    snapshot.batteryUnrestricted,
).count { it }

fun AppAnnouncementMode.displayName(): String = when (this) {
    AppAnnouncementMode.SOURCE_ONLY -> "只播来源"
    AppAnnouncementMode.SOURCE_AND_CONTENT -> "来源+内容"
    AppAnnouncementMode.SOUND_ONLY -> "仅提示音"
}

fun connectionLabel(connection: EarphoneConnection): String = when (connection) {
    EarphoneConnection.BLUETOOTH -> "已连接蓝牙耳机"
    EarphoneConnection.WIRED -> "已连接有线耳机"
    EarphoneConnection.NONE -> "未连接耳机"
}

/** A corrupt local DataStore must never crash the settings UI. */
fun CoroutineScope.launchSettingWrite(action: suspend () -> Unit) {
    launch {
        try {
            action()
        } catch (_: IOException) {
            // Swallow local persistence failures; the next emission refreshes the UI state.
        }
    }
}
