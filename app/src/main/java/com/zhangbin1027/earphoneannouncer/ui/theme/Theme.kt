package com.zhangbin1027.earphoneannouncer.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * UI-1 palette: monochrome mist-white glass on a pearl-white canvas with a single deep-teal
 * accent (#0E6B62). Light, high-contrast text; no multi-colour gradient.
 */
object GlassPalette {
    /** Deep teal accent: the only accent colour in the app. */
    val Primary = Color(0xFF0E6B62)
    val PrimaryBright = Color(0xFF2A8C81)
    val PrimarySoft = Color(0xFFE2EFEC)
    val SwitchOn = Color(0xFF0E6B62)
    val SuccessText = Color(0xFF0E6B62)
    val SuccessIcon = Color(0xFF0E6B62)

    /** Near-black ink for primary text and the black "试听一句" action. */
    val Ink = Color(0xFF12201E)
    val SecondaryText = Color(0xFF5D6C68)

    /** Warm amber kept only for missing-permission / warning states. */
    val Warning = Color(0xFFB45309)
    val WarningText = Color(0xFF8F4708)
    val WarningIcon = Color(0xFFB45309)
    val Danger = Color(0xFFB3261E)

    /** Pearl-white canvas and mist tints. */
    val Pearl = Color(0xFFF8F6F1)
    val PearlMist = Color(0xFFF1F3F0)
    val Mist = Color(0xFFE7EDEA)
    val MistDeep = Color(0xFFDCE5E1)

    /** Glass surfaces: white 62-78% opacity + 1dp white stroke. */
    val GlassFill = Color.White.copy(alpha = 0.64f)
    val GlassFillStrong = Color.White.copy(alpha = 0.78f)
    val GlassStroke = Color.White.copy(alpha = 0.92f)
    val GlassDivider = Color(0x140E6B62)
    val TrackOff = Color(0xFFD8DFDC)
    val SliderTrack = Color(0xFFD5E2DF)

    /** Solid black pill used for the home "试听一句" action. */
    val BlackButton = Color(0xFF101614)
    val BlackButtonPressed = Color(0xFF1F2A27)
}

private val AppColorScheme = lightColorScheme(
    primary = GlassPalette.Primary,
    onPrimary = Color.White,
    primaryContainer = GlassPalette.PrimarySoft,
    onPrimaryContainer = GlassPalette.Ink,
    secondary = GlassPalette.Primary,
    onSecondary = Color.White,
    background = GlassPalette.Pearl,
    onBackground = GlassPalette.Ink,
    surface = Color.White,
    onSurface = GlassPalette.Ink,
    surfaceVariant = GlassPalette.PearlMist,
    onSurfaceVariant = GlassPalette.SecondaryText,
    outline = Color(0xFFC5D0CC),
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
