package com.abasing.airslice.presentation.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

// AirSlice 2026 OLED palette — true #000000 canvas so OLED pixels stay off,
// deep #0A0B0E / #12141A / #1A1D24 layered surfaces with crisp 1px hairlines.
val OledBlack = Color(0xFF000000)
val Surface1 = Color(0xFF0A0B0E)
val Surface2 = Color(0xFF12141A)
val Surface3 = Color(0xFF1A1D24)
val DeepInk = Color(0xFF08090C)
val Hairline = Color(0x14FFFFFF)
val HairlineStrong = Color(0x26FFFFFF)

val IosBlue = Color(0xFF3B82F6)
val IosBlueDeep = Color(0xFF2563EB)
val AccentText = Color(0xFF60A5FA)
val IosGreen = Color(0xFF34D399)
val IosAmber = Color(0xFFFBBF24)
val IosRed = Color(0xFFF87171)

val TextPrimary = Color(0xFFF5F6F8)
val TextSecondary = Color(0xFF9CA3AF)
val TextTertiary = Color(0xFF6B7280)

// Legacy names kept for references in older code paths
val Purple80 = IosBlue
val PurpleGrey80 = Surface2
val Pink80 = IosAmber

val Purple40 = IosBlueDeep
val PurpleGrey40 = Surface3
val Pink40 = IosAmber

/**
 * The full token set the screens paint with. Each mode carries its own accent
 * set AND its own tint fills — the translucent washes that sit behind icons,
 * chips and badges. The light instance is deliberately colorful (iOS-settings
 * style tinted icons on grouped white cards); the dark instance mirrors the
 * OLED identity with the same hue structure so both modes feel like one app.
 */
@Immutable
data class AppPalette(
    val canvas: Color,
    val deepInk: Color,
    val surface1: Color,
    val surface2: Color,
    val surface3: Color,
    val hairline: Color,
    val hairlineStrong: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val iosBlue: Color,
    val iosBlueDeep: Color,
    val accentText: Color,
    val iosGreen: Color,
    val iosAmber: Color,
    val iosRed: Color,
    // Extended accent set — the "where are the colors" hues.
    val accentPurple: Color = iosBlue,
    val accentTeal: Color = iosGreen,
    // Translucent washes behind icons/chips/badges. Alpha stays mode-specific:
    // light mode needs a stronger wash to read on white, dark mode sits on ink.
    val tintBlue: Color = iosBlue.copy(alpha = 0.14f),
    val tintGreen: Color = iosGreen.copy(alpha = 0.14f),
    val tintAmber: Color = iosAmber.copy(alpha = 0.14f),
    val tintRed: Color = iosRed.copy(alpha = 0.14f),
    val tintPurple: Color = accentPurple.copy(alpha = 0.14f),
    val tintTeal: Color = accentTeal.copy(alpha = 0.14f),
    // Power/hero button fills.
    val powerOnGradient: List<Color> = listOf(iosGreen, iosBlue),
    val powerOffGradient: List<Color> = listOf(iosBlue, iosBlueDeep),
)

val DarkAppPalette = AppPalette(
    canvas = OledBlack,
    deepInk = DeepInk,
    surface1 = Surface1,
    surface2 = Surface2,
    surface3 = Surface3,
    hairline = Hairline,
    hairlineStrong = HairlineStrong,
    textPrimary = TextPrimary,
    textSecondary = TextSecondary,
    textTertiary = TextTertiary,
    iosBlue = IosBlue,
    iosBlueDeep = IosBlueDeep,
    accentText = AccentText,
    iosGreen = IosGreen,
    iosAmber = IosAmber,
    iosRed = IosRed,
    accentPurple = Color(0xFFA78BFA),
    accentTeal = Color(0xFF2DD4BF),
    // The dock's power gradients are brand constants, NOT theme variants —
    // the Start tile must look identical in light and dark mode.
    powerOnGradient = listOf(Color(0xFF34C759), Color(0xFF16A34A)),
    powerOffGradient = listOf(Color(0xFF3B82F6), Color(0xFF2563EB)),
)

// High-contrast, colorful light palette: #F2F4F8 canvas, white inset cards,
// slate ink, saturated accents and iOS-style tinted washes behind every icon
// and chip so light mode reads as designed rather than "plain white".
val LightAppPalette = AppPalette(
    canvas = Color(0xFFF2F4F8),
    deepInk = Color(0xFFEAECEF),
    surface1 = Color(0xFFFFFFFF),
    surface2 = Color(0xFFF0F2F5),
    surface3 = Color(0xFFE6E9EF),
    hairline = Color(0x140F172A),
    hairlineStrong = Color(0x240F172A),
    textPrimary = Color(0xFF0F172A),
    textSecondary = Color(0xFF525B6C),
    textTertiary = Color(0xFF8A93A2),
    iosBlue = Color(0xFF2563EB),
    iosBlueDeep = Color(0xFF1D4ED8),
    accentText = Color(0xFF2563EB),
    iosGreen = Color(0xFF16A34A),
    iosAmber = Color(0xFFD97706),
    iosRed = Color(0xFFDC2626),
    accentPurple = Color(0xFF7C3AED),
    accentTeal = Color(0xFF0D9488),
    tintBlue = Color(0xFF2563EB).copy(alpha = 0.10f),
    tintGreen = Color(0xFF16A34A).copy(alpha = 0.11f),
    tintAmber = Color(0xFFD97706).copy(alpha = 0.12f),
    tintRed = Color(0xFFDC2626).copy(alpha = 0.10f),
    tintPurple = Color(0xFF7C3AED).copy(alpha = 0.10f),
    tintTeal = Color(0xFF0D9488).copy(alpha = 0.11f),
    powerOnGradient = listOf(Color(0xFF34C759), Color(0xFF16A34A)),
    powerOffGradient = listOf(Color(0xFF3B82F6), Color(0xFF2563EB)),
)

val LocalAppPalette = staticCompositionLocalOf { DarkAppPalette }

/**
 * Per-channel interpolation between the light and dark palettes, driven by the
 * theme-shift fraction t (0 = full light, 1 = full dark). This is what makes
 * theme changes glide instead of snapping — every AppColors-painted surface
 * dissolves through the in-between tones.
 */
fun lerpAppPalette(from: AppPalette, to: AppPalette, t: Float): AppPalette {
    fun mix(a: Color, b: Color) = lerp(a, b, t)
    fun mixList(a: List<Color>, b: List<Color>) = a.zip(b) { x, y -> lerp(x, y, t) }
    return AppPalette(
        canvas = mix(from.canvas, to.canvas),
        deepInk = mix(from.deepInk, to.deepInk),
        surface1 = mix(from.surface1, to.surface1),
        surface2 = mix(from.surface2, to.surface2),
        surface3 = mix(from.surface3, to.surface3),
        hairline = mix(from.hairline, to.hairline),
        hairlineStrong = mix(from.hairlineStrong, to.hairlineStrong),
        textPrimary = mix(from.textPrimary, to.textPrimary),
        textSecondary = mix(from.textSecondary, to.textSecondary),
        textTertiary = mix(from.textTertiary, to.textTertiary),
        iosBlue = mix(from.iosBlue, to.iosBlue),
        iosBlueDeep = mix(from.iosBlueDeep, to.iosBlueDeep),
        accentText = mix(from.accentText, to.accentText),
        iosGreen = mix(from.iosGreen, to.iosGreen),
        iosAmber = mix(from.iosAmber, to.iosAmber),
        iosRed = mix(from.iosRed, to.iosRed),
        accentPurple = mix(from.accentPurple, to.accentPurple),
        accentTeal = mix(from.accentTeal, to.accentTeal),
        tintBlue = mix(from.tintBlue, to.tintBlue),
        tintGreen = mix(from.tintGreen, to.tintGreen),
        tintAmber = mix(from.tintAmber, to.tintAmber),
        tintRed = mix(from.tintRed, to.tintRed),
        tintPurple = mix(from.tintPurple, to.tintPurple),
        tintTeal = mix(from.tintTeal, to.tintTeal),
        powerOnGradient = mixList(from.powerOnGradient, to.powerOnGradient),
        powerOffGradient = mixList(from.powerOffGradient, to.powerOffGradient),
    )
}
