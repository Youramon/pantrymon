package com.youramon.pantrymon.ai

import com.youramon.pantrymon.data.MealPlanRepository
import com.youramon.pantrymon.data.MealPlanShoppingConsolidator
import com.youramon.pantrymon.data.PantryRepository
import com.youramon.pantrymon.data.SavedRecipeRepository
import com.youramon.pantrymon.data.SettingsStore
import com.youramon.pantrymon.integration.HealthConnectManager
import com.youramon.pantrymon.integration.HealthConnectUiState
import com.youramon.pantrymon.model.MealPlanSlot
import com.youramon.pantrymon.model.MealSlotMode
import com.youramon.pantrymon.model.NutritionProfile
import com.youramon.pantrymon.model.PantryItem
import com.youramon.pantrymon.model.PlannedMeal
import com.youramon.pantrymon.model.SavedRecipe
import kotlinx.coroutines.CancellationException
import java.time.Clock
import java.time.LocalDate
import java.util.Locale
import java.util.UUID

/** [error] is set when planning stopped early; the [generated] meals are saved either way. */
data class WeekPlanResult(
    val generated: Int,
    val requested: Int,
    val error: AiError? = null
)

class MealPlanAiService(
    private val aiRouter: AiRouter,
    private val mealPlanRepository: MealPlanRepository,
    private val savedRecipeRepository: SavedRecipeRepository,
    private val pantryRepository: PantryRepository,
    private val settingsStore: SettingsStore,
    private val healthConnectManager: HealthConnectManager,
    private val clock: Clock = Clock.systemDefaultZone()
) {
    suspend fun generateWeekMeals(
        weekStart: LocalDate,
        overwriteExisting: Boolean = false
    ): WeekPlanResult {
        val weekSlots = mealPlanRepository.getWeek(weekStart)
        val targetsToGenerate = weekSlots.filter { slot ->
            if (slot.cooked) return@filter false
            when (slot.mode) {
                MealSlotMode.AI_GENERATE -> overwriteExisting || slot.meal == null
                MealSlotMode.FIXED_RECIPE -> slot.meal == null && !slot.userPrompt.isNullOrBlank()
                MealSlotMode.LEFTOVER -> false
            }
        }
        if (targetsToGenerate.isEmpty()) return WeekPlanResult(0, 0)

        val targetIds = targetsToGenerate.map { it.id }.toSet()
        val alreadyPlanned = weekSlots.filter { it.id !in targetIds && it.meal != null && it.mode != MealSlotMode.LEFTOVER }

        val hcState = runCatching { healthConnectManager.refresh() }.getOrElse {
            healthConnectManager.state.value
        }
        val profile = settingsStore.currentNutritionProfile()
        val prefs = settingsStore.currentCookingPreferences()
        val pantryItems = pantryRepository.snapshot()
        val targets = profile.computeTargets(
            healthWeightKg = hcState.bodyMetrics.weightKg,
            healthBodyFatFraction = hcState.bodyMetrics.bodyFatFraction
        )
        val today = LocalDate.now(clock)
        val isGerman = Locale.getDefault().language.equals("de", ignoreCase = true)

        val activityNote = activityNote(profile, hcState)
        val recentDishes = recentDishesFor(prefs, today)
        val earlierUpcomingReserved = earlierUpcomingReservedSlots(weekStart, today)

        // Several small requests instead of one for up to 28 meals: no single reply gets long enough to
        // time out or be cut off, and whatever is done stays saved if a later request fails.
        val finished = mutableListOf<MealPlanSlot>()
        for (batch in targetsToGenerate.chunked(SLOTS_PER_REQUEST)) {
            val reservedBeforeBatch = earlierUpcomingReserved + alreadyPlanned + finished
            val projected = MealPlanShoppingConsolidator.projectRemainingPantry(
                pantryItems = pantryItems,
                plannedSlots = reservedBeforeBatch,
                today = today,
                estimatePieceWeights = prefs.estimatePieceWeights
            )
            val prompt = MealPlanParser.buildWeekPlanPrompt(
                slotsToGenerate = batch,
                alreadyPlannedSlots = alreadyPlanned + finished,
                pantryItems = projected.remainingItems,
                targets = targets,
                preferences = prefs,
                allergens = profile.allergens,
                today = today,
                todayActivityNote = activityNote.takeIf { batch.any { it.dateIso == today.toString() } },
                languageGerman = isGerman,
                recentDishes = recentDishes,
                depletedPantryNames = projected.depletedItemNames,
                reservedPantryUsage = projected.reservedUsageByItemId
            )
            try {
                var meals = requestMeals(prompt, batch)
                val conflictingIds = MealPlanShoppingConsolidator.findIntraBatchOverusedSlotIds(
                    batch = batch,
                    generatedMeals = meals,
                    availablePantry = projected.remainingItems,
                    depletedBeforeBatch = projected.depletedItemNames
                        .map(PantryItem::normalizeIngredientName)
                        .toSet(),
                    pantryOnlyMode = prefs.pantryOnlyMode,
                    today = today,
                    estimatePieceWeights = prefs.estimatePieceWeights
                )
                if (conflictingIds.isNotEmpty()) {
                    val keptBatchSlots = batch.filter { it.id !in conflictingIds }.mapNotNull { req ->
                        meals[req.id]?.let { m -> req.copy(meal = m, cooked = false) }
                    }
                    val conflictSlots = batch.filter { it.id in conflictingIds }
                    val repairProjected = MealPlanShoppingConsolidator.projectRemainingPantry(
                        pantryItems = pantryItems,
                        plannedSlots = reservedBeforeBatch + keptBatchSlots,
                        today = today,
                        estimatePieceWeights = prefs.estimatePieceWeights
                    )
                    val repairPrompt = MealPlanParser.buildWeekPlanPrompt(
                        slotsToGenerate = conflictSlots,
                        alreadyPlannedSlots = alreadyPlanned + finished + keptBatchSlots,
                        pantryItems = repairProjected.remainingItems,
                        targets = targets,
                        preferences = prefs,
                        allergens = profile.allergens,
                        today = today,
                        todayActivityNote = activityNote.takeIf { conflictSlots.any { it.dateIso == today.toString() } },
                        languageGerman = isGerman,
                        recentDishes = recentDishes,
                        depletedPantryNames = repairProjected.depletedItemNames,
                        reservedPantryUsage = repairProjected.reservedUsageByItemId
                    )
                    val repaired = try {
                        requestMeals(repairPrompt, conflictSlots)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: AiError) {
                        emptyMap()
                    }
                    if (repaired.isNotEmpty()) {
                        meals = meals + repaired
                    }
                }
                // The user may have edited the week while the AI was busy: only fill slots that still want a meal.
                val current = mealPlanRepository.getWeek(weekStart).associateBy { it.id }
                val updated = batch.mapNotNull { requested ->
                    val slot = current[requested.id] ?: return@mapNotNull null
                    val unchanged = !slot.cooked && slot.mode == requested.mode &&
                        slot.userPrompt == requested.userPrompt && slot.meal == requested.meal
                    val meal = meals[slot.id]
                    if (!unchanged || meal == null) return@mapNotNull null
                    slot.copy(meal = meal, cooked = false, deductedFromPantry = false, sentToFudAi = false)
                }
                mealPlanRepository.upsertSlots(updated)
                finished += updated
            } catch (e: AiError) {
                if (finished.isEmpty()) throw e
                return WeekPlanResult(finished.size, targetsToGenerate.size, e)
            }
        }
        return WeekPlanResult(finished.size, targetsToGenerate.size)
    }

    private suspend fun earlierUpcomingReservedSlots(weekStart: LocalDate, today: LocalDate): List<MealPlanSlot> {
        if (!weekStart.isAfter(today)) return emptyList()
        val todayIso = today.toString()
        val weekStartIso = weekStart.toString()
        return mealPlanRepository.snapshot().filter {
            !it.cooked &&
                it.mode != MealSlotMode.LEFTOVER &&
                it.meal != null &&
                it.dateIso >= todayIso &&
                it.dateIso < weekStartIso
        }
    }

    /** Only fetched when the variety preference is on, so nothing extra is sent (or computed) otherwise. */
    private suspend fun recentDishesFor(prefs: com.youramon.pantrymon.model.CookingPreferences, today: LocalDate): List<String> =
        if (prefs.varietyPreference) collectRecentDishTitles(savedRecipeRepository, mealPlanRepository, today) else emptyList()

    private fun activityNote(profile: NutritionProfile, health: HealthConnectUiState): String? {
        val summary = profile.visibleActivity(health.todayActivity).promptSummary() ?: return null
        val todayTargets = profile.computeTargets(
            healthWeightKg = health.bodyMetrics.weightKg,
            healthBodyFatFraction = health.bodyMetrics.bodyFatFraction,
            activeCaloriesToday = health.todayActivity.activeCalories
        )
        if (todayTargets.activityBonusCalories <= 0) return "$summary (already covered by the daily target)"
        return "$summary. Today's target is therefore ~${todayTargets.calories} kcal, ${todayTargets.protein}g protein, " +
            "${todayTargets.carbs}g carbs, ${todayTargets.fat}g fat. Favor carbs and protein for recovery."
    }

    /** One silent retry, because an unusable reply is usually fine the second time. */
    private suspend fun requestMeals(prompt: String, slots: List<MealPlanSlot>): Map<String, PlannedMeal> {
        repeat(2) {
            val meals = try {
                val raw = aiRouter.completeText(
                    systemPrompt = null,
                    userPrompt = prompt,
                    jsonOutput = true,
                    minTimeoutSeconds = PLAN_TIMEOUT_SECONDS
                )
                MealPlanParser.assignToSlots(MealPlanParser.parsePlannedMeals(raw), slots)
            } catch (_: AiError.InvalidResponse) {
                emptyMap()
            }
            if (meals.isNotEmpty()) return meals
        }
        throw AiError.InvalidResponse
    }

    suspend fun rerollSlot(
        slot: MealPlanSlot,
        weekStart: LocalDate,
        extraHint: String? = null
    ): PlannedMeal {
        val weekSlots = mealPlanRepository.getWeek(weekStart)
        val sameDayOthers = weekSlots.filter { it.dateIso == slot.dateIso && it.id != slot.id && it.meal != null }
        val weekTitles = weekSlots.mapNotNull { it.meal?.title }

        val hcState = runCatching { healthConnectManager.refresh() }.getOrElse {
            healthConnectManager.state.value
        }
        val profile = settingsStore.currentNutritionProfile()
        val prefs = settingsStore.currentCookingPreferences()
        val pantryItems = pantryRepository.snapshot()
        val targets = profile.computeTargets(
            healthWeightKg = hcState.bodyMetrics.weightKg,
            healthBodyFatFraction = hcState.bodyMetrics.bodyFatFraction
        )
        val today = LocalDate.now(clock)
        val isGerman = Locale.getDefault().language.equals("de", ignoreCase = true)
        val otherWeekReserved = weekSlots.filter {
            it.id != slot.id && !it.cooked && it.mode != MealSlotMode.LEFTOVER && it.meal != null
        }
        val projected = MealPlanShoppingConsolidator.projectRemainingPantry(
            pantryItems = pantryItems,
            plannedSlots = earlierUpcomingReservedSlots(weekStart, today) + otherWeekReserved,
            today = today,
            estimatePieceWeights = prefs.estimatePieceWeights
        )

        val prompt = MealPlanParser.buildSingleSlotRerollPrompt(
            targetSlot = slot,
            extraHint = extraHint,
            sameDayOtherSlots = sameDayOthers,
            weekMealTitles = weekTitles,
            pantryItems = projected.remainingItems,
            targets = targets,
            preferences = prefs,
            allergens = profile.allergens,
            today = today,
            todayActivityNote = activityNote(profile, hcState).takeIf { slot.dateIso == today.toString() },
            languageGerman = isGerman,
            recentDishes = recentDishesFor(prefs, today),
            depletedPantryNames = projected.depletedItemNames,
            reservedPantryUsage = projected.reservedUsageByItemId
        )

        val nextMeal = requestMeals(prompt, listOf(slot)).getValue(slot.id)

        mealPlanRepository.upsertSlot(
            slot.copy(
                meal = nextMeal.copy(instructions = emptyList(), savedRecipeId = null),
                cooked = false,
                deductedFromPantry = false,
                sentToFudAi = false
            )
        )
        return nextMeal
    }

    suspend fun generateDetailedInstructions(slot: MealPlanSlot): List<String> {
        val meal = slot.meal ?: throw AiError.InvalidResponse
        val steps = requestInstructions(meal, slot.servings)
        val updatedMeal = meal.copy(instructions = steps)
        mealPlanRepository.upsertSlot(slot.copy(meal = updatedMeal))

        meal.savedRecipeId?.let { idStr ->
            runCatching { UUID.fromString(idStr) }.getOrNull()?.let { savedId ->
                savedRecipeRepository.updateInstructions(savedId, steps)
            }
        }
        return steps
    }

    suspend fun generateInstructions(recipe: SavedRecipe) {
        savedRecipeRepository.updateInstructions(recipe.id, requestInstructions(recipe.toPlannedMeal(), recipe.servings))
    }

    private suspend fun requestInstructions(meal: PlannedMeal, servings: Double): List<String> {
        val prefs = settingsStore.currentCookingPreferences()
        val isGerman = Locale.getDefault().language.equals("de", ignoreCase = true)

        val prompt = MealPlanParser.buildDetailedInstructionsPrompt(
            meal = meal,
            servings = servings,
            detailLevel = prefs.recipeDetailLevel,
            kitchenEquipment = prefs.kitchenEquipment,
            languageGerman = isGerman
        )
        val raw = aiRouter.completeText(
            systemPrompt = null,
            userPrompt = prompt,
            jsonOutput = true
        )
        return MealPlanParser.parseInstructions(raw)
    }

    suspend fun generateMissingInstructionsForWeek(weekStart: LocalDate): Int {
        val slotsNeedingSteps = mealPlanRepository.getWeek(weekStart).filter { slot ->
            slot.mode != MealSlotMode.LEFTOVER &&
                slot.meal != null &&
                !slot.meal.hasDetailedInstructions
        }
        var count = 0
        for (slot in slotsNeedingSteps) {
            generateDetailedInstructions(slot)
            count++
        }
        return count
    }

    private companion object {
        const val SLOTS_PER_REQUEST = 7
        const val PLAN_TIMEOUT_SECONDS = 120
    }
}
