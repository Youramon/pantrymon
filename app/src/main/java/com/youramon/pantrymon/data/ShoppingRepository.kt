package com.youramon.pantrymon.data

import androidx.room.withTransaction
import com.youramon.pantrymon.sync.SyncDatasets
import com.youramon.pantrymon.data.db.PantryDatabase
import com.youramon.pantrymon.data.db.ShoppingDao
import com.youramon.pantrymon.data.db.ShoppingItemEntity
import com.youramon.pantrymon.model.ChefIngredientUsage
import com.youramon.pantrymon.model.ChefPantryProposalItem
import com.youramon.pantrymon.model.PantryCategory
import com.youramon.pantrymon.model.PantryItem
import com.youramon.pantrymon.model.PantryLocation
import com.youramon.pantrymon.model.PantryUnits
import com.youramon.pantrymon.model.ShoppingItem
import com.youramon.pantrymon.model.ShoppingItemDraft
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.Instant
import java.util.UUID

interface ShoppingDataSource {
    val items: Flow<List<ShoppingItem>>
    suspend fun getAll(): List<ShoppingItem>
    suspend fun replaceAll(items: List<ShoppingItem>)
    suspend fun updateAll(transform: (List<ShoppingItem>) -> List<ShoppingItem>): List<ShoppingItem>
}

class RoomShoppingDataSource(
    private val db: PantryDatabase,
    private val dao: ShoppingDao = db.shoppingDao(),
    private val onLocalChange: () -> Unit = {},
    private val clock: Clock = Clock.systemUTC()
) : ShoppingDataSource {
    private val mutex = Mutex()
    private val syncDao = db.syncDao()

    override val items: Flow<List<ShoppingItem>> = dao.observeAll().map { list ->
        list.map { it.toModel() }
    }

    override suspend fun getAll(): List<ShoppingItem> = dao.getAll().map { it.toModel() }

    override suspend fun replaceAll(items: List<ShoppingItem>) {
        mutex.withLock {
            db.withTransaction {
                val currentIds = dao.getAll().map { it.id }
                dao.clearAll()
                if (items.isNotEmpty()) {
                    dao.upsertAll(items.map(ShoppingItemEntity::fromModel))
                }
                syncDao.recordRemoved(SyncDatasets.SHOPPING, currentIds - items.map { it.id.toString() }.toSet(), clock.millis())
                syncDao.clearFor(SyncDatasets.SHOPPING, items.map { it.id.toString() })
            }
        }
        onLocalChange()
    }

    override suspend fun updateAll(transform: (List<ShoppingItem>) -> List<ShoppingItem>): List<ShoppingItem> =
        mutex.withLock {
            var nextList: List<ShoppingItem> = emptyList()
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
                    dao.upsertAll(nextList.map(ShoppingItemEntity::fromModel))
                }
                syncDao.recordRemoved(SyncDatasets.SHOPPING, removedIds, clock.millis())
                syncDao.clearFor(SyncDatasets.SHOPPING, nextIds)
            }
            nextList
        }.also { onLocalChange() }
}

class ShoppingRepository(
    private val source: ShoppingDataSource,
    private val clock: Clock = Clock.systemDefaultZone()
) {
    val items: Flow<List<ShoppingItem>> = source.items

    suspend fun snapshot(): List<ShoppingItem> = source.getAll()

    suspend fun addItem(item: ShoppingItem, mergeIfMatching: Boolean = true): List<ShoppingItem> {
        val now = clock.instant()
        val normalized = item.copy(
            name = item.name.trim(),
            unit = PantryUnits.normalize(item.unit),
            quantity = item.quantity?.takeIf { it.isFinite() && it > 0.0 },
            createdAt = now,
            updatedAt = now
        )
        if (normalized.name.isEmpty()) return snapshot()
        return source.updateAll { current ->
            mergeSingle(current, normalized, mergeIfMatching, now)
        }
    }

    suspend fun addItems(drafts: List<ShoppingItemDraft>, mergeIfMatching: Boolean = true): List<ShoppingItem> {
        val now = clock.instant()
        val itemsToAdd = drafts
            .filter { it.selected && it.name.isNotBlank() }
            .map { it.toShoppingItem(now) }
        if (itemsToAdd.isEmpty()) return snapshot()
        return source.updateAll { current ->
            var acc = current
            for (incoming in itemsToAdd) {
                acc = mergeSingle(acc, incoming, mergeIfMatching, now)
            }
            acc
        }
    }

    suspend fun addMissingFromProposal(
        recipeTitle: String,
        missing: List<ChefIngredientUsage>
    ): Int {
        val drafts = missing.mapNotNull { usage ->
            val trimmed = usage.name.trim()
            if (trimmed.isEmpty()) return@mapNotNull null
            val qty = usage.amount ?: usage.grams
            val unit = if (usage.amount != null) usage.unit else if (usage.grams != null) "g" else null
            ShoppingItemDraft(
                name = trimmed,
                quantity = qty,
                unit = unit,
                category = PantryCategory.OTHER,
                targetLocation = PantryLocation.PANTRY,
                sourceRecipeTitle = recipeTitle
            )
        }
        if (drafts.isEmpty()) return 0
        addItems(drafts, mergeIfMatching = true)
        return drafts.size
    }

    suspend fun toggleChecked(id: UUID) {
        val now = clock.instant()
        source.updateAll { current ->
            val idx = current.indexOfFirst { it.id == id }
            if (idx < 0) return@updateAll current
            val existing = current[idx]
            current.toMutableList().also {
                it[idx] = existing.copy(checked = !existing.checked, updatedAt = now)
            }
        }
    }

    suspend fun updateItem(item: ShoppingItem) {
        val now = clock.instant()
        val sanitized = item.copy(
            name = item.name.trim(),
            unit = PantryUnits.normalize(item.unit),
            quantity = item.quantity?.takeIf { it.isFinite() && it > 0.0 },
            sourceRecipeTitle = item.sourceRecipeTitle?.trim()?.takeIf { it.isNotEmpty() },
            notes = item.notes?.trim()?.takeIf { it.isNotEmpty() },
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

    suspend fun removeItems(itemsToRemove: List<ChefPantryProposalItem>): Int {
        if (itemsToRemove.isEmpty()) return 0
        val targets = itemsToRemove.map { PantryItem.normalizeIngredientName(it.name) }.filter { it.isNotEmpty() }.toSet()
        if (targets.isEmpty()) return 0
        var removed = 0
        source.updateAll { current ->
            current.filterNot { item ->
                val match = item.normalizedName() in targets
                if (match) removed++
                match
            }
        }
        return removed
    }

    suspend fun deleteItem(id: UUID) {
        source.updateAll { current -> current.filterNot { it.id == id } }
    }

    suspend fun clearChecked(): Int {
        var removed = 0
        source.updateAll { current ->
            removed = current.count { it.checked }
            current.filterNot { it.checked }
        }
        return removed
    }

    suspend fun clearAll() {
        source.replaceAll(emptyList())
    }

    suspend fun restoreAll(items: List<ShoppingItem>) {
        source.replaceAll(items)
    }

    suspend fun moveCheckedToPantry(pantryRepository: PantryRepository): Int {
        val checkedItems = snapshot().filter { it.checked }
        if (checkedItems.isEmpty()) return 0
        pantryRepository.addItems(checkedItems.map { it.toPantryDraft() }, mergeIfMatching = true)
        val movedIds = checkedItems.map { it.id }.toSet()
        source.updateAll { current -> current.filterNot { it.id in movedIds } }
        return checkedItems.size
    }

    private fun mergeSingle(
        current: List<ShoppingItem>,
        incoming: ShoppingItem,
        mergeIfMatching: Boolean,
        now: Instant
    ): List<ShoppingItem> {
        if (!mergeIfMatching) return current + incoming
        val incomingName = incoming.normalizedName()
        val matchIdx = current.indexOfFirst { existing ->
            !existing.checked &&
                existing.normalizedName() == incomingName &&
                (existing.quantity == null ||
                    incoming.quantity == null ||
                    PantryUnits.combineQuantities(existing.quantity, existing.unit, incoming.quantity, incoming.unit) != null)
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
        val mergedRecipe = when {
            existing.sourceRecipeTitle == null -> incoming.sourceRecipeTitle
            incoming.sourceRecipeTitle == null -> existing.sourceRecipeTitle
            existing.sourceRecipeTitle.equals(incoming.sourceRecipeTitle, ignoreCase = true) -> existing.sourceRecipeTitle
            else -> "${existing.sourceRecipeTitle}, ${incoming.sourceRecipeTitle}"
        }
        val merged = existing.copy(
            quantity = combinedQty?.first ?: existing.quantity ?: incoming.quantity,
            unit = combinedQty?.second?.takeIf { it.isNotEmpty() } ?: existing.unit ?: incoming.unit,
            sourceRecipeTitle = mergedRecipe,
            notes = existing.notes ?: incoming.notes,
            updatedAt = now
        )
        return current.toMutableList().also { it[matchIdx] = merged }
    }
}
