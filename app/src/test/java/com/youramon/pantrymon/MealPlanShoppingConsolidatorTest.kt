package com.youramon.pantrymon

import com.youramon.pantrymon.data.MealPlanShoppingConsolidator
import com.youramon.pantrymon.model.MealPlanSlot
import com.youramon.pantrymon.model.MealSlotMode
import com.youramon.pantrymon.model.MealSlotType
import com.youramon.pantrymon.model.PantryCategory
import com.youramon.pantrymon.model.PantryItem
import com.youramon.pantrymon.model.PantryLocation
import com.youramon.pantrymon.model.PlannedIngredient
import com.youramon.pantrymon.model.PlannedMeal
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

    @Test
    fun `projectRemainingPantry depletes expiring items, scales servings, converts units, and ignores cooked and leftovers`() {
        val today = java.time.LocalDate.of(2026, 12, 19)
        val pantry = listOf(
            PantryItem(
                name = "Lachsfilet",
                quantity = 250.0,
                unit = "g",
                category = PantryCategory.PROTEIN,
                expiresOn = today.plusDays(1).toString()
            ),
            PantryItem(
                name = "Hähnchenbrust",
                quantity = 0.5,
                unit = "kg",
                category = PantryCategory.PROTEIN,
                expiresOn = today.plusDays(2).toString()
            ),
            PantryItem(
                name = "Mozzarella",
                quantity = 1.0,
                unit = "pack",
                category = PantryCategory.DAIRY,
                expiresOn = today.plusDays(1).toString()
            ),
            PantryItem(
                name = "Mozzarella",
                quantity = 1.0,
                unit = "pack",
                category = PantryCategory.DAIRY,
                expiresOn = today.plusDays(10).toString()
            ),
            PantryItem(
                name = "Avocado",
                quantity = 2.0,
                unit = null,
                category = PantryCategory.PRODUCE,
                expiresOn = today.plusDays(3).toString()
            ),
            PantryItem(
                name = "Kokosmilch",
                quantity = 1.0,
                unit = "cans",
                category = PantryCategory.CANNED_DRY
            ),
            PantryItem(
                name = "Salz",
                quantity = 100.0,
                unit = "g",
                category = PantryCategory.SPICES_CONDIMENTS
            )
        )

        val slots = listOf(
            MealPlanSlot(
                id = "2026-12-19_lunch",
                dateIso = "2026-12-19",
                slotType = MealSlotType.LUNCH,
                servings = 2.0,
                meal = PlannedMeal(
                    title = "Lachs & Hähnchen Bowl",
                    ingredients = listOf(
                        PlannedIngredient(name = "Lachsfilet", amount = 125.0, unit = "g"),
                        PlannedIngredient(name = "Hähnchenbrust", amount = 150.0, unit = "g"),
                        PlannedIngredient(name = "Mozzarella", amount = 0.5, unit = "pack"),
                        PlannedIngredient(name = "Avocado", amount = 0.5, unit = "pcs"),
                        PlannedIngredient(name = "Kokosmilch", amount = 100.0, unit = "ml"),
                        PlannedIngredient(name = "Salz", amount = 1.0, unit = "tsp")
                    )
                )
            ),
            MealPlanSlot(
                id = "2026-12-20_lunch",
                dateIso = "2026-12-20",
                slotType = MealSlotType.LUNCH,
                mode = MealSlotMode.LEFTOVER,
                leftoverSourceSlotId = "2026-12-19_lunch",
                meal = null
            ),
            MealPlanSlot(
                id = "2026-12-19_dinner",
                dateIso = "2026-12-19",
                slotType = MealSlotType.DINNER,
                servings = 1.0,
                cooked = true,
                meal = PlannedMeal(
                    title = "Already cooked",
                    ingredients = listOf(PlannedIngredient(name = "Hähnchenbrust", amount = 200.0, unit = "g"))
                )
            )
        )

        val projected = MealPlanShoppingConsolidator.projectRemainingPantry(pantry, slots, today)

        // Lachsfilet fully depleted (2 * 125g = 250g)
        assertEquals(listOf("Lachsfilet"), projected.depletedItemNames)
        assertTrue(projected.remainingItems.none { it.name == "Lachsfilet" })

        // Hähnchenbrust reduced from 0.5 kg to 200 g (cooked dinner ignored!)
        val chicken = projected.remainingItems.single { it.name == "Hähnchenbrust" }
        assertEquals(200.0, chicken.quantity ?: 0.0, 0.01)
        assertEquals("g", chicken.unit)

        // Soonest-expiring Mozzarella pack fully consumed, later pack still present and NOT depleted
        val mozzarellaPacks = projected.remainingItems.filter { it.name == "Mozzarella" }
        assertEquals(1, mozzarellaPacks.size)
        assertEquals(today.plusDays(10).toString(), mozzarellaPacks.single().expiresOn)
        assertFalse("Mozzarella" in projected.depletedItemNames)

        // Null-unit pantry item subtracts "pcs" cleanly (2 - 2*0.5 = 1)
        val avocado = projected.remainingItems.single { it.name == "Avocado" }
        assertEquals(1.0, avocado.quantity ?: 0.0, 0.01)
        assertNull(avocado.unit)

        // Incompatible unit recorded for non-spice item, ignored for SPICES_CONDIMENTS
        val coconutMilk = projected.remainingItems.single { it.name == "Kokosmilch" }
        val salt = projected.remainingItems.single { it.name == "Salz" }
        assertEquals("200 ml", projected.reservedUsageByItemId[coconutMilk.id])
        assertNull(projected.reservedUsageByItemId[salt.id])
    }

    @Test
    fun `findIntraBatchOverusedSlotIds flags reused depleted items while allowing valid splits and honoring overrides`() {
        val today = java.time.LocalDate.of(2026, 12, 19)
        val pantry = listOf(
            PantryItem(
                name = "Lachsfilet",
                quantity = 250.0,
                unit = "g",
                category = PantryCategory.PROTEIN,
                expiresOn = today.plusDays(1).toString()
            ),
            PantryItem(
                name = "Hähnchenbrust",
                quantity = 500.0,
                unit = "g",
                category = PantryCategory.PROTEIN,
                expiresOn = today.plusDays(3).toString()
            ),
            PantryItem(
                name = "Currypaste",
                quantity = 1.0,
                unit = "jar",
                category = PantryCategory.SPICES_CONDIMENTS,
                expiresOn = today.plusDays(2).toString()
            )
        )

        val satLunch = MealPlanSlot("2026-12-19_lunch", "2026-12-19", MealSlotType.LUNCH)
        val sunDinner = MealPlanSlot("2026-12-20_dinner", "2026-12-20", MealSlotType.DINNER)
        val mealsReusingSalmon = mapOf(
            satLunch.id to PlannedMeal(
                title = "Lachs-Bowl",
                ingredients = listOf(
                    PlannedIngredient(name = "Lachsfilet", amount = 250.0, unit = "g"),
                    PlannedIngredient(name = "Currypaste", amount = 2.0, unit = "tbsp", category = PantryCategory.SPICES_CONDIMENTS)
                )
            ),
            sunDinner.id to PlannedMeal(
                title = "Lachs-Pasta",
                ingredients = listOf(
                    PlannedIngredient(name = "Lachsfilet", amount = 200.0, unit = "g"),
                    PlannedIngredient(name = "Currypaste", amount = 1.0, unit = "tbsp", category = PantryCategory.SPICES_CONDIMENTS)
                )
            )
        )
        assertEquals(
            setOf(sunDinner.id),
            MealPlanShoppingConsolidator.findIntraBatchOverusedSlotIds(
                batch = listOf(satLunch, sunDinner),
                generatedMeals = mealsReusingSalmon,
                availablePantry = pantry,
                today = today
            )
        )

        // Valid split of 500g chicken + reusable spice produces no conflict
        val validSplitMeals = mapOf(
            satLunch.id to PlannedMeal(
                title = "Chicken Wrap",
                ingredients = listOf(
                    PlannedIngredient(name = "Hähnchenbrust", amount = 250.0, unit = "g"),
                    PlannedIngredient(name = "Currypaste", amount = 1.0, unit = "tbsp", category = PantryCategory.SPICES_CONDIMENTS)
                )
            ),
            sunDinner.id to PlannedMeal(
                title = "Chicken Curry",
                ingredients = listOf(
                    PlannedIngredient(name = "Hähnchenbrust", amount = 250.0, unit = "g"),
                    PlannedIngredient(name = "Currypaste", amount = 1.0, unit = "tbsp", category = PantryCategory.SPICES_CONDIMENTS)
                )
            )
        )
        assertTrue(
            MealPlanShoppingConsolidator.findIntraBatchOverusedSlotIds(
                batch = listOf(satLunch, sunDinner),
                generatedMeals = validSplitMeals,
                availablePantry = pantry,
                today = today
            ).isEmpty()
        )

        // FIXED_RECIPE and explicit userPrompt override skip conflict flagging
        val fixedSun = sunDinner.copy(mode = MealSlotMode.FIXED_RECIPE)
        assertTrue(
            MealPlanShoppingConsolidator.findIntraBatchOverusedSlotIds(
                batch = listOf(satLunch, fixedSun),
                generatedMeals = mealsReusingSalmon,
                availablePantry = pantry,
                today = today
            ).isEmpty()
        )
        val promptedSun = sunDinner.copy(userPrompt = "Unbedingt mit Lachsfilet")
        assertTrue(
            MealPlanShoppingConsolidator.findIntraBatchOverusedSlotIds(
                batch = listOf(satLunch, promptedSun),
                generatedMeals = mealsReusingSalmon,
                availablePantry = pantry,
                today = today
            ).isEmpty()
        )
    }

    @Test
    fun `consolidate and projectRemainingPantry use piece-weight estimates only when enabled`() {
        val today = java.time.LocalDate.of(2026, 12, 19)
        val pantry = listOf(
            PantryItem(
                name = "Karotten",
                quantity = 12.0,
                unit = "pcs",
                category = PantryCategory.PRODUCE,
                expiresOn = today.plusDays(4).toString()
            )
        )
        val slots = listOf(
            MealPlanSlot(
                id = "2026-12-19_dinner",
                dateIso = "2026-12-19",
                slotType = MealSlotType.DINNER,
                servings = 1.0,
                meal = PlannedMeal(
                    title = "Karottensuppe",
                    ingredients = listOf(
                        PlannedIngredient(name = "Karotten", amount = 200.0, unit = "g")
                    )
                )
            )
        )

        val disabledConsolidated = MealPlanShoppingConsolidator.consolidate(slots, pantry, estimatePieceWeights = false)
        assertFalse(disabledConsolidated.single().fullyCoveredByPantry)
        assertEquals(12.0, disabledConsolidated.single().availableInPantryQty ?: 0.0, 0.001)
        assertEquals("pcs", disabledConsolidated.single().availableInPantryUnit)

        val enabledConsolidated = MealPlanShoppingConsolidator.consolidate(slots, pantry, estimatePieceWeights = true)
        assertTrue(enabledConsolidated.single().fullyCoveredByPantry)

        val disabledProjection = MealPlanShoppingConsolidator.projectRemainingPantry(pantry, slots, today, estimatePieceWeights = false)
        assertEquals(12.0, disabledProjection.remainingItems.single().quantity ?: 0.0, 0.001)
        assertEquals("200 g", disabledProjection.reservedUsageByItemId[pantry.single().id])

        val enabledProjection = MealPlanShoppingConsolidator.projectRemainingPantry(pantry, slots, today, estimatePieceWeights = true)
        val remainingCarrots = enabledProjection.remainingItems.single()
        assertEquals(10.0, remainingCarrots.quantity ?: 0.0, 0.001)
        assertEquals("pcs", remainingCarrots.unit)
        assertNull(enabledProjection.reservedUsageByItemId[pantry.single().id])
    }
}
