package com.youramon.pantrymon.sync

import com.youramon.pantrymon.model.PantryItem
import com.youramon.pantrymon.model.ShoppingItem
import kotlinx.serialization.Serializable

object SyncDatasets {
    const val PANTRY = "pantry"
    const val SHOPPING = "shopping"
}

/** A deletion marker: the item [id] of [dataset] was removed at [at] (epoch ms). */
@Serializable
data class Tombstone(val dataset: String, val id: String, val at: Long)

/** The full syncable state of one device; also the wire format of `POST /sync` (v = 1). */
@Serializable
data class SyncState(
    val v: Int = 1,
    val device: String = "",
    val pantry: List<PantryItem> = emptyList(),
    val shopping: List<ShoppingItem> = emptyList(),
    val tombstones: List<Tombstone> = emptyList()
)
