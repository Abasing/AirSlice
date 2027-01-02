package com.abasing.airslice.presentation.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/**
 * AirSlice visual identity: OLED black canvas, layered graphite surfaces and
 * iOS system accents in dark mode, the iOS grouped-light palette in light
 * mode. Dynamic color is intentionally disabled so the app looks the same on
 * every device — matching the guest web client.
 */
private val DarkColorScheme = darkColorScheme(
    primary = IosBlue,
    onPrimary = Color.White,
    primaryContainer = Surface3,
    onPrimaryContainer = TextPrimary,
    secondary = IosGreen,
    onSecondary = Color.Black,
    secondaryContainer = Surface2,
    onSecondaryContainer = TextPrimary,
    tertiary = IosAmber,
    onTertiary = Color.Black,
    tertiaryContainer = Surface2,
    onTertiaryContainer = TextPrimary,
    error = IosRed,
    onError = Color(0xFF140404),
    background = OledBlack,
    onBackground = TextPrimary,
    surface = Surface1,
    onSurface = TextPrimary,
    surfaceVariant = Surface2,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = OledBlack,
    surfaceContainerLow = DeepInk,
    surfaceContainer = Surface1,
    surfaceContainerHigh = Surface2,
    surfaceContainerHighest = Surface3,
    surfaceTint = Surface2,
    inverseSurface = TextPrimary,
    inverseOnSurface = OledBlack,
    outline = TextTertiary,
    outlineVariant = HairlineStrong,
    scrim = Color.Black
)

private val LightColorScheme = lightColorScheme(
    primary = LightAppPalette.iosBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E9FF),
    onPrimaryContainer = Color(0xFF0A3A66),
    secondary = LightAppPalette.iosGreen,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDDF3E2),
    onSecondaryContainer = Color(0xFF0B3B1B),
    tertiary = LightAppPalette.iosAmber,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFE9C7),
    onTertiaryContainer = Color(0xFF5A3E00),
    error = LightAppPalette.iosRed,
    onError = Color.White,
    background = LightAppPalette.canvas,
    onBackground = LightAppPalette.textPrimary,
    surface = LightAppPalette.surface1,
    onSurface = LightAppPalette.textPrimary,
    surfaceVariant = LightAppPalette.surface2,
    onSurfaceVariant = LightAppPalette.textSecondary,
    surfaceContainerLowest = Color(0xFFE8E8ED),
    surfaceContainerLow = LightAppPalette.deepInk,
    surfaceContainer = LightAppPalette.surface1,
    surfaceContainerHigh = LightAppPalette.surface2,
    surfaceContainerHighest = LightAppPalette.surface3,
    surfaceTint = LightAppPalette.surface1,
    inverseSurface = LightAppPalette.textPrimary,
    inverseOnSurface = Color.White,
    outline = LightAppPalette.textTertiary,
    outlineVariant = LightAppPalette.hairlineStrong,
    scrim = Color.Black
)

/**
 * Continuous theme state: t = 0 is the full light identity, t = 1 the full
 * dark one, anything between is a live per-channel blend. MainActivity
 * animates t with animateFloatAsState, so theme changes glide instead of
 * snapping — and a theme pick that does not change the effective mode
 * (Light → System while the system is light) leaves the animation target
 * untouched, so nothing re-animates at all. That is the fix for the phantom
 * "app refreshes even though the theme stayed the same" report.
 */
@Immutable
data class AirSliceThemeState(
    val palette: AppPalette,
    val colorScheme: ColorScheme
)

fun airSliceThemeState(t: Float): AirSliceThemeState = AirSliceThemeState(
    palette = lerpAppPalette(LightAppPalette, DarkAppPalette, t),
    colorScheme = lerpColorScheme(LightColorScheme, DarkColorScheme, t)
)

/** Field-by-field lerp between the two Material schemes. */
private fun lerpColorScheme(from: ColorScheme, to: ColorScheme, t: Float): ColorScheme {
    fun mix(a: Color, b: Color) = lerp(a, b, t)
    return from.copy(
        primary = mix(from.primary, to.primary),
        onPrimary = mix(from.onPrimary, to.onPrimary),
        primaryContainer = mix(from.primaryContainer, to.primaryContainer),
        onPrimaryContainer = mix(from.onPrimaryContainer, to.onPrimaryContainer),
        secondary = mix(from.secondary, to.secondary),
        onSecondary = mix(from.onSecondary, to.onSecondary),
        secondaryContainer = mix(from.secondaryContainer, to.secondaryContainer),
        onSecondaryContainer = mix(from.onSecondaryContainer, to.onSecondaryContainer),
        tertiary = mix(from.tertiary, to.tertiary),
        onTertiary = mix(from.onTertiary, to.onTertiary),
        tertiaryContainer = mix(from.tertiaryContainer, to.tertiaryContainer),
        onTertiaryContainer = mix(from.onTertiaryContainer, to.onTertiaryContainer),
        error = mix(from.error, to.error),
        onError = mix(from.onError, to.onError),
        background = mix(from.background, to.background),
        onBackground = mix(from.onBackground, to.onBackground),
        surface = mix(from.surface, to.surface),
        onSurface = mix(from.onSurface, to.onSurface),
        surfaceVariant = mix(from.surfaceVariant, to.surfaceVariant),
        onSurfaceVariant = mix(from.onSurfaceVariant, to.onSurfaceVariant),
        surfaceContainerLowest = mix(from.surfaceContainerLowest, to.surfaceContainerLowest),
        surfaceContainerLow = mix(from.surfaceContainerLow, to.surfaceContainerLow),
        surfaceContainer = mix(from.surfaceContainer, to.surfaceContainer),
        surfaceContainerHigh = mix(from.surfaceContainerHigh, to.surfaceContainerHigh),
        surfaceContainerHighest = mix(from.surfaceContainerHighest, to.surfaceContainerHighest),
        surfaceTint = mix(from.surfaceTint, to.surfaceTint),
        inverseSurface = mix(from.inverseSurface, to.inverseSurface),
        inverseOnSurface = mix(from.inverseOnSurface, to.inverseOnSurface),
        outline = mix(from.outline, to.outline),
        outlineVariant = mix(from.outlineVariant, to.outlineVariant),
        scrim = mix(from.scrim, to.scrim)
    )
}

@Composable
fun AirSliceTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    themeState: AirSliceThemeState = airSliceThemeState(if (darkTheme) 1f else 0f),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = themeState.colorScheme,
        typography = Typography,
        content = {
            CompositionLocalProvider(
                LocalAppPalette provides themeState.palette
            ) {
                content()
            }
        }
    )
}

/**
 * Theme-aware lookups for the tokens screens reference by name. Each getter
 * reads the palette the active theme provided, so a screen written against
 * the dark OLED names restyles itself for free when the user picks light.
 */
object AppColors {
    /** The window canvas itself — dark OLED in dark mode, iOS grouped grey in light. */
    val canvas: Color @Composable get() = LocalAppPalette.current.canvas
    val OledBlack: Color @Composable get() = LocalAppPalette.current.canvas
    val DeepInk: Color @Composable get() = LocalAppPalette.current.deepInk
    val Surface1: Color @Composable get() = LocalAppPalette.current.surface1
    val Surface2: Color @Composable get() = LocalAppPalette.current.surface2
    val Surface3: Color @Composable get() = LocalAppPalette.current.surface3
    val Hairline: Color @Composable get() = LocalAppPalette.current.hairline
    val HairlineStrong: Color @Composable get() = LocalAppPalette.current.hairlineStrong
    val TextPrimary: Color @Composable get() = LocalAppPalette.current.textPrimary
    val TextSecondary: Color @Composable get() = LocalAppPalette.current.textSecondary
    val TextTertiary: Color @Composable get() = LocalAppPalette.current.textTertiary
    val IosBlue: Color @Composable get() = LocalAppPalette.current.iosBlue
    val IosBlueDeep: Color @Composable get() = LocalAppPalette.current.iosBlueDeep
    val AccentText: Color @Composable get() = LocalAppPalette.current.accentText
    val IosGreen: Color @Composable get() = LocalAppPalette.current.iosGreen
    val IosAmber: Color @Composable get() = LocalAppPalette.current.iosAmber
    val IosRed: Color @Composable get() = LocalAppPalette.current.iosRed
    val AccentPurple: Color @Composable get() = LocalAppPalette.current.accentPurple
    val AccentTeal: Color @Composable get() = LocalAppPalette.current.accentTeal
    val TintBlue: Color @Composable get() = LocalAppPalette.current.tintBlue
    val TintGreen: Color @Composable get() = LocalAppPalette.current.tintGreen
    val TintAmber: Color @Composable get() = LocalAppPalette.current.tintAmber
    val TintRed: Color @Composable get() = LocalAppPalette.current.tintRed
    val TintPurple: Color @Composable get() = LocalAppPalette.current.tintPurple
    val TintTeal: Color @Composable get() = LocalAppPalette.current.tintTeal
}
