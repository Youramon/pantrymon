package com.youramon.pantrymon

import com.youramon.pantrymon.ai.ChefContext
import com.youramon.pantrymon.ai.MealPlanParser
import com.youramon.pantrymon.model.CookingPreferences
import com.youramon.pantrymon.model.DailyNutritionSummary
import com.youramon.pantrymon.model.KitchenEquipment
import com.youramon.pantrymon.model.MealPlanSlot
import com.youramon.pantrymon.model.MealSlotType
import com.youramon.pantrymon.model.NutritionProfile
import com.youramon.pantrymon.model.PlannedIngredient
import com.youramon.pantrymon.model.PlannedMeal
import com.youramon.pantrymon.model.RecipeDetailLevel
import com.youramon.pantrymon.model.StoveHeatScale
import com.youramon.pantrymon.model.StoveType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class KitchenEquipmentTest {

    @Test
    fun `unconfigured KitchenEquipment omits prompt sections across all AI prompts`() {
        val equipment = KitchenEquipment()
        assertFalse(equipment.isConfigured)
        assertNull(equipment.promptSummary())

        val prefs = CookingPreferences()
        val targets = NutritionProfile().computeTargets()
        val systemPrompt = ChefContext.buildSystemPrompt(
            profile = NutritionProfile(),
            targets = targets,
            consumedToday = DailyNutritionSummary(),
            pantryItems = emptyList(),
            shoppingItems = emptyList(),
            cookingPreferences = prefs,
            today = LocalDate.of(2026, 12, 15)
        )
        assertFalse(systemPrompt.contains("## Kitchen Equipment"))

        val slot = MealPlanSlot("2026-12-15_lunch", "2026-12-15", MealSlotType.LUNCH)
        val weekPrompt = MealPlanParser.buildWeekPlanPrompt(
            slotsToGenerate = listOf(slot),
            alreadyPlannedSlots = emptyList(),
            pantryItems = emptyList(),
            targets = targets,
            preferences = prefs,
            allergens = emptyList(),
            today = LocalDate.of(2026, 12, 15)
        )
        assertFalse(weekPrompt.contains("## Kitchen Equipment"))

        val rerollPrompt = MealPlanParser.buildSingleSlotRerollPrompt(
            targetSlot = slot,
            extraHint = null,
            sameDayOtherSlots = emptyList(),
            weekMealTitles = emptyList(),
            pantryItems = emptyList(),
            targets = targets,
            preferences = prefs,
            allergens = emptyList(),
            today = LocalDate.of(2026, 12, 15)
        )
        assertFalse(rerollPrompt.contains("## Kitchen Equipment"))

        val stepsPrompt = MealPlanParser.buildDetailedInstructionsPrompt(
            meal = PlannedMeal(title = "Pasta", calories = 500, protein = 20.0, carbs = 70.0, fat = 10.0),
            servings = 1.0,
            detailLevel = RecipeDetailLevel.STANDARD
        )
        assertFalse(stepsPrompt.contains("Kitchen equipment:"))
    }

    @Test
    fun `configured equipment builds clear summary with heat scale, burners, and missing core appliances`() {
        val equipment = KitchenEquipment(
            hasStove = true,
            stoveType = StoveType.INDUCTION,
            stoveHeatScale = StoveHeatScale.ONE_TO_NINE,
            stoveLargeBurners = 2,
            stoveMediumBurners = 0,
            stoveSmallBurners = 2,
            hasOven = false,
            hasAirfryer = true,
            hasMicrowave = true,
            otherAppliances = listOf("rice_cooker", "Thermomix"),
            notes = "4L Airfryer basket"
        )
        assertTrue(equipment.isConfigured)
        val summary = equipment.promptSummary()!!
        assertTrue(summary.contains("induction"))
        assertTrue(summary.contains("levels 1–9"))
        assertTrue(summary.contains("2 large, 2 small burners (4 total)"))
        assertTrue(summary.contains("Airfryer"))
        assertTrue(summary.contains("Microwave"))
        assertTrue(summary.contains("Rice cooker"))
        assertTrue(summary.contains("Thermomix"))
        assertTrue(summary.contains("Not available (do NOT require): Oven"))
        assertTrue(summary.contains("4L Airfryer basket"))
        assertTrue(summary.contains("levels 1–9"))
    }

    @Test
    fun `notes-only configuration does not emit Not available line`() {
        val equipment = KitchenEquipment(notes = "Small kitchenette")
        assertTrue(equipment.isConfigured)
        val summary = equipment.promptSummary()!!
        assertTrue(summary.contains("Equipment notes: Small kitchenette"))
        assertFalse(summary.contains("Not available"))
        assertFalse(summary.contains("Equipment guidance"))
    }

    @Test
    fun `sanitized clamps burner counts and cleans tags and notes`() {
        val raw = KitchenEquipment(
            hasStove = true,
            stoveLargeBurners = 12,
            stoveMediumBurners = -3,
            stoveSmallBurners = 2,
            stoveCustomHeatScale = "  1–14 mit P  ",
            otherAppliances = listOf(" blender ", "BLENDER", "", "Wok"),
            notes = "  Only 1 pan  "
        )
        val clean = raw.sanitized()
        assertEquals(6, clean.stoveLargeBurners)
        assertEquals(0, clean.stoveMediumBurners)
        assertEquals(2, clean.stoveSmallBurners)
        assertEquals("1–14 mit P", clean.stoveCustomHeatScale)
        assertEquals(listOf("blender", "Wok"), clean.otherAppliances)
        assertEquals("Only 1 pan", clean.notes)
    }

    @Test
    fun `configured equipment is injected into ChefContext, WeekPlan, Reroll, and Instructions prompts`() {
        val equipment = KitchenEquipment(
            hasStove = true,
            stoveHeatScale = StoveHeatScale.ONE_TO_NINE,
            stoveLargeBurners = 2,
            stoveSmallBurners = 2,
            hasOven = true,
            ovenHasConvection = true,
            hasAirfryer = true,
            hasMicrowave = true
        )
        val prefs = CookingPreferences(kitchenEquipment = equipment)
        val targets = NutritionProfile().computeTargets()

        val systemPrompt = ChefContext.buildSystemPrompt(
            profile = NutritionProfile(),
            targets = targets,
            consumedToday = DailyNutritionSummary(),
            pantryItems = emptyList(),
            shoppingItems = emptyList(),
            cookingPreferences = prefs,
            today = LocalDate.of(2026, 12, 15)
        )
        assertTrue(systemPrompt.contains("## Kitchen Equipment"))
        assertTrue(systemPrompt.contains("levels 1–9"))
        assertTrue(systemPrompt.contains("Oven (convection)"))

        val slot = MealPlanSlot("2026-12-15_dinner", "2026-12-15", MealSlotType.DINNER)
        val weekPrompt = MealPlanParser.buildWeekPlanPrompt(
            slotsToGenerate = listOf(slot),
            alreadyPlannedSlots = emptyList(),
            pantryItems = emptyList(),
            targets = targets,
            preferences = prefs,
            allergens = emptyList(),
            today = LocalDate.of(2026, 12, 15)
        )
        assertTrue(weekPrompt.contains("## Kitchen Equipment"))
        assertTrue(weekPrompt.contains("2 large, 2 small burners (4 total)"))

        val rerollPrompt = MealPlanParser.buildSingleSlotRerollPrompt(
            targetSlot = slot,
            extraHint = null,
            sameDayOtherSlots = emptyList(),
            weekMealTitles = emptyList(),
            pantryItems = emptyList(),
            targets = targets,
            preferences = prefs,
            allergens = emptyList(),
            today = LocalDate.of(2026, 12, 15)
        )
        assertTrue(rerollPrompt.contains("## Kitchen Equipment"))
        assertTrue(rerollPrompt.contains("Airfryer"))

        val stepsPrompt = MealPlanParser.buildDetailedInstructionsPrompt(
            meal = PlannedMeal(
                title = "Pan-seared Chicken",
                calories = 550,
                protein = 50.0,
                carbs = 20.0,
                fat = 25.0,
                ingredients = listOf(PlannedIngredient("Chicken", 200.0, "g"))
            ),
            servings = 1.0,
            detailLevel = RecipeDetailLevel.DETAILED,
            kitchenEquipment = equipment
        )
        assertTrue(stepsPrompt.contains("Kitchen equipment:"))
        assertTrue(stepsPrompt.contains("levels 1–9"))
    }
}
