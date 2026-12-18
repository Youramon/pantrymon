package com.youramon.pantrymon.ui.components

import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

/**
 * Material 3 [Switch] wrapper working around a Material 3 1.3.x `ThumbNode` bug where
 * detaching a Switch inside a `LazyColumn` reuse pool mid-animation leaves `offsetAnim`/`sizeAnim`
 * stuck in the old position/size while the track updates to the new color.
 */
@Composable
fun PantrymonSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    var generation by remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) {
        onDispose { generation += 1 }
    }
    key(generation) {
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = modifier,
            enabled = enabled
        )
    }
}
