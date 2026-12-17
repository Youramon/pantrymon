package com.youramon.pantrymon.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/**
 * Builds a complete color scheme from one hue. Every role has a fixed luminance, modelled on the original
 * green theme, so text stays equally readable whether the hue is a bright yellow or a dark blue.
 *
 * @param vividness 0 is gray, 1 the strength of the original green.
 */
internal fun generatedColorScheme(hue: Float, vividness: Float, dark: Boolean): ColorScheme {
    fun tone(saturation: Float, luminance: Float) = colorWithLuminance(hue, (saturation * vividness).coerceAtMost(1f), luminance)
    return if (dark) {
        darkColorScheme(
            primary = tone(0.55f, 0.53f),
            onPrimary = tone(0.75f, 0.018f),
            primaryContainer = tone(0.60f, 0.06f),
            onPrimaryContainer = tone(0.55f, 0.82f),
            inversePrimary = tone(0.60f, 0.115f),
            secondary = tone(0.27f, 0.50f),
            onSecondary = tone(0.35f, 0.017f),
            secondaryContainer = tone(0.23f, 0.042f),
            onSecondaryContainer = tone(0.27f, 0.80f),
            tertiary = PantryColors.AmberAccentDark,
            onTertiary = Color(0xFF2D1900),
            background = tone(0.13f, 0.0073f),
            onBackground = tone(0.14f, 0.83f),
            surface = tone(0.13f, 0.012f),
            onSurface = tone(0.14f, 0.83f),
            surfaceVariant = tone(0.13f, 0.024f),
            onSurfaceVariant = tone(0.11f, 0.53f),
            surfaceTint = tone(0.55f, 0.53f),
            inverseSurface = tone(0.14f, 0.83f),
            inverseOnSurface = tone(0.13f, 0.024f),
            outline = tone(0.08f, 0.25f),
            outlineVariant = tone(0.10f, 0.06f),
            surfaceDim = tone(0.13f, 0.0073f),
            surfaceBright = tone(0.13f, 0.04f),
            surfaceContainerLowest = tone(0.13f, 0.005f),
            surfaceContainerLow = tone(0.13f, 0.011f),
            surfaceContainer = tone(0.13f, 0.014f),
            surfaceContainerHigh = tone(0.13f, 0.021f),
            surfaceContainerHighest = tone(0.13f, 0.031f)
        )
    } else {
        lightColorScheme(
            primary = tone(0.60f, 0.15f),
            onPrimary = Color.White,
            primaryContainer = tone(0.55f, 0.82f),
            onPrimaryContainer = tone(0.67f, 0.027f),
            inversePrimary = tone(0.55f, 0.53f),
            secondary = tone(0.18f, 0.13f),
            onSecondary = Color.White,
            secondaryContainer = tone(0.27f, 0.80f),
            onSecondaryContainer = tone(0.31f, 0.022f),
            tertiary = PantryColors.AmberAccent,
            onTertiary = Color.White,
            background = tone(0.15f, 0.94f),
            onBackground = tone(0.15f, 0.0095f),
            surface = Color.White,
            onSurface = tone(0.15f, 0.0095f),
            surfaceVariant = tone(0.17f, 0.86f),
            onSurfaceVariant = tone(0.10f, 0.08f),
            surfaceTint = tone(0.60f, 0.15f),
            inverseSurface = tone(0.10f, 0.03f),
            inverseOnSurface = tone(0.15f, 0.88f),
            outline = tone(0.08f, 0.18f),
            outlineVariant = tone(0.14f, 0.58f),
            surfaceDim = tone(0.15f, 0.74f),
            surfaceBright = tone(0.15f, 0.95f),
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = tone(0.22f, 0.92f),
            surfaceContainer = tone(0.22f, 0.88f),
            surfaceContainerHigh = tone(0.20f, 0.84f),
            surfaceContainerHighest = tone(0.18f, 0.80f)
        )
    }
}

/** Luminance rises steadily with HSL lightness, so halving the interval finds the matching color. */
private fun colorWithLuminance(hue: Float, saturation: Float, luminance: Float): Color {
    var low = 0f
    var high = 1f
    repeat(14) {
        val mid = (low + high) / 2
        if (Color.hsl(hue, saturation, mid).luminance() < luminance) low = mid else high = mid
    }
    return Color.hsl(hue, saturation, (low + high) / 2)
}
