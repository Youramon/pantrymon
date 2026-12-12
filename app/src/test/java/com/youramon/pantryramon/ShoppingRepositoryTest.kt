package com.youramon.pantryramon

import com.youramon.pantryramon.data.PantryRepository
import com.youramon.pantryramon.data.ShoppingDataSource
import com.youramon.pantryramon.data.ShoppingRepository
import com.youramon.pantryramon.model.ChefIngredientUsage
import com.youramon.pantryramon.model.PantryCategory
import com.youramon.pantryramon.model.PantryItemDraft
import com.youramon.pantryramon.model.PantryLocation
import com.youramon.pantryramon.model.ShoppingItem
import com.youramon.pantryramon.model.ShoppingItemDraft
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class InMemoryShoppingDataSource : ShoppingDataSource {
    private val state = MutableStateFlow<List<ShoppingItem>>(emptyList())
    override val items: Flow<List<ShoppingItem>> = state.asStateFlow()
    override suspend fun getAll(): List<ShoppingItem> = state.value
    override suspend fun replaceAll(items: List<ShoppingItem>) {
        state.value = items
    }
    override suspend fun updateAll(transform: (List<ShoppingItem>) -> List<ShoppingItem>): List<ShoppingItem> {
        val next = transform(state.value)
        state.value = next
        return next
    }
}

class ShoppingRepositoryTest {
    private val fixedClock = Clock.fixed(Instant.parse("2026-12-12T10:00:00Z"), ZoneOffset.UTC)

    @Test
    fun mergesUncheckedDuplicatesAndPreservesRecipeSource() = runTest {
        val shopping = ShoppingRepository(InMemoryShoppingDataSource(), fixedClock)
        shopping.addItems(
            listOf(
                ShoppingItemDraft(
                    name = "Tomaten",
                    quantity = 200.0,
                    unit = "g",
                    category = PantryCategory.PRODUCE,
                    sourceRecipeTitle = "Shakshuka"
                ),
                ShoppingItemDraft(
                    name = "tomaten",
                    quantity = 300.0,
                    unit = "g",
                    category = PantryCategory.PRODUCE,
                    sourceRecipeTitle = "Salat"
                )
            )
        )
        val items = shopping.snapshot()
        assertEquals(1, items.size)
        assertEquals(500.0, items[0].quantity!!, 0.001)
        assertEquals("g", items[0].unit)
        assertEquals("Shakshuka, Salat", items[0].sourceRecipeTitle)
    }

    @Test
    fun moveCheckedToPantryTransfersAndMergesWithExistingStock() = runTest {
        val pantry = PantryRepository(InMemoryPantryDataSource(), fixedClock)
        val shopping = ShoppingRepository(InMemoryShoppingDataSource(), fixedClock)

        pantry.addItems(
            listOf(
                PantryItemDraft(
                    name = "Skyr",
                    quantity = 500.0,
                    unit = "g",
                    location = PantryLocation.FRIDGE,
                    category = PantryCategory.DAIRY
                )
            )
        )

        shopping.addItems(
            listOf(
                ShoppingItemDraft(
                    name = "Skyr",
                    quantity = 500.0,
                    unit = "g",
                    category = PantryCategory.DAIRY,
                    targetLocation = PantryLocation.FRIDGE
                ),
                ShoppingItemDraft(
                    name = "Haferflocken",
                    quantity = 1.0,
                    unit = "kg",
                    category = PantryCategory.GRAINS,
                    targetLocation = PantryLocation.PANTRY
                )
            )
        )
        val skyrId = shopping.snapshot().first { it.name == "Skyr" }.id
        shopping.toggleChecked(skyrId)

        val moved = shopping.moveCheckedToPantry(pantry)
        assertEquals(1, moved)

        val remainingShopping = shopping.snapshot()
        assertEquals(1, remainingShopping.size)
        assertEquals("Haferflocken", remainingShopping[0].name)

        val pantryItems = pantry.snapshot()
        assertEquals(1, pantryItems.size)
        assertEquals(1.0, pantryItems[0].quantity!!, 0.001)
        assertEquals("kg", pantryItems[0].unit)
    }

    @Test
    fun addMissingFromProposalCreatesTaggedShoppingEntries() = runTest {
        val shopping = ShoppingRepository(InMemoryShoppingDataSource(), fixedClock)
        val count = shopping.addMissingFromProposal(
            recipeTitle = "High-Protein Curry",
            missing = listOf(
                ChefIngredientUsage(name = "Kichererbsen", amount = 2.0, unit = "Dose"),
                ChefIngredientUsage(name = "Kokosmilch", grams = 400.0)
            )
        )
        assertEquals(2, count)
        val items = shopping.snapshot()
        assertEquals("High-Protein Curry", items[0].sourceRecipeTitle)
        assertEquals("cans", items[0].unit)
        assertEquals("g", items[1].unit)
    }
}
