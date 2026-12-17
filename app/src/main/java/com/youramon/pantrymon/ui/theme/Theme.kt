package com.youramon.pantrymon.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.youramon.pantrymon.model.ThemeColor
import com.youramon.pantrymon.model.ThemeMode
import com.youramon.pantrymon.model.ThemePalette

private val LightColors = lightColorScheme(
    primary = PantryColors.EmeraldPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD2F2E2),
    onPrimaryContainer = Color(0xFF0A3321),
    secondary = PantryColors.SageSecondary,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCEBE3),
    onSecondaryContainer = Color(0xFF172C22),
    tertiary = PantryColors.AmberAccent,
    onTertiary = Color.White,
    background = PantryColors.LightBackground,
    onBackground = Color(0xFF131A16),
    surface = PantryColors.LightSurface,
    onSurface = Color(0xFF131A16),
    surfaceVariant = PantryColors.LightSurfaceVariant,
    onSurfaceVariant = Color(0xFF435149)
)

private val DarkColors = darkColorScheme(
    primary = PantryColors.EmeraldPrimaryDark,
    onPrimary = Color(0xFF052919),
    primaryContainer = Color(0xFF124D34),
    onPrimaryContainer = Color(0xFFD2F2E2),
    secondary = PantryColors.SageSecondaryDark,
    onSecondary = Color(0xFF12261C),
    secondaryContainer = Color(0xFF273E33),
    onSecondaryContainer = Color(0xFFDCEBE3),
    tertiary = PantryColors.AmberAccentDark,
    onTertiary = Color(0xFF2D1900),
    background = PantryColors.DarkBackground,
    onBackground = Color(0xFFE7EDE9),
    surface = PantryColors.DarkSurface,
    onSurface = Color(0xFFE7EDE9),
    surfaceVariant = PantryColors.DarkSurfaceVariant,
    onSurfaceVariant = Color(0xFFB5C4BA)
)

private const val GREEN_HUE = 155f

val dynamicColorsAvailable: Boolean
    get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

@Composable
fun themeColorScheme(color: ThemeColor, dark: Boolean): ColorScheme {
    if (color.palette == ThemePalette.DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val context = LocalContext.current
        // The system uses one color for background and surface, which would make the cards invisible.
        return if (dark) {
            dynamicDarkColorScheme(context).let { it.copy(surface = it.surfaceContainerLow) }
        } else {
            dynamicLightColorScheme(context).let {
                it.copy(background = it.surfaceContainerLow, surface = it.surfaceContainerLowest)
            }
        }
    }
    return remember(color, dark) {
        when (color.palette) {
            ThemePalette.TEAL -> generatedColorScheme(187f, 1.2f, dark)
            ThemePalette.BLUE -> generatedColorScheme(215f, 1.2f, dark)
            ThemePalette.PURPLE -> generatedColorScheme(268f, 0.9f, dark)
            ThemePalette.PINK -> generatedColorScheme(330f, 1.1f, dark)
            ThemePalette.RED -> generatedColorScheme(4f, 1.1f, dark)
            ThemePalette.ORANGE -> generatedColorScheme(24f, 1.5f, dark)
            ThemePalette.GRAY -> generatedColorScheme(0f, 0f, dark)
            ThemePalette.CUSTOM -> generatedColorScheme(color.customHue.toFloat(), 1.2f, dark)
            // Also the fallback when a device without wallpaper colors has DYNAMIC stored.
            ThemePalette.GREEN, ThemePalette.DYNAMIC -> greenColorScheme(dark)
        }
    }
}

/** The hand-picked original, completed by matching tones for bars, sheets, and outlines. */
private fun greenColorScheme(dark: Boolean): ColorScheme {
    val matching = generatedColorScheme(GREEN_HUE, 1f, dark)
    return (if (dark) DarkColors else LightColors).copy(
        inversePrimary = matching.inversePrimary,
        inverseSurface = matching.inverseSurface,
        inverseOnSurface = matching.inverseOnSurface,
        outline = matching.outline,
        outlineVariant = matching.outlineVariant,
        surfaceDim = matching.surfaceDim,
        surfaceBright = matching.surfaceBright,
        surfaceContainerLowest = matching.surfaceContainerLowest,
        surfaceContainerLow = matching.surfaceContainerLow,
        surfaceContainer = matching.surfaceContainer,
        surfaceContainerHigh = matching.surfaceContainerHigh,
        surfaceContainerHighest = matching.surfaceContainerHighest
    )
}

@Composable
fun PantrymonTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    themeColor: ThemeColor = ThemeColor(),
    content: @Composable () -> Unit
) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    MaterialTheme(
        colorScheme = themeColorScheme(themeColor, dark),
        typography = PantryTypography,
        content = content
    )
}
