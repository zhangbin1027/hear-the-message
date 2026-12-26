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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhangbin1027.earphoneannouncer.R
import com.zhangbin1027.earphoneannouncer.audio.AudioRoute
import com.zhangbin1027.earphoneannouncer.diagnostics.AnnouncementDiagnostics
import com.zhangbin1027.earphoneannouncer.settings.AnnouncementSettings
import com.zhangbin1027.earphoneannouncer.settings.AppAnnouncementSettings
import com.zhangbin1027.earphoneannouncer.ui.APP_VERSION_NAME
import com.zhangbin1027.earphoneannouncer.ui.ManualPermissionKind
import com.zhangbin1027.earphoneannouncer.ui.PermissionSnapshot
import com.zhangbin1027.earphoneannouncer.ui.SelfCheckItem
import com.zhangbin1027.earphoneannouncer.ui.TAB_CONTENT_BOTTOM_PADDING_DP
import com.zhangbin1027.earphoneannouncer.ui.permissionReadyCount
import com.zhangbin1027.earphoneannouncer.ui.selfCheckItems
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassCard
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassPalette
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassRowDivider
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassSecondaryButton
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassTag

/** 04 我的: permission status card, live end-to-end self-check, help, diagnostics and about. */
@Composable
internal fun MineScreen(
    settings: AnnouncementSettings?,
    appSettings: AppAnnouncementSettings?,
    audioRoute: AudioRoute,
    permissionSnapshot: PermissionSnapshot,
    onOpenPermissions: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onRefreshSelfCheck: () -> Unit,
) {
    val diagnostics by AnnouncementDiagnostics.state.collectAsState()
    val readyCount = permissionReadyCount(permissionSnapshot)
    val manualConfirmed = ManualPermissionKind.entries.count {
        permissionSnapshot.manualConfirmations.confirmedAt(it) != null
    }
    val checkItems = selfCheckItems(
        snapshot = permissionSnapshot,
        diagnostics = diagnostics,
        route = audioRoute,
        allowSpeaker = settings?.allowSpeakerWhenNoEarphone ?: false,
        selectedCount = appSettings?.selectedPackages?.size,
    )
    val passed = checkItems.count { it.ok == true }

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
        item(key = "mine-header") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "我的",
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
                    color = GlassPalette.Ink,
                )
                Text(
                    text = "权限状态、端到端自检与本地诊断；纯本地不联网",
                    fontSize = 13.sp,
                    color = GlassPalette.SecondaryText,
                )
            }
        }

        item(key = "mine-permission-card") {
            GlassCard(
                onClick = onOpenPermissions,
                onClickLabel = "打开权限状态页",
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .background(GlassPalette.Primary.copy(alpha = 0.10f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_tab_shield),
                            contentDescription = null,
                            tint = GlassPalette.Primary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            text = "权限状态",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = GlassPalette.Ink,
                        )
                        Text(
                            text = "自动检测 $readyCount/3 项 · 手动确认 $manualConfirmed/2 项",
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = GlassPalette.SecondaryText,
                        )
                        Text(
                            text = "自启动与后台活动需手动确认，不冒充自动检测",
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = GlassPalette.SecondaryText,
                        )
                    }
                    GlassTag(text = "$readyCount/3")
                    Icon(
                        painter = painterResource(R.drawable.ic_chevron_right),
                        contentDescription = "进入权限状态页",
                        tint = GlassPalette.SecondaryText,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        item(key = "mine-self-check") {
            GlassCard {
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
                            text = "端到端自检",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = GlassPalette.Ink,
                        )
                        Text(
                            text = "实时读取权限、监听连接、保活、TTS 与输出路由；$passed/${checkItems.size} 项正常",
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = GlassPalette.SecondaryText,
                        )
                    }
                    GlassSecondaryButton(text = "重新检查", onClick = onRefreshSelfCheck)
                }
                Spacer(Modifier.height(6.dp))
                checkItems.forEachIndexed { index, item ->
                    if (index > 0) GlassRowDivider()
                    SelfCheckRow(item = item)
                }
            }
        }

        item(key = "mine-links") {
            GlassCard(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 4.dp)) {
                MineLinkRow(
                    title = "使用说明",
                    subtitle = "授权步骤、播报规则、隐私说明与不播报排查",
                    onClick = onOpenHelp,
                )
                GlassRowDivider()
                MineLinkRow(
                    title = "诊断日志",
                    subtitle = "设备信息与脱敏日志（仅元数据，不含通知正文）",
                    onClick = onOpenDiagnostics,
                )
            }
        }

        item(key = "mine-about") {
            GlassCard {
                Text(
                    text = "关于",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = GlassPalette.Ink,
                )
                Spacer(Modifier.height(8.dp))
                AboutRow(label = "应用", value = "听见消息")
                GlassRowDivider()
                AboutRow(label = "版本", value = APP_VERSION_NAME)
                GlassRowDivider()
                AboutRow(label = "隐私", value = "纯本地运行，不联网、不申请网络权限")
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "通知内容只在本机内存中用于播报，不保存、不落盘、不记入诊断日志。",
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = GlassPalette.SecondaryText,
                )
            }
        }
    }
}

@Composable
private fun SelfCheckRow(item: SelfCheckItem) {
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
                text = item.label,
                fontSize = 12.sp,
                color = GlassPalette.SecondaryText,
            )
            Text(
                text = item.value,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (item.ok == false) GlassPalette.WarningText else GlassPalette.Ink,
            )
        }
        val (tagText, container, content) = when (item.ok) {
            true -> Triple("正常", GlassPalette.Primary.copy(alpha = 0.10f), GlassPalette.Primary)
            false -> Triple("注意", GlassPalette.Warning.copy(alpha = 0.14f), GlassPalette.WarningText)
            null -> Triple("—", Color.White.copy(alpha = 0.70f), GlassPalette.SecondaryText)
        }
        GlassTag(text = tagText, container = container, contentColor = content)
    }
}

@Composable
private fun MineLinkRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    GlassCard(
        onClick = onClick,
        onClickLabel = "打开$title",
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 0.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = title,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = GlassPalette.Ink,
                )
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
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

@Composable
private fun AboutRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            color = GlassPalette.SecondaryText,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = GlassPalette.Ink,
        )
    }
}
