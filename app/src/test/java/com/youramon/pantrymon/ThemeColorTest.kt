package com.youramon.pantrymon

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.youramon.pantrymon.model.ThemeColor
import com.youramon.pantrymon.model.ThemePalette
import com.youramon.pantrymon.ui.theme.generatedColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeColorTest {
    private fun contrast(a: Color, b: Color): Float {
        val (dark, light) = listOf(a.luminance(), b.luminance()).sorted()
        return (light + 0.05f) / (dark + 0.05f)
    }

    /** 4.5:1 is the WCAG minimum for body text. */
    @Test
    fun textIsReadableForEveryHue() {
        for (dark in listOf(false, true)) for (vividness in listOf(0f, 1f, 1.5f)) for (hue in 0..360 step 5) {
            val c = generatedColorScheme(hue.toFloat(), vividness, dark)
            mapOf(
                "primary" to (c.primary to c.onPrimary),
                "primaryContainer" to (c.primaryContainer to c.onPrimaryContainer),
                "secondary" to (c.secondary to c.onSecondary),
                "secondaryContainer" to (c.secondaryContainer to c.onSecondaryContainer),
                "surface" to (c.surface to c.onSurface),
                "surfaceVariant" to (c.surfaceVariant to c.onSurfaceVariant),
                "navigation bar" to (c.surfaceContainer to c.onSurfaceVariant),
                "dialog" to (c.surfaceContainerHigh to c.onSurfaceVariant),
                "snackbar" to (c.inverseSurface to c.inverseOnSurface),
                "snackbar action" to (c.inverseSurface to c.inversePrimary),
                "text button" to (c.surface to c.primary),
                "text button on sheet" to (c.surfaceContainerLow to c.primary)
            ).forEach { (role, pair) ->
                val ratio = contrast(pair.first, pair.second)
                assertTrue("$role hue=$hue dark=$dark vividness=$vividness: $ratio", ratio >= 4.5f)
            }
        }
    }

    @Test
    fun storedValueSurvivesAndBrokenOnesFallBack() {
        ThemePalette.entries.forEach {
            val color = ThemeColor(it, 123)
            assertEquals(color, ThemeColor.decode(color.encode()))
        }
        assertEquals(ThemeColor(), ThemeColor.decode(null))
        assertEquals(ThemeColor(), ThemeColor.decode("NEON:abc"))
        assertEquals(360, ThemeColor.decode("CUSTOM:999").customHue)
    }
}
