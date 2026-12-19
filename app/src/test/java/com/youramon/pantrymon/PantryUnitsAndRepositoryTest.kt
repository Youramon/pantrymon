package com.youramon.pantrymon

import com.youramon.pantrymon.data.PantryDataSource
import com.youramon.pantrymon.data.PantryRepository
import com.youramon.pantrymon.model.ChefIngredientUsage
import com.youramon.pantrymon.model.PantryCategory
import com.youramon.pantrymon.model.PantryFreshness
import com.youramon.pantrymon.model.PantryItem
import com.youramon.pantrymon.model.PantryItemDraft
import com.youramon.pantrymon.model.PantryLocation
import com.youramon.pantrymon.model.PantryUnits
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

    @Test
    fun pieceWeightEstimatorHandlesConversionsPriorityAndSafety() {
        val carrotEst = com.youramon.pantrymon.model.PantryUnitEstimator.subtractQuantityWithEstimate(
            itemName = "Karotten",
            currentQty = 12.0,
            currentUnit = "pcs",
            usedQty = 200.0,
            usedUnit = "g"
        )
        assertEquals(2.0, carrotEst!!.convertedUsedQty, 0.001)
        assertEquals("pcs", carrotEst.convertedUsedUnit)
        assertEquals(PantryUnits.SubtractionResult.Remaining(10.0, "pcs"), carrotEst.result)

        val eggEst = com.youramon.pantrymon.model.PantryUnitEstimator.subtractQuantityWithEstimate(
            itemName = "Eier",
            currentQty = 500.0,
            currentUnit = "g",
            usedQty = 3.0,
            usedUnit = "pcs"
        )
        assertEquals(180.0, eggEst!!.convertedUsedQty, 0.001)
        assertEquals("g", eggEst.convertedUsedUnit)
        assertEquals(PantryUnits.SubtractionResult.Remaining(320.0, "g"), eggEst.result)

        assertEquals(15.0, com.youramon.pantrymon.model.PantryUnitEstimator.gramsPerPiece("Cherrytomaten")!!, 0.001)
        assertEquals(120.0, com.youramon.pantrymon.model.PantryUnitEstimator.gramsPerPiece("Tomaten")!!, 0.001)
        assertEquals(250.0, com.youramon.pantrymon.model.PantryUnitEstimator.gramsPerPiece("Süßkartoffeln")!!, 0.001)
        assertEquals(150.0, com.youramon.pantrymon.model.PantryUnitEstimator.gramsPerPiece("Kartoffeln")!!, 0.001)

        // Safety: processed/liquids excluded, valid items containing "ol"/"mus" NOT excluded, ambiguous garlic excluded
        assertEquals(400.0, com.youramon.pantrymon.model.PantryUnitEstimator.gramsPerPiece("Brokkoli")!!, 0.001)
        assertEquals(250.0, com.youramon.pantrymon.model.PantryUnitEstimator.gramsPerPiece("Kohlrabi")!!, 0.001)
        assertEquals(25.0, com.youramon.pantrymon.model.PantryUnitEstimator.gramsPerPiece("Mushrooms")!!, 0.001)
        assertEquals(5.0, com.youramon.pantrymon.model.PantryUnitEstimator.gramsPerPiece("Knoblauchzehen")!!, 0.001)
        assertEquals(220.0, com.youramon.pantrymon.model.PantryUnitEstimator.gramsPerPiece("Lauch")!!, 0.001)
        assertEquals(null, com.youramon.pantrymon.model.PantryUnitEstimator.gramsPerPiece("Knoblauch"))
        assertEquals(null, com.youramon.pantrymon.model.PantryUnitEstimator.gramsPerPiece("Schnittlauch"))
        assertEquals(null, com.youramon.pantrymon.model.PantryUnitEstimator.gramsPerPiece("Bärlauch"))
        assertEquals(null, com.youramon.pantrymon.model.PantryUnitEstimator.gramsPerPiece("Pineapple"))
        assertEquals(null, com.youramon.pantrymon.model.PantryUnitEstimator.gramsPerPiece("Granatapfel"))
        assertEquals(null, com.youramon.pantrymon.model.PantryUnitEstimator.gramsPerPiece("Reis"))
        assertEquals(null, com.youramon.pantrymon.model.PantryUnitEstimator.gramsPerPiece("Fleisch"))
        assertEquals(null, com.youramon.pantrymon.model.PantryUnitEstimator.gramsPerPiece("Tomatensauce"))
        assertEquals(null, com.youramon.pantrymon.model.PantryUnitEstimator.gramsPerPiece("Apfelsaft"))
        assertEquals(null, com.youramon.pantrymon.model.PantryUnitEstimator.gramsPerPiece("Apfelmus"))
        assertEquals(null, com.youramon.pantrymon.model.PantryUnitEstimator.gramsPerPiece("Olivenöl"))
        assertEquals(60.0, com.youramon.pantrymon.model.PantryUnitEstimator.gramsPerPiece("Freilandeier")!!, 0.001)
        assertEquals(90.0, com.youramon.pantrymon.model.PantryUnitEstimator.gramsPerPiece("Biokarotten")!!, 0.001)
    }

    @Test
    fun deductIngredientsDetailedTracksEstimatesAndMismatchesAndManualDeductions() = runTest {
        val repo = PantryRepository(InMemoryPantryDataSource(), fixedClock)
        val carrots = PantryItem(name = "Karotten", quantity = 12.0, unit = "pcs", category = PantryCategory.PRODUCE)
        val tofu = PantryItem(name = "Tofu", quantity = 2.0, unit = "pack", category = PantryCategory.PROTEIN)
        val salt = PantryItem(name = "Salz", quantity = 500.0, unit = "g", category = PantryCategory.SPICES_CONDIMENTS)
        repo.addItem(carrots)
        repo.addItem(tofu)
        repo.addItem(salt)

        val usages = listOf(
            ChefIngredientUsage(name = "Karotten", amount = 200.0, unit = "g"),
            ChefIngredientUsage(name = "Tofu", amount = 200.0, unit = "g"),
            ChefIngredientUsage(name = "Salz", amount = 1.0, unit = "tsp")
        )

        // With estimation disabled, Karotten is skipped with a suggested deduction of 2.0 pcs
        val disabledResult = repo.deductIngredientsDetailed(usages, estimatePieceWeights = false)
        assertEquals(0, disabledResult.modifiedCount)
        assertEquals(2, disabledResult.skippedUnitMismatches.size)
        val skippedCarrot = disabledResult.skippedUnitMismatches.single { it.pantryItemName == "Karotten" }
        assertEquals(2.0, skippedCarrot.suggestedDeductQty!!, 0.001)
        assertTrue(disabledResult.skippedUnitMismatches.none { it.pantryItemName == "Salz" })

        // With estimation enabled, Karotten deducts 12 -> 10 pcs and Tofu stays in skippedUnitMismatches
        val enabledResult = repo.deductIngredientsDetailed(usages, estimatePieceWeights = true)
        assertEquals(1, enabledResult.modifiedCount)
        assertEquals(1, enabledResult.estimatedConversions.size)
        assertEquals(listOf("Tofu"), enabledResult.skippedUnitMismatches.map { it.pantryItemName })
        assertEquals(10.0, repo.snapshot().single { it.id == carrots.id }.quantity!!, 0.001)

        // Manual deduction subtracts remaining carrots and deletes tofu when depleted
        val manualModified = repo.applyManualDeductions(mapOf(carrots.id to 2.0, tofu.id to 2.0))
        assertEquals(2, manualModified)
        assertEquals(8.0, repo.snapshot().single { it.id == carrots.id }.quantity!!, 0.001)
        assertTrue(repo.snapshot().none { it.id == tofu.id })
    }
}
