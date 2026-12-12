package com.youramon.pantryramon

import com.youramon.pantryramon.data.MealPlanShoppingConsolidator
import com.youramon.pantryramon.model.MealPlanSlot
import com.youramon.pantryramon.model.MealSlotMode
import com.youramon.pantryramon.model.MealSlotType
import com.youramon.pantryramon.model.PantryCategory
import com.youramon.pantryramon.model.PantryItem
import com.youramon.pantryramon.model.PantryLocation
import com.youramon.pantryramon.model.PlannedIngredient
import com.youramon.pantryramon.model.PlannedMeal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MealPlanShoppingConsolidatorTest {

    @Test
    fun `consolidate sums compatible units across days and scales by servings`() {
        val slots = listOf(
            MealPlanSlot(
                id = "2026-12-14_lunch",
                dateIso = "2026-12-14",
                slotType = MealSlotType.LUNCH,
                servings = 2.0,
                meal = PlannedMeal(
                    title = "Chicken Rice Bowl",
                    ingredients = listOf(
                        PlannedIngredient(
                            name = "Chicken Breast",
                            amount = 150.0,
                            unit = "g",
                            category = PantryCategory.PROTEIN,
                            targetLocation = PantryLocation.FRIDGE
                        ),
                        PlannedIngredient(
                            name = "Broccoli",
                            amount = 200.0,
                            unit = "g",
                            category = PantryCategory.PRODUCE,
                            targetLocation = PantryLocation.FRIDGE
                        )
                    )
                )
            ),
            MealPlanSlot(
                id = "2026-12-16_dinner",
                dateIso = "2026-12-16",
                slotType = MealSlotType.DINNER,
                servings = 1.0,
                meal = PlannedMeal(
                    title = "Chicken Stir Fry",
                    ingredients = listOf(
                        PlannedIngredient(
                            name = "chicken breast",
                            amount = 0.25,
                            unit = "kg",
                            category = PantryCategory.PROTEIN,
                            targetLocation = PantryLocation.FRIDGE
                        )
                    )
                )
            )
        )

        // Chicken: 2*150g + 250g = 550g; Pantry has 200g -> toBuy = 350g
        // Broccoli: 2*200g = 400g; Pantry has 0.5kg -> fully covered (selected = false)
        val pantry = listOf(
            PantryItem(name = "Chicken breast", quantity = 200.0, unit = "g", location = PantryLocation.FRIDGE),
            PantryItem(name = "Broccoli", quantity = 0.5, unit = "kg", location = PantryLocation.FRIDGE)
        )

        val result = MealPlanShoppingConsolidator.consolidate(slots, pantry)
        assertEquals(2, result.size)

        val chicken = result[0]
        assertEquals("Chicken Breast", chicken.name)
        assertEquals(550.0, chicken.totalNeededQty ?: 0.0, 0.01)
        assertEquals("g", chicken.unit)
        assertEquals(200.0, chicken.availableInPantryQty ?: 0.0, 0.01)
        assertEquals(350.0, chicken.toBuyQty ?: 0.0, 0.01)
        assertEquals("g", chicken.toBuyUnit)
        assertFalse(chicken.fullyCoveredByPantry)
        assertTrue(chicken.selected)
        assertEquals(2, chicken.usedInRecipes.size)

        val broccoli = result[1]
        assertEquals("Broccoli", broccoli.name)
        assertEquals(400.0, broccoli.totalNeededQty ?: 0.0, 0.01)
        assertNull(broccoli.toBuyQty)
        assertTrue(broccoli.fullyCoveredByPantry)
        assertFalse(broccoli.selected)
    }

    @Test
    fun `consolidate ignores leftover and cooked slots`() {
        val sourceMeal = PlannedMeal(
            title = "Lentil Curry",
            ingredients = listOf(PlannedIngredient(name = "Red Lentils", amount = 150.0, unit = "g"))
        )
        val slots = listOf(
            MealPlanSlot(
                id = "2026-12-14_dinner",
                dateIso = "2026-12-14",
                slotType = MealSlotType.DINNER,
                servings = 2.0,
                cooked = false,
                meal = sourceMeal
            ),
            MealPlanSlot(
                id = "2026-12-15_lunch",
                dateIso = "2026-12-15",
                slotType = MealSlotType.LUNCH,
                mode = MealSlotMode.LEFTOVER,
                leftoverSourceSlotId = "2026-12-14_dinner",
                meal = null
            ),
            MealPlanSlot(
                id = "2026-12-15_dinner",
                dateIso = "2026-12-15",
                slotType = MealSlotType.DINNER,
                servings = 1.0,
                cooked = true,
                meal = PlannedMeal(
                    title = "Already Eaten Pasta",
                    ingredients = listOf(PlannedIngredient(name = "Spaghetti", amount = 120.0, unit = "g"))
                )
            )
        )

        val result = MealPlanShoppingConsolidator.consolidate(slots, emptyList())
        assertEquals(1, result.size)
        assertEquals("Red Lentils", result[0].name)
        assertEquals(300.0, result[0].toBuyQty ?: 0.0, 0.01)
    }

    @Test
    fun `consolidate preserves needed amount when pantry unit is incompatible`() {
        val slots = listOf(
            MealPlanSlot(
                id = "2026-12-14_lunch",
                dateIso = "2026-12-14",
                slotType = MealSlotType.LUNCH,
                meal = PlannedMeal(
                    title = "Tuna Salad",
                    ingredients = listOf(PlannedIngredient(name = "Tuna", amount = 2.0, unit = "cans"))
                )
            )
        )
        val pantry = listOf(
            PantryItem(name = "Tuna", quantity = 150.0, unit = "g")
        )

        val result = MealPlanShoppingConsolidator.consolidate(slots, pantry)
        assertEquals(1, result.size)
        assertEquals(2.0, result[0].toBuyQty ?: 0.0, 0.01)
        assertEquals("cans", result[0].toBuyUnit)
        assertEquals(150.0, result[0].availableInPantryQty ?: 0.0, 0.01)
        assertEquals("g", result[0].availableInPantryUnit)
        assertFalse(result[0].fullyCoveredByPantry)
        assertTrue(result[0].selected)
    }
}
