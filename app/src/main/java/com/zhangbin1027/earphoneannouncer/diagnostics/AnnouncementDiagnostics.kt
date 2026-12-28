package com.zhangbin1027.earphoneannouncer.diagnostics

import com.zhangbin1027.earphoneannouncer.announcement.AnnouncementDecision
import com.zhangbin1027.earphoneannouncer.tts.SpeechAdmission
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class DiagnosticSeverity { OK, INFO, WARN }

/** Fixed, content-free event catalogue shown on the local diagnostics page. */
enum class DiagnosticCode(val label: String, val severity: DiagnosticSeverity) {
    LISTENER_CONNECTED("通知监听已连接", DiagnosticSeverity.OK),
    LISTENER_RECONNECTED("通知监听重新连接（可能经历后台冻结）", DiagnosticSeverity.WARN),
    LISTENER_DISCONNECTED("通知监听已断开", DiagnosticSeverity.WARN),
    LISTENER_DESTROYED("通知监听服务被销毁", DiagnosticSeverity.WARN),
    REBIND_REQUESTED("已请求系统重新绑定通知监听", DiagnosticSeverity.INFO),
    REBIND_FAILED("请求重新绑定通知监听失败", DiagnosticSeverity.WARN),
    SERVICE_STARTED("保活前台服务已启动", DiagnosticSeverity.OK),
    SERVICE_START_FAILED("保活前台服务启动失败", DiagnosticSeverity.WARN),
    SERVICE_STOPPED("保活前台服务已停止", DiagnosticSeverity.WARN),
    SERVICE_TASK_REMOVED("应用任务被移除，保活服务继续运行", DiagnosticSeverity.INFO),
    RUNTIME_READY("播报引擎已初始化", DiagnosticSeverity.OK),
    RUNTIME_STOPPED("播报引擎已释放", DiagnosticSeverity.WARN),
    RUNTIME_UNAVAILABLE("播报引擎未就绪，通知无法处理", DiagnosticSeverity.WARN),
    SETTINGS_RETRY("读取本机设置异常，重试中", DiagnosticSeverity.WARN),
    GATE_NOT_READY("设置首帧未到，通知被跳过", DiagnosticSeverity.WARN),
    STARTUP_BUFFERED("冷启动/重连窗口通知已入缓冲", DiagnosticSeverity.INFO),
    STARTUP_BUFFER_DRAINED("缓冲通知已按序处理", DiagnosticSeverity.INFO),
    STARTUP_BUFFER_EXPIRED("缓冲通知超时已丢弃，不补播", DiagnosticSeverity.WARN),
    STARTUP_BUFFER_DROPPED("缓冲已满，最旧通知被丢弃", DiagnosticSeverity.WARN),
    DUPLICATE_SUPPRESSED("重复通知已去重", DiagnosticSeverity.INFO),
    MANUAL_PERMISSION_CONFIRMED("用户手动确认已开启权限", DiagnosticSeverity.INFO),
    MANUAL_PERMISSION_REVOKED("用户撤销手动确认", DiagnosticSeverity.INFO),
    SELF_CHECK_SCHEDULED("自检心跳间隔已调整", DiagnosticSeverity.INFO),
    MASTER_OFF_KEEPALIVE_STOPPED("总开关关闭，已停止保活并释放音频", DiagnosticSeverity.INFO),
    MASTER_ON_KEEPALIVE_RESTORED("总开关开启，已恢复保活", DiagnosticSeverity.INFO),
    NOTIFICATION_PARSED("收到已勾选应用的通知", DiagnosticSeverity.INFO),
    NOTIFICATION_META("通知元数据（包名/类别/标志/摘要分组/extras 键名类型长度/ticker 长度）", DiagnosticSeverity.INFO),
    PARSE_ATTEMPTS("发送人解析尝试（来源+命中/未命中原因）", DiagnosticSeverity.INFO),
    DECISION_RESULT("播报决策结果（播报/提示音/跳过原因）", DiagnosticSeverity.INFO),
    EXTRAS_MISSING("通知缺少 extras，已跳过", DiagnosticSeverity.WARN),
    SUMMARY_SKIPPED("合并/摘要通知，已跳过", DiagnosticSeverity.INFO),
    NO_SENDER_SKIPPED("未解析出送达方，已跳过", DiagnosticSeverity.WARN),
    SENDER_FALLBACK("未解析出发送人，已降级播报", DiagnosticSeverity.WARN),
    PACKAGE_NOT_SELECTED("应用未勾选，通知已忽略", DiagnosticSeverity.INFO),
    SKIPPED_DISABLED("总开关已关闭，已跳过", DiagnosticSeverity.WARN),
    SKIPPED_NO_EARPHONE("未检测到耳机，已跳过", DiagnosticSeverity.WARN),
    SKIPPED_QUIET_HOURS("免打扰时段内，已跳过", DiagnosticSeverity.INFO),
    SKIPPED_SYSTEM_DND("系统勿扰已开启，已跳过", DiagnosticSeverity.INFO),
    SKIPPED_COOLDOWN("同一发送人冷却中，已跳过", DiagnosticSeverity.INFO),
    SKIPPED_INVALID("通知不满足播报条件，已跳过", DiagnosticSeverity.WARN),
    SKIPPED_SENDER_BLACKLIST("发送人在黑名单内，已跳过", DiagnosticSeverity.INFO),
    SKIPPED_SENDER_NOT_WHITELIST("发送人不在白名单内，已跳过", DiagnosticSeverity.INFO),
    SKIPPED_GROUP_MUTED("群消息播报已关闭，已跳过", DiagnosticSeverity.INFO),
    SKIPPED_GROUP_NOT_MENTIONED("群消息未@我，已跳过", DiagnosticSeverity.INFO),
    MERGE_BUFFERED("合并播报窗口：已缓存", DiagnosticSeverity.INFO),
    MERGE_FLUSHED("合并播报：多条已合并为一句", DiagnosticSeverity.INFO),
    MERGE_SINGLE_FLUSH("合并播报窗口：仅 1 条，正常播报", DiagnosticSeverity.INFO),
    SPEAK_QUEUED("已进入播报队列", DiagnosticSeverity.OK),
    SPEAK_REJECTED("播报队列拒绝", DiagnosticSeverity.WARN),
    SPEAK_DIRECT_BYPASS("决策延迟超阈值，直接播报不排队", DiagnosticSeverity.WARN),
    BYPASS_EXPIRED("直播免排队超时/重试超限，已放弃", DiagnosticSeverity.WARN),
    SPEAK_LATENCY("播报提交时间差（通知到达→TTS提交）", DiagnosticSeverity.INFO),
    CHIME_PLAYED("提示音已播放", DiagnosticSeverity.OK),
    CHIME_FAILED("提示音播放失败", DiagnosticSeverity.WARN),
    TTS_INIT_RETRY("TTS 初始化失败，准备重试", DiagnosticSeverity.WARN),
    TTS_ENGINE_REBUILT("TTS 引擎缺失/失效，已重建", DiagnosticSeverity.WARN),
    TTS_READY("TTS 已就绪并支持中文", DiagnosticSeverity.OK),
    TTS_NOT_READY("TTS 尚未就绪，等待重试", DiagnosticSeverity.WARN),
    TTS_SPEAK_ACCEPTED("TTS 已接受播报请求", DiagnosticSeverity.OK),
    TTS_SPEAK_FAILED("TTS speak 返回失败", DiagnosticSeverity.WARN),
    AUDIO_FOCUS_DENIED("音频焦点被拒，照常播报", DiagnosticSeverity.WARN),
    AUDIO_FOCUS_GRANTED("音频焦点已获取（按音乐处理模式暂停/压低音乐）", DiagnosticSeverity.OK),
    AUDIO_FOCUS_RELEASED("音频焦点已释放（音乐恢复）", DiagnosticSeverity.OK),
    AUDIO_FOCUS_TIMEOUT("播报超时，已释放音频焦点", DiagnosticSeverity.WARN),
    AUDIO_ROUTE_CONFIRMED("播报前已确认输出路由", DiagnosticSeverity.INFO),
    SPEAKER_FALLBACK("无耳机经扬声器外放，仅播发送人", DiagnosticSeverity.WARN),
    SKIPPED_SPEAKER_BLOCKED("路由为扬声器且未允许外放，已拦下", DiagnosticSeverity.WARN),
    SKIPPED_UNKNOWN_ROUTE("输出路由未知，已拦下", DiagnosticSeverity.WARN),
    TTS_UTTERANCE_STARTED("TTS 开始发声", DiagnosticSeverity.OK),
    TTS_UTTERANCE_DONE("TTS 播报完成", DiagnosticSeverity.OK),
    TTS_UTTERANCE_ERROR("TTS 播报回调出错", DiagnosticSeverity.WARN),
}

/**
 * One technical trace entry. [detail] may only hold metadata such as package names or integer
 * result codes; notification title, text, sender names and utterance text must never be stored.
 */
data class DiagnosticEvent(
    val atMs: Long,
    val code: DiagnosticCode,
    val detail: String = "",
)

/** In-memory technical snapshot for the local diagnostics page. Resets when the process dies. */
data class DiagnosticsState(
    val events: List<DiagnosticEvent> = emptyList(),
    val listenerConnected: Boolean = false,
    val foregroundServiceRunning: Boolean = false,
    val gateReady: Boolean = false,
    val selectedCount: Int = 0,
    val lastIncomingPackage: String? = null,
    val lastIncomingAtMs: Long? = null,
    val incomingCount: Int = 0,
    val ignoredCount: Int = 0,
    val lastIgnoredPackage: String? = null,
    val ttsReady: Boolean = false,
    val ttsLanguageOk: Boolean = false,
    val ttsInitAttempts: Int = 0,
    val lastSpeakResult: Int? = null,
    val lastAudioFocusResult: Int? = null,
    val lastUtteranceStage: String? = null,
    val lastChimeResult: Boolean? = null,
    val audioRoute: String? = null,
    val audioFocusHeld: Boolean = false,
    val selfCheckIntervalMs: Long? = null,
    val deviceInfo: DeviceInfo? = null,
)

/**
 * Pure ring buffer behind [AnnouncementDiagnostics]. It intentionally has no API that accepts
 * notification text, so content cannot leak into the diagnostics page or the copyable summary.
 */
class DiagnosticsBuffer(
    private val capacity: Int = DEFAULT_CAPACITY,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    init {
        require(capacity > 0) { "capacity must be positive" }
    }

    private var current = DiagnosticsState()

    val state: DiagnosticsState
        get() = current

    fun append(code: DiagnosticCode, detail: String = "") {
        val event = DiagnosticEvent(
            atMs = clock(),
            code = code,
            detail = detail.sanitizeDetail(),
        )
        current = current.copy(events = (listOf(event) + current.events).take(capacity))
    }

    fun setListenerConnected(connected: Boolean) {
        current = current.copy(listenerConnected = connected)
    }

    fun setForegroundServiceRunning(running: Boolean) {
        current = current.copy(foregroundServiceRunning = running)
    }

    fun setGate(ready: Boolean, selectedCount: Int) {
        current = current.copy(
            gateReady = ready,
            selectedCount = selectedCount.coerceAtLeast(0),
        )
    }

    fun onIncoming(packageName: String) {
        val pkg = packageName.sanitizeDetail()
        current = current.copy(
            lastIncomingPackage = pkg.ifEmpty { null },
            lastIncomingAtMs = clock(),
            incomingCount = current.incomingCount + 1,
        )
    }

    fun noteIgnored(packageName: String) {
        val pkg = packageName.sanitizeDetail()
        current = current.copy(
            ignoredCount = current.ignoredCount + 1,
            lastIgnoredPackage = pkg.ifEmpty { null },
        )
    }

    fun setTtsState(ready: Boolean, languageOk: Boolean, attempts: Int) {
        current = current.copy(
            ttsReady = ready,
            ttsLanguageOk = languageOk,
            ttsInitAttempts = attempts.coerceAtLeast(0),
        )
    }

    fun setLastSpeakResult(result: Int?) {
        current = current.copy(lastSpeakResult = result)
    }

    fun setLastAudioFocusResult(result: Int?) {
        current = current.copy(lastAudioFocusResult = result)
    }

    fun setLastUtteranceStage(stage: String?) {
        current = current.copy(lastUtteranceStage = stage?.sanitizeDetail())
    }

    fun setLastChimeResult(started: Boolean?) {
        current = current.copy(lastChimeResult = started)
    }

    fun setAudioRoute(label: String?) {
        current = current.copy(audioRoute = label?.sanitizeDetail())
    }

    fun setAudioFocusHeld(held: Boolean) {
        current = current.copy(audioFocusHeld = held)
    }

    fun setSelfCheckIntervalMs(intervalMs: Long?) {
        current = current.copy(selfCheckIntervalMs = intervalMs)
    }

    fun setDeviceInfo(info: DeviceInfo?) {
        current = current.copy(deviceInfo = info)
    }

    fun clearEvents() {
        current = current.copy(events = emptyList())
    }

    private fun String.sanitizeDetail(): String =
        replace('\n', ' ').replace('\r', ' ').trim().take(MAX_DETAIL_CHARS)

    companion object {
        const val DEFAULT_CAPACITY = 200
        const val MAX_DETAIL_CHARS = 2000
    }
}

/** Process-wide in-memory diagnostics singleton (no disk persistence, no network). */
object AnnouncementDiagnostics {
    private val lock = Any()
    private val buffer = DiagnosticsBuffer()
    private val mutableState = MutableStateFlow(DiagnosticsState())

    val state: StateFlow<DiagnosticsState> = mutableState.asStateFlow()

    private inline fun mutate(block: DiagnosticsBuffer.() -> Unit) {
        synchronized(lock) {
            buffer.block()
            mutableState.value = buffer.state
        }
    }

    fun record(code: DiagnosticCode, detail: String = "") = mutate { append(code, detail) }

    fun snapshot(): DiagnosticsState = synchronized(lock) { buffer.state }

    fun setListenerConnected(connected: Boolean) = mutate { setListenerConnected(connected) }

    fun setForegroundServiceRunning(running: Boolean) =
        mutate { setForegroundServiceRunning(running) }

    fun setGate(ready: Boolean, selectedCount: Int) = mutate { setGate(ready, selectedCount) }

    fun onIncoming(packageName: String) = mutate { onIncoming(packageName) }

    fun noteIgnored(packageName: String) = mutate { noteIgnored(packageName) }

    fun setTtsState(ready: Boolean, languageOk: Boolean, attempts: Int) =
        mutate { setTtsState(ready, languageOk, attempts) }

    fun setLastSpeakResult(result: Int?) = mutate { setLastSpeakResult(result) }

    fun setLastAudioFocusResult(result: Int?) = mutate { setLastAudioFocusResult(result) }

    fun setLastUtteranceStage(stage: String?) = mutate { setLastUtteranceStage(stage) }

    fun setLastChimeResult(started: Boolean?) = mutate { setLastChimeResult(started) }

    fun setAudioRoute(label: String?) = mutate { setAudioRoute(label) }

    fun setAudioFocusHeld(held: Boolean) = mutate { setAudioFocusHeld(held) }

    fun setSelfCheckIntervalMs(intervalMs: Long?) = mutate { setSelfCheckIntervalMs(intervalMs) }

    fun setDeviceInfo(info: DeviceInfo?) = mutate { setDeviceInfo(info) }

    /** Reads public Build fields once and caches them in the in-memory snapshot. */
    fun initDeviceInfo() = setDeviceInfo(DeviceInfoReader.read())

    fun clearEvents() = mutate { clearEvents() }
}

fun AnnouncementDecision.SkipReason.toDiagnosticCode(): DiagnosticCode = when (this) {
    AnnouncementDecision.SkipReason.DISABLED -> DiagnosticCode.SKIPPED_DISABLED
    AnnouncementDecision.SkipReason.NO_EARPHONE -> DiagnosticCode.SKIPPED_NO_EARPHONE
    AnnouncementDecision.SkipReason.QUIET_HOURS -> DiagnosticCode.SKIPPED_QUIET_HOURS
    AnnouncementDecision.SkipReason.SYSTEM_DND -> DiagnosticCode.SKIPPED_SYSTEM_DND
    AnnouncementDecision.SkipReason.COOLDOWN -> DiagnosticCode.SKIPPED_COOLDOWN
    AnnouncementDecision.SkipReason.INVALID_NOTIFICATION -> DiagnosticCode.SKIPPED_INVALID
    AnnouncementDecision.SkipReason.SENDER_BLACKLISTED -> DiagnosticCode.SKIPPED_SENDER_BLACKLIST
    AnnouncementDecision.SkipReason.SENDER_NOT_WHITELISTED -> DiagnosticCode.SKIPPED_SENDER_NOT_WHITELIST
    AnnouncementDecision.SkipReason.GROUP_MUTED -> DiagnosticCode.SKIPPED_GROUP_MUTED
    AnnouncementDecision.SkipReason.GROUP_NOT_MENTIONED -> DiagnosticCode.SKIPPED_GROUP_NOT_MENTIONED
    AnnouncementDecision.SkipReason.UNKNOWN_ROUTE -> DiagnosticCode.SKIPPED_UNKNOWN_ROUTE
}

fun SpeechAdmission.toDiagnosticCode(): DiagnosticCode = when (this) {
    SpeechAdmission.ACCEPT -> DiagnosticCode.SPEAK_QUEUED
    SpeechAdmission.COOLDOWN,
    SpeechAdmission.DISABLED,
    SpeechAdmission.INVALID,
    -> DiagnosticCode.SPEAK_REJECTED
}

fun formatDiagnosticTime(atMs: Long): String =
    SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(atMs))

/** Copyable plain-text full log: technical state only, never notification content. */
fun buildDiagnosticsSummary(
    state: DiagnosticsState,
    listenerAccessGranted: Boolean,
): String = buildString {
    appendLine("听见消息诊断日志（仅本机技术状态，不含通知内容）")
    appendLine("通知使用权: ${if (listenerAccessGranted) "已授权" else "未授权"}")
    appendLine("监听连接: ${if (state.listenerConnected) "已连接" else "未连接"}")
    appendLine("保活服务: ${if (state.foregroundServiceRunning) "运行中" else "未运行"}")
    appendLine(
        "包过滤首帧: " + if (state.gateReady) {
            "已就绪（已勾选 ${state.selectedCount} 个应用）"
        } else {
            "未就绪"
        },
    )
    appendLine(
        "本进程收到通知: ${state.incomingCount} 条（最近: ${state.lastIncomingPackage ?: "无"}）",
    )
    appendLine(
        "未勾选应用被忽略: ${state.ignoredCount} 条（最近: ${state.lastIgnoredPackage ?: "无"}）",
    )
    appendLine(
        "TTS: ${if (state.ttsReady) "就绪" else "未就绪"} / 中文可用=${state.ttsLanguageOk} / " +
            "初始化尝试=${state.ttsInitAttempts}",
    )
    appendLine("当前输出路由: ${state.audioRoute ?: "未知"}")
    state.selfCheckIntervalMs?.let { appendLine("自检心跳间隔: ${it / 1_000} 秒") }
    appendLine("设备信息（仅公开 Build 字段，不含敏感标识）:")
    state.deviceInfo?.fields()?.forEach { (label, value) ->
        appendLine("  $label: $value")
    } ?: appendLine("  ${DeviceInfoPolicy.UNKNOWN}")
    appendLine(
        "TTS speak 返回: ${state.lastSpeakResult ?: "-"} / 音频焦点: ${state.lastAudioFocusResult ?: "-"} / " +
            "焦点持有: ${if (state.audioFocusHeld) "是" else "否"} / 最近回调: ${state.lastUtteranceStage ?: "-"}",
    )
    if (state.events.isEmpty()) {
        append("最近事件: 无")
    } else {
        appendLine("全部事件（新→旧，最多 ${DiagnosticsBuffer.DEFAULT_CAPACITY} 条）:")
        state.events.forEach { event ->
            val detail = if (event.detail.isBlank()) "" else " (${event.detail})"
            appendLine(
                "${formatDiagnosticTime(event.atMs)} [${event.code.severity}] " +
                    "${event.code.label}$detail",
            )
        }
    }
}.trimEnd()
