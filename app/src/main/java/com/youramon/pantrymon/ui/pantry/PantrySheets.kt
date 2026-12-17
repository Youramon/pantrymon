package com.youramon.pantrymon.ui.pantry

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material3.Button
import com.youramon.pantrymon.model.parseBatchLines
import androidx.compose.ui.platform.testTag
import androidx.compose.material3.Switch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.youramon.pantrymon.R
import com.youramon.pantrymon.model.PantryCategory
import com.youramon.pantrymon.model.PantryItem
import com.youramon.pantrymon.model.PantryItemDraft
import com.youramon.pantrymon.model.PantryLocation
import com.youramon.pantrymon.model.PantryUnits
import com.youramon.pantrymon.ui.components.PantrymonBottomSheet
import com.youramon.pantrymon.ui.components.labelRes
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.round

private val QuickUnits = listOf("g", "kg", "ml", "l", "pcs", "cans", "pack")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PantryDraftReviewSheet(
    drafts: List<PantryItemDraft>,
    onToggleSelected: (Int) -> Unit,
    onUpdateDraft: (Int, PantryItemDraft) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val selectedCount = drafts.count { it.selected && it.name.isNotBlank() }

    PantrymonBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.pantry_review_title),
                style = MaterialTheme.typography.titleLarge
            )
            Text(
                text = stringResource(R.string.pantry_review_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                drafts.forEachIndexed { idx, draft ->
                    DraftReviewCard(
                        draft = draft,
                        onToggle = { onToggleSelected(idx) },
                        onUpdate = { onUpdateDraft(idx, it) }
                    )
                }
            }

            Button(
                onClick = onConfirm,
                enabled = selectedCount > 0,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.pantry_review_add_count, selectedCount))
            }
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.common_cancel))
            }
        }
    }
}

@Composable
private fun DraftReviewCard(
    draft: PantryItemDraft,
    onToggle: () -> Unit,
    onUpdate: (PantryItemDraft) -> Unit
) {
    var qtyText by remember(draft.name, draft.barcode) {
        mutableStateOf(
            draft.quantity?.let { q ->
                if (abs(q - round(q)) < 0.01) round(q).toInt().toString()
                else String.format(Locale.US, "%.2f", q).trimEnd('0').trimEnd('.')
            }.orEmpty()
        )
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = draft.selected, onCheckedChange = { onToggle() })
                OutlinedTextField(
                    value = draft.name,
                    onValueChange = { onUpdate(draft.copy(name = it)) },
                    label = { Text(stringResource(R.string.pantry_field_name)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = qtyText,
                    onValueChange = { raw ->
                        qtyText = raw
                        val parsed = raw.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it > 0.0 }
                        onUpdate(draft.copy(quantity = parsed))
                    },
                    label = { Text(stringResource(R.string.pantry_field_quantity)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = draft.unit.orEmpty(),
                    onValueChange = { raw ->
                        onUpdate(draft.copy(unit = raw.trim().takeIf { it.isNotEmpty() }))
                    },
                    label = { Text(stringResource(R.string.pantry_field_unit)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PantryLocation.entries.forEach { loc ->
                    FilterChip(
                        selected = draft.location == loc,
                        onClick = { onUpdate(draft.copy(location = loc)) },
                        label = { Text(stringResource(loc.labelRes)) }
                    )
                }
            }
            ExpiryChips(
                expiresOn = draft.expiresOn,
                onChange = { onUpdate(draft.copy(expiresOn = it)) }
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PantryCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = draft.category == cat,
                        onClick = { onUpdate(draft.copy(category = cat)) },
                        label = { Text(stringResource(cat.labelRes)) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PantryItemEditorSheet(
    existing: PantryItem?,
    onSave: (item: PantryItem, isNew: Boolean) -> Unit,
    onSaveBatch: (List<String>) -> Unit = {},
    onDelete: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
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
    var location by remember { mutableStateOf(existing?.location ?: PantryLocation.PANTRY) }
    var category by remember { mutableStateOf(existing?.category ?: PantryCategory.OTHER) }
    var expiresOn by remember { mutableStateOf(existing?.expiresOn) }
    var notes by remember { mutableStateOf(existing?.notes.orEmpty()) }
    var showDatePicker by remember { mutableStateOf(false) }
    var batchMode by remember { mutableStateOf(false) }
    var batchText by remember { mutableStateOf("") }
    var confirmBatch by remember { mutableStateOf<List<String>?>(null) }

    PantrymonBottomSheet(onDismissRequest = onDismiss) {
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
                text = stringResource(if (existing == null) R.string.pantry_editor_add_title else R.string.pantry_editor_edit_title),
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

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                QuickUnits.forEach { preset ->
                    FilterChip(
                        selected = unitText.equals(preset, ignoreCase = true),
                        onClick = { unitText = preset },
                        label = { Text(preset) }
                    )
                }
            }

            Text(stringResource(R.string.pantry_field_location), fontWeight = FontWeight.Medium)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PantryLocation.entries.forEach { loc ->
                    FilterChip(
                        selected = location == loc,
                        onClick = { location = loc },
                        label = { Text(stringResource(loc.labelRes)) }
                    )
                }
            }

            Text(stringResource(R.string.pantry_field_category), fontWeight = FontWeight.Medium)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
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

            Text(stringResource(R.string.pantry_field_expiry), fontWeight = FontWeight.Medium)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                FilterChip(
                    selected = expiresOn == null,
                    onClick = { expiresOn = null },
                    label = { Text(stringResource(R.string.pantry_expiry_none)) }
                )
                listOf(3L, 7L, 14L).forEach { days ->
                    val target = LocalDate.now().plusDays(days).format(DateTimeFormatter.ISO_LOCAL_DATE)
                    FilterChip(
                        selected = expiresOn == target,
                        onClick = { expiresOn = target },
                        label = { Text(stringResource(R.string.pantry_expiry_in_days, days)) }
                    )
                }
                FilterChip(
                    selected = expiresOn != null && listOf(3L, 7L, 14L).none {
                        LocalDate.now().plusDays(it).format(DateTimeFormatter.ISO_LOCAL_DATE) == expiresOn
                    },
                    onClick = { showDatePicker = true },
                    leadingIcon = { Icon(Icons.Filled.CalendarToday, contentDescription = null) },
                    label = { Text(expiresOn ?: stringResource(R.string.pantry_expiry_pick_date)) }
                )
            }

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text(stringResource(R.string.pantry_field_notes)) },
                maxLines = 3,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(4.dp))

            Button(
                onClick = {
                    val trimmedName = name.trim()
                    if (trimmedName.isEmpty()) return@Button
                    val parsedQty = qtyText.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0.0 }
                    val item = (existing ?: PantryItem(name = trimmedName)).copy(
                        name = trimmedName,
                        quantity = parsedQty,
                        unit = PantryUnits.normalize(unitText),
                        location = location,
                        category = category,
                        expiresOn = expiresOn,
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

    if (showDatePicker) {
        val initialMillis = expiresOn?.let { raw ->
            runCatching { LocalDate.parse(raw).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }.getOrNull()
        } ?: System.currentTimeMillis()
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { ms ->
                        expiresOn = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
                            .format(DateTimeFormatter.ISO_LOCAL_DATE)
                    }
                    showDatePicker = false
                }) {
                    Text(stringResource(R.string.common_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ExpiryChips(expiresOn: String?, onChange: (String?) -> Unit) {
    var showPicker by remember { mutableStateOf(false) }
    val presets = listOf(3L, 7L, 14L, 30L)
    fun target(days: Long) = LocalDate.now().plusDays(days).format(DateTimeFormatter.ISO_LOCAL_DATE)
    Text(stringResource(R.string.pantry_field_expiry), style = MaterialTheme.typography.labelMedium)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        FilterChip(selected = expiresOn == null, onClick = { onChange(null) }, label = { Text(stringResource(R.string.pantry_expiry_none)) })
        presets.forEach { d ->
            FilterChip(selected = expiresOn == target(d), onClick = { onChange(target(d)) }, label = { Text(stringResource(R.string.pantry_expiry_in_days, d)) })
        }
        FilterChip(
            selected = expiresOn != null && presets.none { target(it) == expiresOn },
            onClick = { showPicker = true },
            leadingIcon = { Icon(Icons.Filled.CalendarToday, contentDescription = null) },
            label = { Text(expiresOn ?: stringResource(R.string.pantry_expiry_pick_date)) }
        )
    }
    if (showPicker) {
        val initialMillis = expiresOn?.let { raw ->
            runCatching { LocalDate.parse(raw).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }.getOrNull()
        } ?: System.currentTimeMillis()
        val state = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { ms ->
                        onChange(Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate().format(DateTimeFormatter.ISO_LOCAL_DATE))
                    }
                    showPicker = false
                }) { Text(stringResource(R.string.common_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }) { Text(stringResource(R.string.common_cancel)) }
            }
        ) { DatePicker(state = state) }
    }
}
