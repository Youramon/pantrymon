package com.youramon.pantrymon.sync

/**
 * Pure, deterministic per-item last-write-wins merge. The larger timestamp wins per
 * (dataset, id); on a tie the tombstone wins. Tombstones older than [TOMBSTONE_TTL_MS] are dropped.
 */
object SyncMerge {
    const val TOMBSTONE_TTL_MS = 60L * 24 * 60 * 60 * 1000

    private class Winner<T>(val at: Long, val item: T?, val tombstone: Tombstone?)

    fun merge(a: SyncState, b: SyncState, nowMs: Long): SyncState {
        val tombstones = mutableListOf<Tombstone>()
        val pantry = resolve(SyncDatasets.PANTRY, a.pantry + b.pantry, { it.id.toString() }, { it.updatedAt.toEpochMilli() }, a.tombstones + b.tombstones, nowMs, tombstones)
        val shopping = resolve(SyncDatasets.SHOPPING, a.shopping + b.shopping, { it.id.toString() }, { it.updatedAt.toEpochMilli() }, a.tombstones + b.tombstones, nowMs, tombstones)
        return SyncState(
            pantry = pantry,
            shopping = shopping,
            tombstones = tombstones.sortedWith(compareBy({ it.dataset }, { it.id }))
        )
    }

    private fun <T> resolve(
        dataset: String,
        items: List<T>,
        idOf: (T) -> String,
        atOf: (T) -> Long,
        allTombstones: List<Tombstone>,
        nowMs: Long,
        tombstonesOut: MutableList<Tombstone>
    ): List<T> {
        val best = HashMap<String, Winner<T>>()
        for (item in items) {
            val id = idOf(item)
            val at = atOf(item)
            val cur = best[id]
            if (cur == null || at > cur.at) best[id] = Winner(at, item, null)
        }
        for (t in allTombstones) {
            if (t.dataset != dataset) continue
            val cur = best[t.id]
            if (cur == null || t.at >= cur.at) best[t.id] = Winner(t.at, null, t)
        }
        val live = mutableListOf<Pair<String, T>>()
        for ((id, w) in best) {
            if (w.item != null) live += id to w.item
            else if (w.tombstone != null && w.tombstone.at >= nowMs - TOMBSTONE_TTL_MS) tombstonesOut += w.tombstone
        }
        return live.sortedBy { it.first }.map { it.second }
    }
}
