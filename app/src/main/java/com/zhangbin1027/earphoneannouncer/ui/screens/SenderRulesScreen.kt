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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhangbin1027.earphoneannouncer.R
import com.zhangbin1027.earphoneannouncer.settings.AnnouncementSettings
import com.zhangbin1027.earphoneannouncer.settings.AnnouncementSettingsPolicy
import com.zhangbin1027.earphoneannouncer.settings.AnnouncementSettingsRepository
import com.zhangbin1027.earphoneannouncer.settings.SenderRuleMode
import com.zhangbin1027.earphoneannouncer.ui.SECONDARY_CONTENT_BOTTOM_PADDING_DP
import com.zhangbin1027.earphoneannouncer.ui.launchSettingWrite
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassBackButton
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassCard
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassPalette
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassPrimaryButton
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassRowDivider
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassSegmentedControl
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassTag

/** Secondary page: sender black/white list (user-entered display names, stored locally only). */
@Composable
internal fun SenderRulesScreen(
    repository: AnnouncementSettingsRepository,
    settings: AnnouncementSettings?,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var draft by rememberSaveable { mutableStateOf("") }
    val mode = settings?.senderRuleMode
    val names = settings?.senderList.orEmpty().sorted()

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
        item(key = "sender-top-bar") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                GlassBackButton(onBack = onBack)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "发送人黑白名单",
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        color = GlassPalette.Ink,
                    )
                    Text(
                        text = "按通知里显示的发送人名字匹配 · 名字只存本机",
                        fontSize = 12.sp,
                        color = GlassPalette.SecondaryText,
                    )
                }
            }
        }

        item(key = "sender-mode") {
            GlassCard {
                Text(
                    text = "规则模式",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = GlassPalette.Ink,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = when (mode) {
                        null -> "读取中…"
                        SenderRuleMode.OFF -> "不启用名单，所有发送人照常播报。"
                        SenderRuleMode.BLACKLIST -> "黑名单：名单内的发送人不播报，其他人照常播报。"
                        SenderRuleMode.WHITELIST -> "白名单：只播报名单内的发送人；名单为空时不会播报任何发送人。"
                    },
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = GlassPalette.SecondaryText,
                )
                Spacer(Modifier.height(12.dp))
                GlassSegmentedControl(
                    options = listOf("关闭", "黑名单", "白名单"),
                    selectedIndex = mode?.ordinal,
                    enabled = settings != null,
                    onSelect = { index ->
                        scope.launchSettingWrite {
                            repository.setSenderRuleMode(SenderRuleMode.entries[index])
                        }
                    },
                )
            }
        }

        item(key = "sender-add") {
            GlassCard {
                Text(
                    text = "添加发送人",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = GlassPalette.Ink,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "填写通知里显示的发送人名字，例如「张三」；忽略首尾空格。",
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = GlassPalette.SecondaryText,
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                            .background(GlassPalette.PearlMist)
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (draft.isEmpty()) {
                            Text(
                                text = "发送人名字",
                                color = GlassPalette.SecondaryText.copy(alpha = 0.75f),
                                fontSize = 14.sp,
                            )
                        }
                        BasicTextField(
                            value = draft,
                            onValueChange = { draft = it.take(AnnouncementSettingsPolicy.MAX_SENDER_NAME_CHARS) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { contentDescription = "输入发送人名字" },
                            singleLine = true,
                            textStyle = TextStyle(fontSize = 14.sp, color = GlassPalette.Ink),
                            cursorBrush = SolidColor(GlassPalette.Primary),
                        )
                    }
                    GlassPrimaryButton(
                        text = "添加",
                        enabled = settings != null && draft.isNotBlank(),
                        onClick = {
                            val name = AnnouncementSettingsPolicy.sanitizeSenderName(draft)
                            if (name.isNotEmpty()) {
                                draft = ""
                                scope.launchSettingWrite { repository.addSenderName(name) }
                            }
                        },
                    )
                }
            }
        }

        item(key = "sender-list") {
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "名单",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = GlassPalette.Ink,
                        modifier = Modifier.weight(1f),
                    )
                    GlassTag(text = "${names.size} 人")
                }
                Spacer(Modifier.height(6.dp))
                if (names.isEmpty()) {
                    Text(
                        text = "还没有添加发送人。添加后名单内名字按上面选择的模式生效。",
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = GlassPalette.SecondaryText,
                    )
                } else {
                    names.forEachIndexed { index, name ->
                        if (index > 0) GlassRowDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = name,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = GlassPalette.Ink,
                                modifier = Modifier.weight(1f),
                            )
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(GlassPalette.Danger.copy(alpha = 0.08f))
                                    .clickable(
                                        onClickLabel = "删除发送人 $name",
                                        role = Role.Button,
                                    ) {
                                        scope.launchSettingWrite { repository.removeSenderName(name) }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_close),
                                    contentDescription = "删除 $name",
                                    tint = GlassPalette.Danger,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        item(key = "sender-note") {
            GlassCard {
                Text(
                    text = "匹配说明",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = GlassPalette.Ink,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "• 匹配通知里显示的发送人名字（群聊按发送人；解析不到发送人时按群名）。\n" +
                        "• 名字是用户填写的设置，只保存在本机；诊断日志只记录命中类型（黑名单 / 白名单），不记录名字。\n" +
                        "• 名单只影响播报判定，不影响通知监听与诊断计数。",
                    fontSize = 12.sp,
                    lineHeight = 19.sp,
                    color = GlassPalette.SecondaryText,
                )
            }
        }
    }
}
