package com.zhangbin1027.earphoneannouncer.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Light liquid-glass palette: soft blue/indigo/pink gradient with white glass cards. */
object GlassPalette {
    val Primary = Color(0xFF0A84FF)
    val PrimaryBright = Color(0xFF4FA8FF)
    val SwitchOn = Color(0xFF34C759)
    val SuccessText = Color(0xFF15803D)
    val SuccessIcon = Color(0xFF16A34A)
    val Ink = Color(0xFF111827)
    val SecondaryText = Color(0xFF64748B)
    val Warning = Color(0xFFFF9500)
    val WarningText = Color(0xFFC2410C)
    val WarningIcon = Color(0xFFEA580C)
    val Danger = Color(0xFFDC2626)

    val GradientBlue = Color(0xFFDBEAFE)
    val GradientIndigo = Color(0xFFE0E7FF)
    val GradientPink = Color(0xFFFCE7F3)

    /** Glass surfaces: white 55-65% opacity + 1dp white stroke. */
    val GlassFill = Color.White.copy(alpha = 0.60f)
    val GlassFillStrong = Color.White.copy(alpha = 0.66f)
    val GlassStroke = Color.White.copy(alpha = 0.88f)
    val GlassDivider = Color.White.copy(alpha = 0.72f)
    val TrackOff = Color(0xFFDCE3EE)
    val SliderTrack = Color(0xFFD6E4FF)
}

private val AppColorScheme = lightColorScheme(
    primary = GlassPalette.Primary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCEBFF),
    onPrimaryContainer = GlassPalette.Ink,
    secondary = GlassPalette.Primary,
    onSecondary = Color.White,
    background = Color(0xFFEEF3FF),
    onBackground = GlassPalette.Ink,
    surface = Color.White,
    onSurface = GlassPalette.Ink,
    surfaceVariant = Color(0xFFE8EEFF),
    onSurfaceVariant = GlassPalette.SecondaryText,
    outline = Color(0xFFCBD5E1),
    error = GlassPalette.Danger,
    onError = Color.White,
)

@Composable
fun EarphoneAnnouncerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AppColorScheme,
        typography = Typography(),
        content = content,
    )
}
