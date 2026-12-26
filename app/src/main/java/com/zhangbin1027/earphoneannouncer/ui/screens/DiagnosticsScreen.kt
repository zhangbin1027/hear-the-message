package com.zhangbin1027.earphoneannouncer.ui.screens

import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhangbin1027.earphoneannouncer.R
import com.zhangbin1027.earphoneannouncer.diagnostics.AnnouncementDiagnostics
import com.zhangbin1027.earphoneannouncer.diagnostics.DeviceInfo
import com.zhangbin1027.earphoneannouncer.diagnostics.DiagnosticEvent
import com.zhangbin1027.earphoneannouncer.diagnostics.DiagnosticSeverity
import com.zhangbin1027.earphoneannouncer.diagnostics.DiagnosticsBuffer
import com.zhangbin1027.earphoneannouncer.diagnostics.buildDiagnosticsSummary
import com.zhangbin1027.earphoneannouncer.diagnostics.formatDiagnosticTime
import com.zhangbin1027.earphoneannouncer.service.SelfCheckPolicy
import com.zhangbin1027.earphoneannouncer.ui.APP_VERSION_NAME
import com.zhangbin1027.earphoneannouncer.ui.PermissionInspector
import com.zhangbin1027.earphoneannouncer.ui.SECONDARY_CONTENT_BOTTOM_PADDING_DP
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassCard
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassPalette
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassPrimaryButton
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassSecondaryButton
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassRowDivider
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassTag

/**
 * Local diagnostics page: shows listener/service/TTS state and the most recent content-free
 * trace events kept in memory only. Never displays or exports notification text or senders.
 */
@Composable
internal fun DiagnosticsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val state by AnnouncementDiagnostics.state.collectAsState()
    val permissionSnapshot = remember { PermissionInspector.read(context) }
    val deviceInfo = state.deviceInfo ?: remember { DeviceInfo.UNKNOWN }
    val summary = remember(state, permissionSnapshot) {
        buildDiagnosticsSummary(state, permissionSnapshot.listenerEnabled)
    }
    var showClearConfirm by rememberSaveable { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = 12.dp,
            bottom = SECONDARY_CONTENT_BOTTOM_PADDING_DP.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "diag-top-bar") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(GlassPalette.GlassFillStrong)
                        .border(1.dp, GlassPalette.GlassStroke, CircleShape)
                        .clickable(onClickLabel = "返回", role = Role.Button, onClick = onBack),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_chevron_right),
                        contentDescription = "返回",
                        tint = GlassPalette.Ink,
                        modifier = Modifier
                            .size(22.dp)
                            .rotate(180f),
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "诊断日志",
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        color = GlassPalette.Ink,
                    )
                    Text(
                        text = "听见消息 $APP_VERSION_NAME · 仅本机显示 · 不记录通知正文",
                        fontSize = 12.sp,
                        color = GlassPalette.SecondaryText,
                    )
                }
            }
        }

        item(key = "diag-status") {
            GlassCard {
                Text(
                    text = "运行状态",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = GlassPalette.Ink,
                )
                StatusRow(
                    label = "通知使用权",
                    value = if (permissionSnapshot.listenerEnabled) "已授权" else "未授权（请到权限页开启）",
                    ok = permissionSnapshot.listenerEnabled,
                )
                GlassRowDivider()
                StatusRow(
                    label = "通知监听连接",
                    value = if (state.listenerConnected) "已连接" else "未连接（系统未绑定监听服务）",
                    ok = state.listenerConnected,
                )
                GlassRowDivider()
                StatusRow(
                    label = "保活前台服务",
                    value = if (state.foregroundServiceRunning) "运行中" else "未运行（总开关关闭或未启动）",
                    ok = if (state.foregroundServiceRunning) true else null,
                )
                GlassRowDivider()
                StatusRow(
                    label = "自检心跳间隔",
                    value = state.selfCheckIntervalMs?.let {
                        val label = if (it <= SelfCheckPolicy.DENSE_INTERVAL_MS) "异常/恢复加密" else "健康降频"
                        "${it / 1_000} 秒（$label）"
                    } ?: "未启动",
                    ok = null,
                )
                GlassRowDivider()
                StatusRow(
                    label = "应用勾选首帧",
                    value = if (state.gateReady) {
                        "已就绪（已勾选 ${state.selectedCount} 个应用）"
                    } else {
                        "未就绪（此期间通知会被跳过）"
                    },
                    ok = state.gateReady,
                )
                GlassRowDivider()
                StatusRow(
                    label = "本进程收到通知",
                    value = buildString {
                        append("${state.incomingCount} 条")
                        state.lastIncomingPackage?.let { append(" · 最近 $it") }
                    },
                    ok = null,
                )
                GlassRowDivider()
                StatusRow(
                    label = "未勾选应用已忽略",
                    value = buildString {
                        append("${state.ignoredCount} 条")
                        state.lastIgnoredPackage?.let { append(" · 最近 $it") }
                    },
                    ok = null,
                )
            }
        }

        item(key = "diag-tts") {
            GlassCard {
                Text(
                    text = "播报引擎（TTS / 音频焦点）",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = GlassPalette.Ink,
                )
                StatusRow(
                    label = "TTS 初始化",
                    value = when {
                        state.ttsReady -> "就绪（第 ${state.ttsInitAttempts} 次尝试）"
                        state.ttsInitAttempts > 0 -> "未就绪（已尝试 ${state.ttsInitAttempts} 次，自动重试中）"
                        else -> "未启动"
                    },
                    ok = if (state.ttsInitAttempts > 0) state.ttsReady else null,
                )
                GlassRowDivider()
                StatusRow(
                    label = "中文语音",
                    value = when {
                        state.ttsLanguageOk -> "可用"
                        state.ttsInitAttempts > 0 -> "不可用 / 检测中"
                        else -> "未检测"
                    },
                    ok = if (state.ttsInitAttempts > 0) state.ttsLanguageOk else null,
                )
                GlassRowDivider()
                StatusRow(
                    label = "最近 speak 返回",
                    value = speakResultLabel(state.lastSpeakResult),
                    ok = when (state.lastSpeakResult) {
                        null -> null
                        TextToSpeech.SUCCESS -> true
                        else -> false
                    },
                )
                GlassRowDivider()
                StatusRow(
                    label = "最近音频焦点",
                    value = focusResultLabel(state.lastAudioFocusResult),
                    ok = when (state.lastAudioFocusResult) {
                        null -> null
                        AudioManager.AUDIOFOCUS_REQUEST_GRANTED -> true
                        else -> false
                    },
                )
                GlassRowDivider()
                StatusRow(
                    label = "最近播报回调",
                    value = state.lastUtteranceStage ?: "无",
                    ok = when (state.lastUtteranceStage) {
                        "started", "done" -> true
                        null -> null
                        else -> false
                    },
                )
                state.lastChimeResult?.let { chimeOk ->
                    GlassRowDivider()
                    StatusRow(
                        label = "最近提示音",
                        value = if (chimeOk) "已播放" else "播放失败",
                        ok = chimeOk,
                    )
                }
            }
        }

        item(key = "diag-device") {
            GlassCard {
                Text(
                    text = "设备信息",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = GlassPalette.Ink,
                )
                Text(
                    text = "仅读取系统公开字段；不读取 IMEI、序列号等敏感标识，无需额外权限。",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = GlassPalette.SecondaryText,
                )
                deviceInfo.fields().forEach { (label, value) ->
                    GlassRowDivider()
                    StatusRow(label = label, value = value, ok = null)
                }
            }
        }

        item(key = "diag-copy") {
            GlassCard(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = "脱敏复制全部诊断日志",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = GlassPalette.Ink,
                    )
                    Text(
                        text = "包含当前状态、设备信息与全部 ${state.events.size} 条事件（最多 ${DiagnosticsBuffer.DEFAULT_CAPACITY} 条），只有字段名、类型、长度与状态，已脱敏：不含标题、正文或发送人。",
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = GlassPalette.SecondaryText,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassPrimaryButton(
                        text = "脱敏复制",
                        onClick = {
                            clipboard.setText(AnnotatedString(summary))
                            Toast.makeText(context, "脱敏诊断日志已复制", Toast.LENGTH_SHORT).show()
                        },
                    )
                    GlassSecondaryButton(
                        text = "清空日志",
                        onClick = { showClearConfirm = true },
                        enabled = state.events.isNotEmpty(),
                    )
                }
            }
        }

        item(key = "diag-events-title") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "最近事件（新 → 旧）",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = GlassPalette.Ink,
                )
                Text(
                    text = "环形保留最近 ${DiagnosticsBuffer.DEFAULT_CAPACITY} 条，仅内存保存，重启 App 后清空。",
                    fontSize = 12.sp,
                    color = GlassPalette.SecondaryText,
                )
            }
        }

        if (state.events.isEmpty()) {
            item(key = "diag-events-empty") {
                GlassCard {
                    Text(
                        text = "暂无事件。收到微信等已勾选应用的通知后，这里会显示到达、判定与播报结果。",
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = GlassPalette.SecondaryText,
                    )
                }
            }
        } else {
            itemsIndexed(
                items = state.events,
                key = { index, event -> "$index-${event.atMs}-${event.code.name}" },
            ) { _, event ->
                EventCard(event)
            }
        }

        item(key = "diag-footer") {
            Text(
                text = "诊断日志不联网、不写文件、不记录通知内容（已脱敏）；清空后仅保留当前状态，重启 App 或系统回收进程后自动清空。",
                modifier = Modifier.padding(horizontal = 4.dp),
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = GlassPalette.SecondaryText,
            )
        }
    }
    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = GlassPalette.Pearl,
            title = { Text(text = "清空诊断日志？", color = GlassPalette.Ink) },
            text = {
                Text(
                    text = "将清空当前内存中的全部事件记录（保留运行状态与设备信息），不可恢复。",
                    color = GlassPalette.SecondaryText,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        AnnouncementDiagnostics.clearEvents()
                        Toast.makeText(context, "诊断日志已清空", Toast.LENGTH_SHORT).show()
                    },
                ) {
                    Text(text = "清空", color = GlassPalette.Primary)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text(text = "取消", color = GlassPalette.SecondaryText)
                }
            },
        )
    }
}

@Composable
private fun StatusRow(label: String, value: String, ok: Boolean?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                fontSize = 12.sp,
                color = GlassPalette.SecondaryText,
            )
            Text(
                text = value,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (ok == false) GlassPalette.WarningText else GlassPalette.Ink,
            )
        }
        val (tagText, container, content) = when (ok) {
            true -> Triple("正常", GlassPalette.SuccessIcon.copy(alpha = 0.14f), GlassPalette.SuccessText)
            false -> Triple("注意", GlassPalette.Warning.copy(alpha = 0.16f), GlassPalette.WarningText)
            null -> Triple("—", Color.White.copy(alpha = 0.70f), GlassPalette.SecondaryText)
        }
        GlassTag(text = tagText, container = container, contentColor = content)
    }
}

@Composable
private fun EventCard(event: DiagnosticEvent) {
    val severityLabel: String
    val container: Color
    val content: Color
    when (event.code.severity) {
        DiagnosticSeverity.OK -> {
            severityLabel = "正常"
            container = GlassPalette.SuccessIcon.copy(alpha = 0.14f)
            content = GlassPalette.SuccessText
        }
        DiagnosticSeverity.INFO -> {
            severityLabel = "信息"
            container = GlassPalette.Primary.copy(alpha = 0.12f)
            content = GlassPalette.Primary
        }
        DiagnosticSeverity.WARN -> {
            severityLabel = "注意"
            container = GlassPalette.Warning.copy(alpha = 0.16f)
            content = GlassPalette.WarningText
        }
    }
    GlassCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = formatDiagnosticTime(event.atMs),
                    fontSize = 11.sp,
                    color = GlassPalette.SecondaryText,
                )
                Text(
                    text = event.code.label,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (event.code.severity == DiagnosticSeverity.WARN) {
                        GlassPalette.WarningText
                    } else {
                        GlassPalette.Ink
                    },
                )
                if (event.detail.isNotBlank()) {
                    Text(
                        text = event.detail,
                        fontSize = 11.sp,
                        color = GlassPalette.SecondaryText,
                    )
                }
            }
            GlassTag(text = severityLabel, container = container, contentColor = content)
        }
    }
}

private fun speakResultLabel(code: Int?): String = when (code) {
    null -> "尚未调用"
    TextToSpeech.SUCCESS -> "SUCCESS (0)"
    TextToSpeech.ERROR -> "ERROR (-1)"
    else -> code.toString()
}

private fun focusResultLabel(code: Int?): String = when (code) {
    null -> "尚未请求"
    AudioManager.AUDIOFOCUS_REQUEST_GRANTED -> "已获得 (1)"
    AudioManager.AUDIOFOCUS_REQUEST_FAILED -> "被拒绝 (0)"
    AudioManager.AUDIOFOCUS_REQUEST_DELAYED -> "延后授予 (2)"
    else -> code.toString()
}
