package com.youramon.pantrymon

import com.youramon.pantrymon.ai.AiToolCall
import com.youramon.pantrymon.ai.ChefContext
import com.youramon.pantrymon.ai.ChefTools
import com.youramon.pantrymon.ai.MealPlanParser
import com.youramon.pantrymon.model.CookingPreferences
import com.youramon.pantrymon.model.DailyNutritionSummary
import com.youramon.pantrymon.model.MealPlanSlot
import com.youramon.pantrymon.model.MealSlotType
import com.youramon.pantrymon.model.NutritionProfile
import com.youramon.pantrymon.model.PantryItem
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class CookingPrefsNewOptionsTest {
    private val today = LocalDate.of(2026, 12, 17)
    private val fixedClock = Clock.fixed(Instant.parse("2026-12-17T10:00:00Z"), ZoneOffset.UTC)

    @Test fun defaultsAndSanitizeClampLimits() {
        val defaults = CookingPreferences()
        assertFalse(defaults.pantryOnlyMode)
        assertNull(defaults.maxPantryItemsForAi)
        assertFalse(defaults.isConfigured)

        assertEquals(10, CookingPreferences(defaultServings = 99).sanitized().defaultServings)
        assertEquals(1, CookingPreferences(defaultServings = 0).sanitized().defaultServings)
        assertEquals(5, CookingPreferences(maxPantryItemsForAi = 1).sanitized().maxPantryItemsForAi)
        assertEquals(200, CookingPreferences(maxPantryItemsForAi = 500).sanitized().maxPantryItemsForAi)
        assertNull(CookingPreferences(maxPantryItemsForAi = null).sanitized().maxPantryItemsForAi)
    }

    @Test fun nonDefaultsCountAsConfigured() {
        assertTrue(CookingPreferences(includeEatingOut = true).isConfigured)
        assertTrue(CookingPreferences(defaultServings = 3).isConfigured)
        assertTrue(CookingPreferences(pantryOnlyMode = true).isConfigured)
        assertTrue(CookingPreferences(maxPantryItemsForAi = 20).isConfigured)
    }

    @Test fun selectPantryItemsForAiSendsAllByDefaultAndLimitsToSoonestExpiring() {
        val items = (1..120).map { i ->
            val expiry = if (i <= 5) today.plusDays(i.toLong()).toString() else today.plusDays((100 + i).toLong()).toString()
            PantryItem(name = "Item_${i.toString().padStart(3, '0')}", expiresOn = expiry)
        }.reversed()

        val unlimited = CookingPreferences().selectPantryItemsForAi(items, today)
        assertEquals(120, unlimited.size)
        assertEquals("Item_001", unlimited.first().name)

        val limited = CookingPreferences(maxPantryItemsForAi = 20).selectPantryItemsForAi(items, today)
        assertEquals(20, limited.size)
        assertEquals(listOf("Item_001", "Item_002", "Item_003", "Item_004", "Item_005"), limited.take(5).map { it.name })
    }

    @Test fun promptsIncludePantryOnlyOrExpiringPriorityAndRespectLimit() {
        val items = (1..95).map { i ->
            PantryItem(
                name = "Ingredient_${i.toString().padStart(3, '0')}",
                expiresOn = today.plusDays(i.toLong()).toString()
            )
        }
        val targets = NutritionProfile().computeTargets()
        val slot = MealPlanSlot("2026-12-17_dinner", "2026-12-17", MealSlotType.DINNER)

        val defaultPrefs = CookingPreferences()
        val defaultChefPrompt = ChefContext.buildSystemPrompt(
            profile = NutritionProfile(),
            targets = targets,
            consumedToday = DailyNutritionSummary(),
            pantryItems = items,
            shoppingItems = emptyList(),
            cookingPreferences = defaultPrefs,
            today = today
        )
        assertTrue(defaultChefPrompt.contains("HIGHEST priority to items expiring soon"))
        assertFalse(defaultChefPrompt.contains("Pantry-only mode (STRICT)"))

        val defaultWeekPrompt = MealPlanParser.buildWeekPlanPrompt(
            slotsToGenerate = listOf(slot),
            alreadyPlannedSlots = emptyList(),
            pantryItems = items,
            targets = targets,
            preferences = defaultPrefs,
            allergens = emptyList(),
            today = today
        )
        assertTrue(defaultWeekPrompt.contains("## Available Pantry Inventory (95 shown)"))
        assertTrue(defaultWeekPrompt.contains("Ingredient_095"))
        assertTrue(defaultWeekPrompt.contains("HIGHEST priority to items expiring soon"))

        val strictLimitedPrefs = CookingPreferences(pantryOnlyMode = true, maxPantryItemsForAi = 20)
        val strictChefPrompt = ChefContext.buildSystemPrompt(
            profile = NutritionProfile(),
            targets = targets,
            consumedToday = DailyNutritionSummary(),
            pantryItems = items,
            shoppingItems = emptyList(),
            cookingPreferences = strictLimitedPrefs,
            today = today
        )
        assertTrue(strictChefPrompt.contains("AI inventory limited to top 20 soonest-expiring items"))
        assertTrue(strictChefPrompt.contains("Pantry-only mode (STRICT)"))

        val strictWeekPrompt = MealPlanParser.buildWeekPlanPrompt(
            slotsToGenerate = listOf(slot),
            alreadyPlannedSlots = emptyList(),
            pantryItems = items,
            targets = targets,
            preferences = strictLimitedPrefs,
            allergens = emptyList(),
            today = today
        )
        assertTrue(strictWeekPrompt.contains("## Available Pantry Inventory (top 20 of 95 soonest-expiring items)"))
        assertTrue(strictWeekPrompt.contains("Ingredient_001"))
        assertFalse(strictWeekPrompt.contains("Ingredient_025"))
        assertTrue(strictWeekPrompt.contains("Pantry-only mode (STRICT)"))

        val strictRerollPrompt = MealPlanParser.buildSingleSlotRerollPrompt(
            targetSlot = slot,
            extraHint = null,
            sameDayOtherSlots = emptyList(),
            weekMealTitles = emptyList(),
            pantryItems = items,
            targets = targets,
            preferences = strictLimitedPrefs,
            allergens = emptyList(),
            today = today
        )
        assertTrue(strictRerollPrompt.contains("## Available Pantry Inventory (top 20 of 95 soonest-expiring items)"))
        assertTrue(strictRerollPrompt.contains("Pantry-only mode (STRICT)"))
    }

    @Test fun chefToolsReturnsAllWhenUnlimitedAndCapsWhenConfigured() {
        val items = (1..120).map { i ->
            PantryItem(
                name = "Stock_${i.toString().padStart(3, '0')}",
                expiresOn = today.plusDays(i.toLong()).toString()
            )
        }
        val targets = NutritionProfile().computeTargets()
        val consumed = DailyNutritionSummary()

        val unlimitedTools = ChefTools(
            pantryItems = items,
            shoppingItems = emptyList(),
            targets = targets,
            consumedToday = consumed,
            maxPantryItemsForAi = null,
            clock = fixedClock
        )
        val allRes = Json.parseToJsonElement(
            unlimitedTools.execute(AiToolCall("1", "get_pantry_inventory", JsonObject(emptyMap())))
        ).jsonObject
        assertEquals(120, allRes["returned_count"]!!.jsonPrimitive.int)
        assertEquals(120, allRes["items"]!!.jsonArray.size)

        val limitedTools = ChefTools(
            pantryItems = items,
            shoppingItems = emptyList(),
            targets = targets,
            consumedToday = consumed,
            maxPantryItemsForAi = 20,
            clock = fixedClock
        )
        val limitedRes = Json.parseToJsonElement(
            limitedTools.execute(AiToolCall("2", "get_pantry_inventory", JsonObject(emptyMap())))
        ).jsonObject
        assertEquals(20, limitedRes["returned_count"]!!.jsonPrimitive.int)
        assertEquals(20, limitedRes["configured_max_items"]!!.jsonPrimitive.int)
        assertEquals("Stock_001", limitedRes["items"]!!.jsonArray.first().jsonObject["name"]!!.jsonPrimitive.content)
    }
}
