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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhangbin1027.earphoneannouncer.R
import com.zhangbin1027.earphoneannouncer.ui.PermissionAction
import com.zhangbin1027.earphoneannouncer.ui.PermissionGuideItem
import com.zhangbin1027.earphoneannouncer.ui.PermissionKind
import com.zhangbin1027.earphoneannouncer.ui.PermissionSnapshot
import com.zhangbin1027.earphoneannouncer.ui.SECONDARY_CONTENT_BOTTOM_PADDING_DP
import com.zhangbin1027.earphoneannouncer.ui.actionFor
import com.zhangbin1027.earphoneannouncer.ui.backgroundFreezeCheck
import com.zhangbin1027.earphoneannouncer.ui.permissionGuideItems
import com.zhangbin1027.earphoneannouncer.ui.permissionReadyCount
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassBackButton
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassCard
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassPalette
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassPrimaryButton
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassSecondaryButton
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassTag

@Composable
internal fun PermissionsScreen(
    snapshot: PermissionSnapshot,
    onAction: (PermissionAction) -> Unit,
    onConfirmManual: (PermissionKind) -> Unit = {},
    onRevokeManual: (PermissionKind) -> Unit = {},
    onBack: () -> Unit = {},
) {
    var expandedKinds by rememberSaveable { mutableStateOf(listOf<String>()) }
    val items = permissionGuideItems(snapshot)
    val readyCount = permissionReadyCount(snapshot)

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
        item(key = "permissions-top-bar") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                GlassBackButton(onBack = onBack)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "权限状态",
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        color = GlassPalette.Ink,
                    )
                    Text(
                        text = "让它稳定工作 · 逐项检查系统授权",
                        fontSize = 12.sp,
                        color = GlassPalette.SecondaryText,
                    )
                }
            }
        }
        item(key = "permissions-header") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "荣耀 MagicOS 后台管理较严，以下项目逐项开启后，播报才能长期稳定。前 3 项自动检测；自启动与后台活动无法自动检测，需手动确认。点未开启的项目可展开步骤。",
                    fontSize = 13.sp,
                    color = GlassPalette.SecondaryText,
                    lineHeight = 19.sp,
                )
                GlassTag(
                    text = "已开启 $readyCount/3 项（自动检测） · 自启动/后台活动需手动确认",
                    container = GlassPalette.Primary.copy(alpha = 0.10f),
                    contentColor = GlassPalette.Primary,
                )
            }
        }
        items(items, key = { it.kind.name }) { item ->
            PermissionGuideCard(
                item = item,
                expanded = item.kind.name in expandedKinds,
                onToggleExpand = {
                    expandedKinds = if (item.kind.name in expandedKinds) {
                        expandedKinds - item.kind.name
                    } else {
                        expandedKinds + item.kind.name
                    }
                },
                onAction = { onAction(actionFor(item.kind)) },
                onOpenAppDetails = { onAction(PermissionAction.APP_DETAILS) },
                onConfirmManual = { onConfirmManual(item.kind) },
                onRevokeManual = { onRevokeManual(item.kind) },
            )
        }
        item(key = "permissions-background-freeze") {
            val guide = backgroundFreezeCheck
            GlassCard {
                Text(
                    text = guide.title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = GlassPalette.Ink,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = guide.description,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = GlassPalette.SecondaryText,
                )
                Spacer(Modifier.height(10.dp))
                StepList(steps = guide.steps)
                Spacer(Modifier.height(10.dp))
                guide.signHints.forEach { hint ->
                    Text(
                        text = "· $hint",
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = GlassPalette.WarningText,
                    )
                }
            }
        }
        item(key = "permissions-wechat-detail") {
            GlassCard {
                Text(
                    text = "微信通知详情自检",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = GlassPalette.Ink,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "若耳机里只播「微信消息」而不播发送人，先确认通知详情没有被系统或微信隐藏：",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = GlassPalette.SecondaryText,
                )
                Spacer(Modifier.height(10.dp))
                StepList(
                    steps = listOf(
                        "微信 →「我」→「设置」→「新消息通知」→ 打开「通知显示消息详情」。",
                        "系统「设置」→「通知和状态栏」→「微信」→ 打开「允许通知」，并关闭「隐藏通知内容」。",
                        "确认「通知使用权」列表中本应用的开关仍处于开启状态。",
                    ),
                )
            }
        }
        item(key = "permissions-privacy") {
            PrivacyCard()
        }
    }
}

@Composable
private fun PermissionGuideCard(
    item: PermissionGuideItem,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onAction: () -> Unit,
    onOpenAppDetails: () -> Unit,
    onConfirmManual: () -> Unit,
    onRevokeManual: () -> Unit,
) {
    if (item.manual && item.confirmedAtMs != null) {
        // User-confirmed manual item: blue info style, never a green auto-detect check.
        GlassCard(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            fill = Color.White.copy(alpha = 0.78f),
            stroke = GlassPalette.Primary.copy(alpha = 0.45f),
            strokeWidth = 1.2.dp,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .background(GlassPalette.Primary.copy(alpha = 0.14f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_check),
                        contentDescription = item.statusLabel,
                        tint = GlassPalette.Primary,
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
                            text = item.title,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = GlassPalette.Ink,
                        )
                        GlassTag(
                            text = item.statusLabel,
                            container = GlassPalette.Primary.copy(alpha = 0.12f),
                            contentColor = GlassPalette.Primary,
                        )
                    }
                    Text(
                        text = "手动确认，并非系统自动检测；如系统设置变更请重新确认或撤销。",
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = GlassPalette.SecondaryText,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassPrimaryButton(text = "重新确认", onClick = onConfirmManual)
                GlassSecondaryButton(text = "撤销确认", onClick = onRevokeManual)
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassSecondaryButton(text = "去设置", onClick = onAction)
                GlassSecondaryButton(text = "打开应用详情", onClick = onOpenAppDetails)
            }
        }
        return
    }

    if (item.ready) {
        // Auto-detected and granted: green check, collapsed, no button.
        GlassCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                StatusDot(ready = true, statusLabel = item.statusLabel)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = item.title,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = GlassPalette.Ink,
                        )
                        GlassTag(
                            text = item.statusLabel,
                            container = GlassPalette.Primary.copy(alpha = 0.10f),
                            contentColor = GlassPalette.Primary,
                        )
                    }
                    Text(
                        text = item.description,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = GlassPalette.SecondaryText,
                    )
                }
            }
        }
        return
    }

    // Missing (or unconfirmed manual): warm highlight, expandable steps, "去开启" (+ "我已开启").
    GlassCard(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        fill = Color.White.copy(alpha = 0.78f),
        stroke = GlassPalette.Warning.copy(alpha = 0.45f),
        strokeWidth = 1.2.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(
                    onClickLabel = if (expanded) "收起${item.title}开启步骤" else "展开${item.title}开启步骤",
                    role = Role.Button,
                    onClick = onToggleExpand,
                )
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StatusDot(ready = false, statusLabel = item.statusLabel)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = item.title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = GlassPalette.Ink,
                    )
                    GlassTag(
                        text = item.statusLabel,
                        container = if (item.manual) GlassPalette.SecondaryText.copy(alpha = 0.10f) else GlassPalette.Warning.copy(alpha = 0.14f),
                        contentColor = if (item.manual) {
                            GlassPalette.SecondaryText
                        } else {
                            GlassPalette.WarningText
                        },
                    )
                }
                Text(
                    text = item.description,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = GlassPalette.SecondaryText,
                )
            }
            Icon(
                painter = painterResource(R.drawable.ic_chevron_right),
                contentDescription = if (expanded) "已展开" else "点击展开步骤",
                tint = GlassPalette.WarningIcon,
                modifier = Modifier
                    .size(20.dp)
                    .rotate(if (expanded) 90f else 0f),
            )
        }
        if (expanded) {
            Spacer(Modifier.height(10.dp))
            StepList(steps = item.steps)
            if (item.pathUncertain && item.fallbackHint != null) {
                Spacer(Modifier.height(10.dp))
                FallbackNote(text = item.fallbackHint)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassPrimaryButton(
                text = "去开启",
                onClick = onAction,
            )
            if (item.manual) {
                GlassPrimaryButton(
                    text = "我已开启",
                    onClick = onConfirmManual,
                )
            }
        }
        if (item.pathUncertain) {
            Spacer(Modifier.height(8.dp))
            GlassSecondaryButton(
                text = "打开应用详情",
                onClick = onOpenAppDetails,
            )
        }
    }
}

@Composable
private fun StatusDot(ready: Boolean, statusLabel: String) {
    val container = if (ready) GlassPalette.Primary.copy(alpha = 0.12f) else GlassPalette.Warning.copy(alpha = 0.14f)
    val tint = if (ready) GlassPalette.Primary else GlassPalette.WarningIcon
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
}

@Composable
private fun StepList(steps: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        steps.forEachIndexed { index, step ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .background(GlassPalette.Primary.copy(alpha = 0.12f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "${index + 1}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = GlassPalette.Primary,
                    )
                }
                Text(
                    text = step,
                    modifier = Modifier.weight(1f),
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = GlassPalette.Ink.copy(alpha = 0.86f),
                )
            }
        }
    }
}

@Composable
private fun FallbackNote(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(GlassPalette.Warning.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_alert),
            contentDescription = "路径差异提示",
            tint = GlassPalette.WarningIcon,
            modifier = Modifier.size(15.dp),
        )
        Text(
            text = text,
            modifier = Modifier.weight(1f),
            fontSize = 12.sp,
            lineHeight = 17.sp,
            color = GlassPalette.WarningText,
        )
    }
}

@Composable
private fun PrivacyCard() {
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
