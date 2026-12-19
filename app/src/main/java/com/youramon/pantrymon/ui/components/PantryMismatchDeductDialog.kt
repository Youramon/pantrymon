package com.youramon.pantrymon.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.youramon.pantrymon.R
import com.youramon.pantrymon.model.PantryUnits
import com.youramon.pantrymon.model.UnmatchedPantryDeduction
import java.util.UUID
import kotlin.math.round

@Composable
fun PantryMismatchDeductDialog(
    items: List<UnmatchedPantryDeduction>,
    onConfirm: (Map<UUID, Double>) -> Unit,
    onDismiss: () -> Unit
) {
    val selectedAmounts = remember(items) {
        mutableStateMapOf<UUID, Double>().apply {
            items.forEach { item ->
                val maxQty = item.currentQuantity?.takeIf { it.isFinite() && it > 0.0 } ?: Double.MAX_VALUE
                val initial = item.suggestedDeductQty?.coerceIn(0.0, maxQty)
                    ?: minOf(defaultInitialAmount(item.currentUnit), maxQty)
                put(item.pantryItemId, roundClean(initial))
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("pantryMismatchDialog"),
        title = { Text(stringResource(R.string.pantry_mismatch_dialog_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.pantry_mismatch_dialog_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                items.forEach { item ->
                    val maxQty = item.currentQuantity?.takeIf { it.isFinite() && it > 0.0 } ?: Double.MAX_VALUE
                    val step = dialogStepFor(item.currentUnit)
                    val qty = selectedAmounts[item.pantryItemId] ?: 0.0
                    val recipeQtyLabel = PantryUnits.formatQuantity(item.recipeAmount, item.recipeUnit)
                        ?: item.recipeGrams?.let { PantryUnits.formatQuantity(it, "g") }
                        ?: "—"
                    val pantryQtyLabel = PantryUnits.formatQuantity(item.currentQuantity, item.currentUnit) ?: "—"

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = item.pantryItemName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(
                                    R.string.pantry_mismatch_item_meta,
                                    recipeQtyLabel,
                                    pantryQtyLabel
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        selectedAmounts[item.pantryItemId] = roundClean((qty - step).coerceAtLeast(0.0))
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.testTag("mismatchMinus_${item.pantryItemId}")
                                ) {
                                    Text("−")
                                }
                                val displayLabel = if (qty <= 0.0) {
                                    stringResource(R.string.pantry_mismatch_skip_item)
                                } else {
                                    "−${PantryUnits.formatQuantity(qty, item.currentUnit).orEmpty()}"
                                }
                                Text(
                                    text = displayLabel,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                OutlinedButton(
                                    onClick = {
                                        selectedAmounts[item.pantryItemId] = roundClean((qty + step).coerceAtMost(maxQty))
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.testTag("mismatchPlus_${item.pantryItemId}")
                                ) {
                                    Text("+")
                                }
                                if (item.currentQuantity != null) {
                                    TextButton(
                                        onClick = {
                                            selectedAmounts[item.pantryItemId] = roundClean(maxQty)
                                        },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        modifier = Modifier.testTag("mismatchAll_${item.pantryItemId}")
                                    ) {
                                        Text(stringResource(R.string.pantry_mismatch_all_btn))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(selectedAmounts.filterValues { it > 0.0 }) },
                enabled = selectedAmounts.values.any { it > 0.0 },
                modifier = Modifier.testTag("pantryMismatchConfirm")
            ) {
                Text(stringResource(R.string.pantry_mismatch_confirm))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("pantryMismatchSkip")
            ) {
                Text(stringResource(R.string.pantry_mismatch_dismiss))
            }
        }
    )
}

private fun defaultInitialAmount(unit: String?): Double = when (PantryUnits.normalize(unit)) {
    "g" -> 50.0
    "ml" -> 100.0
    "kg", "l", "lb" -> 0.5
    else -> 1.0
}

private fun dialogStepFor(unit: String?): Double = when (PantryUnits.normalize(unit)) {
    "g" -> 50.0
    "ml" -> 100.0
    "pcs", "pack", "cans", "bottle", "jar", "bunch", "kg", "l", "lb", "oz" -> 0.5
    else -> 1.0
}

private fun roundClean(value: Double): Double = round(value * 100.0) / 100.0
