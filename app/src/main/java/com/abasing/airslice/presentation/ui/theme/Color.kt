package com.abasing.airslice.presentation.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Apple-style OLED palette — mirrors the guest web client
val OledBlack = Color(0xFF000000)
val Surface1 = Color(0xFF1C1C1E)
val Surface2 = Color(0xFF2C2C2E)
val Surface3 = Color(0xFF3A3A3C)
val DeepInk = Color(0xFF121214)
val Hairline = Color(0x17FFFFFF)
val HairlineStrong = Color(0x29FFFFFF)

val IosBlue = Color(0xFF0A84FF)
val IosBlueDeep = Color(0xFF0071E3)
val IosGreen = Color(0xFF30D158)
val IosAmber = Color(0xFFFF9F0A)
val IosRed = Color(0xFFFF453A)

val TextPrimary = Color(0xFFFFFFFF)
val TextSecondary = Color(0xFF8E8E93)
val TextTertiary = Color(0xFF636366)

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
    iosGreen = IosGreen,
    iosAmber = IosAmber,
    iosRed = IosRed,
)

// iOS system light: grouped background, white inset cards, near-black ink.
val LightAppPalette = AppPalette(
    canvas = Color(0xFFF2F2F7),
    deepInk = Color(0xFFEFEFF4),
    surface1 = Color(0xFFFFFFFF),
    surface2 = Color(0xFFF2F2F7),
    surface3 = Color(0xFFE5E5EA),
    hairline = Color(0x17000000),
    hairlineStrong = Color(0x29000000),
    textPrimary = Color(0xFF1C1C1E),
    textSecondary = Color(0xFF6C6C70),
    textTertiary = Color(0xFF8E8E93),
    iosBlue = Color(0xFF007AFF),
    iosBlueDeep = Color(0xFF0062CC),
    iosGreen = Color(0xFF34C759),
    iosAmber = Color(0xFFFF9500),
    iosRed = Color(0xFFFF3B30),
)

val LocalAppPalette = staticCompositionLocalOf { DarkAppPalette }
