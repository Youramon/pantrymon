package com.youramon.pantrymon

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.youramon.pantrymon.data.RoomPantryDataSource
import com.youramon.pantrymon.data.RoomShoppingDataSource
import com.youramon.pantrymon.data.SyncStore
import com.youramon.pantrymon.data.db.PantryDatabase
import com.youramon.pantrymon.model.PantryItem
import com.youramon.pantrymon.model.ShoppingItem
import com.youramon.pantrymon.sync.SyncDatasets
import com.youramon.pantrymon.sync.SyncState
import com.youramon.pantrymon.sync.Tombstone
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
class SyncStoreTest {
    private lateinit var db: PantryDatabase
    private lateinit var store: SyncStore
    private lateinit var pantry: RoomPantryDataSource
    private lateinit var shopping: RoomShoppingDataSource
    private var changeCount = 0
    private val clock = Clock.fixed(Instant.parse("2026-12-12T10:00:00Z"), ZoneOffset.UTC)
    private val nowMs = clock.millis()

    @Before
    fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, PantryDatabase::class.java).allowMainThreadQueries().build()
        store = SyncStore(db, clock)
        pantry = RoomPantryDataSource(db, onLocalChange = { changeCount++ }, clock = clock)
        shopping = RoomShoppingDataSource(db, onLocalChange = { changeCount++ }, clock = clock)
    }

    @After
    fun tearDown() = db.close()

    private fun item(name: String, at: Long = nowMs - 10_000, id: UUID = UUID.randomUUID()) =
        PantryItem(id = id, name = name, addedAt = Instant.ofEpochMilli(at), updatedAt = Instant.ofEpochMilli(at))

    @Test
    fun deleteViaUpdateAllCreatesTombstone() = runBlocking {
        val a = item("Milch"); val b = item("Reis")
        pantry.replaceAll(listOf(a, b))
        pantry.updateAll { list -> list.filter { it.id != a.id } }
        val snap = store.snapshot("dev")
        assertEquals(listOf(b.id), snap.pantry.map { it.id })
        assertEquals(listOf(Tombstone(SyncDatasets.PANTRY, a.id.toString(), nowMs)), snap.tombstones)
        assertTrue(changeCount > 0)
    }

    @Test
    fun replaceAllTombstonesRemovedItems() = runBlocking {
        val a = item("Milch"); val b = item("Reis")
        pantry.replaceAll(listOf(a, b))
        pantry.replaceAll(listOf(b))
        assertEquals(listOf(a.id.toString()), store.snapshot("d").tombstones.map { it.id })
    }

    @Test
    fun shoppingDeleteCreatesShoppingTombstone() = runBlocking {
        val s = ShoppingItem(name = "Brot")
        shopping.replaceAll(listOf(s))
        shopping.updateAll { emptyList() }
        assertEquals(listOf(SyncDatasets.SHOPPING), store.snapshot("d").tombstones.map { it.dataset })
    }

    @Test
    fun reAddingItemRemovesTombstone() = runBlocking {
        val a = item("Milch")
        pantry.replaceAll(listOf(a))
        pantry.replaceAll(emptyList())
        pantry.updateAll { listOf(a) }
        assertTrue(store.snapshot("d").tombstones.isEmpty())
    }

    @Test
    fun applyDoesNotCreateTombstonesAndKeepsRemoteUpdatedAt() = runBlocking {
        val remote = item("Remote", at = 1_700_000_000_000L)
        val before = changeCount
        store.apply(SyncState(pantry = listOf(remote)))
        val snap = store.snapshot("d")
        assertEquals(1_700_000_000_000L, snap.pantry.single().updatedAt.toEpochMilli())
        assertTrue(snap.tombstones.isEmpty())
        assertEquals(before, changeCount)
    }

    @Test
    fun applyDeletesItemAndStoresTombstoneWhenTombstoneWins() = runBlocking {
        val a = item("Milch")
        pantry.replaceAll(listOf(a))
        val merged = SyncState(tombstones = listOf(Tombstone(SyncDatasets.PANTRY, a.id.toString(), nowMs)))
        store.apply(merged)
        val snap = store.snapshot("d")
        assertTrue(snap.pantry.isEmpty())
        assertEquals(1, snap.tombstones.size)
    }

    @Test
    fun applyKeepsLocalItemsAbsentFromMergedState() = runBlocking {
        val local = item("Lokal"); val remote = item("Remote")
        pantry.replaceAll(listOf(local))
        store.apply(SyncState(pantry = listOf(remote)))
        assertEquals(setOf(local.id, remote.id), store.snapshot("d").pantry.map { it.id }.toSet())
    }

    @Test
    fun applyDoesNotOverwriteNewerLocalItem() = runBlocking {
        val id = UUID.randomUUID()
        pantry.replaceAll(listOf(item("Neu", at = nowMs, id = id)))
        store.apply(SyncState(pantry = listOf(item("Alt", at = nowMs - 5000, id = id))))
        assertEquals("Neu", store.snapshot("d").pantry.single().name)
    }

    @Test
    fun migration3to4CreatesTombstoneTable() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(ctx).name(null)
                .callback(object : SupportSQLiteOpenHelper.Callback(3) {
                    override fun onCreate(db: SupportSQLiteDatabase) {}
                    override fun onUpgrade(db: SupportSQLiteDatabase, o: Int, n: Int) {}
                }).build()
        )
        val sdb = helper.writableDatabase
        PantryDatabase.MIGRATION_3_4.migrate(sdb)
        sdb.execSQL("INSERT INTO sync_tombstones(dataset,id,deletedAtEpochMs) VALUES('pantry','x',1)")
        sdb.query("SELECT COUNT(*) FROM sync_tombstones").use { c -> c.moveToFirst(); assertEquals(1, c.getInt(0)) }
        helper.close()
    }
}
