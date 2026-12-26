package com.zhangbin1027.earphoneannouncer.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhangbin1027.earphoneannouncer.R

/** Shared 26dp card corner for every glass surface. */
val GlassCardShape = RoundedCornerShape(26.dp)

/**
 * Monochrome mist-white canvas: pearl-white vertical wash plus two very soft neutral glows.
 * No multi-colour gradient; the deep-teal accent lives only in controls and text.
 */
@Composable
fun GlassBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        GlassPalette.Pearl,
                        GlassPalette.PearlMist,
                        GlassPalette.Pearl,
                    ),
                ),
            ),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(300.dp)
                .background(
                    Brush.radialGradient(
                        colors = listOf(Color(0xCCFFFFFF), Color.Transparent),
                    ),
                    CircleShape,
                ),
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .size(340.dp)
                .background(
                    Brush.radialGradient(
                        colors = listOf(Color(0x80E1EAE6), Color.Transparent),
                    ),
                    CircleShape,
                ),
        )
        content()
    }
}

/** Frosted card: translucent white + 1dp white stroke + soft teal-tinted shadow, 26dp corners. */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    fill: Color = GlassPalette.GlassFill,
    stroke: Color = GlassPalette.GlassStroke,
    strokeWidth: Dp = 1.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val surface = modifier
        .shadow(
            elevation = 12.dp,
            shape = GlassCardShape,
            clip = false,
            ambientColor = Color(0x140E6B62),
            spotColor = Color(0x1F0E6B62),
        )
        .clip(GlassCardShape)
        .background(fill)
        .border(strokeWidth, stroke, GlassCardShape)
    if (onClick != null) {
        Column(
            modifier = surface
                .clickable(onClickLabel = onClickLabel, role = Role.Button, onClick = onClick)
                .padding(contentPadding),
            content = content,
        )
    } else {
        Column(
            modifier = surface.padding(contentPadding),
            content = content,
        )
    }
}

@Composable
fun GlassRowDivider(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(GlassPalette.GlassDivider),
    )
}

/** Fully rounded translucent tag. */
@Composable
fun GlassTag(
    text: String,
    modifier: Modifier = Modifier,
    container: Color = GlassPalette.Primary.copy(alpha = 0.10f),
    contentColor: Color = GlassPalette.Primary,
) {
    Box(
        modifier = modifier
            .background(container, CircleShape)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text = text,
            color = contentColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** Circular frosted back button shared by every secondary page. */
@Composable
fun GlassBackButton(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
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
}

/** Fully rounded deep-teal primary action button. */
@Composable
fun GlassPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    val alpha = if (enabled) 1f else 0.45f
    Row(
        modifier = modifier
            .shadow(
                elevation = 8.dp,
                shape = CircleShape,
                clip = false,
                ambientColor = GlassPalette.Primary.copy(alpha = 0.35f * alpha),
                spotColor = GlassPalette.Primary.copy(alpha = 0.35f * alpha),
            )
            .clip(CircleShape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        GlassPalette.PrimaryBright.copy(alpha = alpha),
                        GlassPalette.Primary.copy(alpha = alpha),
                    ),
                ),
            )
            .clickable(
                enabled = enabled,
                onClickLabel = text,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 18.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (leadingIcon != null) leadingIcon()
        Text(
            text = text,
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** Solid black pill button used for the home "试听一句" action. */
@Composable
fun GlassInkButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    val alpha = if (enabled) 1f else 0.40f
    Row(
        modifier = modifier
            .shadow(
                elevation = 8.dp,
                shape = CircleShape,
                clip = false,
                ambientColor = Color(0x33101614),
                spotColor = Color(0x33101614),
            )
            .clip(CircleShape)
            .background(GlassPalette.BlackButton.copy(alpha = alpha))
            .clickable(
                enabled = enabled,
                onClickLabel = text,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 22.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (leadingIcon != null) leadingIcon()
        Text(
            text = text,
            color = Color.White.copy(alpha = alpha),
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** Translucent secondary pill button used beside [GlassPrimaryButton]. */
@Composable
fun GlassSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val alpha = if (enabled) 1f else 0.45f
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.80f))
            .border(1.dp, GlassPalette.Primary.copy(alpha = 0.22f), CircleShape)
            .clickable(
                enabled = enabled,
                onClickLabel = text,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 18.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = GlassPalette.Primary.copy(alpha = alpha),
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** Pill segmented control; selectedIndex == null means the options differ (mixed). */
@Composable
fun GlassSegmentedControl(
    options: List<String>,
    selectedIndex: Int?,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.58f))
            .border(1.dp, GlassPalette.GlassStroke, CircleShape)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEachIndexed { index, option ->
            val selected = index == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(CircleShape)
                    .background(
                        if (selected && enabled) {
                            Brush.linearGradient(
                                listOf(GlassPalette.PrimaryBright, GlassPalette.Primary),
                            )
                        } else {
                            Brush.linearGradient(listOf(Color.Transparent, Color.Transparent))
                        },
                    )
                    .selectable(
                        selected = selected,
                        enabled = enabled,
                        role = Role.Tab,
                        onClick = { onSelect(index) },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = option,
                    color = when {
                        selected && enabled -> Color.White
                        enabled -> GlassPalette.Ink
                        else -> GlassPalette.SecondaryText.copy(alpha = 0.55f)
                    },
                    fontSize = 13.sp,
                    fontWeight = if (selected && enabled) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
fun glassSwitchColors(): SwitchColors = SwitchDefaults.colors(
    checkedThumbColor = Color.White,
    checkedTrackColor = GlassPalette.SwitchOn,
    checkedBorderColor = Color.Transparent,
    checkedIconColor = Color.Transparent,
    uncheckedThumbColor = Color.White,
    uncheckedTrackColor = GlassPalette.TrackOff,
    uncheckedBorderColor = Color.Transparent,
    uncheckedIconColor = Color.Transparent,
)

@Composable
fun glassSliderColors(): SliderColors = SliderDefaults.colors(
    thumbColor = GlassPalette.Primary,
    activeTrackColor = GlassPalette.Primary,
    inactiveTrackColor = GlassPalette.SliderTrack,
    activeTickColor = Color.Transparent,
    inactiveTickColor = Color.Transparent,
)
