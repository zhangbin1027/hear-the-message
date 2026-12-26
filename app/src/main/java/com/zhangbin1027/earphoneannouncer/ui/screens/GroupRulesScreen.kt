package com.zhangbin1027.earphoneannouncer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhangbin1027.earphoneannouncer.R
import com.zhangbin1027.earphoneannouncer.settings.AnnouncementSettings
import com.zhangbin1027.earphoneannouncer.settings.AnnouncementSettingsRepository
import com.zhangbin1027.earphoneannouncer.ui.SECONDARY_CONTENT_BOTTOM_PADDING_DP
import com.zhangbin1027.earphoneannouncer.ui.launchSettingWrite
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassBackButton
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassCard
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassPalette
import com.zhangbin1027.earphoneannouncer.ui.theme.glassSwitchColors

/** Secondary page: group-chat rules (mute group messages, mention-only, sender-only). */
@Composable
internal fun GroupRulesScreen(
    repository: AnnouncementSettingsRepository,
    settings: AnnouncementSettings?,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val rule = settings?.groupChatRule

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
        item(key = "group-top-bar") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                GlassBackButton(onBack = onBack)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "群聊规则",
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        color = GlassPalette.Ink,
                    )
                    Text(
                        text = "群消息播报开关、仅@我时播、只播发送人",
                        fontSize = 12.sp,
                        color = GlassPalette.SecondaryText,
                    )
                }
            }
        }

        if (rule == null) {
            item(key = "group-loading") {
                GlassCard {
                    Text(
                        text = "读取本机设置…",
                        fontSize = 14.sp,
                        color = GlassPalette.SecondaryText,
                    )
                }
            }
        } else {
            item(key = "group-announce") {
                GlassCard(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 4.dp)) {
                    SwitchRow(
                        title = "群消息播报",
                        subtitle = if (rule.announceGroupMessages) {
                            "群聊消息按下方规则播报；私聊不受影响"
                        } else {
                            "已关闭：群聊消息一律不播报；私聊不受影响"
                        },
                        checked = rule.announceGroupMessages,
                        onCheckedChange = { enabled ->
                            scope.launchSettingWrite { repository.setGroupAnnounceEnabled(enabled) }
                        },
                    )
                }
            }
            item(key = "group-mention") {
                GlassCard(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 4.dp)) {
                    SwitchRow(
                        title = "仅@我时播",
                        subtitle = if (rule.mentionOnly) {
                            "已开启：只播报文本里出现「@我」的群消息"
                        } else {
                            "默认关闭：群消息照常播报"
                        },
                        checked = rule.mentionOnly,
                        enabled = rule.announceGroupMessages,
                        onCheckedChange = { enabled ->
                            scope.launchSettingWrite { repository.setGroupMentionOnly(enabled) }
                        },
                    )
                }
            }
            item(key = "group-mention-honest") {
                NoteBox(
                    text = "能力说明：只能识别通知文本中出现「@我」或「有人@我」的群消息；本应用读不到你的微信昵称，" +
                        "别人 @昵称 可能识别不到。通知读不到正文时无法判断，会按正常群消息播报（不假装已过滤）。",
                )
            }
            item(key = "group-sender-only") {
                GlassCard(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 4.dp)) {
                    SwitchRow(
                        title = "群聊只播发送人",
                        subtitle = if (rule.senderOnly) {
                            "已开启：群消息只报发送人，不播消息内容"
                        } else {
                            "默认关闭：群消息跟随应用的播报内容设置"
                        },
                        checked = rule.senderOnly,
                        enabled = rule.announceGroupMessages,
                        onCheckedChange = { enabled ->
                            scope.launchSettingWrite { repository.setGroupSenderOnly(enabled) }
                        },
                    )
                }
            }
            item(key = "group-detect-note") {
                GlassCard {
                    Text(
                        text = "群聊怎么判断",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = GlassPalette.Ink,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "依据通知里的会话标题 / 群名解析判断是否群聊（如微信 EXTRA_CONVERSATION_TITLE 或副标题里的群聊标记）；" +
                            "解析不到群名时按普通消息处理，不会误套群规则。规则只影响播报判定，不改动通知监听与诊断计数。",
                        fontSize = 12.sp,
                        lineHeight = 19.sp,
                        color = GlassPalette.SecondaryText,
                    )
                }
            }
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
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
                text = title,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) GlassPalette.Ink else GlassPalette.SecondaryText,
            )
            Text(
                text = subtitle,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = GlassPalette.SecondaryText,
            )
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            colors = glassSwitchColors(),
        )
    }
}

@Composable
private fun NoteBox(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(GlassPalette.Warning.copy(alpha = 0.08f))
            .border(1.dp, GlassPalette.Warning.copy(alpha = 0.28f), RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_alert),
            contentDescription = "能力说明",
            tint = GlassPalette.WarningIcon,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = text,
            modifier = Modifier.weight(1f),
            fontSize = 12.sp,
            lineHeight = 18.sp,
            color = GlassPalette.WarningText,
        )
    }
}
