package com.youramon.pantrymon

import com.youramon.pantrymon.ai.AiError
import com.youramon.pantrymon.ai.MealPlanParser
import com.youramon.pantrymon.model.MealPlanSlot
import com.youramon.pantrymon.model.MealSlotType
import com.youramon.pantrymon.model.PantryCategory
import com.youramon.pantrymon.model.PantryLocation
import com.youramon.pantrymon.model.PlannedIngredient
import com.youramon.pantrymon.model.PlannedMeal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class MealPlanParserTest {

    @Test
    fun `parsePlannedMeals parses Variante 1 compact week response without instructions`() {
        val raw = """
            ```json
            {
              "meals": [
                {
                  "slot_id": "2026-12-14_breakfast",
                  "title": "Skyr-Beeren-Bowl",
                  "summary": "Cremiger High-Protein-Start in den Tag.",
                  "prep_time_minutes": 5,
                  "calories": 420,
                  "protein_g": 38,
                  "carbs_g": 45,
                  "fat_g": 8,
                  "fiber_g": 7.5,
                  "ingredients": [
                    {"name": "Skyr", "amount": 250, "unit": "g", "category": "milchprodukte", "target_location": "kühlschrank"},
                    {"name": "Haferflocken", "amount": 50, "unit": "g", "category": "grains", "target_location": "vorrat"}
                  ]
                }
              ]
            }
            ```
        """.trimIndent()

        val parsed = MealPlanParser.parsePlannedMeals(raw)
        assertEquals(1, parsed.size)
        val meal = parsed.getValue("2026-12-14_breakfast")
        assertEquals("Skyr-Beeren-Bowl", meal.title)
        assertEquals(420, meal.calories)
        assertEquals(38.0, meal.protein, 0.01)
        assertFalse(meal.hasDetailedInstructions)
        assertTrue(meal.instructions.isEmpty())
        assertEquals(2, meal.ingredients.size)
        assertEquals(PantryCategory.DAIRY, meal.ingredients[0].category)
        assertEquals(PantryLocation.FRIDGE, meal.ingredients[0].targetLocation)
        assertEquals(PantryLocation.PANTRY, meal.ingredients[1].targetLocation)
    }

    @Test
    fun `parseInstructions handles JSON array and plain-text numbered fallback`() {
        val jsonRaw = """{"instructions":["Zwiebeln würfeln.","5 Min anbraten.","Mit Brühe ablöschen."]}"""
        val steps1 = MealPlanParser.parseInstructions(jsonRaw)
        assertEquals(listOf("Zwiebeln würfeln.", "5 Min anbraten.", "Mit Brühe ablöschen."), steps1)

        val plainRaw = """
            1. Ofen auf 200 Grad vorheizen.
            2. Gemüse 20 Minuten rösten.
            - Mit Kräutern servieren.
        """.trimIndent()
        val steps2 = MealPlanParser.parseInstructions(plainRaw)
        assertEquals(3, steps2.size)
        assertEquals("Ofen auf 200 Grad vorheizen.", steps2[0])

        assertThrows(AiError.InvalidResponse::class.java) {
            MealPlanParser.parseInstructions("{}")
        }
    }

    @Test
    fun `PlannedMeal toChefMealProposal scales macros and ingredients cleanly by servings`() {
        val meal = PlannedMeal(
            title = "Lachs mit Reis",
            summary = "Ausgewogen und schnell.",
            prepTimeMinutes = 25,
            calories = 600,
            protein = 40.0,
            carbs = 55.0,
            fat = 22.0,
            fiber = 4.0,
            ingredients = listOf(
                PlannedIngredient(name = "Lachsfilet", amount = 180.0, unit = "g"),
                PlannedIngredient(name = "Basmatireis", amount = 80.0, unit = "g")
            ),
            instructions = listOf("Reis kochen.", "Lachs braten.")
        )

        val proposal = meal.toChefMealProposal(slotType = MealSlotType.DINNER, servings = 2.0)
        assertEquals(1200, proposal.calories)
        assertEquals(80.0, proposal.protein, 0.01)
        assertEquals(2.0, proposal.servings, 0.01)
        assertEquals(360.0, proposal.pantryIngredients[0].amount ?: 0.0, 0.01)
        assertEquals(2, proposal.instructions.size)
    }

    private fun meal(id: String) =
        """{"slot_id":"$id","title":"Dish $id","calories":500,"ingredients":[{"name":"Rice","amount":80,"unit":"g"}]}"""

    @Test
    fun `parsePlannedMeals keeps complete meals of a truncated reply`() {
        val raw = """{"meals":[${meal("a")},${meal("b")},{"slot_id":"c","title":"Dish c","ingr"""
        assertEquals(listOf("a", "b"), MealPlanParser.parsePlannedMeals(raw).keys.toList())
    }

    @Test
    fun `parsePlannedMeals tolerates thinking blocks and trailing commas`() {
        val raw = "<think>Maybe {\"meals\": []} or {so}?</think>\n{\"meals\":[${meal("a")},],}"
        assertEquals(listOf("a"), MealPlanParser.parsePlannedMeals(raw).keys.toList())
    }

    @Test
    fun `parsePlannedMeals reports unusable replies as InvalidResponse`() {
        listOf("", "Sorry, I can't.", "{}", "[]", "null", "{\"meals\":[1,null]}", "{\"meals\":{}}").forEach { raw ->
            assertThrows(raw, AiError.InvalidResponse::class.java) { MealPlanParser.parsePlannedMeals(raw) }
        }
    }

    @Test
    fun `assignToSlots accepts altered ids but never swaps days`() {
        val monday = MealPlanSlot("2026-12-14_lunch", "2026-12-14", MealSlotType.LUNCH)
        val tuesday = MealPlanSlot("2026-12-15_lunch", "2026-12-15", MealSlotType.LUNCH)
        val parsed = MealPlanParser.parsePlannedMeals("[${meal("Tue 2026-12-15 Lunch")}]")
        assertEquals(setOf(tuesday.id), MealPlanParser.assignToSlots(parsed, listOf(monday, tuesday)).keys)

        val withoutIds = MealPlanParser.parsePlannedMeals("""[{"title":"A"},{"title":"B"}]""")
        val assigned = MealPlanParser.assignToSlots(withoutIds, listOf(monday, tuesday))
        assertEquals("A", assigned.getValue(monday.id).title)
        assertEquals("B", assigned.getValue(tuesday.id).title)
    }

    @Test
    fun `planner prompts include finite stock budget rules, reserved usages, and depleted items`() {
        val coconut = com.youramon.pantrymon.model.PantryItem(
            name = "Kokosmilch",
            quantity = 1.0,
            unit = "cans",
            location = PantryLocation.PANTRY
        )
        val targets = com.youramon.pantrymon.model.NutritionProfile().computeTargets()
        val slot = MealPlanSlot("2026-12-20_dinner", "2026-12-20", MealSlotType.DINNER)
        val earlierSlot = MealPlanSlot(
            id = "2026-12-19_lunch",
            dateIso = "2026-12-19",
            slotType = MealSlotType.LUNCH,
            meal = PlannedMeal(title = "Lachs-Bowl", calories = 600, protein = 40.0)
        )
        val prefs = com.youramon.pantrymon.model.CookingPreferences(pantryOnlyMode = true)
        val today = java.time.LocalDate.of(2026, 12, 19)

        val weekPrompt = MealPlanParser.buildWeekPlanPrompt(
            slotsToGenerate = listOf(slot),
            alreadyPlannedSlots = listOf(earlierSlot),
            pantryItems = listOf(coconut),
            targets = targets,
            preferences = prefs,
            allergens = emptyList(),
            today = today,
            depletedPantryNames = listOf("Lachsfilet"),
            reservedPantryUsage = mapOf(coconut.id to "200 ml")
        )
        assertTrue(weekPrompt.contains("FINITE remaining stock budget"))
        assertTrue(weekPrompt.contains("ingredient_amount × servings"))
        assertTrue(weekPrompt.contains("do NOT exceed the listed remaining stock quantities"))
        assertTrue(weekPrompt.contains("ALREADY deducted from Available Pantry Inventory below"))
        assertTrue(weekPrompt.contains("[already used in planned meals: 200 ml]"))
        assertTrue(weekPrompt.contains("## Already Depleted by Earlier Planned Meals"))
        assertTrue(weekPrompt.contains("Lachsfilet"))

        val rerollPrompt = MealPlanParser.buildSingleSlotRerollPrompt(
            targetSlot = slot,
            extraHint = null,
            sameDayOtherSlots = emptyList(),
            weekMealTitles = listOf("Lachs-Bowl"),
            pantryItems = listOf(coconut),
            targets = targets,
            preferences = prefs,
            allergens = emptyList(),
            today = today,
            depletedPantryNames = listOf("Lachsfilet"),
            reservedPantryUsage = mapOf(coconut.id to "200 ml")
        )
        assertTrue(rerollPrompt.contains("ALREADY excludes quantities reserved by other planned meals"))
        assertTrue(rerollPrompt.contains("[already used in planned meals: 200 ml]"))
        assertTrue(rerollPrompt.contains("## Already Depleted by Earlier Planned Meals"))
        assertTrue(rerollPrompt.contains("Lachsfilet"))
    }

    @Test
    fun `parser converts optional pieces field and formats dual unit display while prompts mention unit matching`() {
        val raw = """
            {"meals":[{"slot_id":"s1","title":"Karottensuppe","calories":320,"protein_g":10,"carbs_g":40,"fat_g":12,
              "ingredients":[{"name":"Karotten","amount":200,"unit":"g","pieces":2,"category":"produce","target_location":"fridge"}]}]}
        """.trimIndent()
        val parsed = MealPlanParser.parsePlannedMeals(raw).getValue("s1")
        val ing = parsed.ingredients.single()
        assertEquals(2.0, ing.amount ?: 0.0, 0.001)
        assertEquals("pcs", ing.unit)
        assertEquals(200.0, ing.grams ?: 0.0, 0.001)
        assertEquals("Karotten (2 pcs · ~200 g)", ing.formattedSummary(1.0))

        val chefUsage = com.youramon.pantrymon.model.ChefIngredientUsage(
            name = "Karotten", amount = 2.0, unit = "pcs", grams = 180.0
        )
        assertEquals("Karotten (2 pcs · ~180 g)", chefUsage.formattedSummary())

        val slot = MealPlanSlot(id = "s1", dateIso = "2026-12-19", slotType = MealSlotType.DINNER)
        val targets = com.youramon.pantrymon.model.NutritionProfile().computeTargets()
        val weekPrompt = MealPlanParser.buildWeekPlanPrompt(
            slotsToGenerate = listOf(slot),
            alreadyPlannedSlots = emptyList(),
            pantryItems = emptyList(),
            targets = targets,
            preferences = com.youramon.pantrymon.model.CookingPreferences(),
            allergens = emptyList(),
            today = java.time.LocalDate.of(2026, 12, 19)
        )
        assertTrue(weekPrompt.contains("use the EXACT unit listed in Available Pantry Inventory"))

        val rerollPrompt = MealPlanParser.buildSingleSlotRerollPrompt(
            targetSlot = slot,
            extraHint = null,
            sameDayOtherSlots = emptyList(),
            weekMealTitles = emptyList(),
            pantryItems = emptyList(),
            targets = targets,
            preferences = com.youramon.pantrymon.model.CookingPreferences(),
            allergens = emptyList(),
            today = java.time.LocalDate.of(2026, 12, 19)
        )
        assertTrue(rerollPrompt.contains("Match each pantry item's unit from Available Pantry Inventory"))

        val proposeTool = com.youramon.pantrymon.ai.ChefTools.TOOL_DEFINITIONS.single { it.name == "propose_meal_recipe" }
        assertTrue(proposeTool.parametersSchema.toString().contains("Match each item's unit from get_pantry_inventory"))
    }
}
