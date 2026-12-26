package com.zhangbin1027.earphoneannouncer.ui

import com.zhangbin1027.earphoneannouncer.announcement.AnnouncementDecisionPolicy
import com.zhangbin1027.earphoneannouncer.announcement.QuietHours
import com.zhangbin1027.earphoneannouncer.audio.AudioRoute
import com.zhangbin1027.earphoneannouncer.audio.EarphoneConnection
import com.zhangbin1027.earphoneannouncer.diagnostics.DiagnosticsState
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

/**
 * One live end-to-end self-check row shown in 「我的」. Every value comes from a real snapshot
 * or the in-memory diagnostics state; nothing is fabricated and [ok] is null when unknown.
 */
data class SelfCheckItem(
    val key: String,
    val label: String,
    val value: String,
    val ok: Boolean?,
)

/**
 * End-to-end self-check derived only from live state: permission snapshot, diagnostics
 * snapshot, the real output route and the persisted app selection. No synthetic pass/fail.
 */
fun selfCheckItems(
    snapshot: PermissionSnapshot,
    diagnostics: DiagnosticsState,
    route: AudioRoute,
    allowSpeaker: Boolean,
    selectedCount: Int?,
): List<SelfCheckItem> = listOf(
    SelfCheckItem(
        key = "listener_permission",
        label = "通知使用权",
        value = if (snapshot.listenerEnabled) "已授权" else "未授权",
        ok = snapshot.listenerEnabled,
    ),
    SelfCheckItem(
        key = "listener_connection",
        label = "通知监听连接",
        value = if (diagnostics.listenerConnected) "已连接" else "未连接",
        ok = diagnostics.listenerConnected,
    ),
    SelfCheckItem(
        key = "keep_alive",
        label = "保活前台服务",
        value = if (diagnostics.foregroundServiceRunning) "运行中" else "未运行",
        ok = diagnostics.foregroundServiceRunning,
    ),
    SelfCheckItem(
        key = "tts",
        label = "播报引擎",
        value = when {
            diagnostics.ttsReady -> "就绪（第 ${diagnostics.ttsInitAttempts} 次尝试）"
            diagnostics.ttsInitAttempts > 0 -> "未就绪（已尝试 ${diagnostics.ttsInitAttempts} 次）"
            else -> "未启动"
        },
        ok = diagnostics.ttsReady,
    ),
    SelfCheckItem(
        key = "route",
        label = "当前输出路由",
        value = route.displayName,
        ok = when {
            route.isHeadset -> true
            route.isSpeaker -> allowSpeaker
            else -> false
        },
    ),
    SelfCheckItem(
        key = "selected_apps",
        label = "已开启应用",
        value = when (selectedCount) {
            null -> "读取中"
            0 -> "未勾选任何应用"
            else -> "$selectedCount 个应用"
        },
        ok = selectedCount?.let { it > 0 },
    ),
)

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
