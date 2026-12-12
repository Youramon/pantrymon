package com.youramon.pantryramon.ui.planner

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.youramon.pantryramon.R
import com.youramon.pantryramon.model.ConsolidatedShoppingEntry
import com.youramon.pantryramon.model.MealPlanSlot
import com.youramon.pantryramon.model.MealSlotMode
import com.youramon.pantryramon.model.MealSlotType
import com.youramon.pantryramon.model.PantryUnits
import com.youramon.pantryramon.model.PlannedMeal
import com.youramon.pantryramon.model.SavedRecipe
import com.youramon.pantryramon.model.WeeklyPlanTemplate
import com.youramon.pantryramon.ui.components.PillTag
import com.youramon.pantryramon.ui.components.labelRes
import com.youramon.pantryramon.ui.theme.PantryColors
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SlotConfigSheet(
    dateIso: String,
    slotType: MealSlotType,
    existingSlot: MealPlanSlot?,
    allWeekSlots: List<MealPlanSlot>,
    savedRecipes: List<SavedRecipe>,
    onSave: (
        mode: MealSlotMode,
        servings: Double,
        userPrompt: String?,
        selectedFavorite: SavedRecipe?,
        leftoverSourceSlotId: String?,
        createNextDayLunchLeftover: Boolean
    ) -> Unit,
    onDisable: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var mode by remember(existingSlot) { mutableStateOf(existingSlot?.mode ?: MealSlotMode.AI_GENERATE) }
    var servings by remember(existingSlot) { mutableDoubleStateOf(existingSlot?.servings ?: 1.0) }
    var promptText by remember(existingSlot) { mutableStateOf(existingSlot?.userPrompt.orEmpty()) }
    var selectedFavorite by remember(existingSlot) { mutableStateOf<SavedRecipe?>(null) }
    var leftoverSourceId by remember(existingSlot) { mutableStateOf(existingSlot?.leftoverSourceSlotId) }
    var linkNextDayLunch by remember(existingSlot) { mutableStateOf(false) }

    val locale = Locale.getDefault()
    val dayTitle = runCatching {
        val d = LocalDate.parse(dateIso, DateTimeFormatter.ISO_LOCAL_DATE)
        "${d.dayOfWeek.getDisplayName(TextStyle.FULL, locale)}, ${d.format(DateTimeFormatter.ofPattern("dd.MM.", locale))}"
    }.getOrDefault(dateIso)

    val candidateLeftoverSources = remember(allWeekSlots, dateIso, slotType) {
        val currentId = MealPlanSlot.slotId(dateIso, slotType)
        allWeekSlots.filter { candidate ->
            candidate.id != currentId &&
                candidate.mode != MealSlotMode.LEFTOVER &&
                candidate.dateIso <= dateIso &&
                (candidate.meal != null || !candidate.userPrompt.isNullOrBlank())
        }.sortedWith(compareByDescending<MealPlanSlot> { it.dateIso }.thenBy { it.slotType.sortOrder })
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(
                    R.string.planner_slot_config_title,
                    stringResource(slotType.labelRes),
                    dayTitle
                ),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = mode == MealSlotMode.AI_GENERATE,
                    onClick = { mode = MealSlotMode.AI_GENERATE },
                    label = { Text(stringResource(R.string.planner_mode_ai)) }
                )
                FilterChip(
                    selected = mode == MealSlotMode.FIXED_RECIPE,
                    onClick = { mode = MealSlotMode.FIXED_RECIPE },
                    label = { Text(stringResource(R.string.planner_mode_fixed)) }
                )
                FilterChip(
                    selected = mode == MealSlotMode.LEFTOVER,
                    onClick = {
                        mode = MealSlotMode.LEFTOVER
                        if (leftoverSourceId == null) {
                            leftoverSourceId = candidateLeftoverSources.firstOrNull()?.id
                        }
                    },
                    label = { Text(stringResource(R.string.planner_mode_leftover)) }
                )
            }

            if (mode != MealSlotMode.LEFTOVER) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.planner_servings_label),
                        style = MaterialTheme.typography.labelLarge
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1.0, 2.0, 3.0, 4.0).forEach { count ->
                            FilterChip(
                                selected = kotlin.math.abs(servings - count) < 0.01,
                                onClick = { servings = count },
                                label = { Text("${count.roundToInt()}x") }
                            )
                        }
                    }
                }

                if (slotType == MealSlotType.DINNER || slotType == MealSlotType.LUNCH) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                linkNextDayLunch = !linkNextDayLunch
                                if (linkNextDayLunch && servings < 2.0) servings = 2.0
                            }
                    ) {
                        Checkbox(
                            checked = linkNextDayLunch,
                            onCheckedChange = { checked ->
                                linkNextDayLunch = checked
                                if (checked && servings < 2.0) servings = 2.0
                            }
                        )
                        Text(
                            text = stringResource(R.string.planner_batch_link_next_lunch),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }

                OutlinedTextField(
                    value = promptText,
                    onValueChange = {
                        promptText = it
                        selectedFavorite = null
                    },
                    label = {
                        Text(
                            stringResource(
                                if (mode == MealSlotMode.FIXED_RECIPE) R.string.planner_fixed_dish_placeholder
                                else R.string.planner_hint_placeholder
                            )
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (mode == MealSlotMode.FIXED_RECIPE) {
                    Text(
                        text = stringResource(R.string.planner_pick_favorite),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (savedRecipes.isEmpty()) {
                        Text(
                            text = stringResource(R.string.planner_no_favorites),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            savedRecipes.take(8).forEach { fav ->
                                val isPicked = selectedFavorite?.id == fav.id
                                OutlinedCard(
                                    onClick = {
                                        selectedFavorite = fav
                                        promptText = fav.title
                                    },
                                    colors = CardDefaults.outlinedCardColors(
                                        containerColor = if (isPicked) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surface
                                        }
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(fav.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                "${fav.calories} kcal · ${fav.protein.roundToInt()}g P",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Icon(Icons.Filled.Star, contentDescription = null, tint = PantryColors.AmberAccent, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                Text(
                    text = stringResource(R.string.planner_leftover_source_label),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                if (candidateLeftoverSources.isEmpty()) {
                    Text(
                        text = stringResource(R.string.planner_leftover_none_available),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        candidateLeftoverSources.forEach { src ->
                            val srcTitle = src.meal?.title ?: src.userPrompt ?: stringResource(src.slotType.labelRes)
                            val srcDay = runCatching {
                                LocalDate.parse(src.dateIso, DateTimeFormatter.ISO_LOCAL_DATE)
                                    .dayOfWeek.getDisplayName(TextStyle.SHORT, locale)
                            }.getOrDefault(src.dateIso)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { leftoverSourceId = src.id }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = leftoverSourceId == src.id,
                                    onClick = { leftoverSourceId = src.id }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(srcTitle, fontWeight = FontWeight.Medium)
                                    Text(
                                        "$srcDay · ${stringResource(src.slotType.labelRes)} (${src.servings.roundToInt()}x)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (existingSlot != null) {
                    TextButton(onClick = onDisable) {
                        Text(
                            text = stringResource(R.string.planner_disable_slot),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                } else {
                    Spacer(Modifier.width(1.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.common_cancel))
                    }
                    val canSave = when (mode) {
                        MealSlotMode.LEFTOVER -> leftoverSourceId != null
                        MealSlotMode.FIXED_RECIPE -> selectedFavorite != null || promptText.isNotBlank()
                        MealSlotMode.AI_GENERATE -> true
                    }
                    Button(
                        enabled = canSave,
                        onClick = {
                            onSave(
                                mode,
                                servings,
                                promptText.takeIf { it.isNotBlank() },
                                selectedFavorite,
                                leftoverSourceId,
                                linkNextDayLunch
                            )
                        }
                    ) {
                        Text(stringResource(R.string.common_save))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MealDetailSheet(
    slot: MealPlanSlot,
    meal: PlannedMeal,
    isFavorited: Boolean,
    loadingInstructions: Boolean,
    rerolling: Boolean,
    onGenerateInstructions: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRerollClick: () -> Unit,
    onCookAndSendToFudAi: (Boolean) -> Unit,
    onCopyRecipe: () -> Unit,
    onAdjustInChef: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isLeftover = slot.mode == MealSlotMode.LEFTOVER
    val effectiveServings = if (isLeftover) 1.0 else slot.servings
    var deductPantry by remember(slot.id, meal.title) { mutableStateOf(!isLeftover) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    PillTag(
                        text = stringResource(slot.slotType.labelRes),
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (!isLeftover && effectiveServings > 1.01) {
                        PillTag(
                            text = stringResource(R.string.planner_servings_badge, effectiveServings.roundToInt().toString()),
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    meal.prepTimeMinutes?.let { mins ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            Icon(Icons.Filled.Schedule, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = stringResource(R.string.chef_meal_prep_minutes, mins),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                IconButton(onClick = onToggleFavorite) {
                    Icon(
                        imageVector = if (isFavorited) Icons.Filled.Star else Icons.Filled.StarBorder,
                        contentDescription = stringResource(if (isFavorited) R.string.planner_favorite_saved else R.string.planner_favorite_add),
                        tint = if (isFavorited) PantryColors.AmberAccent else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Text(
                text = meal.title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )

            if (meal.summary.isNotBlank()) {
                Text(
                    text = meal.summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PillTag("${meal.calories} kcal", PantryColors.MacroCalorie)
                PillTag("${meal.protein.roundToInt()}g P", PantryColors.MacroProtein)
                PillTag("${meal.carbs.roundToInt()}g C", PantryColors.MacroCarbs)
                PillTag("${meal.fat.roundToInt()}g F", PantryColors.MacroFat)
                meal.fiber?.let {
                    PillTag(stringResource(R.string.chef_meal_fiber, it.roundToInt()), PantryColors.FreshGreen)
                }
            }

            HorizontalDivider()

            Text(
                text = stringResource(R.string.planner_ingredients_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                meal.ingredients.forEach { ing ->
                    Text(
                        text = "• ${ing.formattedSummary(effectiveServings)}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.planner_steps_on_demand_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    when {
                        loadingInstructions -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Text(stringResource(R.string.planner_generating_steps), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        meal.hasDetailedInstructions -> {
                            meal.instructions.forEachIndexed { idx, step ->
                                Text("${idx + 1}. $step", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        else -> {
                            Text(
                                text = stringResource(R.string.planner_steps_on_demand_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedButton(
                                onClick = onGenerateInstructions,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.planner_generate_steps))
                            }
                        }
                    }
                }
            }

            if (!slot.cooked && !isLeftover) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { deductPantry = !deductPantry }
                ) {
                    Checkbox(
                        checked = deductPantry,
                        onCheckedChange = { deductPantry = it }
                    )
                    Text(
                        text = stringResource(R.string.chef_deduct_pantry_checkbox),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            if (slot.cooked) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = PantryColors.FreshGreen)
                    Text(
                        text = stringResource(R.string.planner_cooked_badge),
                        color = PantryColors.FreshGreen,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Button(
                onClick = { onCookAndSendToFudAi(!isLeftover && !slot.cooked && deductPantry) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    stringResource(
                        if (isLeftover) R.string.planner_log_leftover_fudai else R.string.chef_cook_send_fudai
                    )
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp)
            ) {
                OutlinedButton(onClick = onCopyRecipe) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.chef_copy_recipe))
                }
                if (!isLeftover) {
                    OutlinedButton(onClick = onRerollClick, enabled = !rerolling) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.planner_reroll))
                    }
                    OutlinedButton(onClick = onAdjustInChef) {
                        Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.planner_adjust_in_chef))
                    }
                }
            }
        }
    }
}

@Composable
fun RerollHintDialog(
    slotLabel: String,
    onConfirm: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    var hint by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.planner_reroll_dialog_title, slotLabel)) },
        text = {
            OutlinedTextField(
                value = hint,
                onValueChange = { hint = it },
                placeholder = { Text(stringResource(R.string.planner_reroll_hint_placeholder)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(onClick = { onConfirm(hint.trim().takeIf { it.isNotEmpty() }) }) {
                Text(stringResource(R.string.planner_reroll))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShoppingConsolidationSheet(
    entries: List<ConsolidatedShoppingEntry>,
    onConfirmAdd: (List<ConsolidatedShoppingEntry>) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val checkedMap = remember(entries) {
        mutableStateMapOf<String, Boolean>().apply {
            entries.forEach { put(it.key, it.selected) }
        }
    }
    val selectedEntries = entries.filter { checkedMap[it.key] == true }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.planner_shopping_preview_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            if (entries.isEmpty()) {
                Text(
                    text = stringResource(R.string.planner_shopping_preview_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(entries, key = { it.key }) { entry ->
                        val isChecked = checkedMap[entry.key] == true
                        val toBuyText = PantryUnits.formatQuantity(entry.toBuyQty, entry.toBuyUnit)
                        val totalText = PantryUnits.formatQuantity(entry.totalNeededQty, entry.unit)
                        val availText = PantryUnits.formatQuantity(entry.availableInPantryQty, entry.availableInPantryUnit)

                        OutlinedCard(
                            onClick = { checkedMap[entry.key] = !isChecked },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = { checkedMap[entry.key] = it }
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = if (toBuyText != null && !entry.fullyCoveredByPantry) {
                                                "${entry.name} · $toBuyText"
                                            } else {
                                                entry.name
                                            },
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (entry.fullyCoveredByPantry) {
                                            PillTag(
                                                text = stringResource(R.string.planner_shopping_covered_badge),
                                                color = PantryColors.FreshGreen
                                            )
                                        }
                                    }
                                    if (availText != null || (totalText != null && !entry.fullyCoveredByPantry && totalText != toBuyText)) {
                                        val noteParts = buildList {
                                            if (totalText != null && totalText != toBuyText) {
                                                add(stringResource(R.string.planner_shopping_need_label, totalText))
                                            }
                                            if (availText != null) {
                                                add(stringResource(R.string.planner_shopping_in_pantry_note, availText))
                                            }
                                        }
                                        if (noteParts.isNotEmpty()) {
                                            Text(
                                                text = noteParts.joinToString(" · "),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    if (entry.usedInRecipes.isNotEmpty()) {
                                        Text(
                                            text = entry.usedInRecipes.joinToString(" · "),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.common_cancel))
                }
                Button(
                    enabled = selectedEntries.isNotEmpty(),
                    onClick = {
                        onConfirmAdd(selectedEntries.map { it.copy(selected = true) })
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.ShoppingCart, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.planner_shopping_add_selected, selectedEntries.size))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WeeklyTemplateDialog(
    initial: WeeklyPlanTemplate,
    onSave: (WeeklyPlanTemplate) -> Unit,
    onDismiss: () -> Unit
) {
    val locale = Locale.getDefault()
    val stateMap = remember(initial) {
        mutableStateMapOf<Int, Set<MealSlotType>>().apply {
            DayOfWeek.entries.forEach { dow ->
                put(dow.value, initial.slotsFor(dow.value).toSet())
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.planner_template_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.planner_template_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                DayOfWeek.entries.forEach { dow ->
                    val current = stateMap[dow.value] ?: emptySet()
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = dow.getDisplayName(TextStyle.FULL, locale),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            MealSlotType.entries.forEach { slotType ->
                                val selected = slotType in current
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        stateMap[dow.value] = if (selected) current - slotType else current + slotType
                                    },
                                    label = { Text(stringResource(slotType.labelRes), style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val resultMap = DayOfWeek.entries.associate { dow ->
                        dow.value to (stateMap[dow.value] ?: emptySet()).sortedBy { it.sortOrder }
                    }
                    onSave(WeeklyPlanTemplate(resultMap))
                }
            ) {
                Text(stringResource(R.string.common_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavedRecipesSheet(
    recipes: List<SavedRecipe>,
    onDelete: (UUID) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.planner_favorites_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            if (recipes.isEmpty()) {
                Text(
                    text = stringResource(R.string.planner_no_favorites),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 24.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .padding(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(recipes, key = { it.id }) { recipe ->
                        OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(recipe.title, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        stringResource(
                                            R.string.planner_macros_summary,
                                            recipe.calories,
                                            recipe.protein.roundToInt(),
                                            recipe.carbs.roundToInt(),
                                            recipe.fat.roundToInt()
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { onDelete(recipe.id) }) {
                                    Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.common_delete))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
