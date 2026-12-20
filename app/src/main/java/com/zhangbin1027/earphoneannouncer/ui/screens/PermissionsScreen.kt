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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhangbin1027.earphoneannouncer.R
import com.zhangbin1027.earphoneannouncer.ui.PermissionAction
import com.zhangbin1027.earphoneannouncer.ui.PermissionSnapshot
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassCard
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassPalette
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassRowDivider
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassTag

@Composable
internal fun PermissionsScreen(
    snapshot: PermissionSnapshot,
    onAction: (PermissionAction) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 140.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "permissions-header") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "让它稳定工作",
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    color = GlassPalette.Ink,
                )
                Text(
                    text = "荣耀 MagicOS 后台管理较严，以下四项逐项开启后，播报才能长期稳定。",
                    fontSize = 13.sp,
                    color = GlassPalette.SecondaryText,
                    lineHeight = 19.sp,
                )
            }
        }
        item(key = "permissions-list") {
            GlassCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                PermissionItemRow(
                    ready = snapshot.listenerEnabled,
                    title = "通知使用权",
                    description = "允许读取微信等应用的通知，这是耳机播报的前提。",
                    statusLabel = if (snapshot.listenerEnabled) "已开启" else "待开启",
                    onClick = { onAction(PermissionAction.NOTIFICATION_LISTENER) },
                )
                GlassRowDivider()
                PermissionItemRow(
                    ready = snapshot.notificationsEnabled,
                    title = "通知显示",
                    description = "允许显示常驻通知，保持前台服务不被系统清理。",
                    statusLabel = if (snapshot.notificationsEnabled) "已开启" else "待开启",
                    onClick = { onAction(PermissionAction.NOTIFICATIONS) },
                )
                GlassRowDivider()
                PermissionItemRow(
                    ready = snapshot.batteryUnrestricted,
                    title = "电池优化白名单",
                    description = "设为「不限制」，避免锁屏或长时间未使用后被系统冻结。",
                    statusLabel = if (snapshot.batteryUnrestricted) "已开启" else "待开启",
                    onClick = { onAction(PermissionAction.BATTERY) },
                )
                GlassRowDivider()
                PermissionItemRow(
                    ready = false,
                    manual = true,
                    title = "自启动与后台活动",
                    description = "在应用启动管理中改为手动管理并允许自启动；MagicOS 不提供状态查询，请手动确认。",
                    statusLabel = "需手动确认",
                    onClick = { onAction(PermissionAction.AUTOSTART) },
                )
            }
        }
        item(key = "permissions-privacy") {
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .background(GlassPalette.Primary.copy(alpha = 0.12f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_lock),
                            contentDescription = null,
                            tint = GlassPalette.Primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "纯本地，不联网",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = GlassPalette.Ink,
                        )
                        Text(
                            text = "通知内容只在本机内存中处理，不保存、不上传。",
                            fontSize = 12.sp,
                            color = GlassPalette.SecondaryText,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "本应用未申请任何网络权限；所有设置仅保存在本机，不会同步到云端。",
                    fontSize = 12.sp,
                    color = GlassPalette.SecondaryText,
                    lineHeight = 18.sp,
                )
            }
        }
    }
}

@Composable
private fun PermissionItemRow(
    ready: Boolean,
    title: String,
    description: String,
    statusLabel: String,
    onClick: () -> Unit,
    manual: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "$title，$statusLabel", role = Role.Button, onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val container = if (ready) Color(0x2934C759) else Color(0x2EFF9500)
        val tint = if (ready) GlassPalette.SuccessIcon else GlassPalette.WarningIcon
        Box(
            modifier = Modifier
                .size(30.dp)
                .background(container, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(if (ready) R.drawable.ic_check else R.drawable.ic_alert),
                contentDescription = statusLabel,
                tint = tint,
                modifier = Modifier.size(17.dp),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = GlassPalette.Ink,
                )
                if (!ready) {
                    GlassTag(
                        text = statusLabel,
                        container = if (manual) {
                            Color(0x1F64748B)
                        } else {
                            Color(0x2BFF9500)
                        },
                        contentColor = if (manual) {
                            GlassPalette.SecondaryText
                        } else {
                            GlassPalette.WarningText
                        },
                    )
                }
            }
            Text(
                text = description,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = GlassPalette.SecondaryText,
            )
        }
        Icon(
            painter = painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            tint = GlassPalette.SecondaryText.copy(alpha = 0.55f),
            modifier = Modifier.size(20.dp),
        )
    }
}
