package com.youramon.pantrymon

import com.youramon.pantrymon.model.PantryItem
import com.youramon.pantrymon.model.ShoppingItem
import com.youramon.pantrymon.sync.SyncMerge
import com.youramon.pantrymon.sync.SyncState
import com.youramon.pantrymon.sync.Tombstone
import com.youramon.pantrymon.sync.SyncDatasets
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.util.UUID

class SyncMergeTest {
    private val now = 1_800_000_000_000L
    private val id = UUID.fromString("11111111-1111-1111-1111-111111111111")

    private fun pantry(name: String, atMs: Long, uuid: UUID = id) =
        PantryItem(id = uuid, name = name, addedAt = Instant.ofEpochMilli(atMs), updatedAt = Instant.ofEpochMilli(atMs))

    private fun state(
        pantry: List<PantryItem> = emptyList(),
        shopping: List<ShoppingItem> = emptyList(),
        tombstones: List<Tombstone> = emptyList()
    ) = SyncState(pantry = pantry, shopping = shopping, tombstones = tombstones)

    @Test
    fun newerUpdateWins() {
        val merged = SyncMerge.merge(state(pantry = listOf(pantry("Milch", now - 2000))), state(pantry = listOf(pantry("Hafermilch", now - 1000))), now)
        assertEquals(listOf("Hafermilch"), merged.pantry.map { it.name })
    }

    @Test
    fun tombstoneBeatsOlderUpdate() {
        val a = state(pantry = listOf(pantry("Milch", now - 2000)))
        val b = state(tombstones = listOf(Tombstone(SyncDatasets.PANTRY, id.toString(), now - 1000)))
        val merged = SyncMerge.merge(a, b, now)
        assertTrue(merged.pantry.isEmpty())
        assertEquals(1, merged.tombstones.size)
    }

    @Test
    fun updateBeatsOlderTombstone_revives() {
        val a = state(pantry = listOf(pantry("Milch", now - 1000)))
        val b = state(tombstones = listOf(Tombstone(SyncDatasets.PANTRY, id.toString(), now - 2000)))
        val merged = SyncMerge.merge(a, b, now)
        assertEquals(listOf("Milch"), merged.pantry.map { it.name })
        assertTrue(merged.tombstones.isEmpty())
    }

    @Test
    fun tieGoesToTombstone() {
        val a = state(pantry = listOf(pantry("Milch", now - 1000)))
        val b = state(tombstones = listOf(Tombstone(SyncDatasets.PANTRY, id.toString(), now - 1000)))
        assertTrue(SyncMerge.merge(a, b, now).pantry.isEmpty())
    }

    @Test
    fun mergeIsCommutativeAndIdempotent() {
        val other = UUID.fromString("22222222-2222-2222-2222-222222222222")
        val a = state(pantry = listOf(pantry("A", now - 500), pantry("X", now - 900, other)))
        val b = state(
            pantry = listOf(pantry("B", now - 400)),
            tombstones = listOf(Tombstone(SyncDatasets.PANTRY, other.toString(), now - 100))
        )
        val ab = SyncMerge.merge(a, b, now)
        val ba = SyncMerge.merge(b, a, now)
        assertEquals(ab, ba)
        assertEquals(ab, SyncMerge.merge(ab, a, now))
        assertEquals(ab, SyncMerge.merge(ab, ab, now))
    }

    @Test
    fun oldTombstonesArePruned() {
        val old = now - 61L * 24 * 60 * 60 * 1000
        val merged = SyncMerge.merge(state(tombstones = listOf(Tombstone(SyncDatasets.PANTRY, id.toString(), old))), state(), now)
        assertTrue(merged.tombstones.isEmpty())
    }

    @Test
    fun deletionOnOneDeviceWhileOtherEditsOlder_laterTimestampWins() {
        val edited = state(pantry = listOf(pantry("Milch 2L", now - 500)))
        val deleted = state(tombstones = listOf(Tombstone(SyncDatasets.PANTRY, id.toString(), now - 1000)))
        assertEquals(listOf("Milch 2L"), SyncMerge.merge(edited, deleted, now).pantry.map { it.name })
    }

    @Serializable
    private data class Vector(val name: String, val a: SyncState, val b: SyncState, val now: Long, val expected: SyncState)

    @Test
    fun matchesSharedVectors() {
        val raw = javaClass.classLoader!!.getResource("sync_vectors.json")!!.readText()
        val vectors = Json { ignoreUnknownKeys = true }.decodeFromString<List<Vector>>(raw)
        assertTrue(vectors.size >= 5)
        vectors.forEach { v -> assertEquals(v.name, v.expected, SyncMerge.merge(v.a, v.b, v.now)) }
    }
}
