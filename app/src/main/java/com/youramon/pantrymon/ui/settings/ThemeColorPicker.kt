package com.youramon.pantrymon.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.youramon.pantrymon.R
import com.youramon.pantrymon.model.ThemeColor
import com.youramon.pantrymon.model.ThemePalette
import com.youramon.pantrymon.ui.theme.dynamicColorsAvailable
import com.youramon.pantrymon.ui.theme.themeColorScheme
import kotlin.math.roundToInt

@get:StringRes
private val ThemePalette.labelRes: Int
    get() = when (this) {
        ThemePalette.GREEN -> R.string.color_green
        ThemePalette.TEAL -> R.string.color_teal
        ThemePalette.BLUE -> R.string.color_blue
        ThemePalette.PURPLE -> R.string.color_purple
        ThemePalette.PINK -> R.string.color_pink
        ThemePalette.RED -> R.string.color_red
        ThemePalette.ORANGE -> R.string.color_orange
        ThemePalette.GRAY -> R.string.color_gray
        ThemePalette.DYNAMIC -> R.string.color_dynamic
        ThemePalette.CUSTOM -> R.string.color_custom
    }

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ThemeColorPicker(selected: ThemeColor, onSelect: (ThemeColor) -> Unit) {
    // Preview swatches in the brightness that is on screen right now.
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    // The slider moves freely; the app takes the color over when it is released.
    var hue by remember(selected.customHue) { mutableFloatStateOf(selected.customHue.toFloat()) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.settings_color_label, stringResource(selected.palette.labelRes)),
            style = MaterialTheme.typography.labelLarge
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ThemePalette.entries.filter { it != ThemePalette.DYNAMIC || dynamicColorsAvailable }.forEach { palette ->
                val option = ThemeColor(palette, hue.roundToInt())
                val colors = themeColorScheme(option, dark)
                Swatch(
                    color = colors.primary,
                    contentColor = colors.onPrimary,
                    label = stringResource(palette.labelRes),
                    isSelected = palette == selected.palette,
                    palette = palette,
                    onClick = { onSelect(selected.copy(palette = palette)) }
                )
            }
        }
        if (selected.palette == ThemePalette.CUSTOM) {
            val sliderLabel = stringResource(R.string.color_custom_slider)
            Slider(
                value = hue,
                onValueChange = { hue = it },
                onValueChangeFinished = { onSelect(selected.copy(customHue = hue.roundToInt())) },
                valueRange = 0f..360f,
                track = { HueTrack() },
                modifier = Modifier.semantics { contentDescription = sliderLabel }
            )
        }
    }
}

@Composable
private fun Swatch(
    color: Color,
    contentColor: Color,
    label: String,
    isSelected: Boolean,
    palette: ThemePalette,
    onClick: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .border(
                width = 2.dp,
                color = if (isSelected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                shape = CircleShape
            )
            .selectable(selected = isSelected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label }
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(38.dp)
                .background(color, CircleShape)
        ) {
            val icon = when {
                isSelected -> Icons.Filled.Check
                palette == ThemePalette.DYNAMIC -> Icons.Filled.Wallpaper
                palette == ThemePalette.CUSTOM -> Icons.Filled.Palette
                else -> null
            }
            icon?.let { Icon(it, contentDescription = null, tint = contentColor, modifier = Modifier.size(20.dp)) }
        }
    }
}

@Composable
private fun HueTrack() {
    val rainbow = remember { Brush.horizontalGradient((0..360 step 30).map { Color.hsl(it.toFloat(), 0.75f, 0.5f) }) }
    Box(
        Modifier
            .fillMaxWidth()
            .height(14.dp)
            .background(rainbow, RoundedCornerShape(7.dp))
    )
}
