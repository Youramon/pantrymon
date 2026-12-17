package com.youramon.pantrymon.data

import androidx.room.withTransaction
import com.youramon.pantrymon.data.db.PantryDatabase
import com.youramon.pantrymon.data.db.PantryItemEntity
import com.youramon.pantrymon.data.db.ShoppingItemEntity
import com.youramon.pantrymon.data.db.SyncDao
import com.youramon.pantrymon.data.db.SyncTombstoneEntity
import com.youramon.pantrymon.sync.SyncDatasets
import com.youramon.pantrymon.sync.SyncMerge
import com.youramon.pantrymon.sync.SyncState
import com.youramon.pantrymon.sync.Tombstone
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.time.Clock

internal suspend fun SyncDao.recordRemoved(dataset: String, ids: Collection<String>, atMs: Long) {
    ids.forEach { upsert(SyncTombstoneEntity(dataset, it, atMs)) }
}

internal suspend fun SyncDao.clearFor(dataset: String, ids: Collection<String>) {
    ids.forEach { delete(dataset, it) }
}

/** Reads the syncable state out of Room and writes a merged remote state back in. */
class SyncStore(
    private val db: PantryDatabase,
    private val clock: Clock = Clock.systemUTC()
) {
    private val _changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Emits after local (non-sync) changes to pantry or shopping data. */
    val changes: SharedFlow<Unit> = _changes.asSharedFlow()

    fun notifyLocalChange() {
        _changes.tryEmit(Unit)
    }

    suspend fun snapshot(deviceId: String): SyncState = db.withTransaction {
        val cutoff = clock.millis() - SyncMerge.TOMBSTONE_TTL_MS
        db.syncDao().deleteOlderThan(cutoff)
        SyncState(
            device = deviceId,
            pantry = db.pantryDao().getAll().map { it.toModel() },
            shopping = db.shoppingDao().getAll().map { it.toModel() },
            tombstones = db.syncDao().getAll().map { Tombstone(it.dataset, it.id, it.deletedAtEpochMs) }
        )
    }

    /**
     * Writes [merged] into the database without creating tombstones or emitting [changes].
     * Race-safe: an item is only overwritten/deleted if the merged state is not older than
     * what is stored right now. Local items absent from [merged] are kept.
     */
    suspend fun apply(merged: SyncState) {
        db.withTransaction {
            val sync = db.syncDao()
            val pantry = db.pantryDao()
            val shopping = db.shoppingDao()
            for (item in merged.pantry) {
                val local = pantry.getById(item.id.toString())
                if (local == null || item.updatedAt.toEpochMilli() >= local.updatedAtEpochMs) {
                    pantry.upsert(PantryItemEntity.fromModel(item))
                    sync.delete(SyncDatasets.PANTRY, item.id.toString())
                }
            }
            for (item in merged.shopping) {
                val local = shopping.getById(item.id.toString())
                if (local == null || item.updatedAt.toEpochMilli() >= local.updatedAtEpochMs) {
                    shopping.upsert(ShoppingItemEntity.fromModel(item))
                    sync.delete(SyncDatasets.SHOPPING, item.id.toString())
                }
            }
            for (t in merged.tombstones) {
                when (t.dataset) {
                    SyncDatasets.PANTRY -> {
                        val local = pantry.getById(t.id)
                        if (local == null || t.at >= local.updatedAtEpochMs) {
                            pantry.deleteById(t.id)
                            sync.upsert(SyncTombstoneEntity(t.dataset, t.id, t.at))
                        }
                    }
                    SyncDatasets.SHOPPING -> {
                        val local = shopping.getById(t.id)
                        if (local == null || t.at >= local.updatedAtEpochMs) {
                            shopping.deleteById(t.id)
                            sync.upsert(SyncTombstoneEntity(t.dataset, t.id, t.at))
                        }
                    }
                }
            }
        }
    }
}
