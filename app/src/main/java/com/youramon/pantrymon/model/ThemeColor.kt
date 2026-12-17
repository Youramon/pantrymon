package com.youramon.pantrymon.model

enum class ThemePalette {
    GREEN, TEAL, BLUE, PURPLE, PINK, RED, ORANGE, GRAY,

    /** Follows the wallpaper (Android 12+). */
    DYNAMIC,

    /** Uses [ThemeColor.customHue]. */
    CUSTOM
}

data class ThemeColor(
    val palette: ThemePalette = ThemePalette.GREEN,
    /** Color wheel position in degrees, 0–360. Kept even while another palette is active. */
    val customHue: Int = 210
) {
    fun encode(): String = "${palette.name}:$customHue"

    companion object {
        fun decode(raw: String?): ThemeColor {
            val parts = raw?.split(':') ?: return ThemeColor()
            return ThemeColor(
                palette = ThemePalette.entries.firstOrNull { it.name == parts[0] } ?: ThemePalette.GREEN,
                customHue = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 360) ?: ThemeColor().customHue
            )
        }
    }
}
