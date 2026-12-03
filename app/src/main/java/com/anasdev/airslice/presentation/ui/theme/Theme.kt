package com.anasdev.airslice.presentation.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * AirSlice visual identity: OLED black canvas, layered graphite surfaces and
 * iOS system accents. Dynamic color is intentionally disabled so the app looks
 * the same on every device — matching the guest web client.
 */
private val DarkColorScheme = darkColorScheme(
    primary = IosBlue,
    onPrimary = TextPrimary,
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
    onError = TextPrimary,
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

private val LightColorScheme = DarkColorScheme

@Composable
fun AirSliceTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        typography = Typography,
        content = content
    )
}
