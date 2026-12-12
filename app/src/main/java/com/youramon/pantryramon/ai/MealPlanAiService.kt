package com.youramon.pantryramon.ai

import com.youramon.pantryramon.data.MealPlanRepository
import com.youramon.pantryramon.data.PantryRepository
import com.youramon.pantryramon.data.SavedRecipeRepository
import com.youramon.pantryramon.data.SettingsStore
import com.youramon.pantryramon.integration.HealthConnectManager
import com.youramon.pantryramon.model.MealPlanSlot
import com.youramon.pantryramon.model.MealSlotMode
import com.youramon.pantryramon.model.PlannedMeal
import java.time.Clock
import java.time.LocalDate
import java.util.Locale
import java.util.UUID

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
    ): Int {
        val weekSlots = mealPlanRepository.getWeek(weekStart)
        val targetsToGenerate = weekSlots.filter { slot ->
            if (slot.cooked) return@filter false
            when (slot.mode) {
                MealSlotMode.AI_GENERATE -> overwriteExisting || slot.meal == null
                MealSlotMode.FIXED_RECIPE -> slot.meal == null && !slot.userPrompt.isNullOrBlank()
                MealSlotMode.LEFTOVER -> false
            }
        }
        if (targetsToGenerate.isEmpty()) return 0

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

        val prompt = MealPlanParser.buildWeekPlanPrompt(
            slotsToGenerate = targetsToGenerate,
            alreadyPlannedSlots = alreadyPlanned,
            pantryItems = pantryItems,
            targets = targets,
            preferences = prefs,
            allergens = profile.allergens,
            today = today,
            languageGerman = isGerman
        )

        val raw = aiRouter.completeText(
            systemPrompt = null,
            userPrompt = prompt,
            jsonOutput = true
        )
        val parsedBySlotId = MealPlanParser.parsePlannedMeals(raw)

        val updatedSlots = mutableListOf<MealPlanSlot>()
        for (slot in targetsToGenerate) {
            val generatedMeal = parsedBySlotId[slot.id]
                ?: if (targetsToGenerate.size == 1 && parsedBySlotId.size == 1) parsedBySlotId.values.first() else null
            if (generatedMeal != null) {
                updatedSlots += slot.copy(
                    meal = generatedMeal,
                    cooked = false,
                    deductedFromPantry = false,
                    sentToFudAi = false
                )
            }
        }
        if (updatedSlots.isEmpty()) throw AiError.InvalidResponse

        mealPlanRepository.upsertSlots(updatedSlots)
        return updatedSlots.size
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

        val prompt = MealPlanParser.buildSingleSlotRerollPrompt(
            targetSlot = slot,
            extraHint = extraHint,
            sameDayOtherSlots = sameDayOthers,
            weekMealTitles = weekTitles,
            pantryItems = pantryItems,
            targets = targets,
            preferences = prefs,
            allergens = profile.allergens,
            today = today,
            languageGerman = isGerman
        )

        val raw = aiRouter.completeText(
            systemPrompt = null,
            userPrompt = prompt,
            jsonOutput = true
        )
        val parsed = MealPlanParser.parsePlannedMeals(raw)
        val nextMeal = parsed[slot.id] ?: parsed.values.firstOrNull() ?: throw AiError.InvalidResponse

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
        val prefs = settingsStore.currentCookingPreferences()
        val isGerman = Locale.getDefault().language.equals("de", ignoreCase = true)

        val prompt = MealPlanParser.buildDetailedInstructionsPrompt(
            meal = meal,
            servings = slot.servings,
            detailLevel = prefs.recipeDetailLevel,
            languageGerman = isGerman
        )
        val raw = aiRouter.completeText(
            systemPrompt = null,
            userPrompt = prompt,
            jsonOutput = true
        )
        val steps = MealPlanParser.parseInstructions(raw)
        val updatedMeal = meal.copy(instructions = steps)
        mealPlanRepository.upsertSlot(slot.copy(meal = updatedMeal))

        meal.savedRecipeId?.let { idStr ->
            runCatching { UUID.fromString(idStr) }.getOrNull()?.let { savedId ->
                savedRecipeRepository.updateInstructions(savedId, steps)
            }
        }
        return steps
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
}
