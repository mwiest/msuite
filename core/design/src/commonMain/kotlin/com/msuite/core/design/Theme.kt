@file:Suppress("MagicNumber") // a palette is its numbers

package com.msuite.core.design

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * The suite's Material 3 theme (Compose Multiplatform, so it stays portable to web, decision 0012).
 * Colours come from the logo: teal tones at hue 195 around #3D7A8F and #BDD4DB, and anthracite greys around #474747.
 * The surfaces are repeated as the window background in the Android shell's themes.xml.
 * [colors] replaces the palette, e.g. with the wallpaper's on Android 12+.
 */
@Composable
fun MsuiteTheme(dark: Boolean = isSystemInDarkTheme(), colors: ColorScheme? = null, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors ?: if (dark) DarkColors else LightColors, content = content)
}

private object Teal {
    val T10 = Color(0xFF0F1D22)
    val T20 = Color(0xFF1A343C)
    val T30 = Color(0xFF264C58)
    val Primary = Color(0xFF3D7A8F)
    val T80 = Color(0xFFA7CDD9)
    val Light = Color(0xFFBDD4DB)
    val T90 = Color(0xFFD2E5EC)
}

/** Greys with a faint teal, for outlines and variant surfaces. */
private object TealGrey {
    val T30 = Color(0xFF3C494D)
    val T50 = Color(0xFF667A81)
    val T60 = Color(0xFF80949B)
    val T80 = Color(0xFFBEC8CC)
    val T90 = Color(0xFFDEE4E5)
}

private object Anthracite {
    val T4 = Color(0xFF0F0F0F)
    val T6 = Color(0xFF141414)
    val T10 = Color(0xFF1C1C1C)
    val T12 = Color(0xFF202020)
    val T17 = Color(0xFF292929)
    val T20 = Color(0xFF303030)
    val T22 = Color(0xFF343434)
    val T24 = Color(0xFF393939)
    val Base = Color(0xFF474747)
    val T80 = Color(0xFFC6C6C6)
    val T87 = Color(0xFFD9D9D9)
    val T90 = Color(0xFFE2E2E2)
    val T92 = Color(0xFFE9E9E9)
    val T94 = Color(0xFFEEEEEE)
    val T96 = Color(0xFFF3F3F3)
    val T98 = Color(0xFFF9F9F9)
}

private val LightColors = lightColorScheme(
    primary = Teal.Primary,
    onPrimary = Color.White,
    primaryContainer = Teal.Light,
    onPrimaryContainer = Teal.T20,
    inversePrimary = Teal.T80,
    secondary = Anthracite.Base,
    onSecondary = Color.White,
    secondaryContainer = Anthracite.T90,
    onSecondaryContainer = Anthracite.T10,
    tertiary = Teal.T30,
    onTertiary = Color.White,
    tertiaryContainer = Teal.T90,
    onTertiaryContainer = Teal.T10,
    background = Anthracite.T98,
    onBackground = Anthracite.T10,
    surface = Anthracite.T98,
    onSurface = Anthracite.T10,
    surfaceVariant = TealGrey.T90,
    onSurfaceVariant = TealGrey.T30,
    surfaceTint = Teal.Primary,
    inverseSurface = Anthracite.T20,
    inverseOnSurface = Anthracite.T96,
    outline = TealGrey.T50,
    outlineVariant = TealGrey.T80,
    surfaceBright = Anthracite.T98,
    surfaceDim = Anthracite.T87,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Anthracite.T96,
    surfaceContainer = Anthracite.T94,
    surfaceContainerHigh = Anthracite.T92,
    surfaceContainerHighest = Anthracite.T90,
)

private val DarkColors = darkColorScheme(
    primary = Teal.T80,
    onPrimary = Teal.T20,
    primaryContainer = Teal.Primary,
    onPrimaryContainer = Color.White,
    inversePrimary = Teal.Primary,
    secondary = Anthracite.T80,
    onSecondary = Anthracite.T20,
    secondaryContainer = Anthracite.Base,
    onSecondaryContainer = Anthracite.T90,
    tertiary = Teal.Light,
    onTertiary = Teal.T20,
    tertiaryContainer = Teal.T30,
    onTertiaryContainer = Teal.T90,
    background = Anthracite.T6,
    onBackground = Anthracite.T90,
    surface = Anthracite.T6,
    onSurface = Anthracite.T90,
    surfaceVariant = TealGrey.T30,
    onSurfaceVariant = TealGrey.T80,
    surfaceTint = Teal.T80,
    inverseSurface = Anthracite.T90,
    inverseOnSurface = Anthracite.T20,
    outline = TealGrey.T60,
    outlineVariant = TealGrey.T30,
    surfaceBright = Anthracite.T24,
    surfaceDim = Anthracite.T6,
    surfaceContainerLowest = Anthracite.T4,
    surfaceContainerLow = Anthracite.T10,
    surfaceContainer = Anthracite.T12,
    surfaceContainerHigh = Anthracite.T17,
    surfaceContainerHighest = Anthracite.T22,
)
