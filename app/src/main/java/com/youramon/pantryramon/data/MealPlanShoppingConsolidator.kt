package com.youramon.pantryramon.data

import com.youramon.pantryramon.model.ConsolidatedShoppingEntry
import com.youramon.pantryramon.model.MealPlanSlot
import com.youramon.pantryramon.model.MealSlotMode
import com.youramon.pantryramon.model.PantryCategory
import com.youramon.pantryramon.model.PantryItem
import com.youramon.pantryramon.model.PantryLocation
import com.youramon.pantryramon.model.PantryUnits
import java.util.Locale

object MealPlanShoppingConsolidator {

    private data class MutablePantryStock(
        val id: String,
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
        dayLabelFormatter: (String) -> String = { it }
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
                normalizedName = item.normalizedName(),
                quantity = item.quantity?.takeIf { it.isFinite() && it > 0.0 },
                unit = PantryUnits.normalize(item.unit)
            )
        }.toMutableList()

        val entries = groups.values.map { acc ->
            subtractPantryStock(acc, stock)
        }

        return entries.sortedWith(
            compareBy<ConsolidatedShoppingEntry> { it.fullyCoveredByPantry }
                .thenBy { it.category.ordinal }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        )
    }

    private fun subtractPantryStock(
        acc: Accumulator,
        stock: MutableList<MutablePantryStock>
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
            when (val subFromNeeded = PantryUnits.subtractQuantity(
                currentQty = remainingNeededQty,
                currentUnit = remainingNeededUnit,
                usedQty = availQty,
                usedUnit = item.unit
            )) {
                PantryUnits.SubtractionResult.Depleted -> {
                    // Pantry item had >= needed amount. Deduct needed from pantry item.
                    when (val remPantry = PantryUnits.subtractQuantity(
                        currentQty = availQty,
                        currentUnit = item.unit,
                        usedQty = remainingNeededQty,
                        usedUnit = remainingNeededUnit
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
}
