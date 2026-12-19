package com.youramon.pantrymon.ui.planner

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.youramon.pantrymon.AppContainer
import com.youramon.pantrymon.R
import com.youramon.pantrymon.model.ConsolidatedShoppingEntry
import com.youramon.pantrymon.model.MealPlanSlot
import com.youramon.pantrymon.model.MealSlotMode
import com.youramon.pantrymon.model.MealSlotType
import com.youramon.pantrymon.model.PlannedMeal
import com.youramon.pantrymon.ui.components.PillTag
import com.youramon.pantrymon.ui.components.RecipeExportTarget
import com.youramon.pantrymon.ui.components.activityLabel
import com.youramon.pantrymon.ui.components.labelRes
import com.youramon.pantrymon.ui.components.rememberRecipeExporter
import com.youramon.pantrymon.ui.theme.PantryColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PlannerScreen(
    container: AppContainer,
    onOpenRecipes: () -> Unit = {},
    onAskChef: (String) -> Unit,
    onAskChefWithContext: (com.youramon.pantrymon.model.ChefRecipeContext) -> Unit = {}
) {
    val vm: PlannerViewModel = viewModel(factory = PlannerViewModel.Factory(container))
    val ui by vm.ui.collectAsState()
    val cookingPrefs by container.settingsStore.cookingPreferences.collectAsState(initial = com.youramon.pantrymon.model.CookingPreferences())
    val context = LocalContext.current
    val snackbarHost = remember { SnackbarHostState() }
    val locale = Locale.getDefault()
    val today = remember { LocalDate.now() }
    val isCurrentWeek = ui.weekStart == PlannerUiState.defaultWeekMonday(today)

    val exporter = rememberRecipeExporter()

    var showOverflowMenu by remember { mutableStateOf(false) }
    var configTarget by remember { mutableStateOf<Pair<String, MealSlotType>?>(null) }
    var detailSlotId by remember { mutableStateOf<String?>(null) }
    var rerollTargetSlotId by remember { mutableStateOf<String?>(null) }
    var shoppingPreviewEntries by remember { mutableStateOf<List<ConsolidatedShoppingEntry>?>(null) }
    var showTemplateDialog by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        vm.refreshHealthConnect()
    }

    LaunchedEffect(ui.snackbarMessage) {
        val msg = ui.snackbarMessage ?: return@LaunchedEffect
        snackbarHost.showSnackbar(msg)
        vm.consumeSnackbar()
    }

    val weekEnd = ui.weekStart.plusDays(6)
    val rangeFormatter = remember(locale) { DateTimeFormatter.ofPattern("dd.MM.", locale) }
    val weekRangeLabel = "${ui.weekStart.format(rangeFormatter)} – ${weekEnd.format(rangeFormatter)}"

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.planner_title), fontWeight = FontWeight.Bold)
                        Text(
                            text = if (isCurrentWeek) {
                                "${stringResource(R.string.planner_this_week)} · $weekRangeLabel"
                            } else {
                                weekRangeLabel
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = vm::previousWeek) {
                        Icon(Icons.Filled.ChevronLeft, contentDescription = stringResource(R.string.planner_prev_week))
                    }
                    if (!isCurrentWeek) {
                        IconButton(onClick = vm::goToCurrentWeek) {
                            Icon(Icons.Filled.Today, contentDescription = stringResource(R.string.planner_today))
                        }
                    }
                    IconButton(onClick = vm::nextWeek) {
                        Icon(Icons.Filled.ChevronRight, contentDescription = stringResource(R.string.planner_next_week))
                    }
                    IconButton(onClick = { showOverflowMenu = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = null)
                    }
                    DropdownMenu(
                        expanded = showOverflowMenu,
                        onDismissRequest = { showOverflowMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.planner_menu_apply_template)) },
                            onClick = {
                                showOverflowMenu = false
                                vm.applyTemplateToWeek(context, overwriteExisting = false)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.planner_menu_save_template)) },
                            onClick = {
                                showOverflowMenu = false
                                vm.saveCurrentWeekAsTemplate(context)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.planner_menu_edit_template)) },
                            onClick = {
                                showOverflowMenu = false
                                showTemplateDialog = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.planner_menu_favorites, ui.savedRecipes.size)) },
                            onClick = {
                                showOverflowMenu = false
                                onOpenRecipes()
                            }
                        )
                        if (ui.plannedMealCount > 0) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.planner_menu_export_week)) },
                                onClick = {
                                    showOverflowMenu = false
                                    exporter.export(RecipeExportTarget.JSON_FILE, ui.exportableRecipes())
                                }
                            )
                        }
                        if (ui.missingInstructionsCount > 0) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        stringResource(
                                            R.string.planner_menu_load_all_steps,
                                            ui.missingInstructionsCount
                                        )
                                    )
                                },
                                enabled = !ui.loadingAllInstructions,
                                onClick = {
                                    showOverflowMenu = false
                                    vm.loadAllMissingInstructions(context)
                                }
                            )
                        }
                        if (ui.slots.any { it.mode == MealSlotMode.AI_GENERATE && !it.cooked }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.planner_generate_all)) },
                                enabled = !ui.generatingWeek,
                                onClick = {
                                    showOverflowMenu = false
                                    vm.generateOpenSlots(context, overwriteExisting = true)
                                }
                            )
                        }
                        if (ui.slots.isNotEmpty()) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.planner_menu_clear_week)) },
                                onClick = {
                                    showOverflowMenu = false
                                    showClearConfirm = true
                                }
                            )
                        }
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHost) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // Top action bar: Generate + Shopping List
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { vm.generateOpenSlots(context, overwriteExisting = false) },
                    enabled = !ui.generatingWeek && ui.openGeneratableCount > 0,
                    modifier = Modifier.weight(1f)
                ) {
                    if (ui.generatingWeek) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.planner_generating), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    } else {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            stringResource(R.string.planner_generate_open, ui.openGeneratableCount),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                OutlinedButton(
                    onClick = { shoppingPreviewEntries = vm.buildShoppingPreview() },
                    enabled = ui.plannedMealCount > 0
                ) {
                    Icon(Icons.Filled.ShoppingCart, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.planner_shopping_list))
                }
            }

            if (ui.loadingAllInstructions) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            ui.errorMessage?.let { errorMsg ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = errorMsg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = vm::clearError, modifier = Modifier.size(28.dp)) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = stringResource(R.string.common_dismiss),
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (ui.slots.isEmpty()) {
                    item(key = "empty_banner") {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.planner_empty_week_hint),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Button(onClick = { vm.applyTemplateToWeek(context, overwriteExisting = false) }) {
                                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.planner_apply_template_cta))
                                }
                            }
                        }
                    }
                }

                items(ui.weekDates, key = { it.toString() }) { date ->
                    val dateIso = date.format(DateTimeFormatter.ISO_LOCAL_DATE)
                    val daySlots = ui.slots
                        .filter { it.dateIso == dateIso }
                        .sortedBy { it.slotType.sortOrder }

                    DayPlanCard(
                        date = date,
                        isToday = date == today,
                        daySlots = daySlots,
                        ui = ui,
                        locale = locale,
                        onOpenSlotDetail = { slot -> detailSlotId = slot.id },
                        onConfigureSlot = { slotType -> configTarget = dateIso to slotType },
                        onAddQuickSlot = { slotType -> vm.toggleSlotEnabled(dateIso, slotType) },
                        onDisableSlot = { slot -> vm.disableSlot(slot.id) },
                        onRerollSlot = { slot -> rerollTargetSlotId = slot.id },
                        onToggleFavorite = { slot -> vm.toggleFavorite(slot, context) }
                    )
                }
            }
        }
    }

    // Slot Config Sheet
    configTarget?.let { (dateIso, slotType) ->
        val slotId = MealPlanSlot.slotId(dateIso, slotType)
        val existing = ui.slots.firstOrNull { it.id == slotId }
        SlotConfigSheet(
            dateIso = dateIso,
            slotType = slotType,
            existingSlot = existing,
            defaultServings = cookingPrefs.defaultServings.toDouble(),
            allWeekSlots = ui.slots,
            savedRecipes = ui.savedRecipes,
            onSave = { mode, servings, prompt, fav, leftoverId, linkNext ->
                vm.saveSlotConfig(dateIso, slotType, mode, servings, prompt, fav, leftoverId, linkNext)
                configTarget = null
            },
            onDisable = {
                vm.disableSlot(slotId)
                configTarget = null
            },
            onDismiss = { configTarget = null }
        )
    }

    // Meal Detail Sheet (live backed by ui.slots so on-demand instructions update immediately)
    detailSlotId?.let { id ->
        val slot = ui.slots.firstOrNull { it.id == id }
        val resolvedMeal = slot?.let { ui.resolveMealForSlot(it) }
        if (slot == null || resolvedMeal == null) {
            detailSlotId = null
        } else {
            val isFav = ui.isFavorited(resolvedMeal)
            val loadingSteps = slot.id in ui.loadingInstructionSlotIds
            val rerolling = slot.id in ui.rerollingSlotIds

            MealDetailSheet(
                slot = slot,
                meal = resolvedMeal,
                isFavorited = isFav,
                loadingInstructions = loadingSteps,
                errorMessage = ui.errorMessage,
                rerolling = rerolling,
                onGenerateInstructions = { vm.loadInstructionsForSlot(context, slot) },
                onToggleFavorite = { vm.toggleFavorite(slot, context) },
                onRerollClick = { rerollTargetSlotId = slot.id },
                onCookAndSendToFudAi = { deduct ->
                    vm.cookAndLogInFudAi(context, slot, deduct)
                    detailSlotId = null
                },
                onCopyRecipe = { vm.copyRecipeText(context, slot) },
                onAskInChef = {
                    detailSlotId = null
                    onAskChefWithContext(
                        com.youramon.pantrymon.model.ChefRecipeContext.fromPlannedSlot(slot, resolvedMeal)
                    )
                },
                onDismiss = { detailSlotId = null }
            )
        }
    }

    // Reroll Dialog
    rerollTargetSlotId?.let { id ->
        val slot = ui.slots.firstOrNull { it.id == id }
        if (slot == null) {
            rerollTargetSlotId = null
        } else {
            RerollHintDialog(
                slotLabel = stringResource(slot.slotType.labelRes),
                onConfirm = { hint ->
                    vm.rerollSlot(context, slot, hint)
                    rerollTargetSlotId = null
                },
                onDismiss = { rerollTargetSlotId = null }
            )
        }
    }

    // Shopping Consolidation Sheet
    shoppingPreviewEntries?.let { entries ->
        ShoppingConsolidationSheet(
            entries = entries,
            onConfirmAdd = { selected ->
                vm.addConsolidatedToShopping(context, selected)
                shoppingPreviewEntries = null
            },
            onDismiss = { shoppingPreviewEntries = null }
        )
    }

    // Weekly Template Editor Dialog
    if (showTemplateDialog) {
        WeeklyTemplateDialog(
            initial = ui.template,
            onSave = { nextTemplate ->
                vm.saveTemplate(nextTemplate, context)
                showTemplateDialog = false
            },
            onDismiss = { showTemplateDialog = false }
        )
    }

    if (ui.pendingManualDeductions.isNotEmpty()) {
        com.youramon.pantrymon.ui.components.PantryMismatchDeductDialog(
            items = ui.pendingManualDeductions,
            onConfirm = vm::applyManualDeductions,
            onDismiss = vm::dismissManualDeductions
        )
    }

    // Clear Week Confirm Dialog
    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text(stringResource(R.string.planner_menu_clear_week)) },
            text = { Text(stringResource(R.string.planner_clear_week_confirm)) },
            confirmButton = {
                Button(
                    onClick = {
                        vm.clearWeek()
                        showClearConfirm = false
                    }
                ) {
                    Text(stringResource(R.string.common_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayPlanCard(
    date: LocalDate,
    isToday: Boolean,
    daySlots: List<MealPlanSlot>,
    ui: PlannerUiState,
    locale: Locale,
    onOpenSlotDetail: (MealPlanSlot) -> Unit,
    onConfigureSlot: (MealSlotType) -> Unit,
    onAddQuickSlot: (MealSlotType) -> Unit,
    onDisableSlot: (MealPlanSlot) -> Unit,
    onRerollSlot: (MealPlanSlot) -> Unit,
    onToggleFavorite: (MealPlanSlot) -> Unit
) {
    val dateFormatter = remember(locale) { DateTimeFormatter.ofPattern("dd.MM.", locale) }
    val weekdayName = date.dayOfWeek.getDisplayName(TextStyle.FULL, locale)
    val dateIso = date.format(DateTimeFormatter.ISO_LOCAL_DATE)
    val (plannedKcal, plannedProtein, _) = ui.dailyPlannedTotals(dateIso)
    val targets = if (isToday) ui.todayTargets else ui.dailyTargets
    val targetKcal = targets.calories.coerceAtLeast(1)
    val kcalProgress = (plannedKcal.toFloat() / targetKcal.toFloat()).coerceIn(0f, 1f)

    val activeTypes = daySlots.map { it.slotType }.toSet()
    val missingTypes = MealSlotType.entries.filter { it !in activeTypes }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isToday) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "$weekdayName · ${date.format(dateFormatter)}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (isToday) {
                        PillTag(stringResource(R.string.planner_today), MaterialTheme.colorScheme.primary)
                    }
                }
                if (plannedKcal > 0) {
                    Text(
                        text = stringResource(
                            R.string.planner_day_macros_progress,
                            plannedKcal,
                            targets.calories,
                            plannedProtein,
                            targets.protein
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (isToday && ui.activeCaloriesToday != null) {
                Text(
                    text = activityLabel(ui.activeCaloriesToday, targets.activityBonusCalories),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (plannedKcal > 0) {
                LinearProgressIndicator(
                    progress = { kcalProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp),
                    color = PantryColors.MacroCalorie,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            }

            daySlots.forEach { slot ->
                val resolvedMeal = ui.resolveMealForSlot(slot)
                SlotItemRow(
                    slot = slot,
                    resolvedMeal = resolvedMeal,
                    isFavorited = resolvedMeal != null && ui.isFavorited(resolvedMeal),
                    isRerolling = slot.id in ui.rerollingSlotIds,
                    sourceDayLabel = slot.leftoverSourceSlotId?.let { srcId ->
                        ui.slots.firstOrNull { it.id == srcId }?.let { src ->
                            runCatching {
                                LocalDate.parse(src.dateIso, DateTimeFormatter.ISO_LOCAL_DATE)
                                    .dayOfWeek.getDisplayName(TextStyle.SHORT, locale)
                            }.getOrNull()
                        }
                    },
                    onOpenDetail = { onOpenSlotDetail(slot) },
                    onConfigure = { onConfigureSlot(slot.slotType) },
                    onDisable = { onDisableSlot(slot) },
                    onReroll = { onRerollSlot(slot) },
                    onToggleFavorite = { onToggleFavorite(slot) }
                )
            }

            if (missingTypes.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    missingTypes.forEach { type ->
                        AssistChip(
                            onClick = { onAddQuickSlot(type) },
                            leadingIcon = {
                                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = {
                                Text(
                                    stringResource(type.labelRes),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SlotItemRow(
    slot: MealPlanSlot,
    resolvedMeal: PlannedMeal?,
    isFavorited: Boolean,
    isRerolling: Boolean,
    sourceDayLabel: String?,
    onOpenDetail: () -> Unit,
    onConfigure: () -> Unit,
    onDisable: () -> Unit,
    onReroll: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    val isLeftover = slot.mode == MealSlotMode.LEFTOVER

    OutlinedCard(
        onClick = {
            if (resolvedMeal != null) onOpenDetail() else onConfigure()
        },
        colors = CardDefaults.outlinedCardColors(
            containerColor = if (slot.cooked) {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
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
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Filled.Restaurant,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = stringResource(slot.slotType.labelRes),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (!isLeftover && slot.servings > 1.01) {
                        PillTag(
                            text = stringResource(R.string.planner_servings_badge, slot.servings.roundToInt().toString()),
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    if (isLeftover) {
                        PillTag(
                            text = stringResource(R.string.planner_leftover_of, sourceDayLabel ?: ""),
                            color = PantryColors.AmberAccent
                        )
                    }
                    if (slot.cooked) {
                        Icon(
                            Icons.Filled.CheckCircle,
                            contentDescription = stringResource(R.string.planner_cooked_badge),
                            tint = PantryColors.FreshGreen,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                when {
                    resolvedMeal != null -> {
                        Text(
                            text = resolvedMeal.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(
                                R.string.planner_macros_summary,
                                resolvedMeal.calories,
                                resolvedMeal.protein.roundToInt(),
                                resolvedMeal.carbs.roundToInt(),
                                resolvedMeal.fat.roundToInt()
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    isLeftover -> {
                        Text(
                            text = stringResource(R.string.planner_leftover_missing_source),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    slot.mode == MealSlotMode.FIXED_RECIPE && !slot.userPrompt.isNullOrBlank() -> {
                        Text(
                            text = stringResource(R.string.planner_fixed_pending_badge, slot.userPrompt),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    else -> {
                        Text(
                            text = slot.userPrompt ?: stringResource(R.string.planner_ai_pending_badge),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (isRerolling) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .padding(horizontal = 8.dp)
                        .size(20.dp),
                    strokeWidth = 2.dp
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (resolvedMeal != null && !isLeftover) {
                        IconButton(onClick = onToggleFavorite, modifier = Modifier.size(34.dp)) {
                            Icon(
                                imageVector = if (isFavorited) Icons.Filled.Star else Icons.Filled.StarBorder,
                                contentDescription = stringResource(R.string.planner_favorite_add),
                                tint = if (isFavorited) PantryColors.AmberAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(onClick = onReroll, modifier = Modifier.size(34.dp)) {
                            Icon(
                                Icons.Filled.Refresh,
                                contentDescription = stringResource(R.string.planner_reroll),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    IconButton(onClick = onConfigure, modifier = Modifier.size(34.dp)) {
                        Icon(
                            Icons.Filled.Edit,
                            contentDescription = stringResource(R.string.common_edit),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    if (resolvedMeal == null) {
                        IconButton(onClick = onDisable, modifier = Modifier.size(34.dp)) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = stringResource(R.string.planner_disable_slot),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
