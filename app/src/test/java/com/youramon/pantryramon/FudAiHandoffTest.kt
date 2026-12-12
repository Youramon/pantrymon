package com.youramon.pantryramon

import com.youramon.pantryramon.integration.FudAiHandoff
import com.youramon.pantryramon.model.ChefIngredientUsage
import com.youramon.pantryramon.model.ChefMealProposal
import com.youramon.pantryramon.model.MealTypeHint
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class FudAiHandoffTest {
    @Test
    fun deepLinkMatchesFudAiMealShareSchemaExactly() {
        val proposal = ChefMealProposal(
            name = "Skyr Chicken Bowl",
            mealType = MealTypeHint.DINNER,
            servings = 1.0,
            prepTimeMinutes = 15,
            calories = 640,
            protein = 62.5,
            carbs = 54.0,
            fat = 16.0,
            fiber = 9.5,
            sodium = 720.0,
            pantryIngredients = listOf(
                ChefIngredientUsage(name = "Hähnchenbrust", amount = 200.0, unit = "g", calories = 220, protein = 46.0, carbs = 0.0, fat = 2.5),
                ChefIngredientUsage(name = "Reis", amount = 0.1, unit = "kg", calories = 350, protein = 7.0, carbs = 77.0, fat = 1.0)
            ),
            instructions = listOf("Hähnchen anbraten.", "Mit Reis servieren."),
            whyItFits = "Deckt dein Proteinziel."
        )

        val uriString = FudAiHandoff.buildDeepLink(proposal)
        assertTrue(uriString.startsWith("fudai://add-meal?d="))

        val encoded = uriString.substringAfter("?d=")
        val decodedJson = String(Base64.getUrlDecoder().decode(encoded), Charsets.UTF_8)
        val root = JSONObject(decodedJson)

        assertEquals(1, root.getInt("v"))
        val meals = root.getJSONArray("meals")
        assertEquals(1, meals.length())

        val meal = meals.getJSONObject(0)
        assertEquals("Skyr Chicken Bowl", meal.getString("name"))
        assertEquals(640, meal.getInt("calories"))
        assertEquals(62.5, meal.getDouble("protein"), 0.01)
        assertEquals("dinner", meal.getString("mealType"))
        assertEquals(9.5, meal.getDouble("fiber"), 0.01)
        assertEquals(300.0, meal.getDouble("servingSizeGrams"), 0.01)

        val ingredients = meal.getJSONArray("ingredients")
        assertEquals(2, ingredients.length())
        assertEquals("Hähnchenbrust", ingredients.getJSONObject(0).getString("name"))
        assertEquals(200.0, ingredients.getJSONObject(0).getDouble("grams"), 0.01)
        assertEquals("Reis", ingredients.getJSONObject(1).getString("name"))
        assertEquals(100.0, ingredients.getJSONObject(1).getDouble("grams"), 0.01)
    }

    @Test
    fun formatDetailedRecipeTextProducesReadableFallback() {
        val proposal = ChefMealProposal(
            name = "Quark-Beeren-Bowl",
            calories = 420,
            protein = 40.0,
            carbs = 38.0,
            fat = 8.0,
            prepTimeMinutes = 5,
            pantryIngredients = listOf(ChefIngredientUsage(name = "Magerquark", amount = 250.0, unit = "g")),
            missingIngredients = listOf(ChefIngredientUsage(name = "Blaubeeren", amount = 100.0, unit = "g")),
            instructions = listOf("Alles verrühren.")
        )
        val germanText = FudAiHandoff.formatDetailedRecipeText(proposal, german = true)
        assertTrue(germanText.contains("Quark-Beeren-Bowl"))
        assertTrue(germanText.contains("420 kcal"))
        assertTrue(germanText.contains("Zutaten:"))
        assertTrue(germanText.contains("Zubereitung:"))
    }
}
