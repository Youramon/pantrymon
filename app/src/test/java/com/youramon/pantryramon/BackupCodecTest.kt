package com.youramon.pantryramon

import com.youramon.pantryramon.data.BackupCodec
import com.youramon.pantryramon.data.PantryRamonBackup
import com.youramon.pantryramon.model.CookingPreferences
import com.youramon.pantryramon.model.NutritionProfile
import com.youramon.pantryramon.model.PantryCategory
import com.youramon.pantryramon.model.PantryItem
import com.youramon.pantryramon.model.PantryLocation
import com.youramon.pantryramon.model.RecipeDetailLevel
import com.youramon.pantryramon.model.ShoppingItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCodecTest {
    @Test
    fun roundTripsFullBackupPayload() {
        val original = PantryRamonBackup(
            pantryItems = listOf(
                PantryItem(
                    name = "Haferflocken",
                    quantity = 500.0,
                    unit = "g",
                    location = PantryLocation.PANTRY,
                    category = PantryCategory.GRAINS
                )
            ),
            shoppingItems = listOf(
                ShoppingItem(
                    name = "Milch",
                    quantity = 1.0,
                    unit = "l",
                    category = PantryCategory.DAIRY,
                    targetLocation = PantryLocation.FRIDGE,
                    sourceRecipeTitle = "Porridge"
                )
            ),
            nutritionProfile = NutritionProfile(age = 31, weightKg = 79.0, allergens = listOf("Peanuts")),
            cookingPreferences = CookingPreferences(
                preferredCuisines = listOf("Mediterranean"),
                recipeDetailLevel = RecipeDetailLevel.DETAILED
            )
        )

        val encoded = BackupCodec.encode(original)
        val decoded = BackupCodec.decode(encoded).getOrThrow()

        assertEquals(original.pantryItems.size, decoded.pantryItems.size)
        assertEquals("Haferflocken", decoded.pantryItems.first().name)
        assertEquals("Milch", decoded.shoppingItems.first().name)
        assertEquals("Porridge", decoded.shoppingItems.first().sourceRecipeTitle)
        assertEquals(31, decoded.nutritionProfile.age)
        assertEquals(listOf("Peanuts"), decoded.nutritionProfile.allergens)
        assertEquals(RecipeDetailLevel.DETAILED, decoded.cookingPreferences.recipeDetailLevel)
    }

    @Test
    fun rejectsInvalidBackupFormat() {
        val result = BackupCodec.decode("""{"format":"other-app","version":1}""")
        assertTrue(result.isFailure)
    }

    @Test
    fun decodesV1BackupSafelyWithV2Defaults() {
        val v1Json = """
            {
              "format": "pantryramon-backup",
              "version": 1,
              "exportedAtEpochMs": 1700000000000,
              "pantryItems": [],
              "shoppingItems": []
            }
        """.trimIndent()
        val decoded = BackupCodec.decode(v1Json).getOrThrow()
        assertEquals(1, decoded.version)
        assertTrue(decoded.mealPlanSlots.isEmpty())
        assertTrue(decoded.savedRecipes.isEmpty())
        assertEquals(3, decoded.weeklyPlanTemplate.slotsFor(1).size)
    }
}
