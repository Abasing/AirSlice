package com.abasing.airslice.presentation.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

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
 * The full token set the screens paint with. The dark instance is the classic
 * OLED identity; the light instance mirrors the iOS light palette so the
 * dark/light setting in the app actually restyles every surface and text.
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
)

// High-contrast light alternative from the 2026 spec: #F5F6F8 canvas, white
// inset cards, slate ink, saturated #2563EB accent.
val LightAppPalette = AppPalette(
    canvas = Color(0xFFF5F6F8),
    deepInk = Color(0xFFF0F2F5),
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
)

val LocalAppPalette = staticCompositionLocalOf { DarkAppPalette }

