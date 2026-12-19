package com.youramon.pantrymon.ui.planner

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.youramon.pantrymon.AppContainer
import com.youramon.pantrymon.R
import com.youramon.pantrymon.ai.AiError
import com.youramon.pantrymon.data.MealPlanShoppingConsolidator
import com.youramon.pantrymon.integration.FudAiHandoff
import com.youramon.pantrymon.integration.HealthConnectUiState
import com.youramon.pantrymon.model.AiSettings
import com.youramon.pantrymon.model.ConsolidatedShoppingEntry
import com.youramon.pantrymon.model.CookingPreferences
import com.youramon.pantrymon.model.DailyNutritionTargets
import com.youramon.pantrymon.model.ChefMealProposal
import com.youramon.pantrymon.model.MealPlanSlot
import com.youramon.pantrymon.model.MealSlotMode
import com.youramon.pantrymon.model.MealSlotType
import com.youramon.pantrymon.model.NutritionProfile
import com.youramon.pantrymon.model.PantryItem
import com.youramon.pantrymon.model.PlannedMeal
import com.youramon.pantrymon.model.SavedRecipe
import com.youramon.pantrymon.model.UnmatchedPantryDeduction
import com.youramon.pantrymon.model.WeeklyPlanTemplate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

private data class PlannerTransientState(
    val generatingWeek: Boolean = false,
    val loadingAllInstructions: Boolean = false,
    val rerollingSlotIds: Set<String> = emptySet(),
    val loadingInstructionSlotIds: Set<String> = emptySet(),
    val errorMessage: String? = null,
    val snackbarMessage: String? = null,
    val pendingManualDeductions: List<UnmatchedPantryDeduction> = emptyList()
)

data class PlannerUiState(
    val weekStart: LocalDate = defaultWeekMonday(),
    val slots: List<MealPlanSlot> = emptyList(),
    val savedRecipes: List<SavedRecipe> = emptyList(),
    val pantryItems: List<PantryItem> = emptyList(),
    val template: WeeklyPlanTemplate = WeeklyPlanTemplate(),
    val dailyTargets: DailyNutritionTargets = NutritionProfile().computeTargets(),
    /** Like [dailyTargets], but raised by today's exercise. */
    val todayTargets: DailyNutritionTargets = dailyTargets,
    val activeCaloriesToday: Double? = null,
    val aiSettings: AiSettings = AiSettings(),
    val estimatePieceWeights: Boolean = true,
    val generatingWeek: Boolean = false,
    val loadingAllInstructions: Boolean = false,
    val rerollingSlotIds: Set<String> = emptySet(),
    val loadingInstructionSlotIds: Set<String> = emptySet(),
    val errorMessage: String? = null,
    val snackbarMessage: String? = null,
    val pendingManualDeductions: List<UnmatchedPantryDeduction> = emptyList()
) {
    val weekDates: List<LocalDate>
        get() = (0L..6L).map { weekStart.plusDays(it) }

    val openGeneratableCount: Int
        get() = slots.count { slot ->
            !slot.cooked && (
                (slot.mode == MealSlotMode.AI_GENERATE && slot.meal == null) ||
                    (slot.mode == MealSlotMode.FIXED_RECIPE && slot.meal == null && !slot.userPrompt.isNullOrBlank())
                )
        }

    val missingInstructionsCount: Int
        get() = slots.count { slot ->
            slot.mode != MealSlotMode.LEFTOVER &&
                slot.meal != null &&
                !slot.meal.hasDetailedInstructions
        }

    val plannedMealCount: Int
        get() = slots.count { resolveMealForSlot(it) != null }

    fun resolveMealForSlot(slot: MealPlanSlot): PlannedMeal? =
        if (slot.mode == MealSlotMode.LEFTOVER) {
            slots.firstOrNull { it.id == slot.leftoverSourceSlotId }?.meal
        } else {
            slot.meal
        }

    /** Every dish once: leftovers only point to a dish that is already in the list. */
    fun exportableRecipes(): List<ChefMealProposal> = slots
        .filter { it.mode != MealSlotMode.LEFTOVER }
        .mapNotNull { slot -> slot.meal?.toChefMealProposal(slot.slotType, slot.servings) }
        .distinctBy { it.name.trim().lowercase(Locale.ROOT) }

    fun dailyPlannedTotals(dateIso: String): Triple<Int, Int, Int> {
        var kcal = 0
        var protein = 0.0
        var carbs = 0.0
        slots.filter { it.dateIso == dateIso }.forEach { slot ->
            val meal = resolveMealForSlot(slot) ?: return@forEach
            kcal += meal.calories
            protein += meal.protein
            carbs += meal.carbs
        }
        return Triple(kcal, protein.roundToInt(), carbs.roundToInt())
    }

    fun isFavorited(meal: PlannedMeal): Boolean =
        savedRecipes.any {
            it.id.toString() == meal.savedRecipeId ||
                it.title.trim().equals(meal.title.trim(), ignoreCase = true)
        }

    companion object {
        fun defaultWeekMonday(today: LocalDate = LocalDate.now()): LocalDate =
            today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class PlannerViewModel(private val container: AppContainer) : ViewModel() {

    private val weekStartState = MutableStateFlow(PlannerUiState.defaultWeekMonday())
    private val transientState = MutableStateFlow(PlannerTransientState())

    /** Last resort: show the error in the planner instead of taking the whole app down. */
    private val errorHandler = CoroutineExceptionHandler { _, error ->
        Log.e(TAG, "Planner action failed", error)
        transientState.update {
            it.copy(errorMessage = AiError.messageFor(error, container.localizedContext))
        }
    }

    private val weekSlotsFlow = weekStartState.flatMapLatest { start ->
        container.mealPlanRepository.observeWeek(start)
    }

    val ui: StateFlow<PlannerUiState> = combine(
        weekStartState,
        weekSlotsFlow,
        container.savedRecipeRepository.recipes,
        container.pantryRepository.items,
        container.settingsStore.weeklyPlanTemplate,
        container.settingsStore.nutritionProfile,
        container.healthConnectManager.state,
        container.settingsStore.aiSettings,
        container.settingsStore.cookingPreferences,
        transientState
    ) { arr ->
        val weekStart = arr[0] as LocalDate
        @Suppress("UNCHECKED_CAST")
        val slots = arr[1] as List<MealPlanSlot>
        @Suppress("UNCHECKED_CAST")
        val saved = arr[2] as List<SavedRecipe>
        @Suppress("UNCHECKED_CAST")
        val pantry = arr[3] as List<PantryItem>
        val template = arr[4] as WeeklyPlanTemplate
        val profile = arr[5] as NutritionProfile
        val hc = arr[6] as HealthConnectUiState
        val ai = arr[7] as AiSettings
        val prefs = arr[8] as CookingPreferences
        val busy = arr[9] as PlannerTransientState

        PlannerUiState(
            weekStart = weekStart,
            slots = slots,
            savedRecipes = saved,
            pantryItems = pantry,
            template = template,
            dailyTargets = profile.computeTargets(
                healthWeightKg = hc.bodyMetrics.weightKg,
                healthBodyFatFraction = hc.bodyMetrics.bodyFatFraction
            ),
            todayTargets = profile.computeTargets(
                healthWeightKg = hc.bodyMetrics.weightKg,
                healthBodyFatFraction = hc.bodyMetrics.bodyFatFraction,
                activeCaloriesToday = hc.todayActivity.activeCalories
            ),
            activeCaloriesToday = hc.todayActivity.activeCalories,
            aiSettings = ai,
            estimatePieceWeights = prefs.estimatePieceWeights,
            generatingWeek = busy.generatingWeek,
            loadingAllInstructions = busy.loadingAllInstructions,
            rerollingSlotIds = busy.rerollingSlotIds,
            loadingInstructionSlotIds = busy.loadingInstructionSlotIds,
            errorMessage = busy.errorMessage,
            snackbarMessage = busy.snackbarMessage,
            pendingManualDeductions = busy.pendingManualDeductions
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PlannerUiState()
    )

    fun refreshHealthConnect() {
        viewModelScope.launch(errorHandler) {
            runCatching { container.healthConnectManager.refresh() }
        }
    }

    fun previousWeek() {
        weekStartState.update { it.minusWeeks(1) }
    }

    fun nextWeek() {
        weekStartState.update { it.plusWeeks(1) }
    }

    fun goToCurrentWeek() {
        weekStartState.value = PlannerUiState.defaultWeekMonday()
    }

    fun toggleSlotEnabled(dateIso: String, slotType: MealSlotType) {
        viewModelScope.launch(errorHandler) {
            val id = MealPlanSlot.slotId(dateIso, slotType)
            val existing = container.mealPlanRepository.getById(id)
            if (existing != null) {
                container.mealPlanRepository.deleteSlot(id)
            } else {
                val defaultServings = container.settingsStore.currentCookingPreferences().defaultServings.toDouble()
                container.mealPlanRepository.upsertSlot(
                    MealPlanSlot(
                        id = id,
                        dateIso = dateIso,
                        slotType = slotType,
                        mode = MealSlotMode.AI_GENERATE,
                        servings = defaultServings
                    )
                )
            }
        }
    }

    fun disableSlot(slotId: String) {
        viewModelScope.launch(errorHandler) {
            container.mealPlanRepository.deleteSlot(slotId)
        }
    }

    fun saveSlotConfig(
        dateIso: String,
        slotType: MealSlotType,
        mode: MealSlotMode,
        servings: Double,
        userPrompt: String?,
        selectedFavorite: SavedRecipe?,
        leftoverSourceSlotId: String?,
        createNextDayLunchLeftover: Boolean
    ) {
        viewModelScope.launch(errorHandler) {
            val id = MealPlanSlot.slotId(dateIso, slotType)
            val existing = container.mealPlanRepository.getById(id)
            val cleanPrompt = userPrompt?.trim()?.takeIf { it.isNotEmpty() }
            val effectiveServings = if (createNextDayLunchLeftover && mode != MealSlotMode.LEFTOVER) {
                servings.coerceAtLeast(2.0)
            } else {
                servings.coerceIn(1.0, 10.0)
            }

            val nextMeal = when (mode) {
                MealSlotMode.LEFTOVER -> null
                MealSlotMode.FIXED_RECIPE -> when {
                    selectedFavorite != null -> selectedFavorite.toPlannedMeal()
                    existing?.mode == MealSlotMode.FIXED_RECIPE && existing.userPrompt == cleanPrompt -> existing.meal
                    else -> null
                }
                MealSlotMode.AI_GENERATE -> when {
                    existing?.mode == MealSlotMode.LEFTOVER -> null
                    existing?.mode == MealSlotMode.FIXED_RECIPE && existing.userPrompt != cleanPrompt -> null
                    existing?.userPrompt != cleanPrompt && cleanPrompt != null -> null
                    else -> existing?.meal
                }
            }

            val updatedSlot = MealPlanSlot(
                id = id,
                dateIso = dateIso,
                slotType = slotType,
                mode = mode,
                servings = if (mode == MealSlotMode.LEFTOVER) 1.0 else effectiveServings,
                userPrompt = if (mode == MealSlotMode.LEFTOVER) null else cleanPrompt,
                leftoverSourceSlotId = if (mode == MealSlotMode.LEFTOVER) leftoverSourceSlotId else null,
                meal = nextMeal,
                cooked = if (nextMeal != null && nextMeal == existing?.meal) existing.cooked else false,
                deductedFromPantry = if (nextMeal != null && nextMeal == existing?.meal) existing.deductedFromPantry else false,
                sentToFudAi = if (nextMeal != null && nextMeal == existing?.meal) existing.sentToFudAi else false
            )
            container.mealPlanRepository.upsertSlot(updatedSlot)

            if (createNextDayLunchLeftover && mode != MealSlotMode.LEFTOVER) {
                val nextDayIso = runCatching {
                    LocalDate.parse(dateIso, DateTimeFormatter.ISO_LOCAL_DATE).plusDays(1)
                        .format(DateTimeFormatter.ISO_LOCAL_DATE)
                }.getOrNull()
                if (nextDayIso != null) {
                    val lunchId = MealPlanSlot.slotId(nextDayIso, MealSlotType.LUNCH)
                    container.mealPlanRepository.upsertSlot(
                        MealPlanSlot(
                            id = lunchId,
                            dateIso = nextDayIso,
                            slotType = MealSlotType.LUNCH,
                            mode = MealSlotMode.LEFTOVER,
                            servings = 1.0,
                            leftoverSourceSlotId = id,
                            meal = null,
                            cooked = false
                        )
                    )
                }
            }
        }
    }

    fun applyTemplateToWeek(context: Context, overwriteExisting: Boolean = false) {
        viewModelScope.launch(errorHandler) {
            val template = container.settingsStore.currentWeeklyPlanTemplate()
            container.mealPlanRepository.applyTemplate(
                weekStart = weekStartState.value,
                template = template,
                overwriteExisting = overwriteExisting
            )
            transientState.update { it.copy(snackbarMessage = context.getString(R.string.planner_template_applied)) }
        }
    }

    fun saveCurrentWeekAsTemplate(context: Context) {
        viewModelScope.launch(errorHandler) {
            val start = weekStartState.value
            val currentSlots = container.mealPlanRepository.getWeek(start)
            val byDate = currentSlots.groupBy { it.dateIso }
            val map = DayOfWeek.entries.associate { dow ->
                val dateIso = start.plusDays((dow.value - 1).toLong()).format(DateTimeFormatter.ISO_LOCAL_DATE)
                val dayTypes = byDate[dateIso].orEmpty()
                    .map { it.slotType }
                    .distinct()
                    .sortedBy { it.sortOrder }
                dow.value to dayTypes
            }
            container.settingsStore.saveWeeklyPlanTemplate(WeeklyPlanTemplate(map))
            transientState.update { it.copy(snackbarMessage = context.getString(R.string.planner_template_saved)) }
        }
    }

    fun saveTemplate(template: WeeklyPlanTemplate, context: Context) {
        viewModelScope.launch(errorHandler) {
            container.settingsStore.saveWeeklyPlanTemplate(template)
            transientState.update { it.copy(snackbarMessage = context.getString(R.string.planner_template_saved)) }
        }
    }

    fun generateOpenSlots(context: Context, overwriteExisting: Boolean = false) {
        if (transientState.value.generatingWeek) return
        viewModelScope.launch(errorHandler) {
            transientState.update { it.copy(generatingWeek = true, errorMessage = null) }
            try {
                val result = container.mealPlanAiService.generateWeekMeals(
                    weekStart = weekStartState.value,
                    overwriteExisting = overwriteExisting
                )
                val incomplete = result.generated < result.requested
                transientState.update {
                    it.copy(
                        generatingWeek = false,
                        snackbarMessage = if (incomplete) null else {
                            context.getString(R.string.planner_generated_snackbar, result.generated)
                        },
                        errorMessage = if (!incomplete) null else {
                            listOfNotNull(
                                context.getString(R.string.planner_generated_partial, result.generated, result.requested),
                                result.error?.userMessage(context)
                            ).joinToString(" ")
                        }
                    )
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                Log.e(TAG, "AI request failed", e)
                transientState.update {
                    it.copy(generatingWeek = false, errorMessage = AiError.messageFor(e, context))
                }
            }
        }
    }

    fun rerollSlot(context: Context, slot: MealPlanSlot, extraHint: String? = null) {
        if (slot.id in transientState.value.rerollingSlotIds) return
        viewModelScope.launch(errorHandler) {
            transientState.update {
                it.copy(rerollingSlotIds = it.rerollingSlotIds + slot.id, errorMessage = null)
            }
            try {
                container.mealPlanAiService.rerollSlot(
                    slot = slot,
                    weekStart = weekStartState.value,
                    extraHint = extraHint
                )
                transientState.update { it.copy(rerollingSlotIds = it.rerollingSlotIds - slot.id) }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                Log.e(TAG, "AI request failed", e)
                transientState.update {
                    it.copy(
                        rerollingSlotIds = it.rerollingSlotIds - slot.id,
                        errorMessage = AiError.messageFor(e, context)
                    )
                }
            }
        }
    }

    fun loadInstructionsForSlot(context: Context, slot: MealPlanSlot) {
        // Leftovers have no meal of their own, the steps belong to the original dish.
        val source = if (slot.mode == MealSlotMode.LEFTOVER) {
            ui.value.slots.firstOrNull { it.id == slot.leftoverSourceSlotId } ?: return
        } else {
            slot
        }
        if (slot.id in transientState.value.loadingInstructionSlotIds) return
        viewModelScope.launch(errorHandler) {
            transientState.update {
                it.copy(loadingInstructionSlotIds = it.loadingInstructionSlotIds + slot.id, errorMessage = null)
            }
            try {
                container.mealPlanAiService.generateDetailedInstructions(source)
                transientState.update {
                    it.copy(loadingInstructionSlotIds = it.loadingInstructionSlotIds - slot.id)
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                Log.e(TAG, "AI request failed", e)
                transientState.update {
                    it.copy(
                        loadingInstructionSlotIds = it.loadingInstructionSlotIds - slot.id,
                        errorMessage = AiError.messageFor(e, context)
                    )
                }
            }
        }
    }

    fun loadAllMissingInstructions(context: Context) {
        if (transientState.value.loadingAllInstructions) return
        viewModelScope.launch(errorHandler) {
            transientState.update { it.copy(loadingAllInstructions = true, errorMessage = null) }
            try {
                val count = container.mealPlanAiService.generateMissingInstructionsForWeek(weekStartState.value)
                transientState.update {
                    it.copy(
                        loadingAllInstructions = false,
                        snackbarMessage = context.getString(R.string.planner_steps_loaded_snackbar, count)
                    )
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                Log.e(TAG, "AI request failed", e)
                transientState.update {
                    it.copy(
                        loadingAllInstructions = false,
                        errorMessage = AiError.messageFor(e, context)
                    )
                }
            }
        }
    }

    fun toggleFavorite(slot: MealPlanSlot, context: Context) {
        val meal = ui.value.resolveMealForSlot(slot) ?: return
        viewModelScope.launch(errorHandler) {
            val existing = ui.value.savedRecipes.firstOrNull {
                it.id.toString() == meal.savedRecipeId ||
                    it.title.trim().equals(meal.title.trim(), ignoreCase = true)
            }
            if (existing != null) {
                container.savedRecipeRepository.delete(existing.id)
                if (slot.meal != null) {
                    container.mealPlanRepository.upsertSlot(slot.copy(meal = slot.meal.copy(savedRecipeId = null)))
                }
            } else {
                val saved = container.savedRecipeRepository.save(meal.toSavedRecipe(slot.slotType, slot.servings))
                if (slot.meal != null) {
                    container.mealPlanRepository.upsertSlot(
                        slot.copy(meal = slot.meal.copy(savedRecipeId = saved.id.toString()))
                    )
                }
                transientState.update {
                    it.copy(snackbarMessage = context.getString(R.string.planner_favorite_saved))
                }
            }
        }
    }

    fun buildShoppingPreview(): List<ConsolidatedShoppingEntry> {
        val state = ui.value
        val locale = Locale.getDefault()
        return MealPlanShoppingConsolidator.consolidate(
            slots = state.slots,
            pantryItems = state.pantryItems,
            dayLabelFormatter = { dateIso ->
                runCatching {
                    LocalDate.parse(dateIso, DateTimeFormatter.ISO_LOCAL_DATE)
                        .dayOfWeek
                        .getDisplayName(TextStyle.SHORT, locale)
                }.getOrDefault(dateIso)
            },
            estimatePieceWeights = state.estimatePieceWeights
        )
    }

    fun addConsolidatedToShopping(context: Context, entries: List<ConsolidatedShoppingEntry>) {
        val drafts = entries.filter { it.selected }.map { it.toShoppingItemDraft() }
        if (drafts.isEmpty()) return
        viewModelScope.launch(errorHandler) {
            container.shoppingRepository.addItems(drafts, mergeIfMatching = true)
            transientState.update {
                it.copy(snackbarMessage = context.getString(R.string.planner_shopping_added_snackbar, drafts.size))
            }
        }
    }

    fun cookAndLogInFudAi(context: Context, slot: MealPlanSlot, deductPantry: Boolean) {
        val state = ui.value
        val meal = state.resolveMealForSlot(slot) ?: return
        viewModelScope.launch(errorHandler) {
            val isLeftover = slot.mode == MealSlotMode.LEFTOVER
            val hasLinkedLeftover = !isLeftover && state.slots.any {
                it.mode == MealSlotMode.LEFTOVER && it.leftoverSourceSlotId == slot.id
            }

            // Deduct full cooked batch from pantry only when cooking the original meal (never on leftover consumption)
            val deductProposal = meal.toChefMealProposal(slot.slotType, servings = slot.servings)
            val deductResult = if (!isLeftover && deductPantry && deductProposal.pantryIngredients.isNotEmpty()) {
                val estimate = container.settingsStore.currentCookingPreferences().estimatePieceWeights
                container.pantryRepository.deductIngredientsDetailed(
                    usages = deductProposal.pantryIngredients,
                    estimatePieceWeights = estimate
                )
            } else {
                com.youramon.pantrymon.model.PantryDeductionResult(0)
            }
            val deducted = deductResult.anyModified
            if (deductResult.skippedUnitMismatches.isNotEmpty()) {
                transientState.update {
                    it.copy(pendingManualDeductions = deductResult.skippedUnitMismatches)
                }
            }

            // When logging to Fud AI: log 1 serving if eating leftovers or if batch-linked with leftover slot; otherwise log slot.servings
            val handoffServings = if (isLeftover || hasLinkedLeftover) 1.0 else slot.servings
            val handoffProposal = meal.toChefMealProposal(slot.slotType, servings = handoffServings)
            val launched = FudAiHandoff.launchInFudAi(context, handoffProposal)
            if (!launched) {
                val isGerman = Locale.getDefault().language.equals("de", ignoreCase = true)
                copyToClipboard(
                    context,
                    handoffProposal.name,
                    FudAiHandoff.formatDetailedRecipeText(handoffProposal, german = isGerman)
                )
                transientState.update {
                    it.copy(snackbarMessage = context.getString(R.string.chef_fudai_not_installed_copied))
                }
            } else if (isLeftover) {
                transientState.update {
                    it.copy(snackbarMessage = context.getString(R.string.planner_leftover_logged_snackbar))
                }
            } else if (deductResult.estimatedConversions.isNotEmpty()) {
                transientState.update {
                    it.copy(
                        snackbarMessage = context.getString(
                            R.string.pantry_deduct_estimated_snackbar,
                            deductResult.estimatedConversions.joinToString(", ")
                        )
                    )
                }
            } else if (deducted) {
                transientState.update {
                    it.copy(snackbarMessage = context.getString(R.string.chef_cooked_deducted_sent))
                }
            }

            if (!isLeftover && !slot.cooked) {
                container.savedRecipeRepository.recordCooked(meal.title, meal.savedRecipeId)
            }
            container.mealPlanRepository.upsertSlot(
                slot.copy(
                    cooked = true,
                    deductedFromPantry = deducted || slot.deductedFromPantry,
                    sentToFudAi = launched || slot.sentToFudAi
                )
            )
        }
    }

    fun applyManualDeductions(selections: Map<UUID, Double>) {
        transientState.update { it.copy(pendingManualDeductions = emptyList()) }
        if (selections.isEmpty()) return
        viewModelScope.launch(errorHandler) {
            val updated = container.pantryRepository.applyManualDeductions(selections)
            if (updated > 0) {
                transientState.update {
                    it.copy(
                        snackbarMessage = container.localizedContext.getString(
                            R.string.chef_pantry_removed_snackbar,
                            updated
                        )
                    )
                }
            }
        }
    }

    fun dismissManualDeductions() {
        transientState.update { it.copy(pendingManualDeductions = emptyList()) }
    }

    fun copyRecipeText(context: Context, slot: MealPlanSlot) {
        val meal = ui.value.resolveMealForSlot(slot) ?: return
        val effectiveServings = if (slot.mode == MealSlotMode.LEFTOVER) 1.0 else slot.servings
        val proposal = meal.toChefMealProposal(slot.slotType, effectiveServings)
        val isGerman = Locale.getDefault().language.equals("de", ignoreCase = true)
        copyToClipboard(
            context,
            proposal.name,
            FudAiHandoff.formatDetailedRecipeText(proposal, german = isGerman)
        )
        transientState.update { it.copy(snackbarMessage = context.getString(R.string.chef_recipe_copied)) }
    }

    fun clearWeek() {
        viewModelScope.launch(errorHandler) {
            container.mealPlanRepository.clearWeek(weekStartState.value)
        }
    }

    fun consumeSnackbar() {
        transientState.update { it.copy(snackbarMessage = null) }
    }

    fun clearError() {
        transientState.update { it.copy(errorMessage = null) }
    }

    private companion object {
        const val TAG = "PantrymonPlanner"
    }

    private fun copyToClipboard(context: Context, label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            PlannerViewModel(container) as T
    }
}
