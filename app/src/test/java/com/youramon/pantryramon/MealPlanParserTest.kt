package com.youramon.pantryramon

import com.youramon.pantryramon.ai.AiError
import com.youramon.pantryramon.ai.MealPlanParser
import com.youramon.pantryramon.model.MealSlotType
import com.youramon.pantryramon.model.PantryCategory
import com.youramon.pantryramon.model.PantryLocation
import com.youramon.pantryramon.model.PlannedIngredient
import com.youramon.pantryramon.model.PlannedMeal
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
}
