package com.zhangbin1027.earphoneannouncer.ui

/**
 * UI-only permission guidance derived from the live snapshot plus manual confirmations.
 *
 * Paths follow Honor MagicOS (8/9). Where MagicOS versions differ the path is flagged
 * [PermissionGuideItem.pathUncertain] and paired with a fallback entry (app details page).
 * MagicOS exposes no public query for autostart/background activity, so those two items are
 * manual-only: they never auto-check and stay "需手动确认" until the user confirms.
 */
enum class PermissionKind { LISTENER, NOTIFICATIONS, BATTERY, AUTOSTART, BACKGROUND_ACTIVITY }

data class PermissionGuideItem(
    val kind: PermissionKind,
    val title: String,
    val description: String,
    val ready: Boolean,
    val manual: Boolean,
    val statusLabel: String,
    val steps: List<String>,
    val pathUncertain: Boolean,
    val fallbackHint: String?,
    /** Non-null only for manual items the user explicitly confirmed; never auto-detected. */
    val confirmedAtMs: Long? = null,
)

data class PermissionBanner(
    val title: String,
    val message: String,
    val listenerMissing: Boolean,
)

fun permissionGuideItems(snapshot: PermissionSnapshot): List<PermissionGuideItem> = listOf(
    PermissionGuideItem(
        kind = PermissionKind.LISTENER,
        title = "通知使用权",
        description = "允许读取微信等应用的通知，这是耳机播报的前提。",
        ready = snapshot.listenerEnabled,
        manual = false,
        statusLabel = if (snapshot.listenerEnabled) "已开启" else "待开启",
        steps = listOf(
            "打开「设置」→「应用」→「特殊访问权限」→「通知使用权」。",
            "在列表中找到「听见消息」，打开右侧开关。",
            "弹出系统提示时点「允许」，返回本应用后状态会自动刷新。",
        ),
        pathUncertain = false,
        fallbackHint = null,
    ),
    PermissionGuideItem(
        kind = PermissionKind.NOTIFICATIONS,
        title = "通知显示",
        description = "允许显示常驻通知，保持前台服务不被系统清理。",
        ready = snapshot.notificationsEnabled,
        manual = false,
        statusLabel = if (snapshot.notificationsEnabled) "已开启" else "待开启",
        steps = listOf(
            "打开「设置」→「通知和状态栏」→「应用通知」→「听见消息」。",
            "打开「允许通知」开关；若系统拦截了运行时授权，点本页「去开启」后选择「允许」。",
            "若找不到应用通知入口：设置 →「应用」→「应用管理」→「听见消息」→「通知管理」。",
        ),
        pathUncertain = false,
        fallbackHint = null,
    ),
    PermissionGuideItem(
        kind = PermissionKind.BATTERY,
        title = "电池优化白名单",
        description = "设为「不限制」，避免锁屏或长时间未使用后被系统冻结。",
        ready = snapshot.batteryUnrestricted,
        manual = false,
        statusLabel = if (snapshot.batteryUnrestricted) "已开启" else "待开启",
        steps = listOf(
            "打开「设置」→「应用」→「特殊访问权限」→「电池优化」。",
            "点顶部筛选切到「所有应用」，找到「听见消息」。",
            "选择「不限制」（部分版本显示为「允许后台活动」）。",
        ),
        pathUncertain = true,
        fallbackHint = "不同 MagicOS 版本入口可能是「设置 → 电池 → 应用耗电管理」，找不到可在设置顶部搜索「电池优化」，或从下方「打开应用详情」兜底。",
    ),
    manualItem(
        kind = PermissionKind.AUTOSTART,
        title = "自启动",
        description = "在应用启动管理中关闭「自动管理」并允许「自启动」。MagicOS 不提供状态查询，需自行确认；未确认只显示「需手动确认」，不会自动打勾。",
        steps = listOf(
            "打开「设置」→「应用」→「应用启动管理」。",
            "找到「听见消息」，关闭「自动管理」。",
            "在弹出的手动管理中，打开「允许自启动」。",
            "回到本应用权限页，确认后点「我已开启」记录确认时间。",
        ),
        fallbackHint = "部分版本入口在「手机管家 → 应用启动管理」；若仍找不到，点「打开应用详情」后从应用信息页进入，或直接在设置顶部搜索「启动管理」。MagicOS 无法自动检测此项，需自行确认。",
        confirmedAtMs = snapshot.manualConfirmations.confirmedAt(ManualPermissionKind.AUTOSTART),
    ),
    manualItem(
        kind = PermissionKind.BACKGROUND_ACTIVITY,
        title = "后台活动",
        description = "在应用启动管理的手动管理中允许「后台活动」与「关联启动」。MagicOS 不提供状态查询，需自行确认；未确认只显示「需手动确认」，不会自动打勾。",
        steps = listOf(
            "打开「设置」→「应用」→「应用启动管理」。",
            "找到「听见消息」，关闭「自动管理」。",
            "在弹出的手动管理中，打开「允许后台活动」与「允许关联启动」。",
            "回到本应用权限页，确认后点「我已开启」记录确认时间。",
        ),
        fallbackHint = "部分版本入口在「手机管家 → 应用启动管理」；若仍找不到，点「打开应用详情」后从应用信息页进入，或直接在设置顶部搜索「启动管理」。MagicOS 无法自动检测此项，需自行确认。",
        confirmedAtMs = snapshot.manualConfirmations.confirmedAt(ManualPermissionKind.BACKGROUND_ACTIVITY),
    ),
)

private fun manualItem(
    kind: PermissionKind,
    title: String,
    description: String,
    steps: List<String>,
    fallbackHint: String,
    confirmedAtMs: Long?,
): PermissionGuideItem = PermissionGuideItem(
    kind = kind,
    title = title,
    description = description,
    // Manual items never auto-check: ready stays false even after confirmation.
    ready = false,
    manual = true,
    statusLabel = manualConfirmStatusLabel(confirmedAtMs),
    steps = steps,
    pathUncertain = true,
    fallbackHint = fallbackHint,
    confirmedAtMs = confirmedAtMs,
)

/** MagicOS background-freeze explanation shown on the permissions page (manual, no auto-detect). */
data class BackgroundFreezeCheck(
    val title: String,
    val description: String,
    val steps: List<String>,
    val signHints: List<String>,
)

val backgroundFreezeCheck: BackgroundFreezeCheck = BackgroundFreezeCheck(
    title = "后台冻结自检",
    description = "MagicOS 锁屏后可能暂停或冻结后台进程，导致消息迟到、解锁也不播、打开 App 才补播。请手动确认以下项目：",
    steps = listOf(
        "确认已手动开启「应用启动管理」中的「允许自启动」「允许关联启动」「允许后台活动」（关闭自动管理）。",
        "确认电池优化为「不限制」；若系统有最近任务锁定，请把「听见消息」加锁。",
        "锁屏后用另一台设备给本机微信发一条消息，戴耳机等待约 10 秒；再解锁看是否补播。",
        "打开「设置 → 诊断信息（本地）」，点「复制全部日志」：查看监听重连、TTS 重建、通知到达→播报 delayMs 等事件。",
        "若日志出现监听断开/重连或保活服务停止，说明系统仍在冻结/回收，请重新核对前两项。",
    ),
    signHints = listOf(
        "锁屏时没有播报、解锁后也没有播报、打开 App 后才补播 → 优先排查系统后台冻结。",
        "诊断中若 delayMs 超过 1000ms，应用会直接播报不排队，避免迟到消息被队列丢弃。",
    ),
)

/** Null once every detectable permission is granted; manual items never keep it alive. */
fun permissionBanner(snapshot: PermissionSnapshot): PermissionBanner? {
    if (snapshot.listenerEnabled && snapshot.notificationsEnabled && snapshot.batteryUnrestricted) {
        return null
    }
    val missing = buildList {
        if (!snapshot.listenerEnabled) add("通知使用权")
        if (!snapshot.notificationsEnabled) add("通知显示")
        if (!snapshot.batteryUnrestricted) add("电池优化白名单")
    }
    return if (!snapshot.listenerEnabled) {
        val extra = if (missing.size > 1) "，另有 ${missing.size - 1} 项建议一并开启" else ""
        PermissionBanner(
            title = "通知使用权未开启，暂时无法播报",
            message = "点此按引导开启$extra",
            listenerMissing = true,
        )
    } else {
        PermissionBanner(
            title = "还有 ${missing.size} 项权限未开启",
            message = "缺少：${missing.joinToString("、")}，点此逐项开启",
            listenerMissing = false,
        )
    }
}

fun actionFor(kind: PermissionKind): PermissionAction = when (kind) {
    PermissionKind.LISTENER -> PermissionAction.NOTIFICATION_LISTENER
    PermissionKind.NOTIFICATIONS -> PermissionAction.NOTIFICATIONS
    PermissionKind.BATTERY -> PermissionAction.BATTERY
    PermissionKind.AUTOSTART -> PermissionAction.AUTOSTART
    PermissionKind.BACKGROUND_ACTIVITY -> PermissionAction.BACKGROUND_ACTIVITY
}

fun PermissionKind.toManualKind(): ManualPermissionKind? = when (this) {
    PermissionKind.AUTOSTART -> ManualPermissionKind.AUTOSTART
    PermissionKind.BACKGROUND_ACTIVITY -> ManualPermissionKind.BACKGROUND_ACTIVITY
    else -> null
}
