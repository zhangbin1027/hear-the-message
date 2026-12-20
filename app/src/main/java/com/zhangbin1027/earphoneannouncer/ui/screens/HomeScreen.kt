package com.zhangbin1027.earphoneannouncer.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhangbin1027.earphoneannouncer.R
import com.zhangbin1027.earphoneannouncer.audio.EarphoneConnection
import com.zhangbin1027.earphoneannouncer.settings.AnnouncementSettings
import com.zhangbin1027.earphoneannouncer.settings.AnnouncementSettingsRepository
import com.zhangbin1027.earphoneannouncer.settings.AppAnnouncementSettings
import com.zhangbin1027.earphoneannouncer.ui.AnnouncementBadge
import com.zhangbin1027.earphoneannouncer.ui.PermissionBanner
import com.zhangbin1027.earphoneannouncer.ui.PermissionSnapshot
import com.zhangbin1027.earphoneannouncer.ui.PreviewSpeaker
import com.zhangbin1027.earphoneannouncer.ui.announcementBadge
import com.zhangbin1027.earphoneannouncer.ui.connectionLabel
import com.zhangbin1027.earphoneannouncer.ui.isQuietNow
import com.zhangbin1027.earphoneannouncer.ui.launchSettingWrite
import com.zhangbin1027.earphoneannouncer.ui.permissionBanner
import com.zhangbin1027.earphoneannouncer.ui.permissionReadyCount
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassCard
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassPalette
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassPrimaryButton
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassRowDivider
import com.zhangbin1027.earphoneannouncer.ui.theme.glassSwitchColors
import kotlinx.coroutines.delay
import java.time.LocalTime

private const val PREVIEW_SENTENCE = "张三发来微信消息"

@Composable
internal fun HomeScreen(
    settingsRepository: AnnouncementSettingsRepository,
    settings: AnnouncementSettings?,
    appSettings: AppAnnouncementSettings?,
    connection: EarphoneConnection,
    permissionSnapshot: PermissionSnapshot,
    onOpenApps: () -> Unit,
    onOpenPermissions: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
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
    val selectedCount = appSettings?.selectedPackages?.size
    val readyCount = permissionReadyCount(permissionSnapshot)
    val banner = permissionBanner(permissionSnapshot)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 140.dp),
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
                    text = "耳机播报",
                    fontSize = 30.sp,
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
            StatusCard(connection = connection, badge = badge)
        }
        item(key = "home-controls") {
            GlassCard(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "总开关",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = GlassPalette.Ink,
                        )
                        Text(
                            text = "关闭后所有应用都不播报",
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
                HomeLinkRow(
                    title = "已开启应用数",
                    subtitle = if (selectedCount != null) "管理已勾选的应用" else "读取中…",
                    trailing = selectedCount?.let { "$it 个" },
                    onClick = onOpenApps,
                )
                GlassRowDivider()
                HomeLinkRow(
                    title = "权限状态",
                    subtitle = "逐项检查系统授权",
                    trailing = "$readyCount/4",
                    onClick = onOpenPermissions,
                )
            }
        }
        item(key = "home-preview") {
            PreviewCard(
                speechRate = settings?.speechRate,
                onPreview = { rate -> previewSpeaker.speak(PREVIEW_SENTENCE, rate) },
            )
        }
    }
}

/** Top-of-home guidance banner; driven only by the live permission snapshot, gone once all are granted. */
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
        fill = Color.White.copy(alpha = 0.72f),
        stroke = accent.copy(alpha = 0.55f),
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
                    .background(accent.copy(alpha = 0.14f), CircleShape),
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

@Composable
private fun StatusCard(
    connection: EarphoneConnection,
    badge: AnnouncementBadge?,
) {
    GlassCard(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 24.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(modifier = Modifier.size(104.dp), contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(104.dp)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    GlassPalette.Primary.copy(alpha = 0.30f),
                                    Color.Transparent,
                                ),
                            ),
                            CircleShape,
                        ),
                )
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .shadow(
                            elevation = 16.dp,
                            shape = CircleShape,
                            clip = false,
                            ambientColor = GlassPalette.Primary.copy(alpha = 0.50f),
                            spotColor = GlassPalette.Primary.copy(alpha = 0.40f),
                        )
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    Color(0xFF5AB0FF),
                                    GlassPalette.Primary,
                                    Color(0xFF5E63F1),
                                ),
                            ),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_headphones),
                        contentDescription = "耳机图标",
                        tint = Color.White,
                        modifier = Modifier.size(38.dp),
                    )
                }
            }
            Text(
                text = connectionLabel(connection),
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = GlassPalette.Ink,
            )
            Text(
                text = "来消息时只在耳机里播报，手机外放不会出声",
                fontSize = 13.sp,
                color = GlassPalette.SecondaryText,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(2.dp))
            when (badge) {
                null -> StatusPill(
                    label = "读取中…",
                    dotColor = GlassPalette.SecondaryText,
                    container = Color(0x1A64748B),
                    contentColor = GlassPalette.SecondaryText,
                )
                AnnouncementBadge.ON -> StatusPill(
                    label = "播报已开启",
                    dotColor = GlassPalette.SwitchOn,
                    container = Color(0x2634C759),
                    contentColor = GlassPalette.SuccessText,
                )
                AnnouncementBadge.OFF -> StatusPill(
                    label = "已关闭",
                    dotColor = Color(0xFF94A3B8),
                    container = Color(0x1A64748B),
                    contentColor = GlassPalette.SecondaryText,
                )
                AnnouncementBadge.QUIET -> StatusPill(
                    label = "免打扰中",
                    dotColor = GlassPalette.Warning,
                    container = Color(0x2BFF9500),
                    contentColor = GlassPalette.WarningText,
                )
            }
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
private fun HomeLinkRow(
    title: String,
    subtitle: String,
    trailing: String?,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = title, role = Role.Button, onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = GlassPalette.Ink,
            )
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = GlassPalette.SecondaryText,
            )
        }
        if (trailing != null) {
            Text(
                text = trailing,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = GlassPalette.Primary,
            )
            Spacer(Modifier.width(2.dp))
        }
        Icon(
            painter = painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            tint = GlassPalette.SecondaryText.copy(alpha = 0.65f),
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun PreviewCard(
    speechRate: Float?,
    onPreview: (Float) -> Unit,
) {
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
                    text = "试听一句",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = GlassPalette.Ink,
                )
                Text(
                    text = "按当前语速播报示例：「$PREVIEW_SENTENCE」",
                    fontSize = 12.sp,
                    color = GlassPalette.SecondaryText,
                )
            }
            Spacer(Modifier.width(12.dp))
            GlassPrimaryButton(
                text = "试听",
                onClick = { if (speechRate != null) onPreview(speechRate) },
                enabled = speechRate != null,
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
