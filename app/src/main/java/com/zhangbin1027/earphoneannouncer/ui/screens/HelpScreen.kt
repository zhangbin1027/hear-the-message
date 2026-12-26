package com.zhangbin1027.earphoneannouncer.ui.screens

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhangbin1027.earphoneannouncer.R
import com.zhangbin1027.earphoneannouncer.ui.APP_VERSION_NAME
import com.zhangbin1027.earphoneannouncer.ui.HelpContent
import com.zhangbin1027.earphoneannouncer.ui.HelpStep
import com.zhangbin1027.earphoneannouncer.ui.SECONDARY_CONTENT_BOTTOM_PADDING_DP
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassCard
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassPalette
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassPrimaryButton
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassRowDivider
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassSecondaryButton
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassTag

/** In-app manual: how to authorize, pick apps/modes, broadcast rules, privacy and troubleshooting. */
@Composable
internal fun HelpScreen(
    onBack: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenApps: () -> Unit,
) {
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
        item(key = "help-top-bar") {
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
                        text = "使用说明",
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        color = GlassPalette.Ink,
                    )
                    Text(
                        text = "听见消息 $APP_VERSION_NAME · 纯本地不联网",
                        fontSize = 12.sp,
                        color = GlassPalette.SecondaryText,
                    )
                }
            }
        }

        item(key = "help-start") {
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "三步开始用",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = GlassPalette.Ink,
                    )
                    GlassTag(
                        text = "首次使用推荐",
                        container = GlassPalette.Primary.copy(alpha = 0.12f),
                        contentColor = GlassPalette.Primary,
                    )
                }
                Spacer(Modifier.height(12.dp))
                HelpContent.startSteps.forEachIndexed { index, step ->
                    StepRow(index = index + 1, step = step)
                    if (index != HelpContent.startSteps.lastIndex) {
                        Spacer(Modifier.height(10.dp))
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassPrimaryButton(text = "去权限页", onClick = onOpenPermissions)
                    GlassSecondaryButton(text = "去应用页", onClick = onOpenApps)
                }
            }
        }

        item(key = "help-rules") {
            GlassCard {
                SectionTitle(text = "播报规则")
                Spacer(Modifier.height(10.dp))
                HelpContent.rules.forEachIndexed { index, rule ->
                    BulletRow(text = rule)
                    if (index != HelpContent.rules.lastIndex) {
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
        }

        item(key = "help-privacy") {
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .background(GlassPalette.Primary.copy(alpha = 0.12f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_lock),
                            contentDescription = null,
                            tint = GlassPalette.Primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Text(
                        text = "隐私与数据",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = GlassPalette.Ink,
                    )
                }
                Spacer(Modifier.height(10.dp))
                HelpContent.privacy.forEachIndexed { index, item ->
                    BulletRow(text = item)
                    if (index != HelpContent.privacy.lastIndex) {
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
        }

        item(key = "help-faq-header") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "不播报？按顺序排查",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = GlassPalette.Ink,
                )
                Text(
                    text = "从最常见的原因开始逐项核对。",
                    fontSize = 12.sp,
                    color = GlassPalette.SecondaryText,
                )
            }
        }

        item(key = "help-faq") {
            GlassCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                HelpContent.faqs.forEachIndexed { index, faq ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .background(
                                        GlassPalette.Warning.copy(alpha = 0.16f),
                                        CircleShape,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "${index + 1}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = GlassPalette.WarningText,
                                )
                            }
                            Text(
                                text = faq.question,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = GlassPalette.Ink,
                            )
                        }
                        Text(
                            text = faq.answer,
                            modifier = Modifier.padding(start = 28.dp),
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = GlassPalette.SecondaryText,
                        )
                    }
                    if (index != HelpContent.faqs.lastIndex) {
                        GlassRowDivider()
                    }
                }
            }
        }

        item(key = "help-footer") {
            Text(
                text = "本应用不上传、不保存任何通知内容；如有异常，先到「权限」页确认状态。",
                modifier = Modifier.padding(horizontal = 4.dp),
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = GlassPalette.SecondaryText,
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        color = GlassPalette.Ink,
    )
}

@Composable
private fun StepRow(index: Int, step: HelpStep) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .background(GlassPalette.Primary.copy(alpha = 0.12f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "$index",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = GlassPalette.Primary,
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = step.title,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = GlassPalette.Ink,
            )
            Text(
                text = step.detail,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = GlassPalette.SecondaryText,
            )
        }
    }
}

@Composable
private fun BulletRow(text: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .padding(top = 7.dp)
                .size(5.dp)
                .background(GlassPalette.Primary, CircleShape),
        )
        Text(
            text = text,
            modifier = Modifier.weight(1f),
            fontSize = 13.sp,
            lineHeight = 19.sp,
            color = GlassPalette.Ink.copy(alpha = 0.86f),
        )
    }
}
