package com.youramon.pantrymon

import com.youramon.pantrymon.ai.ChefContext
import com.youramon.pantrymon.ai.MealPlanParser
import com.youramon.pantrymon.ai.recentDishesPromptLine
import com.youramon.pantrymon.model.CookingPreferences
import com.youramon.pantrymon.model.DailyNutritionSummary
import com.youramon.pantrymon.model.MealPlanSlot
import com.youramon.pantrymon.model.MealSlotType
import com.youramon.pantrymon.model.NutritionProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class RecentDishesPromptTest {
    private fun chefPrompt(prefs: CookingPreferences, dishes: List<String>) = ChefContext.buildSystemPrompt(
        profile = NutritionProfile(),
        targets = NutritionProfile().computeTargets(),
        consumedToday = DailyNutritionSummary(),
        pantryItems = emptyList(),
        shoppingItems = emptyList(),
        cookingPreferences = prefs,
        today = LocalDate.of(2026, 12, 15),
        recentDishes = dishes
    )

    private fun weekPrompt(prefs: CookingPreferences, dishes: List<String>) = MealPlanParser.buildWeekPlanPrompt(
        slotsToGenerate = listOf(MealPlanSlot("2026-12-15_lunch", "2026-12-15", MealSlotType.LUNCH)),
        alreadyPlannedSlots = emptyList(),
        pantryItems = emptyList(),
        targets = NutritionProfile().computeTargets(),
        preferences = prefs,
        allergens = emptyList(),
        today = LocalDate.of(2026, 12, 15),
        languageGerman = false,
        recentDishes = dishes
    )

    @Test
    fun emptyHistoryYieldsNull() {
        assertNull(recentDishesPromptLine(emptyList()))
        assertNull(recentDishesPromptLine(listOf("  ", "")))
    }

    @Test
    fun dedupesTrimsAndCapsAtEight() {
        val titles = listOf(" Shakshuka ", "shakshuka") + (1..10).map { "Gericht $it" }
        val line = recentDishesPromptLine(titles)!!
        assertEquals(
            "- Recently cooked (avoid repeating, suggest new ideas): Shakshuka, Gericht 1, Gericht 2, Gericht 3, Gericht 4, Gericht 5, Gericht 6, Gericht 7",
            line
        )
    }

    @Test
    fun linePresentOnlyWhenVarietyOn() {
        val on = CookingPreferences(varietyPreference = true)
        val off = CookingPreferences(varietyPreference = false)
        assertTrue(chefPrompt(on, listOf("Shakshuka")).contains("Recently cooked (avoid repeating, suggest new ideas): Shakshuka"))
        assertFalse(chefPrompt(off, listOf("Shakshuka")).contains("Shakshuka"))
        assertTrue(weekPrompt(on, listOf("Shakshuka")).contains("Recently cooked (avoid repeating, suggest new ideas): Shakshuka"))
        assertFalse(weekPrompt(off, listOf("Shakshuka")).contains("Shakshuka"))
        assertFalse(weekPrompt(on, emptyList()).contains("Recently cooked"))
    }
}
