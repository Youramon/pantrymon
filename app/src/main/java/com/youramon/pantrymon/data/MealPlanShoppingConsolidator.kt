package com.youramon.pantrymon.data

import com.youramon.pantrymon.model.ConsolidatedShoppingEntry
import com.youramon.pantrymon.model.MealPlanSlot
import com.youramon.pantrymon.model.MealSlotMode
import com.youramon.pantrymon.model.PantryCategory
import com.youramon.pantrymon.model.PantryItem
import com.youramon.pantrymon.model.PantryLocation
import com.youramon.pantrymon.model.PantryUnitEstimator
import com.youramon.pantrymon.model.PantryUnits
import com.youramon.pantrymon.model.PlannedMeal
import java.time.LocalDate
import java.util.Locale
import java.util.UUID

object MealPlanShoppingConsolidator {

    private data class MutablePantryStock(
        val id: String,
        val name: String,
        val normalizedName: String,
        var quantity: Double?,
        var unit: String?
    )

    private class Accumulator(
        val key: String,
        var displayName: String,
        var quantity: Double?,
        var unit: String?,
        var category: PantryCategory,
        var targetLocation: PantryLocation
    ) {
        val recipeLabels = linkedSetOf<String>()
    }

    fun consolidate(
        slots: List<MealPlanSlot>,
        pantryItems: List<PantryItem>,
        dayLabelFormatter: (String) -> String = { it },
        estimatePieceWeights: Boolean = false
    ): List<ConsolidatedShoppingEntry> {
        val activeSlots = slots
            .filter { !it.cooked && it.mode != MealSlotMode.LEFTOVER && it.meal != null }
            .sortedWith(compareBy<MealPlanSlot> { it.dateIso }.thenBy { it.slotType.sortOrder })

        if (activeSlots.isEmpty()) return emptyList()

        val groups = linkedMapOf<String, Accumulator>()

        for (slot in activeSlots) {
            val meal = slot.meal ?: continue
            val servingsFactor = slot.servings.takeIf { it.isFinite() && it > 0.0 } ?: 1.0
            val recipeLabel = "${dayLabelFormatter(slot.dateIso)}: ${meal.title}"

            for (rawIngredient in meal.ingredients) {
                val scaled = rawIngredient.scaled(servingsFactor)
                val cleanName = scaled.name.trim()
                if (cleanName.isEmpty()) continue
                val normName = PantryItem.normalizeIngredientName(cleanName)

                val resolvedQty = scaled.amount?.takeIf { it.isFinite() && it > 0.0 }
                    ?: scaled.grams?.takeIf { it.isFinite() && it > 0.0 }
                val resolvedUnit = when {
                    scaled.amount != null && scaled.amount > 0.0 -> PantryUnits.normalize(scaled.unit)
                    scaled.grams != null && scaled.grams > 0.0 -> "g"
                    else -> PantryUnits.normalize(scaled.unit)
                }

                val family = unitFamilyKey(resolvedUnit)
                val groupKey = "${normName}__${family}"

                val existing = groups[groupKey]
                if (existing == null) {
                    val acc = Accumulator(
                        key = groupKey,
                        displayName = cleanName,
                        quantity = resolvedQty,
                        unit = resolvedUnit,
                        category = scaled.category,
                        targetLocation = scaled.targetLocation
                    )
                    acc.recipeLabels += recipeLabel
                    groups[groupKey] = acc
                } else {
                    existing.recipeLabels += recipeLabel
                    if (existing.category == PantryCategory.OTHER && scaled.category != PantryCategory.OTHER) {
                        existing.category = scaled.category
                    }
                    if (existing.targetLocation == PantryLocation.PANTRY && scaled.targetLocation != PantryLocation.PANTRY) {
                        existing.targetLocation = scaled.targetLocation
                    }
                    if (existing.quantity != null && resolvedQty != null) {
                        val combined = PantryUnits.combineQuantities(
                            existing.quantity,
                            existing.unit,
                            resolvedQty,
                            resolvedUnit
                        )
                        if (combined != null) {
                            existing.quantity = combined.first
                            existing.unit = combined.second
                        } else if (existing.unit == null && resolvedUnit == null) {
                            existing.quantity = existing.quantity!! + resolvedQty
                        }
                    } else if (existing.quantity == null && resolvedQty != null) {
                        existing.quantity = resolvedQty
                        existing.unit = resolvedUnit
                    }
                }
            }
        }

        val stock = pantryItems.map { item ->
            MutablePantryStock(
                id = item.id.toString(),
                name = item.name,
                normalizedName = item.normalizedName(),
                quantity = item.quantity?.takeIf { it.isFinite() && it > 0.0 },
                unit = PantryUnits.normalize(item.unit)
            )
        }.toMutableList()

        val entries = groups.values.map { acc ->
            subtractPantryStock(acc, stock, estimatePieceWeights)
        }

        return entries.sortedWith(
            compareBy<ConsolidatedShoppingEntry> { it.fullyCoveredByPantry }
                .thenBy { it.category.ordinal }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        )
    }

    private fun subtractPantryStock(
        acc: Accumulator,
        stock: MutableList<MutablePantryStock>,
        estimatePieceWeights: Boolean
    ): ConsolidatedShoppingEntry {
        val wantedNorm = PantryItem.normalizeIngredientName(acc.displayName)
        val matchingIndices = findMatchingStockIndices(wantedNorm, stock)

        if (matchingIndices.isEmpty()) {
            return ConsolidatedShoppingEntry(
                key = acc.key,
                name = acc.displayName,
                totalNeededQty = acc.quantity,
                unit = acc.unit,
                availableInPantryQty = null,
                availableInPantryUnit = null,
                toBuyQty = acc.quantity,
                toBuyUnit = acc.unit,
                fullyCoveredByPantry = false,
                category = acc.category,
                targetLocation = acc.targetLocation,
                usedInRecipes = acc.recipeLabels.toList(),
                selected = true
            )
        }

        val neededQty = acc.quantity
        val neededUnit = acc.unit

        // Unquantified ingredient (e.g. "Salt") present in pantry -> assume covered
        if (neededQty == null) {
            val firstMatch = stock[matchingIndices.first()]
            return ConsolidatedShoppingEntry(
                key = acc.key,
                name = acc.displayName,
                totalNeededQty = null,
                unit = neededUnit,
                availableInPantryQty = firstMatch.quantity,
                availableInPantryUnit = firstMatch.unit,
                toBuyQty = null,
                toBuyUnit = null,
                fullyCoveredByPantry = true,
                category = acc.category,
                targetLocation = acc.targetLocation,
                usedInRecipes = acc.recipeLabels.toList(),
                selected = false
            )
        }

        var remainingNeededQty: Double = neededQty
        var remainingNeededUnit = neededUnit
        var totalUsedPantryQty: Double? = null
        var totalUsedPantryUnit: String? = null
        var incompatibleStockSample: Pair<Double?, String?>? = null

        for (idx in matchingIndices) {
            val item = stock[idx]
            val availQty = item.quantity
            if (availQty == null || availQty <= 0.0) {
                if (incompatibleStockSample == null && item.quantity == null) {
                    // Unquantified pantry item (e.g. bottle of olive oil already tracked without grams)
                    incompatibleStockSample = null to item.unit
                }
                continue
            }

            // Can stock subtract from needed?
            when (val subFromNeeded = subtractWithOptionalEstimate(
                pantryName = item.name,
                ingredientName = acc.displayName,
                currentQty = remainingNeededQty,
                currentUnit = remainingNeededUnit,
                usedQty = availQty,
                usedUnit = item.unit,
                estimatePieceWeights = estimatePieceWeights
            )) {
                PantryUnits.SubtractionResult.Depleted -> {
                    // Pantry item had >= needed amount. Deduct needed from pantry item.
                    when (val remPantry = subtractWithOptionalEstimate(
                        pantryName = item.name,
                        ingredientName = acc.displayName,
                        currentQty = availQty,
                        currentUnit = item.unit,
                        usedQty = remainingNeededQty,
                        usedUnit = remainingNeededUnit,
                        estimatePieceWeights = estimatePieceWeights
                    )) {
                        is PantryUnits.SubtractionResult.Remaining -> {
                            item.quantity = remPantry.quantity
                            item.unit = remPantry.unit
                        }
                        else -> {
                            item.quantity = 0.0
                        }
                    }
                    val mergedUsed = mergeUsed(totalUsedPantryQty, totalUsedPantryUnit, remainingNeededQty, remainingNeededUnit)
                    totalUsedPantryQty = mergedUsed?.first ?: remainingNeededQty
                    totalUsedPantryUnit = mergedUsed?.second ?: remainingNeededUnit
                    return ConsolidatedShoppingEntry(
                        key = acc.key,
                        name = acc.displayName,
                        totalNeededQty = acc.quantity,
                        unit = acc.unit,
                        availableInPantryQty = totalUsedPantryQty,
                        availableInPantryUnit = totalUsedPantryUnit,
                        toBuyQty = null,
                        toBuyUnit = null,
                        fullyCoveredByPantry = true,
                        category = acc.category,
                        targetLocation = acc.targetLocation,
                        usedInRecipes = acc.recipeLabels.toList(),
                        selected = false
                    )
                }
                is PantryUnits.SubtractionResult.Remaining -> {
                    val consumedQty = availQty
                    val consumedUnit = item.unit
                    item.quantity = 0.0
                    remainingNeededQty = subFromNeeded.quantity
                    remainingNeededUnit = subFromNeeded.unit
                    val merged = mergeUsed(totalUsedPantryQty, totalUsedPantryUnit, consumedQty, consumedUnit)
                    totalUsedPantryQty = merged?.first ?: consumedQty
                    totalUsedPantryUnit = merged?.second ?: consumedUnit
                }
                PantryUnits.SubtractionResult.Incompatible -> {
                    if (incompatibleStockSample == null) {
                        incompatibleStockSample = availQty to item.unit
                    }
                }
            }
        }

        val finalAvailQty = totalUsedPantryQty ?: incompatibleStockSample?.first
        val finalAvailUnit = if (totalUsedPantryQty != null) totalUsedPantryUnit else incompatibleStockSample?.second

        return ConsolidatedShoppingEntry(
            key = acc.key,
            name = acc.displayName,
            totalNeededQty = acc.quantity,
            unit = acc.unit,
            availableInPantryQty = finalAvailQty,
            availableInPantryUnit = finalAvailUnit,
            toBuyQty = remainingNeededQty,
            toBuyUnit = remainingNeededUnit,
            fullyCoveredByPantry = false,
            category = acc.category,
            targetLocation = acc.targetLocation,
            usedInRecipes = acc.recipeLabels.toList(),
            selected = true
        )
    }

    private fun mergeUsed(
        q1: Double?,
        u1: String?,
        q2: Double,
        u2: String?
    ): Pair<Double, String>? {
        if (q1 == null) return u2?.let { q2 to it }
        return PantryUnits.combineQuantities(q1, u1, q2, u2)
            ?: if (u1 == null && u2 == null) (q1 + q2 to "") else null
    }

    private fun unitFamilyKey(unit: String?): String = when (unit?.lowercase(Locale.ROOT)) {
        "g", "kg" -> "MASS_METRIC"
        "oz", "lb" -> "MASS_IMP"
        "ml", "l" -> "VOL"
        null, "" -> "NONE"
        else -> unit.lowercase(Locale.ROOT)
    }

    private fun findMatchingStockIndices(
        wantedNorm: String,
        stock: List<MutablePantryStock>
    ): List<Int> {
        if (wantedNorm.isEmpty()) return emptyList()
        val wantedVariants = nameVariants(wantedNorm)
        val exactOrVariant = stock.indices.filter { i ->
            val candidate = stock[i].normalizedName
            candidate == wantedNorm || candidate in wantedVariants || wantedNorm in nameVariants(candidate)
        }
        if (exactOrVariant.isNotEmpty()) return exactOrVariant

        if (wantedNorm.length >= 4) {
            return stock.indices.filter { i ->
                val candidate = stock[i].normalizedName
                candidate.length >= 4 && (candidate.contains(wantedNorm) || wantedNorm.contains(candidate))
            }
        }
        return emptyList()
    }

    private fun nameVariants(name: String): Set<String> = buildSet {
        add(name)
        if (name.endsWith("es") && name.length > 4) add(name.dropLast(2))
        if (name.endsWith("en") && name.length > 4) add(name.dropLast(2))
        if (name.endsWith("er") && name.length >= 4) add(name.dropLast(2))
        if (name.endsWith("s") && name.length > 3) add(name.dropLast(1))
        if (name.endsWith("n") && name.length > 4) add(name.dropLast(1))
        if (name.endsWith("e") && name.length > 4) add(name.dropLast(1))
    }

    data class ProjectedPantryStock(
        val remainingItems: List<PantryItem>,
        val depletedItemNames: List<String>,
        val reservedUsageByItemId: Map<UUID, String> = emptyMap()
    )

    private data class WorkingPantryEntry(
        val original: PantryItem,
        val normalizedName: String,
        var quantity: Double?,
        var unit: String?,
        var depleted: Boolean = false,
        val unsubtractedUsages: MutableList<Pair<Double?, String?>> = mutableListOf()
    )

    private data class DeductionOutcome(
        val deductedAny: Boolean,
        val remainingDemandQty: Double,
        val remainingDemandUnit: String?,
        val totalConsumedQty: Double?,
        val totalConsumedUnit: String?,
        val depletedIndices: List<Int>
    )

    private val SINGLE_CONTAINER_UNITS = setOf("pcs", "pack", "cans", "jar", "bunch")

    fun projectRemainingPantry(
        pantryItems: List<PantryItem>,
        plannedSlots: List<MealPlanSlot>,
        today: LocalDate = LocalDate.now(),
        estimatePieceWeights: Boolean = false
    ): ProjectedPantryStock {
        val activeSlots = plannedSlots
            .filter { !it.cooked && it.mode != MealSlotMode.LEFTOVER && it.meal != null }
            .sortedWith(compareBy<MealPlanSlot> { it.dateIso }.thenBy { it.slotType.sortOrder })

        if (pantryItems.isEmpty() || activeSlots.isEmpty()) {
            return ProjectedPantryStock(remainingItems = pantryItems, depletedItemNames = emptyList())
        }

        val working = toWorkingEntries(pantryItems, today)

        for (slot in activeSlots) {
            val meal = slot.meal ?: continue
            val servingsFactor = slot.servings.takeIf { it.isFinite() && it > 0.0 } ?: 1.0
            for (rawIngredient in meal.ingredients) {
                val scaled = rawIngredient.scaled(servingsFactor)
                val cleanName = scaled.name.trim()
                if (cleanName.isEmpty()) continue
                val wantedNorm = PantryItem.normalizeIngredientName(cleanName)
                val primaryQty = scaled.amount?.takeIf { it.isFinite() && it > 0.0 }
                    ?: scaled.grams?.takeIf { it.isFinite() && it > 0.0 }
                    ?: continue
                val primaryUnit = when {
                    scaled.amount != null && scaled.amount > 0.0 -> PantryUnits.normalize(scaled.unit)
                    scaled.grams != null && scaled.grams > 0.0 -> "g"
                    else -> PantryUnits.normalize(scaled.unit)
                }
                val fallbackGrams = scaled.grams?.takeIf { it.isFinite() && it > 0.0 }

                val matchingIndices = findMatchingWorkingIndices(wantedNorm, working, includeDepleted = false)
                if (matchingIndices.isEmpty()) continue

                val outcome = applyDeduction(
                    working = working,
                    matchingIndices = matchingIndices,
                    ingredientName = cleanName,
                    primaryQty = primaryQty,
                    primaryUnit = primaryUnit,
                    fallbackGrams = fallbackGrams,
                    estimatePieceWeights = estimatePieceWeights
                )
                if (!outcome.deductedAny) {
                    val firstEntry = working[matchingIndices.first()]
                    if (firstEntry.original.category != PantryCategory.SPICES_CONDIMENTS) {
                        firstEntry.unsubtractedUsages += primaryQty to primaryUnit
                    }
                }
            }
        }

        val remainingItems = working
            .filterNot { it.depleted }
            .map { entry ->
                val origQty = entry.original.quantity?.takeIf { it.isFinite() && it > 0.0 }
                val origUnit = PantryUnits.normalize(entry.original.unit)
                if (entry.quantity == origQty && entry.unit == origUnit) {
                    entry.original
                } else {
                    entry.original.copy(quantity = entry.quantity, unit = entry.unit)
                }
            }

        val remainingNormNames = remainingItems.map { it.normalizedName() }.toSet()
        val seenDepleted = HashSet<String>()
        val depletedItemNames = working
            .filter { it.depleted && it.normalizedName !in remainingNormNames }
            .mapNotNull { entry ->
                entry.original.name.takeIf { seenDepleted.add(entry.normalizedName) }
            }

        val reservedUsageByItemId = buildMap {
            for (entry in working) {
                if (entry.depleted || entry.unsubtractedUsages.isEmpty()) continue
                val formatted = formatCombinedUsages(entry.unsubtractedUsages)
                if (formatted.isNotEmpty()) {
                    put(entry.original.id, formatted)
                }
            }
        }

        return ProjectedPantryStock(
            remainingItems = remainingItems,
            depletedItemNames = depletedItemNames,
            reservedUsageByItemId = reservedUsageByItemId
        )
    }

    fun findIntraBatchOverusedSlotIds(
        batch: List<MealPlanSlot>,
        generatedMeals: Map<String, PlannedMeal>,
        availablePantry: List<PantryItem>,
        depletedBeforeBatch: Set<String> = emptySet(),
        pantryOnlyMode: Boolean = false,
        today: LocalDate = LocalDate.now(),
        estimatePieceWeights: Boolean = false
    ): Set<String> {
        val working = toWorkingEntries(availablePantry, today)
        val depletedBeforeNorm = depletedBeforeBatch
            .map(PantryItem::normalizeIngredientName)
            .filter { it.isNotEmpty() }
            .toSet()
        val depletedDuringBatch = mutableSetOf<String>()
        val usedSingleContainerIds = mutableSetOf<UUID>()
        val conflictingSlotIds = linkedSetOf<String>()

        val sortedBatch = batch.sortedWith(compareBy<MealPlanSlot> { it.dateIso }.thenBy { it.slotType.sortOrder })

        for (slot in sortedBatch) {
            val meal = generatedMeals[slot.id] ?: continue
            val canRepair = slot.mode == MealSlotMode.AI_GENERATE
            val servingsFactor = slot.servings.takeIf { it.isFinite() && it > 0.0 } ?: 1.0
            val hintLower = slot.userPrompt?.lowercase(Locale.ROOT).orEmpty()

            if (canRepair && hasIntraBatchConflict(
                    meal = meal,
                    servingsFactor = servingsFactor,
                    hintLower = hintLower,
                    working = working,
                    depletedDuringBatch = depletedDuringBatch,
                    depletedBeforeNorm = depletedBeforeNorm,
                    usedSingleContainerIds = usedSingleContainerIds,
                    pantryOnlyMode = pantryOnlyMode,
                    today = today,
                    estimatePieceWeights = estimatePieceWeights
                )
            ) {
                conflictingSlotIds += slot.id
                continue
            }

            // Apply non-conflicting (or non-repairable fixed) slot deductions to working stock.
            for (rawIngredient in meal.ingredients) {
                val scaled = rawIngredient.scaled(servingsFactor)
                val cleanName = scaled.name.trim()
                if (cleanName.isEmpty()) continue
                val wantedNorm = PantryItem.normalizeIngredientName(cleanName)
                val primaryQty = scaled.amount?.takeIf { it.isFinite() && it > 0.0 }
                    ?: scaled.grams?.takeIf { it.isFinite() && it > 0.0 }
                    ?: continue
                val primaryUnit = when {
                    scaled.amount != null && scaled.amount > 0.0 -> PantryUnits.normalize(scaled.unit)
                    scaled.grams != null && scaled.grams > 0.0 -> "g"
                    else -> PantryUnits.normalize(scaled.unit)
                }
                val fallbackGrams = scaled.grams?.takeIf { it.isFinite() && it > 0.0 }

                val matchingIndices = findMatchingWorkingIndices(wantedNorm, working, includeDepleted = false)
                if (matchingIndices.isEmpty()) continue

                val outcome = applyDeduction(
                    working = working,
                    matchingIndices = matchingIndices,
                    ingredientName = cleanName,
                    primaryQty = primaryQty,
                    primaryUnit = primaryUnit,
                    fallbackGrams = fallbackGrams,
                    estimatePieceWeights = estimatePieceWeights
                )
                if (outcome.deductedAny) {
                    for (idx in outcome.depletedIndices) {
                        val entry = working[idx]
                        if (entry.original.category != PantryCategory.SPICES_CONDIMENTS) {
                            val stillHasSameName = working.any {
                                !it.depleted && it.normalizedName == entry.normalizedName
                            }
                            if (!stillHasSameName) {
                                depletedDuringBatch += entry.normalizedName
                            }
                        }
                    }
                } else {
                    val firstEntry = working[matchingIndices.first()]
                    if (firstEntry.original.category != PantryCategory.SPICES_CONDIMENTS &&
                        firstEntry.quantity != null &&
                        firstEntry.quantity!! <= 1.0 &&
                        firstEntry.unit in SINGLE_CONTAINER_UNITS
                    ) {
                        usedSingleContainerIds += firstEntry.original.id
                    }
                }
            }
        }

        return conflictingSlotIds
    }

    private fun hasIntraBatchConflict(
        meal: PlannedMeal,
        servingsFactor: Double,
        hintLower: String,
        working: List<WorkingPantryEntry>,
        depletedDuringBatch: Set<String>,
        depletedBeforeNorm: Set<String>,
        usedSingleContainerIds: Set<UUID>,
        pantryOnlyMode: Boolean,
        today: LocalDate,
        estimatePieceWeights: Boolean
    ): Boolean {
        val sim = working.map { it.copy(unsubtractedUsages = it.unsubtractedUsages.toMutableList()) }
        for (rawIngredient in meal.ingredients) {
            val scaled = rawIngredient.scaled(servingsFactor)
            val cleanName = scaled.name.trim()
            if (cleanName.isEmpty()) continue
            val wantedNorm = PantryItem.normalizeIngredientName(cleanName)
            if (!pantryOnlyMode && rawIngredient.category == PantryCategory.SPICES_CONDIMENTS) continue
            if (wantedNorm.length >= 3 && hintLower.contains(wantedNorm)) continue

            val primaryQty = scaled.amount?.takeIf { it.isFinite() && it > 0.0 }
                ?: scaled.grams?.takeIf { it.isFinite() && it > 0.0 }
                ?: continue
            val primaryUnit = when {
                scaled.amount != null && scaled.amount > 0.0 -> PantryUnits.normalize(scaled.unit)
                scaled.grams != null && scaled.grams > 0.0 -> "g"
                else -> PantryUnits.normalize(scaled.unit)
            }
            val fallbackGrams = scaled.grams?.takeIf { it.isFinite() && it > 0.0 }

            val matchingIndices = findMatchingWorkingIndices(wantedNorm, sim, includeDepleted = false)

            // 1. Reusing an ingredient already depleted by an earlier slot in this batch (or before batch in strict mode)
            if (nameMatchesNormalizedSet(wantedNorm, depletedDuringBatch) ||
                (pantryOnlyMode && nameMatchesNormalizedSet(wantedNorm, depletedBeforeNorm))
            ) {
                if (matchingIndices.isEmpty()) return true
            }

            if (matchingIndices.isEmpty()) continue

            val matchingEntries = matchingIndices.map { sim[it] }
            val outcome = applyDeduction(
                working = sim,
                matchingIndices = matchingIndices,
                ingredientName = cleanName,
                primaryQty = primaryQty,
                primaryUnit = primaryUnit,
                fallbackGrams = fallbackGrams,
                estimatePieceWeights = estimatePieceWeights
            )

            // 2. Simulating subtraction leaves remaining demand > 0
            if (outcome.deductedAny && outcome.remainingDemandQty > 1e-6) {
                if (pantryOnlyMode) return true
                val allExpiringSoon = matchingEntries.all { entry ->
                    entry.original.category != PantryCategory.SPICES_CONDIMENTS &&
                        entry.original.daysUntilExpiry(today)?.let { it <= 7L } == true
                }
                if (allExpiringSoon && outcome.totalConsumedQty != null) {
                    val moreShortThanAvailable = subtractCompat(
                        availQty = outcome.remainingDemandQty,
                        entryUnit = outcome.remainingDemandUnit,
                        useQty = outcome.totalConsumedQty,
                        useUnit = outcome.totalConsumedUnit
                    ) is PantryUnits.SubtractionResult.Remaining
                    if (moreShortThanAvailable) return true
                }
            }

            // 3. Incompatible-unit hit on a single-container item already touched by an earlier slot
            if (!outcome.deductedAny && matchingEntries.first().original.id in usedSingleContainerIds) {
                return true
            }
        }
        return false
    }

    private fun toWorkingEntries(pantryItems: List<PantryItem>, today: LocalDate): List<WorkingPantryEntry> =
        pantryItems
            .sortedWith(
                compareBy<PantryItem> { it.daysUntilExpiry(today) ?: Long.MAX_VALUE }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            )
            .map { item ->
                WorkingPantryEntry(
                    original = item,
                    normalizedName = item.normalizedName(),
                    quantity = item.quantity?.takeIf { it.isFinite() && it > 0.0 },
                    unit = PantryUnits.normalize(item.unit)
                )
            }

    private fun applyDeduction(
        working: List<WorkingPantryEntry>,
        matchingIndices: List<Int>,
        ingredientName: String,
        primaryQty: Double,
        primaryUnit: String?,
        fallbackGrams: Double?,
        estimatePieceWeights: Boolean
    ): DeductionOutcome {
        val firstAttempt = tryApplyDeductionAttempt(
            working = working,
            matchingIndices = matchingIndices,
            ingredientName = ingredientName,
            useQty = primaryQty,
            useUnit = primaryUnit,
            estimatePieceWeights = estimatePieceWeights
        )
        if (!firstAttempt.deductedAny && fallbackGrams != null && primaryUnit != "g") {
            return tryApplyDeductionAttempt(
                working = working,
                matchingIndices = matchingIndices,
                ingredientName = ingredientName,
                useQty = fallbackGrams,
                useUnit = "g",
                estimatePieceWeights = estimatePieceWeights
            )
        }
        return firstAttempt
    }

    private fun tryApplyDeductionAttempt(
        working: List<WorkingPantryEntry>,
        matchingIndices: List<Int>,
        ingredientName: String,
        useQty: Double,
        useUnit: String?,
        estimatePieceWeights: Boolean
    ): DeductionOutcome {
        var remainingDemandQty = useQty
        var remainingDemandUnit = useUnit
        var deductedAny = false
        var totalConsumedQty: Double? = null
        var totalConsumedUnit: String? = null
        val depletedIndices = mutableListOf<Int>()

        for (idx in matchingIndices) {
            if (remainingDemandQty <= 1e-6) break
            val entry = working[idx]
            val availQty = entry.quantity
            if (entry.depleted || availQty == null || availQty <= 0.0) continue

            val sub = subtractCompat(availQty, entry.unit, remainingDemandQty, remainingDemandUnit).let { exact ->
                if (exact != PantryUnits.SubtractionResult.Incompatible || !estimatePieceWeights) {
                    exact
                } else {
                    PantryUnitEstimator.subtractQuantityWithEstimate(
                        itemName = entry.original.name,
                        currentQty = availQty,
                        currentUnit = entry.unit,
                        usedQty = remainingDemandQty,
                        usedUnit = remainingDemandUnit
                    )?.result ?: PantryUnitEstimator.subtractQuantityWithEstimate(
                        itemName = ingredientName,
                        currentQty = availQty,
                        currentUnit = entry.unit,
                        usedQty = remainingDemandQty,
                        usedUnit = remainingDemandUnit
                    )?.result ?: exact
                }
            }

            when (sub) {
                is PantryUnits.SubtractionResult.Remaining -> {
                    val consumedQty = remainingDemandQty
                    val consumedUnit = remainingDemandUnit
                    entry.quantity = sub.quantity
                    entry.unit = sub.unit
                    deductedAny = true
                    val merged = mergeUsed(totalConsumedQty, totalConsumedUnit, consumedQty, consumedUnit)
                    totalConsumedQty = merged?.first ?: consumedQty
                    totalConsumedUnit = merged?.second ?: consumedUnit
                    remainingDemandQty = 0.0
                }
                PantryUnits.SubtractionResult.Depleted -> {
                    val availUnit = entry.unit
                    entry.quantity = 0.0
                    entry.depleted = true
                    deductedAny = true
                    depletedIndices += idx
                    val merged = mergeUsed(totalConsumedQty, totalConsumedUnit, availQty, availUnit)
                    totalConsumedQty = merged?.first ?: availQty
                    totalConsumedUnit = merged?.second ?: availUnit

                    val leftover = subtractCompat(remainingDemandQty, remainingDemandUnit, availQty, availUnit).let { exact ->
                        if (exact != PantryUnits.SubtractionResult.Incompatible || !estimatePieceWeights) {
                            exact
                        } else {
                            PantryUnitEstimator.subtractQuantityWithEstimate(
                                itemName = entry.original.name,
                                currentQty = remainingDemandQty,
                                currentUnit = remainingDemandUnit,
                                usedQty = availQty,
                                usedUnit = availUnit
                            )?.result ?: PantryUnitEstimator.subtractQuantityWithEstimate(
                                itemName = ingredientName,
                                currentQty = remainingDemandQty,
                                currentUnit = remainingDemandUnit,
                                usedQty = availQty,
                                usedUnit = availUnit
                            )?.result ?: exact
                        }
                    }
                    when (leftover) {
                        is PantryUnits.SubtractionResult.Remaining -> {
                            remainingDemandQty = leftover.quantity
                            remainingDemandUnit = leftover.unit
                        }
                        else -> {
                            remainingDemandQty = 0.0
                        }
                    }
                }
                PantryUnits.SubtractionResult.Incompatible -> Unit
            }
        }

        return DeductionOutcome(
            deductedAny = deductedAny,
            remainingDemandQty = remainingDemandQty,
            remainingDemandUnit = remainingDemandUnit,
            totalConsumedQty = totalConsumedQty,
            totalConsumedUnit = totalConsumedUnit,
            depletedIndices = depletedIndices
        )
    }

    private fun subtractWithOptionalEstimate(
        pantryName: String,
        ingredientName: String,
        currentQty: Double,
        currentUnit: String?,
        usedQty: Double,
        usedUnit: String?,
        estimatePieceWeights: Boolean
    ): PantryUnits.SubtractionResult {
        val exact = PantryUnits.subtractQuantity(
            currentQty = currentQty,
            currentUnit = currentUnit,
            usedQty = usedQty,
            usedUnit = usedUnit
        )
        if (exact != PantryUnits.SubtractionResult.Incompatible || !estimatePieceWeights) {
            return exact
        }
        return PantryUnitEstimator.subtractQuantityWithEstimate(
            itemName = pantryName,
            currentQty = currentQty,
            currentUnit = currentUnit,
            usedQty = usedQty,
            usedUnit = usedUnit
        )?.result ?: PantryUnitEstimator.subtractQuantityWithEstimate(
            itemName = ingredientName,
            currentQty = currentQty,
            currentUnit = currentUnit,
            usedQty = usedQty,
            usedUnit = usedUnit
        )?.result ?: exact
    }

    private fun subtractCompat(
        availQty: Double,
        entryUnit: String?,
        useQty: Double,
        useUnit: String?
    ): PantryUnits.SubtractionResult {
        val normEntry = PantryUnits.normalize(entryUnit)
        val normUse = PantryUnits.normalize(useUnit)
        val effectiveUseUnit = if (normEntry == null && normUse == "pcs") null else normUse
        return PantryUnits.subtractQuantity(
            currentQty = availQty,
            currentUnit = normEntry,
            usedQty = useQty,
            usedUnit = effectiveUseUnit
        )
    }

    private fun findMatchingWorkingIndices(
        wantedNorm: String,
        entries: List<WorkingPantryEntry>,
        includeDepleted: Boolean
    ): List<Int> {
        if (wantedNorm.isEmpty()) return emptyList()
        val wantedVariants = nameVariants(wantedNorm)
        val exactOrVariant = entries.indices.filter { i ->
            if (!includeDepleted && entries[i].depleted) return@filter false
            val candidate = entries[i].normalizedName
            candidate == wantedNorm || candidate in wantedVariants || wantedNorm in nameVariants(candidate)
        }
        if (exactOrVariant.isNotEmpty()) return exactOrVariant

        if (wantedNorm.length >= 4) {
            return entries.indices.filter { i ->
                if (!includeDepleted && entries[i].depleted) return@filter false
                val candidate = entries[i].normalizedName
                candidate.length >= 4 && (candidate.contains(wantedNorm) || wantedNorm.contains(candidate))
            }
        }
        return emptyList()
    }

    private fun nameMatchesNormalizedSet(wantedNorm: String, normalizedSet: Set<String>): Boolean {
        if (wantedNorm.isEmpty() || normalizedSet.isEmpty()) return false
        val wantedVariants = nameVariants(wantedNorm)
        if (normalizedSet.any { candidate ->
                candidate == wantedNorm || candidate in wantedVariants || wantedNorm in nameVariants(candidate)
            }
        ) return true
        if (wantedNorm.length >= 4) {
            return normalizedSet.any { candidate ->
                candidate.length >= 4 && (candidate.contains(wantedNorm) || wantedNorm.contains(candidate))
            }
        }
        return false
    }

    private fun formatCombinedUsages(usages: List<Pair<Double?, String?>>): String {
        val buckets = mutableListOf<Pair<Double?, String?>>()
        for ((qty, unit) in usages) {
            if (qty == null) continue
            val normUnit = PantryUnits.normalize(unit)
            var merged = false
            for (i in buckets.indices) {
                val (bQty, bUnit) = buckets[i]
                if (bQty == null) continue
                val combined = PantryUnits.combineQuantities(bQty, bUnit, qty, normUnit)
                if (combined != null) {
                    buckets[i] = combined
                    merged = true
                    break
                } else if (bUnit == null && normUnit == null) {
                    buckets[i] = (bQty + qty) to null
                    merged = true
                    break
                }
            }
            if (!merged) {
                buckets += qty to normUnit
            }
        }
        return buckets.mapNotNull { (q, u) -> PantryUnits.formatQuantity(q, u) }.joinToString(", ")
    }
}
