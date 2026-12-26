package com.zhangbin1027.earphoneannouncer.ui

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** The two permissions MagicOS cannot expose programmatically; only manual confirmation exists. */
enum class ManualPermissionKind(val storageKey: String, val displayName: String) {
    AUTOSTART("autostart", "自启动"),
    BACKGROUND_ACTIVITY("background_activity", "后台活动"),
}

/** User-confirmed timestamps (epoch ms) for manual-only permissions. Never auto-detected. */
data class ManualPermissionConfirmations(
    val confirmedAtMs: Map<ManualPermissionKind, Long> = emptyMap(),
) {
    fun confirmedAt(kind: ManualPermissionKind): Long? =
        confirmedAtMs[kind]?.takeIf { it > 0L }

    fun withConfirmed(kind: ManualPermissionKind, atMs: Long): ManualPermissionConfirmations =
        copy(confirmedAtMs = confirmedAtMs + (kind to atMs))

    fun without(kind: ManualPermissionKind): ManualPermissionConfirmations =
        copy(confirmedAtMs = confirmedAtMs - kind)
}

/** Formats confirmation time to minute precision, e.g. 2026-12-26 15:45. */
fun formatManualConfirmTime(atMs: Long): String =
    Instant.ofEpochMilli(atMs)
        .atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))

/** Confirmed label always states it is user-confirmed plus the minute-precision time. */
fun manualConfirmStatusLabel(confirmedAtMs: Long?): String =
    if (confirmedAtMs != null && confirmedAtMs > 0L) {
        "用户已确认 · ${formatManualConfirmTime(confirmedAtMs)}"
    } else {
        "需手动确认"
    }
