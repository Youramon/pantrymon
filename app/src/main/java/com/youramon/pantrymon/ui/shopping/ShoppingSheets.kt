package com.youramon.pantrymon.ui.shopping

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Switch
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.youramon.pantrymon.R
import com.youramon.pantrymon.model.PantryCategory
import com.youramon.pantrymon.model.PantryLocation
import com.youramon.pantrymon.model.PantryUnits
import com.youramon.pantrymon.model.ShoppingItem
import com.youramon.pantrymon.model.parseBatchLines
import com.youramon.pantrymon.ui.components.labelRes
import java.util.Locale
import kotlin.math.abs
import kotlin.math.round

private val QuickUnits = listOf("g", "kg", "ml", "l", "pcs", "cans", "pack")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ShoppingItemEditorSheet(
    existing: ShoppingItem?,
    onSave: (item: ShoppingItem, isNew: Boolean) -> Unit,
    onSaveBatch: (List<String>) -> Unit = {},
    onDelete: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var qtyText by remember {
        mutableStateOf(
            existing?.quantity?.let { q ->
                if (abs(q - round(q)) < 0.01) round(q).toInt().toString()
                else String.format(Locale.US, "%.2f", q).trimEnd('0').trimEnd('.')
            }.orEmpty()
        )
    }
    var unitText by remember { mutableStateOf(existing?.unit.orEmpty()) }
    var category by remember { mutableStateOf(existing?.category ?: PantryCategory.OTHER) }
    var targetLocation by remember { mutableStateOf(existing?.targetLocation ?: PantryLocation.PANTRY) }
    var notes by remember { mutableStateOf(existing?.notes.orEmpty()) }
    var batchMode by remember { mutableStateOf(false) }
    var batchText by remember { mutableStateOf("") }
    var confirmBatch by remember { mutableStateOf<List<String>?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(if (existing == null) R.string.shopping_editor_add_title else R.string.shopping_editor_edit_title),
                style = MaterialTheme.typography.titleLarge
            )
            if (existing == null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.shopping_batch_toggle), modifier = Modifier.weight(1f))
                    Switch(checked = batchMode, onCheckedChange = { batchMode = it }, modifier = Modifier.testTag("batchSwitch"))
                }
            }
            if (batchMode && existing == null) {
                OutlinedTextField(
                    value = batchText,
                    onValueChange = { batchText = it },
                    placeholder = { Text(stringResource(R.string.shopping_batch_hint)) },
                    minLines = 4,
                    modifier = Modifier.fillMaxWidth().testTag("batchField")
                )
                val lines = parseBatchLines(batchText)
                Button(
                    onClick = { confirmBatch = lines },
                    enabled = lines.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().testTag("batchAddButton")
                ) {
                    Text(stringResource(R.string.shopping_quick_add_action))
                }
            } else {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.pantry_field_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = qtyText,
                    onValueChange = { qtyText = it },
                    label = { Text(stringResource(R.string.pantry_field_quantity)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = unitText,
                    onValueChange = { unitText = it },
                    label = { Text(stringResource(R.string.pantry_field_unit)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                QuickUnits.forEach { preset ->
                    FilterChip(
                        selected = unitText.equals(preset, ignoreCase = true),
                        onClick = { unitText = preset },
                        label = { Text(preset) }
                    )
                }
            }
            Text(stringResource(R.string.pantry_field_category), fontWeight = FontWeight.Medium)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PantryCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = category == cat,
                        onClick = { category = cat },
                        label = { Text(stringResource(cat.labelRes)) }
                    )
                }
            }
            Text(stringResource(R.string.shopping_target_location), fontWeight = FontWeight.Medium)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PantryLocation.entries.forEach { loc ->
                    FilterChip(
                        selected = targetLocation == loc,
                        onClick = { targetLocation = loc },
                        label = { Text(stringResource(loc.labelRes)) }
                    )
                }
            }
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text(stringResource(R.string.pantry_field_notes)) },
                maxLines = 2,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = {
                    val trimmedName = name.trim()
                    if (trimmedName.isEmpty()) return@Button
                    val parsedQty = qtyText.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it > 0.0 }
                    val item = (existing ?: ShoppingItem(name = trimmedName)).copy(
                        name = trimmedName,
                        quantity = parsedQty,
                        unit = PantryUnits.normalize(unitText),
                        category = category,
                        targetLocation = targetLocation,
                        notes = notes.trim().takeIf { it.isNotEmpty() }
                    )
                    onSave(item, existing == null)
                    onDismiss()
                },
                enabled = name.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.common_save))
            }
            }
            if (onDelete != null) {
                TextButton(
                    onClick = {
                        onDelete()
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.common_delete), color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
    confirmBatch?.let { lines ->
        AlertDialog(
            onDismissRequest = { confirmBatch = null },
            title = { Text(stringResource(R.string.shopping_batch_confirm_title, lines.size)) },
            text = { Text(lines.joinToString("\n")) },
            confirmButton = {
                TextButton(onClick = {
                    onSaveBatch(lines)
                    confirmBatch = null
                    onDismiss()
                }) { Text(stringResource(R.string.shopping_batch_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmBatch = null }) { Text(stringResource(R.string.common_cancel)) }
            }
        )
    }
}
