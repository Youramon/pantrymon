package com.youramon.pantrymon

import com.youramon.pantrymon.data.BackupCodec
import com.youramon.pantrymon.data.PantrymonBackup
import com.youramon.pantrymon.model.CookingPreferences
import com.youramon.pantrymon.model.KitchenEquipment
import com.youramon.pantrymon.model.NutritionProfile
import com.youramon.pantrymon.model.PantryCategory
import com.youramon.pantrymon.model.PantryItem
import com.youramon.pantrymon.model.PantryLocation
import com.youramon.pantrymon.model.RecipeDetailLevel
import com.youramon.pantrymon.model.ShoppingItem
import com.youramon.pantrymon.model.StoveHeatScale
import com.youramon.pantrymon.model.StoveType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCodecTest {
    @Test
    fun roundTripsFullBackupPayload() {
        val original = PantrymonBackup(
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
                recipeDetailLevel = RecipeDetailLevel.DETAILED,
                pantryOnlyMode = true,
                maxPantryItemsForAi = 20,
                kitchenEquipment = KitchenEquipment(
                    hasStove = true,
                    stoveType = StoveType.INDUCTION,
                    stoveHeatScale = StoveHeatScale.ONE_TO_NINE,
                    stoveLargeBurners = 2,
                    stoveSmallBurners = 2,
                    hasOven = true,
                    ovenHasConvection = true,
                    hasAirfryer = true,
                    hasMicrowave = true,
                    otherAppliances = listOf("rice_cooker"),
                    notes = "4L basket"
                )
            )
        )

        val encoded = BackupCodec.encode(original)
        val decoded = BackupCodec.decode(encoded).getOrThrow()

        assertEquals(PantrymonBackup.FORMAT, decoded.format)
        assertEquals(original.pantryItems.size, decoded.pantryItems.size)
        assertEquals("Haferflocken", decoded.pantryItems.first().name)
        assertEquals("Milch", decoded.shoppingItems.first().name)
        assertEquals("Porridge", decoded.shoppingItems.first().sourceRecipeTitle)
        assertEquals(31, decoded.nutritionProfile.age)
        assertEquals(listOf("Peanuts"), decoded.nutritionProfile.allergens)
        assertEquals(RecipeDetailLevel.DETAILED, decoded.cookingPreferences.recipeDetailLevel)
        assertTrue(decoded.cookingPreferences.pantryOnlyMode)
        assertEquals(20, decoded.cookingPreferences.maxPantryItemsForAi)
        val equip = decoded.cookingPreferences.kitchenEquipment
        assertTrue(equip.hasStove)
        assertEquals(StoveType.INDUCTION, equip.stoveType)
        assertEquals(StoveHeatScale.ONE_TO_NINE, equip.stoveHeatScale)
        assertEquals(2, equip.stoveLargeBurners)
        assertEquals(2, equip.stoveSmallBurners)
        assertTrue(equip.hasOven && equip.ovenHasConvection)
        assertTrue(equip.hasAirfryer)
        assertTrue(equip.hasMicrowave)
        assertEquals(listOf("rice_cooker"), equip.otherAppliances)
        assertEquals("4L basket", equip.notes)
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
        assertFalse(decoded.cookingPreferences.pantryOnlyMode)
        assertEquals(null, decoded.cookingPreferences.maxPantryItemsForAi)
        assertFalse(decoded.cookingPreferences.kitchenEquipment.isConfigured)
    }
}
