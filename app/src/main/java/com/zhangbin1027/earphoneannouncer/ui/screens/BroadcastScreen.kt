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
import com.zhangbin1027.earphoneannouncer.settings.MusicHandlingMode
import com.zhangbin1027.earphoneannouncer.ui.TAB_CONTENT_BOTTOM_PADDING_DP
import com.zhangbin1027.earphoneannouncer.ui.displayName
import com.zhangbin1027.earphoneannouncer.ui.launchSettingWrite
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassCard
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassPalette
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassRowDivider
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassSegmentedControl
import com.zhangbin1027.earphoneannouncer.ui.theme.glassSliderColors
import com.zhangbin1027.earphoneannouncer.ui.theme.glassSwitchColors
import com.zhangbin1027.earphoneannouncer.ui.uniformModeFor
import java.util.Locale

/** 03 播报: content range, speech rate, same-sender cooldown, quiet hours and music handling. */
@Composable
internal fun BroadcastScreen(
    settingsRepository: AnnouncementSettingsRepository,
    appSettingsRepository: AppAnnouncementSettingsRepository,
    settings: AnnouncementSettings?,
    appSettings: AppAnnouncementSettings?,
) {
    val scope = rememberCoroutineScope()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = 18.dp,
            bottom = TAB_CONTENT_BOTTOM_PADDING_DP.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "broadcast-header") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "播报",
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
                    color = GlassPalette.Ink,
                )
                Text(
                    text = "播报内容、语速、冷却与免打扰；所有设置仅保存在本机，修改后立即生效。",
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = GlassPalette.SecondaryText,
                )
            }
        }
        if (settings == null) {
            item(key = "broadcast-loading") {
                GlassCard {
                    Text(
                        text = "读取本机设置…",
                        fontSize = 14.sp,
                        color = GlassPalette.SecondaryText,
                    )
                }
            }
        } else {
            item(key = "broadcast-content-mode") {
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
            item(key = "broadcast-speech-rate") {
                SpeechRateCard(settings = settings, repository = settingsRepository)
            }
            item(key = "broadcast-cooldown") {
                CooldownCard(settings = settings, repository = settingsRepository)
            }
            item(key = "broadcast-quiet-hours") {
                QuietHoursCard(settings = settings, repository = settingsRepository)
            }
            item(key = "broadcast-music") {
                MusicHandlingCard(settings = settings, repository = settingsRepository)
            }
            item(key = "broadcast-merge") {
                MergeCard(settings = settings, repository = settingsRepository)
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
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            color = GlassPalette.Ink,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = hint,
            fontSize = 12.sp,
            lineHeight = 18.sp,
            color = GlassPalette.SecondaryText,
        )
        Spacer(Modifier.height(14.dp))
        GlassSegmentedControl(
            options = AppAnnouncementMode.entries.map { it.displayName() },
            selectedIndex = uniform?.ordinal,
            enabled = selectedCount > 0,
            onSelect = { index -> onApply(AppAnnouncementMode.entries[index]) },
        )
    }
}

@Composable
private fun SpeechRateCard(
    settings: AnnouncementSettings,
    repository: AnnouncementSettingsRepository,
) {
    val scope = rememberCoroutineScope()
    var speechRate by remember(settings.speechRate) { mutableFloatStateOf(settings.speechRate) }
    GlassCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "语速",
                    fontSize = 17.sp,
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
                fontSize = 17.sp,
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
    }
}

@Composable
private fun CooldownCard(
    settings: AnnouncementSettings,
    repository: AnnouncementSettingsRepository,
) {
    val scope = rememberCoroutineScope()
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
                    text = "同一发送人冷却",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = GlassPalette.Ink,
                )
                Text(
                    text = "同一应用同一会话里同一个人连发只播一次，不同群互不影响",
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = GlassPalette.SecondaryText,
                )
            }
            Text(
                text = "${cooldownSeconds.toLong()} 秒",
                fontSize = 17.sp,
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
private fun MusicHandlingCard(
    settings: AnnouncementSettings,
    repository: AnnouncementSettingsRepository,
) {
    val scope = rememberCoroutineScope()
    GlassCard(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "音乐处理",
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = GlassPalette.Ink,
            )
            Text(
                text = when (settings.musicHandling) {
                    MusicHandlingMode.PAUSE ->
                        "暂停音乐（默认）：播报时请求临时独占音频焦点，音乐暂停，播完/失败/超时自动恢复"
                    MusicHandlingMode.DUCK ->
                        "降低音量：播报时压低音乐音量（ducking），播完自动恢复"
                },
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = GlassPalette.SecondaryText,
            )
        }
        Spacer(Modifier.height(12.dp))
        GlassSegmentedControl(
            options = listOf("暂停音乐", "降低音量"),
            selectedIndex = settings.musicHandling.ordinal,
            enabled = true,
            onSelect = { index ->
                scope.launchSettingWrite {
                    repository.setMusicHandling(MusicHandlingMode.entries[index])
                }
            },
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "连续多条播报期间只请求一次焦点，队列播完才恢复音乐；焦点被拒时照常播报并记诊断。",
            fontSize = 12.sp,
            lineHeight = 18.sp,
            color = GlassPalette.SecondaryText,
        )
    }
}

@Composable
private fun MergeCard(
    settings: AnnouncementSettings,
    repository: AnnouncementSettingsRepository,
) {
    val scope = rememberCoroutineScope()
    GlassCard(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 4.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = "合并播报",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = GlassPalette.Ink,
                )
                Text(
                    text = if (settings.mergeAnnouncements) {
                        "已开启：5 秒窗口内多条合并为一句（最多 5 条），如「微信3条新消息来自张三、李四」"
                    } else {
                        "默认关闭：每条通知单独播报"
                    },
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = GlassPalette.SecondaryText,
                )
            }
            Switch(
                checked = settings.mergeAnnouncements,
                onCheckedChange = { enabled ->
                    scope.launchSettingWrite { repository.setMergeAnnouncements(enabled) }
                },
                colors = glassSwitchColors(),
            )
        }
        if (settings.mergeAnnouncements) {
            Text(
                text = "窗口上限：从第一条起 5 秒、最多 5 条；窗口内只有 1 条约 1.2 秒后按原样正常播报。" +
                    "合并句只报来源与发送人，不播消息内容（扬声器同样只报来源/发送人）。",
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = GlassPalette.SecondaryText,
                modifier = Modifier.padding(bottom = 12.dp),
            )
        }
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
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = "免打扰时段",
                    fontSize = 17.sp,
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

private fun formatMinute(totalMinutes: Int): String {
    val hour = totalMinutes / 60
    val minute = totalMinutes % 60
    return String.format(Locale.US, "%02d:%02d", hour, minute)
}
