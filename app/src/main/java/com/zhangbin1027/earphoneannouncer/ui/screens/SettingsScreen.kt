package com.zhangbin1027.earphoneannouncer.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhangbin1027.earphoneannouncer.R
import com.zhangbin1027.earphoneannouncer.settings.AnnouncementSettings
import com.zhangbin1027.earphoneannouncer.settings.AnnouncementSettingsPolicy
import com.zhangbin1027.earphoneannouncer.settings.AnnouncementSettingsRepository
import com.zhangbin1027.earphoneannouncer.settings.AppAnnouncementMode
import com.zhangbin1027.earphoneannouncer.settings.AppAnnouncementSettings
import com.zhangbin1027.earphoneannouncer.settings.AppAnnouncementSettingsRepository
import com.zhangbin1027.earphoneannouncer.ui.displayName
import com.zhangbin1027.earphoneannouncer.ui.launchSettingWrite
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassCard
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassPalette
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassRowDivider
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassSegmentedControl
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassTag
import com.zhangbin1027.earphoneannouncer.ui.theme.glassSliderColors
import com.zhangbin1027.earphoneannouncer.ui.theme.glassSwitchColors
import com.zhangbin1027.earphoneannouncer.ui.uniformModeFor
import java.util.Locale

@Composable
internal fun SettingsScreen(
    settingsRepository: AnnouncementSettingsRepository,
    appSettingsRepository: AppAnnouncementSettingsRepository,
    settings: AnnouncementSettings?,
    appSettings: AppAnnouncementSettings?,
    onOpenHelp: () -> Unit,
    onOpenDiagnostics: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 140.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "settings-header") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "设置",
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    color = GlassPalette.Ink,
                )
                Text(
                    text = "所有设置仅保存在本机，修改后立即生效。",
                    fontSize = 14.sp,
                    color = GlassPalette.SecondaryText,
                )
            }
        }
        if (settings == null) {
            item(key = "settings-loading") {
                GlassCard {
                    Text(
                        text = "读取本机设置…",
                        fontSize = 14.sp,
                        color = GlassPalette.SecondaryText,
                    )
                }
            }
        } else {
            item(key = "settings-content-mode") {
                ContentModeCard(
                    appSettings = appSettings,
                    onApply = { mode ->
                        val packages = appSettings?.selectedPackages.orEmpty()
                        scope.launchSettingWrite {
                            packages.forEach { packageName ->
                                appSettingsRepository.setMode(packageName, mode)
                            }
                        }
                    },
                )
            }
            item(key = "settings-sliders") {
                SlidersCard(settings = settings, repository = settingsRepository)
            }
            item(key = "settings-quiet-hours") {
                QuietHoursCard(settings = settings, repository = settingsRepository)
            }
            item(key = "settings-group-chat") {
                GroupChatPolicyCard()
            }
        }
        item(key = "settings-help") {
            GlassCard(
                onClick = onOpenHelp,
                onClickLabel = "打开使用说明",
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "使用说明",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = GlassPalette.Ink,
                        )
                        Text(
                            text = "授权步骤、播报规则、隐私说明与不播报排查",
                            fontSize = 12.sp,
                            color = GlassPalette.SecondaryText,
                        )
                    }
                    Icon(
                        painter = painterResource(R.drawable.ic_chevron_right),
                        contentDescription = null,
                        tint = GlassPalette.SecondaryText.copy(alpha = 0.65f),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        item(key = "settings-diagnostics") {
            GlassCard(
                onClick = onOpenDiagnostics,
                onClickLabel = "打开本地诊断信息",
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "诊断信息（本地）",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = GlassPalette.Ink,
                        )
                        Text(
                            text = "监听连接、最近通知是否被拦、TTS 状态；不含通知内容",
                            fontSize = 12.sp,
                            color = GlassPalette.SecondaryText,
                        )
                    }
                    Icon(
                        painter = painterResource(R.drawable.ic_chevron_right),
                        contentDescription = null,
                        tint = GlassPalette.SecondaryText.copy(alpha = 0.65f),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ContentModeCard(
    appSettings: AppAnnouncementSettings?,
    onApply: (AppAnnouncementMode) -> Unit,
) {
    val selectedCount = appSettings?.selectedPackages?.size ?: 0
    val uniform = appSettings?.let { snapshot ->
        uniformModeFor(snapshot.selectedPackages) { snapshot.modeFor(it) }
    }
    val hint = when {
        appSettings == null -> "读取中…"
        selectedCount == 0 -> "尚未开启应用，请先在「应用」页勾选；勾选后可在此统一设置。"
        uniform == null -> "已开启应用的内容模式不一致；选择后统一应用到这 $selectedCount 个应用。"
        else -> "统一应用到已开启的 $selectedCount 个应用，也可在「应用」页逐个调整。"
    }
    GlassCard {
        Text(
            text = "播报内容",
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = GlassPalette.Ink,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = hint,
            fontSize = 12.sp,
            color = GlassPalette.SecondaryText,
        )
        Spacer(Modifier.height(12.dp))
        GlassSegmentedControl(
            options = AppAnnouncementMode.entries.map { it.displayName() },
            selectedIndex = uniform?.ordinal,
            enabled = selectedCount > 0,
            onSelect = { index -> onApply(AppAnnouncementMode.entries[index]) },
        )
    }
}

@Composable
private fun SlidersCard(
    settings: AnnouncementSettings,
    repository: AnnouncementSettingsRepository,
) {
    val scope = rememberCoroutineScope()
    var speechRate by remember(settings.speechRate) { mutableFloatStateOf(settings.speechRate) }
    var cooldownSeconds by remember(settings.cooldownMs) {
        mutableFloatStateOf(settings.cooldownMs / 1_000f)
    }

    GlassCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "语速",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = GlassPalette.Ink,
                )
                Text(
                    text = "范围 0.5–2.0，调高播报更快",
                    fontSize = 12.sp,
                    color = GlassPalette.SecondaryText,
                )
            }
            Text(
                text = String.format(Locale.US, "%.1f×", speechRate),
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = GlassPalette.Primary,
            )
        }
        Slider(
            value = speechRate,
            onValueChange = { speechRate = it },
            onValueChangeFinished = {
                scope.launchSettingWrite { repository.setSpeechRate(speechRate) }
            },
            valueRange = AnnouncementSettingsPolicy.MIN_SPEECH_RATE..
                AnnouncementSettingsPolicy.MAX_SPEECH_RATE,
            steps = 14,
            colors = glassSliderColors(),
            modifier = Modifier.fillMaxWidth(),
        )
        GlassRowDivider(Modifier.padding(vertical = 10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "同一会话发送人冷却",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = GlassPalette.Ink,
                )
                Text(
                    text = "同一应用同一会话里同一个人连发只播一次，不同群互不影响",
                    fontSize = 12.sp,
                    color = GlassPalette.SecondaryText,
                )
            }
            Text(
                text = "${cooldownSeconds.toLong()} 秒",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = GlassPalette.Primary,
            )
        }
        Slider(
            value = cooldownSeconds,
            onValueChange = { cooldownSeconds = it },
            onValueChangeFinished = {
                scope.launchSettingWrite {
                    repository.setCooldownMs(cooldownSeconds.toLong() * 1_000L)
                }
            },
            valueRange = 0f..300f,
            steps = 59,
            colors = glassSliderColors(),
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = "范围 0–300 秒，0 表示不冷却",
            fontSize = 12.sp,
            color = GlassPalette.SecondaryText,
        )
    }
}

@Composable
private fun QuietHoursCard(
    settings: AnnouncementSettings,
    repository: AnnouncementSettingsRepository,
) {
    val scope = rememberCoroutineScope()
    var expanded by rememberSaveable { mutableStateOf(false) }
    var quietStartMinute by remember(settings.quietHours.startMinute) {
        mutableFloatStateOf(settings.quietHours.startMinute.toFloat())
    }
    var quietEndMinute by remember(settings.quietHours.endMinute) {
        mutableFloatStateOf(settings.quietHours.endMinute.toFloat())
    }
    val startMinute = quietStartMinute.toInt()
    val endMinute = quietEndMinute.toInt()
    val expandLabel = if (expanded) "收起免打扰时段" else "展开免打扰时段"

    GlassCard(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 4.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClickLabel = expandLabel) {
                    expanded = !expanded
                }
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "免打扰时段",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = GlassPalette.Ink,
                )
                Text(
                    text = if (settings.quietHours.enabled) {
                        "${formatMinute(startMinute)} – ${formatMinute(endMinute)} · 时段内不播报"
                    } else {
                        "未开启 · ${formatMinute(startMinute)} – ${formatMinute(endMinute)}"
                    },
                    fontSize = 12.sp,
                    color = GlassPalette.SecondaryText,
                )
            }
            Switch(
                checked = settings.quietHours.enabled,
                onCheckedChange = { enabled ->
                    scope.launchSettingWrite { repository.setQuietEnabled(enabled) }
                },
                colors = glassSwitchColors(),
            )
            Icon(
                painter = painterResource(R.drawable.ic_chevron_right),
                contentDescription = expandLabel,
                tint = GlassPalette.SecondaryText,
                modifier = Modifier
                    .padding(start = 2.dp)
                    .size(20.dp)
                    .rotate(if (expanded) 90f else 0f),
            )
        }
        if (expanded) {
            GlassRowDivider()
            Column(
                modifier = Modifier.padding(top = 10.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "开始时间",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = GlassPalette.Ink,
                    )
                    Text(
                        text = formatMinute(startMinute),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = GlassPalette.Primary,
                    )
                }
                Slider(
                    value = quietStartMinute,
                    onValueChange = { quietStartMinute = it },
                    onValueChangeFinished = {
                        scope.launchSettingWrite {
                            repository.setQuietStartMinute(quietStartMinute.toInt())
                        }
                    },
                    valueRange = 0f..1_439f,
                    steps = 1_438,
                    colors = glassSliderColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "结束时间",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = GlassPalette.Ink,
                    )
                    Text(
                        text = formatMinute(endMinute),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = GlassPalette.Primary,
                    )
                }
                Slider(
                    value = quietEndMinute,
                    onValueChange = { quietEndMinute = it },
                    onValueChangeFinished = {
                        scope.launchSettingWrite {
                            repository.setQuietEndMinute(quietEndMinute.toInt())
                        }
                    },
                    valueRange = 0f..1_439f,
                    steps = 1_438,
                    colors = glassSliderColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (settings.quietHours.enabled && startMinute == endMinute) {
                    Text(
                        text = "注意：免打扰起止时间相同，表示全天静默。",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = GlassPalette.Danger,
                    )
                } else {
                    Text(
                        text = "例如 23:00 – 07:00 表示跨午夜免打扰。",
                        fontSize = 12.sp,
                        color = GlassPalette.SecondaryText,
                    )
                }
            }
        }
    }
}

@Composable
private fun GroupChatPolicyCard() {
    GlassCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "群聊只播群名",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = GlassPalette.Ink,
                )
                Text(
                    text = "当前版本群聊消息跟随应用的播报内容设置；独立开关待后续版本接入。",
                    fontSize = 12.sp,
                    color = GlassPalette.SecondaryText,
                )
            }
            Spacer(Modifier.width(10.dp))
            GlassTag(text = "待接入")
        }
    }
}

private fun formatMinute(totalMinutes: Int): String {
    val hour = totalMinutes / 60
    val minute = totalMinutes % 60
    return String.format(Locale.US, "%02d:%02d", hour, minute)
}
