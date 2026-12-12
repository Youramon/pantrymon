package com.youramon.pantryramon.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.youramon.pantryramon.model.ThemeMode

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

@Composable
fun PantryRamonTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        typography = PantryTypography,
        content = content
    )
}
