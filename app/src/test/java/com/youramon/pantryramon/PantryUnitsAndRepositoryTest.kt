package com.youramon.pantryramon

import com.youramon.pantryramon.data.PantryDataSource
import com.youramon.pantryramon.data.PantryRepository
import com.youramon.pantryramon.model.ChefIngredientUsage
import com.youramon.pantryramon.model.PantryCategory
import com.youramon.pantryramon.model.PantryFreshness
import com.youramon.pantryramon.model.PantryItem
import com.youramon.pantryramon.model.PantryItemDraft
import com.youramon.pantryramon.model.PantryLocation
import com.youramon.pantryramon.model.PantryUnits
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class InMemoryPantryDataSource : PantryDataSource {
    private val state = MutableStateFlow<List<PantryItem>>(emptyList())
    override val items: Flow<List<PantryItem>> = state.asStateFlow()
    override suspend fun getAll(): List<PantryItem> = state.value
    override suspend fun replaceAll(items: List<PantryItem>) {
        state.value = items
    }
    override suspend fun updateAll(transform: (List<PantryItem>) -> List<PantryItem>): List<PantryItem> {
        val next = transform(state.value)
        state.value = next
        return next
    }
}

class PantryUnitsAndRepositoryTest {
    private val fixedClock = Clock.fixed(Instant.parse("2026-12-12T10:00:00Z"), ZoneOffset.UTC)

    @Test
    fun unitNormalizationHandlesGermanAndEnglishAliases() {
        assertEquals("g", PantryUnits.normalize("Gramm"))
        assertEquals("kg", PantryUnits.normalize("Kilograms"))
        assertEquals("pcs", PantryUnits.normalize("Stück"))
        assertEquals("pack", PantryUnits.normalize("Packungen"))
        assertEquals("cans", PantryUnits.normalize("Dose"))
        assertEquals("l", PantryUnits.normalize("Litre"))
    }

    @Test
    fun combineAndSubtractHandleMetricConversions() {
        val combined = PantryUnits.combineQuantities(600.0, "g", 0.5, "kg")
        assertEquals(1.1 to "kg", combined)

        val rem = PantryUnits.subtractQuantity(1.0, "kg", 350.0, "g")
        assertEquals(PantryUnits.SubtractionResult.Remaining(650.0, "g"), rem)

        val depleted = PantryUnits.subtractQuantity(250.0, "g", 300.0, "g")
        assertEquals(PantryUnits.SubtractionResult.Depleted, depleted)
    }

    @Test
    fun repositoryMergesMatchingItemsAndKeepsEarlierExpiry() = runTest {
        val repo = PantryRepository(InMemoryPantryDataSource(), fixedClock)
        repo.addItems(
            listOf(
                PantryItemDraft(
                    name = "Hähnchenbrust",
                    quantity = 400.0,
                    unit = "g",
                    location = PantryLocation.FRIDGE,
                    category = PantryCategory.PROTEIN,
                    expiresOn = "2026-12-16"
                ),
                PantryItemDraft(
                    name = "hähnchenbrust",
                    quantity = 0.6,
                    unit = "kg",
                    location = PantryLocation.FRIDGE,
                    category = PantryCategory.PROTEIN,
                    expiresOn = "2026-12-14"
                )
            )
        )
        val items = repo.snapshot()
        assertEquals(1, items.size)
        assertEquals(1.0, items[0].quantity!!, 0.001)
        assertEquals("kg", items[0].unit)
        assertEquals("2026-12-14", items[0].expiresOn)
    }

    @Test
    fun deductIngredientsUsesPluralVariantsAndDepletesWhenEmpty() = runTest {
        val repo = PantryRepository(InMemoryPantryDataSource(), fixedClock)
        repo.addItem(
            PantryItem(
                name = "Eier",
                quantity = 6.0,
                unit = "pcs",
                location = PantryLocation.FRIDGE,
                category = PantryCategory.DAIRY
            )
        )
        repo.addItem(
            PantryItem(
                name = "Spinat",
                quantity = 200.0,
                unit = "g",
                location = PantryLocation.FRIDGE,
                category = PantryCategory.PRODUCE
            )
        )

        val modified = repo.deductIngredients(
            listOf(
                ChefIngredientUsage(name = "Ei", amount = 2.0, unit = "Stück"),
                ChefIngredientUsage(name = "Spinat", grams = 200.0)
            )
        )
        assertEquals(2, modified)
        val remaining = repo.snapshot()
        assertEquals(1, remaining.size)
        assertEquals("Eier", remaining[0].name)
        assertEquals(4.0, remaining[0].quantity!!, 0.001)
    }

    @Test
    fun freshnessCategorizesExpiryCorrectly() {
        val today = LocalDate.of(2026, 12, 12)
        assertEquals(
            PantryFreshness.EXPIRED,
            PantryItem(name = "Milk", expiresOn = "2026-12-11").freshness(today)
        )
        assertEquals(
            PantryFreshness.EXPIRING_SOON,
            PantryItem(name = "Yogurt", expiresOn = "2026-12-14").freshness(today)
        )
        assertEquals(
            PantryFreshness.FRESH,
            PantryItem(name = "Oats", expiresOn = "2026-12-25").freshness(today)
        )
        assertEquals(
            PantryFreshness.NONE,
            PantryItem(name = "Salt", expiresOn = null).freshness(today)
        )
        assertTrue(PantryItem(name = "Skyr", quantity = 500.0, unit = "g").formattedQuantity() == "500 g")
    }
}
