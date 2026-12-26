package com.zhangbin1027.earphoneannouncer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhangbin1027.earphoneannouncer.R
import com.zhangbin1027.earphoneannouncer.audio.AudioRoute
import com.zhangbin1027.earphoneannouncer.audio.EarphoneConnection
import com.zhangbin1027.earphoneannouncer.settings.AnnouncementSettings
import com.zhangbin1027.earphoneannouncer.settings.AnnouncementSettingsRepository
import com.zhangbin1027.earphoneannouncer.ui.AnnouncementBadge
import com.zhangbin1027.earphoneannouncer.ui.PermissionBanner
import com.zhangbin1027.earphoneannouncer.ui.PermissionSnapshot
import com.zhangbin1027.earphoneannouncer.ui.PreviewSpeaker
import com.zhangbin1027.earphoneannouncer.ui.TAB_CONTENT_BOTTOM_PADDING_DP
import com.zhangbin1027.earphoneannouncer.ui.announcementBadge
import com.zhangbin1027.earphoneannouncer.ui.connectionLabel
import com.zhangbin1027.earphoneannouncer.ui.isQuietNow
import com.zhangbin1027.earphoneannouncer.ui.launchSettingWrite
import com.zhangbin1027.earphoneannouncer.ui.permissionBanner
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassCard
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassInkButton
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassPalette
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassRowDivider
import com.zhangbin1027.earphoneannouncer.ui.theme.glassSwitchColors
import kotlinx.coroutines.delay
import java.time.LocalTime

private const val PREVIEW_SENTENCE = "张三发来微信消息"

/** 01 首页: earphone hero circle, ready pill, master switch, speaker fallback and black trial button. */
@Composable
internal fun HomeScreen(
    settingsRepository: AnnouncementSettingsRepository,
    settings: AnnouncementSettings?,
    connection: EarphoneConnection,
    audioRoute: AudioRoute,
    permissionSnapshot: PermissionSnapshot,
    onOpenPermissions: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var showSpeakerConfirm by rememberSaveable { mutableStateOf(false) }
    val allowSpeaker = settings?.allowSpeakerWhenNoEarphone ?: false
    val previewSpeaker = remember { PreviewSpeaker(context) }
    DisposableEffect(Unit) {
        onDispose { previewSpeaker.close() }
    }
    val nowMinute = rememberCurrentMinute()
    val badge = settings?.let {
        announcementBadge(
            enabled = it.enabled,
            quietNow = isQuietNow(it.quietHours, nowMinute),
        )
    }
    val banner = permissionBanner(permissionSnapshot)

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
        if (banner != null) {
            item(key = "home-permission-banner") {
                PermissionBannerCard(banner = banner, onClick = onOpenPermissions)
            }
        }
        item(key = "home-header") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "听见消息",
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
                    color = GlassPalette.Ink,
                )
                Text(
                    text = "只在耳机里，轻声告诉你",
                    fontSize = 14.sp,
                    color = GlassPalette.SecondaryText,
                )
            }
        }
        item(key = "home-status") {
            StatusHeroCard(
                connection = connection,
                audioRoute = audioRoute,
                allowSpeaker = allowSpeaker,
                badge = badge,
            )
        }
        item(key = "home-controls") {
            GlassCard(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 4.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            text = "播报总开关",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = GlassPalette.Ink,
                        )
                        Text(
                            text = "关闭后所有应用都不播报，并停止保活",
                            fontSize = 12.sp,
                            color = GlassPalette.SecondaryText,
                        )
                    }
                    Switch(
                        checked = settings?.enabled ?: false,
                        enabled = settings != null,
                        onCheckedChange = { enabled ->
                            scope.launchSettingWrite { settingsRepository.setEnabled(enabled) }
                        },
                        colors = glassSwitchColors(),
                    )
                }
                GlassRowDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            text = "不连接耳机也能播报",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = GlassPalette.Ink,
                        )
                        Text(
                            text = if (allowSpeaker) {
                                "已开启：无耳机时走扬声器外放，仅播发送人"
                            } else {
                                "默认关闭：无耳机时静默，开启需二次确认"
                            },
                            fontSize = 12.sp,
                            color = GlassPalette.SecondaryText,
                        )
                    }
                    Switch(
                        checked = allowSpeaker,
                        enabled = settings != null,
                        onCheckedChange = { checked ->
                            if (checked) {
                                showSpeakerConfirm = true
                            } else {
                                scope.launchSettingWrite {
                                    settingsRepository.setAllowSpeakerWhenNoEarphone(false)
                                }
                            }
                        },
                        colors = glassSwitchColors(),
                    )
                }
                if (allowSpeaker) {
                    SpeakerWarningHint()
                    Spacer(Modifier.height(4.dp))
                }
            }
        }
        item(key = "home-preview") {
            PreviewCard(
                speechRate = settings?.speechRate,
                onPreview = { rate -> previewSpeaker.speak(PREVIEW_SENTENCE, rate) },
            )
        }
    }
    if (showSpeakerConfirm) {
        AlertDialog(
            onDismissRequest = { showSpeakerConfirm = false },
            containerColor = GlassPalette.Pearl,
            title = { Text(text = "确认使用扬声器外放？", color = GlassPalette.Ink) },
            text = {
                Text(
                    text = "未连接耳机时，通知将通过手机扬声器外放，旁人可能听见发送人。" +
                        "为保护隐私，此时只播发送人，不播消息内容；仍受总开关、免打扰、冷却和已勾选应用约束。" +
                        "连接耳机后仍优先走耳机。",
                    color = GlassPalette.SecondaryText,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSpeakerConfirm = false
                        scope.launchSettingWrite {
                            settingsRepository.setAllowSpeakerWhenNoEarphone(true)
                        }
                    },
                ) {
                    Text(text = "确认开启", color = GlassPalette.Primary)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSpeakerConfirm = false }) {
                    Text(text = "取消", color = GlassPalette.SecondaryText)
                }
            },
        )
    }
}

/** Real warning shown only while speaker fallback is on: bystanders may hear the sender. */
@Composable
private fun SpeakerWarningHint() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
            .background(GlassPalette.Warning.copy(alpha = 0.10f))
            .border(
                1.dp,
                GlassPalette.Warning.copy(alpha = 0.30f),
                androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_alert),
            contentDescription = "外放提示",
            tint = GlassPalette.WarningIcon,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = "外放提示：无耳机时旁人可能听见发送人；只播发送人，不播消息内容。",
            modifier = Modifier.weight(1f),
            fontSize = 12.sp,
            lineHeight = 17.sp,
            color = GlassPalette.WarningText,
        )
    }
}

/** Top-of-home guidance banner; driven only by the live permission snapshot, gone once complete. */
@Composable
private fun PermissionBannerCard(
    banner: PermissionBanner,
    onClick: () -> Unit,
) {
    val accent = if (banner.listenerMissing) GlassPalette.Warning else GlassPalette.Primary
    GlassCard(
        onClick = onClick,
        onClickLabel = "前往权限页开启权限",
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        fill = Color.White.copy(alpha = 0.78f),
        stroke = accent.copy(alpha = 0.45f),
        strokeWidth = 1.2.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .background(accent.copy(alpha = 0.12f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_alert),
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = banner.title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = GlassPalette.Ink,
                )
                Text(
                    text = banner.message,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = GlassPalette.SecondaryText,
                )
            }
            Icon(
                painter = painterResource(R.drawable.ic_chevron_right),
                contentDescription = "前往权限页",
                tint = accent,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** Hero circle: big headphone medallion, connection label, real route and ready pill. */
@Composable
private fun StatusHeroCard(
    connection: EarphoneConnection,
    audioRoute: AudioRoute,
    allowSpeaker: Boolean,
    badge: AnnouncementBadge?,
) {
    val connected = connection != EarphoneConnection.NONE
    GlassCard(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 26.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(modifier = Modifier.size(176.dp), contentAlignment = Alignment.Center) {
                // Outer mist ring: monochrome halo, no colour glow.
                Box(
                    modifier = Modifier
                        .size(176.dp)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    GlassPalette.Primary.copy(alpha = 0.14f),
                                    GlassPalette.Primary.copy(alpha = 0.04f),
                                    Color.Transparent,
                                ),
                            ),
                            CircleShape,
                        ),
                )
                Box(
                    modifier = Modifier
                        .size(150.dp)
                        .border(
                            width = 1.dp,
                            color = GlassPalette.Primary.copy(alpha = 0.16f),
                            shape = CircleShape,
                        ),
                )
                Box(
                    modifier = Modifier
                        .size(124.dp)
                        .shadow(
                            elevation = 18.dp,
                            shape = CircleShape,
                            clip = false,
                            ambientColor = GlassPalette.Primary.copy(alpha = 0.40f),
                            spotColor = GlassPalette.Primary.copy(alpha = 0.32f),
                        )
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                colors = if (connected) {
                                    listOf(GlassPalette.PrimaryBright, GlassPalette.Primary)
                                } else {
                                    listOf(Color(0xFF9FB0AC), Color(0xFF758683))
                                },
                            ),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_headphones),
                        contentDescription = "耳机图标",
                        tint = Color.White,
                        modifier = Modifier.size(58.dp),
                    )
                }
            }
            Text(
                text = connectionLabel(connection),
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = GlassPalette.Ink,
            )
            Text(
                text = "当前输出路由：${audioRoute.displayName}",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (audioRoute.isUnknown || (!audioRoute.isHeadset && !allowSpeaker)) {
                    GlassPalette.WarningText
                } else {
                    GlassPalette.Primary
                },
                textAlign = TextAlign.Center,
            )
            when (badge) {
                null -> StatusPill(
                    label = "读取中…",
                    dotColor = GlassPalette.SecondaryText,
                    container = GlassPalette.SecondaryText.copy(alpha = 0.10f),
                    contentColor = GlassPalette.SecondaryText,
                )
                AnnouncementBadge.ON -> StatusPill(
                    label = "就绪 · 播报已开启",
                    dotColor = GlassPalette.Primary,
                    container = GlassPalette.Primary.copy(alpha = 0.12f),
                    contentColor = GlassPalette.Primary,
                )
                AnnouncementBadge.OFF -> StatusPill(
                    label = "已关闭",
                    dotColor = GlassPalette.SecondaryText,
                    container = GlassPalette.SecondaryText.copy(alpha = 0.10f),
                    contentColor = GlassPalette.SecondaryText,
                )
                AnnouncementBadge.QUIET -> StatusPill(
                    label = "免打扰中",
                    dotColor = GlassPalette.Warning,
                    container = GlassPalette.Warning.copy(alpha = 0.12f),
                    contentColor = GlassPalette.WarningText,
                )
            }
            Text(
                text = when {
                    audioRoute.isHeadset -> "来消息时只在耳机里播报，手机外放不会出声"
                    audioRoute.isUnknown -> "无法确认输出路由，暂不播报，避免误外放"
                    allowSpeaker -> "无耳机时走扬声器外放，仅播发送人；旁人可能听见"
                    else -> "未连接耳机且未允许外放，来消息时静默"
                },
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = GlassPalette.SecondaryText,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun StatusPill(
    label: String,
    dotColor: Color,
    container: Color,
    contentColor: Color,
) {
    Row(
        modifier = Modifier
            .background(container, CircleShape)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .background(dotColor, CircleShape),
        )
        Text(
            text = label,
            color = contentColor,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun PreviewCard(
    speechRate: Float?,
    onPreview: (Float) -> Unit,
) {
    GlassCard {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "试听一句",
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = GlassPalette.Ink,
            )
            Text(
                text = "按当前语速播报示例：「$PREVIEW_SENTENCE」",
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = GlassPalette.SecondaryText,
            )
            Spacer(Modifier.height(4.dp))
            GlassInkButton(
                text = "试听一句",
                onClick = { if (speechRate != null) onPreview(speechRate) },
                enabled = speechRate != null,
                modifier = Modifier.fillMaxWidth(),
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_play),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                },
            )
        }
    }
}

@Composable
private fun rememberCurrentMinute(): Int {
    var minute by remember { mutableStateOf(currentMinuteOfDay()) }
    LaunchedEffect(Unit) {
        while (true) {
            minute = currentMinuteOfDay()
            delay(30_000L)
        }
    }
    return minute
}

private fun currentMinuteOfDay(): Int = LocalTime.now().toSecondOfDay() / 60
