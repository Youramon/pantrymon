package com.youramon.pantrymon.data

import androidx.room.withTransaction
import com.youramon.pantrymon.sync.SyncDatasets
import com.youramon.pantrymon.data.db.PantryDao
import com.youramon.pantrymon.data.db.PantryDatabase
import com.youramon.pantrymon.data.db.PantryItemEntity
import com.youramon.pantrymon.model.ChefIngredientUsage
import com.youramon.pantrymon.model.ChefPantryProposalItem
import com.youramon.pantrymon.model.EstimatedSubtraction
import com.youramon.pantrymon.model.PantryCategory
import com.youramon.pantrymon.model.PantryDeductionResult
import com.youramon.pantrymon.model.PantryItem
import com.youramon.pantrymon.model.PantryItemDraft
import com.youramon.pantrymon.model.PantryUnitEstimator
import com.youramon.pantrymon.model.PantryUnits
import com.youramon.pantrymon.model.UnmatchedPantryDeduction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import kotlin.math.round

interface PantryDataSource {
    val items: Flow<List<PantryItem>>
    suspend fun getAll(): List<PantryItem>
    suspend fun replaceAll(items: List<PantryItem>)
    suspend fun updateAll(transform: (List<PantryItem>) -> List<PantryItem>): List<PantryItem>
}

class RoomPantryDataSource(
    private val db: PantryDatabase,
    private val dao: PantryDao = db.pantryDao(),
    private val onLocalChange: () -> Unit = {},
    private val clock: Clock = Clock.systemUTC()
) : PantryDataSource {
    private val mutex = Mutex()
    private val syncDao = db.syncDao()

    override val items: Flow<List<PantryItem>> = dao.observeAll().map { list ->
        list.map { it.toModel() }
    }

    override suspend fun getAll(): List<PantryItem> = dao.getAll().map { it.toModel() }

    override suspend fun replaceAll(items: List<PantryItem>) {
        mutex.withLock {
            db.withTransaction {
                val currentIds = dao.getAll().map { it.id }
                dao.clearAll()
                if (items.isNotEmpty()) {
                    dao.upsertAll(items.map(PantryItemEntity::fromModel))
                }
                syncDao.recordRemoved(SyncDatasets.PANTRY, currentIds - items.map { it.id.toString() }.toSet(), clock.millis())
                syncDao.clearFor(SyncDatasets.PANTRY, items.map { it.id.toString() })
            }
        }
        onLocalChange()
    }

    override suspend fun updateAll(transform: (List<PantryItem>) -> List<PantryItem>): List<PantryItem> =
        mutex.withLock {
            var nextList: List<PantryItem> = emptyList()
            db.withTransaction {
                val current = dao.getAll().map { it.toModel() }
                nextList = transform(current)
                val nextIds = nextList.map { it.id.toString() }.toSet()
                val removedIds = mutableListOf<String>()
                current.forEach { old ->
                    if (old.id.toString() !in nextIds) {
                        dao.deleteById(old.id.toString())
                        removedIds += old.id.toString()
                    }
                }
                if (nextList.isNotEmpty()) {
                    dao.upsertAll(nextList.map(PantryItemEntity::fromModel))
                }
                syncDao.recordRemoved(SyncDatasets.PANTRY, removedIds, clock.millis())
                syncDao.clearFor(SyncDatasets.PANTRY, nextIds)
            }
            nextList
        }.also { onLocalChange() }
}

class PantryRepository(
    private val source: PantryDataSource,
    private val clock: Clock = Clock.systemDefaultZone()
) {
    val items: Flow<List<PantryItem>> = source.items

    suspend fun snapshot(): List<PantryItem> = source.getAll()

    suspend fun addItem(item: PantryItem, mergeIfMatching: Boolean = true): List<PantryItem> {
        val now = clock.instant()
        val normalized = item.copy(
            name = item.name.trim(),
            unit = PantryUnits.normalize(item.unit),
            quantity = item.quantity?.takeIf { it.isFinite() && it > 0.0 },
            addedAt = now,
            updatedAt = now
        )
        if (normalized.name.isEmpty()) return snapshot()
        return source.updateAll { current ->
            mergeSingle(current, normalized, mergeIfMatching, now)
        }
    }

    suspend fun addItems(drafts: List<PantryItemDraft>, mergeIfMatching: Boolean = true): List<PantryItem> {
        val now = clock.instant()
        val itemsToAdd = drafts
            .filter { it.selected && it.name.isNotBlank() }
            .map { it.toPantryItem(now) }
        if (itemsToAdd.isEmpty()) return snapshot()
        return source.updateAll { current ->
            var acc = current
            for (incoming in itemsToAdd) {
                acc = mergeSingle(acc, incoming, mergeIfMatching, now)
            }
            acc
        }
    }

    suspend fun updateItem(item: PantryItem) {
        val now = clock.instant()
        val sanitized = item.copy(
            name = item.name.trim(),
            unit = PantryUnits.normalize(item.unit),
            quantity = item.quantity?.takeIf { it.isFinite() && it >= 0.0 },
            expiresOn = item.expiresOn?.trim()?.takeIf { it.isNotEmpty() },
            notes = item.notes?.trim()?.takeIf { it.isNotEmpty() },
            barcode = item.barcode?.trim()?.takeIf { it.isNotEmpty() },
            updatedAt = now
        )
        if (sanitized.name.isEmpty()) return
        source.updateAll { current ->
            val idx = current.indexOfFirst { it.id == sanitized.id }
            if (idx >= 0) {
                current.toMutableList().also { it[idx] = sanitized }
            } else {
                current + sanitized
            }
        }
    }

    suspend fun adjustQuantity(id: UUID, delta: Double) {
        val now = clock.instant()
        source.updateAll { current ->
            val idx = current.indexOfFirst { it.id == id }
            if (idx < 0) return@updateAll current
            val existing = current[idx]
            val base = existing.quantity ?: 0.0
            val next = maxOf(0.0, round((base + delta) * 100.0) / 100.0)
            current.toMutableList().also {
                it[idx] = existing.copy(quantity = next, updatedAt = now)
            }
        }
    }

    suspend fun deleteItem(id: UUID) {
        source.updateAll { current -> current.filterNot { it.id == id } }
    }

    suspend fun clearAll() {
        source.replaceAll(emptyList())
    }

    suspend fun restoreAll(items: List<PantryItem>) {
        source.replaceAll(items)
    }

    suspend fun removeItems(itemsToRemove: List<ChefPantryProposalItem>): Int {
        if (itemsToRemove.isEmpty()) return 0
        val now = clock.instant()
        var affected = 0
        source.updateAll { current ->
            val mutable = current.toMutableList()
            for (target in itemsToRemove) {
                val idx = findMatchIndex(mutable, pantryItemId = null, rawName = target.name)
                if (idx < 0) continue
                val existing = mutable[idx]
                if (target.quantity == null) {
                    mutable.removeAt(idx)
                    affected++
                    continue
                }
                when (val sub = PantryUnits.subtractQuantity(
                    existing.quantity,
                    existing.unit,
                    target.quantity,
                    target.unit ?: existing.unit
                )) {
                    is PantryUnits.SubtractionResult.Remaining -> {
                        mutable[idx] = existing.copy(
                            quantity = sub.quantity,
                            unit = sub.unit,
                            updatedAt = now
                        )
                        affected++
                    }
                    PantryUnits.SubtractionResult.Depleted -> {
                        mutable.removeAt(idx)
                        affected++
                    }
                    PantryUnits.SubtractionResult.Incompatible -> Unit
                }
            }
            mutable
        }
        return affected
    }

    suspend fun deductIngredients(
        usages: List<ChefIngredientUsage>,
        estimatePieceWeights: Boolean = false
    ): Int = deductIngredientsDetailed(usages, estimatePieceWeights).modifiedCount

    suspend fun deductIngredientsDetailed(
        usages: List<ChefIngredientUsage>,
        estimatePieceWeights: Boolean = false
    ): PantryDeductionResult {
        if (usages.isEmpty()) return PantryDeductionResult(0)
        val now = clock.instant()
        var modified = 0
        val estimatedConversions = mutableListOf<String>()
        val skipped = linkedMapOf<UUID, UnmatchedPantryDeduction>()
        source.updateAll { current ->
            val mutable = current.toMutableList()
            for (usage in usages) {
                val idx = findMatchIndex(mutable, usage.pantryItemId, usage.name)
                if (idx < 0) continue
                val existing = mutable[idx]
                val existingQty = existing.quantity ?: continue
                if (existingQty <= 0.0) continue

                val hasAmount = usage.amount != null && usage.amount > 0.0
                val hasGrams = usage.grams != null && usage.grams > 0.0
                if (!hasAmount && !hasGrams) continue

                val primaryResult = if (hasAmount) {
                    PantryUnits.subtractQuantity(
                        existingQty,
                        existing.unit,
                        usage.amount,
                        usage.unit ?: existing.unit
                    )
                } else {
                    PantryUnits.SubtractionResult.Incompatible
                }

                val exactResult = if (primaryResult != PantryUnits.SubtractionResult.Incompatible) {
                    primaryResult
                } else if (hasGrams) {
                    PantryUnits.subtractQuantity(
                        existingQty,
                        existing.unit,
                        usage.grams,
                        "g"
                    )
                } else {
                    PantryUnits.SubtractionResult.Incompatible
                }

                if (exactResult != PantryUnits.SubtractionResult.Incompatible) {
                    when (exactResult) {
                        is PantryUnits.SubtractionResult.Remaining -> {
                            mutable[idx] = existing.copy(
                                quantity = exactResult.quantity,
                                unit = exactResult.unit,
                                updatedAt = now
                            )
                            modified++
                        }
                        PantryUnits.SubtractionResult.Depleted -> {
                            mutable.removeAt(idx)
                            modified++
                        }
                        PantryUnits.SubtractionResult.Incompatible -> Unit
                    }
                    continue
                }

                val estimated = if (estimatePieceWeights) estimateForUsage(existing, usage) else null
                if (estimated != null) {
                    when (val estResult = estimated.result) {
                        is PantryUnits.SubtractionResult.Remaining -> {
                            mutable[idx] = existing.copy(
                                quantity = estResult.quantity,
                                unit = estResult.unit,
                                updatedAt = now
                            )
                            modified++
                        }
                        PantryUnits.SubtractionResult.Depleted -> {
                            mutable.removeAt(idx)
                            modified++
                        }
                        PantryUnits.SubtractionResult.Incompatible -> Unit
                    }
                    val formattedUsed = PantryUnits.formatQuantity(estimated.convertedUsedQty, estimated.convertedUsedUnit)
                    if (formattedUsed != null) {
                        estimatedConversions += "${existing.name}: −$formattedUsed"
                    }
                    continue
                }

                // Ignore tiny spice/condiment seasoning amounts (e.g. "1 tsp Salt")
                if (existing.category == PantryCategory.SPICES_CONDIMENTS &&
                    PantryUnits.normalize(usage.unit) in setOf("tsp", "tbsp")
                ) {
                    continue
                }

                if (existing.id !in skipped) {
                    val suggested = estimateForUsage(existing, usage)
                        ?.convertedUsedQty
                        ?.coerceAtMost(existingQty)
                    skipped[existing.id] = UnmatchedPantryDeduction(
                        pantryItemId = existing.id,
                        pantryItemName = existing.name,
                        currentQuantity = existingQty,
                        currentUnit = existing.unit,
                        recipeIngredientName = usage.name,
                        recipeAmount = usage.amount,
                        recipeUnit = usage.unit,
                        recipeGrams = usage.grams,
                        suggestedDeductQty = suggested
                    )
                }
            }
            mutable
        }
        return PantryDeductionResult(
            modifiedCount = modified,
            estimatedConversions = estimatedConversions,
            skippedUnitMismatches = skipped.values.toList()
        )
    }

    suspend fun applyManualDeductions(deductions: Map<UUID, Double>): Int {
        if (deductions.isEmpty()) return 0
        val now = clock.instant()
        var modified = 0
        source.updateAll { current ->
            val mutable = current.toMutableList()
            for ((id, amount) in deductions) {
                if (!amount.isFinite() || amount <= 0.0) continue
                val idx = mutable.indexOfFirst { it.id == id }
                if (idx < 0) continue
                val existing = mutable[idx]
                val existingQty = existing.quantity ?: continue
                when (val sub = PantryUnits.subtractQuantity(existingQty, existing.unit, amount, existing.unit)) {
                    is PantryUnits.SubtractionResult.Remaining -> {
                        mutable[idx] = existing.copy(
                            quantity = sub.quantity,
                            unit = sub.unit,
                            updatedAt = now
                        )
                        modified++
                    }
                    PantryUnits.SubtractionResult.Depleted -> {
                        mutable.removeAt(idx)
                        modified++
                    }
                    PantryUnits.SubtractionResult.Incompatible -> Unit
                }
            }
            mutable
        }
        return modified
    }

    private fun estimateForUsage(existing: PantryItem, usage: ChefIngredientUsage): EstimatedSubtraction? {
        val qty = existing.quantity ?: return null
        val names = listOf(existing.name, usage.name).distinct()
        for (name in names) {
            if (usage.amount != null && usage.amount > 0.0) {
                PantryUnitEstimator.subtractQuantityWithEstimate(
                    itemName = name,
                    currentQty = qty,
                    currentUnit = existing.unit,
                    usedQty = usage.amount,
                    usedUnit = usage.unit
                )?.let { return it }
            }
            if (usage.grams != null && usage.grams > 0.0) {
                PantryUnitEstimator.subtractQuantityWithEstimate(
                    itemName = name,
                    currentQty = qty,
                    currentUnit = existing.unit,
                    usedQty = usage.grams,
                    usedUnit = "g"
                )?.let { return it }
            }
        }
        return null
    }

    private fun mergeSingle(
        current: List<PantryItem>,
        incoming: PantryItem,
        mergeIfMatching: Boolean,
        now: Instant
    ): List<PantryItem> {
        if (!mergeIfMatching) return current + incoming
        val incomingName = incoming.normalizedName()
        val matchIdx = current.indexOfFirst { existing ->
            val barcodeMatch = !incoming.barcode.isNullOrBlank() &&
                !existing.barcode.isNullOrBlank() &&
                existing.barcode == incoming.barcode
            val nameMatch = existing.normalizedName() == incomingName
            if (!barcodeMatch && !nameMatch) return@indexOfFirst false
            existing.quantity == null ||
                incoming.quantity == null ||
                PantryUnits.combineQuantities(existing.quantity, existing.unit, incoming.quantity, incoming.unit) != null
        }
        if (matchIdx < 0) return current + incoming

        val existing = current[matchIdx]
        val combinedQty = when {
            existing.quantity != null && incoming.quantity != null ->
                PantryUnits.combineQuantities(existing.quantity, existing.unit, incoming.quantity, incoming.unit)
            existing.quantity != null -> existing.quantity to (existing.unit ?: "")
            incoming.quantity != null -> incoming.quantity to (incoming.unit ?: "")
            else -> null
        }
        val mergedExpiry = earlierExpiry(existing.expiresOn, incoming.expiresOn)
        val merged = existing.copy(
            quantity = combinedQty?.first ?: existing.quantity ?: incoming.quantity,
            unit = combinedQty?.second?.takeIf { it.isNotEmpty() } ?: existing.unit ?: incoming.unit,
            expiresOn = mergedExpiry,
            notes = existing.notes ?: incoming.notes,
            barcode = existing.barcode ?: incoming.barcode,
            caloriesPer100g = existing.caloriesPer100g ?: incoming.caloriesPer100g,
            proteinPer100g = existing.proteinPer100g ?: incoming.proteinPer100g,
            carbsPer100g = existing.carbsPer100g ?: incoming.carbsPer100g,
            fatPer100g = existing.fatPer100g ?: incoming.fatPer100g,
            updatedAt = now
        )
        return current.toMutableList().also { it[matchIdx] = merged }
    }

    private fun earlierExpiry(a: String?, b: String?): String? {
        val da = a?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val db = b?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        return when {
            da != null && db != null -> if (da.isBefore(db)) a else b
            da != null -> a
            db != null -> b
            else -> a ?: b
        }
    }

    private fun findMatchIndex(
        items: List<PantryItem>,
        pantryItemId: String?,
        rawName: String
    ): Int {
        if (!pantryItemId.isNullOrBlank()) {
            val byId = items.indexOfFirst { it.id.toString() == pantryItemId.trim() }
            if (byId >= 0) return byId
        }
        val wanted = PantryItem.normalizeIngredientName(rawName)
        if (wanted.isEmpty()) return -1
        val exact = items.indexOfFirst { it.normalizedName() == wanted }
        if (exact >= 0) return exact

        val wantedVariants = nameVariants(wanted)
        val variantMatch = items.indexOfFirst { item ->
            val candidate = item.normalizedName()
            candidate in wantedVariants || wanted in nameVariants(candidate)
        }
        if (variantMatch >= 0) return variantMatch

        if (wanted.length >= 4) {
            return items.indexOfFirst { item ->
                val candidate = item.normalizedName()
                candidate.length >= 4 && (candidate.contains(wanted) || wanted.contains(candidate))
            }
        }
        return -1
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
