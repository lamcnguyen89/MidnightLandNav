package com.example.midnightlandnavigation.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Reuse the same foreground and background across Material roles so controls, dialogs, and
// both tabs switch together. Container roles that need emphasis use the opposite pair.
private fun highContrastColors(foreground: Color, background: Color) = lightColorScheme(
    primary = foreground,
    onPrimary = background,
    primaryContainer = foreground,
    onPrimaryContainer = background,
    inversePrimary = background,
    secondary = foreground,
    onSecondary = background,
    secondaryContainer = foreground,
    onSecondaryContainer = background,
    tertiary = foreground,
    onTertiary = background,
    tertiaryContainer = foreground,
    onTertiaryContainer = background,
    background = background,
    onBackground = foreground,
    surface = background,
    onSurface = foreground,
    surfaceVariant = background,
    onSurfaceVariant = foreground,
    surfaceTint = Color.Transparent,
    inverseSurface = foreground,
    inverseOnSurface = background,
    error = foreground,
    onError = background,
    errorContainer = foreground,
    onErrorContainer = background,
    outline = foreground,
    outlineVariant = foreground,
    scrim = Color.Black,
    surfaceBright = background,
    surfaceDim = background,
    surfaceContainer = background,
    surfaceContainerHigh = background,
    surfaceContainerHighest = background,
    surfaceContainerLow = background,
    surfaceContainerLowest = background,
)

private val WhiteBackground = highContrastColors(Color.Black, Color.White)
private val BlackBackground = highContrastColors(Color.White, Color.Black)

@Composable
fun MidnightLandNavigationTheme(invertColors: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (invertColors) BlackBackground else WhiteBackground,
        typography = Typography,
        content = content,
    )
}
