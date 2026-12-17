package com.youramon.pantrymon

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.youramon.pantrymon.data.RoomPantryDataSource
import com.youramon.pantrymon.data.RoomShoppingDataSource
import com.youramon.pantrymon.data.SyncStore
import com.youramon.pantrymon.data.db.PantryDatabase
import com.youramon.pantrymon.model.PantryItem
import com.youramon.pantrymon.model.ShoppingItem
import com.youramon.pantrymon.sync.PeerServer
import com.youramon.pantrymon.sync.SyncAuth
import com.youramon.pantrymon.sync.SyncClient
import com.youramon.pantrymon.sync.SyncOutcome
import com.youramon.pantrymon.sync.SyncResponder
import com.youramon.pantrymon.sync.Reason
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
class PeerSyncRoundTripTest {
    private class Device(ctx: Context, val key: ByteArray, clock: () -> Long, val name: String) {
        val db: PantryDatabase = Room.inMemoryDatabaseBuilder(ctx, PantryDatabase::class.java).allowMainThreadQueries().build()
        val store = SyncStore(db)
        val pantry = RoomPantryDataSource(db)
        val shopping = RoomShoppingDataSource(db)
        val client = SyncClient(
            OkHttpClient.Builder().callTimeout(5, TimeUnit.SECONDS).build(), store, deviceId = name, clock = clock
        )
        val server = PeerServer(SyncResponder(store, { key }, { name }, clock))
    }

    private lateinit var a: Device
    private lateinit var b: Device
    private var clockMs = System.currentTimeMillis()
    private val code = "ABCD-EFGH-IJKL-MNOP"

    @Before
    fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val key = SyncAuth.deriveKey(code)
        a = Device(ctx, key, { clockMs }, "A")
        b = Device(ctx, key, { clockMs }, "B")
    }

    @After
    fun tearDown() {
        a.server.stop(); b.server.stop(); a.db.close(); b.db.close()
    }

    private fun item(name: String, id: java.util.UUID = java.util.UUID.randomUUID()) =
        PantryItem(id = id, name = name, addedAt = Instant.ofEpochMilli(clockMs - 5000), updatedAt = Instant.ofEpochMilli(clockMs - 5000))

    @Test
    fun twoDevicesConvergeThroughPeerServer() = runBlocking {
        val shared = item("Gemeinsam")
        val onlyA = item("NurA")
        val onlyB = item("NurB")
        a.pantry.replaceAll(listOf(shared, onlyA))
        a.shopping.replaceAll(listOf(ShoppingItem(name = "Brot")))
        b.pantry.replaceAll(listOf(shared, onlyB))
        val port = a.server.start()

        val outcome = b.client.syncWith("http://127.0.0.1:$port", a.key)
        assertEquals(SyncOutcome.Success, outcome)

        val sa = a.store.snapshot("A"); val sb = b.store.snapshot("B")
        assertEquals(setOf("Gemeinsam", "NurA", "NurB"), sa.pantry.map { it.name }.toSet())
        assertEquals(sa.pantry.map { it.id }.toSet(), sb.pantry.map { it.id }.toSet())
        assertEquals(listOf("Brot"), sb.shopping.map { it.name })
    }

    @Test
    fun deletionPropagates() = runBlocking {
        val x = item("Weg")
        a.pantry.replaceAll(listOf(x)); b.pantry.replaceAll(listOf(x))
        b.pantry.updateAll { emptyList() }
        clockMs += 10
        val port = a.server.start()
        assertEquals(SyncOutcome.Success, b.client.syncWith("http://127.0.0.1:$port", a.key))
        assertTrue(a.store.snapshot("A").pantry.isEmpty())
    }

    @Test
    fun wrongCodeIsUnauthorized() = runBlocking {
        val port = a.server.start()
        val out = b.client.syncWith("http://127.0.0.1:$port", SyncAuth.deriveKey("WXYZ-WXYZ-WXYZ-WXYZ"))
        assertEquals(Reason.UNAUTHORIZED, (out as SyncOutcome.Failed).reason)
    }

    @Test
    fun skewedClientClockIsRejectedWithClockSkew() = runBlocking {
        val port = a.server.start()
        val skewed = SyncClient(OkHttpClient(), b.store, "B", clock = { clockMs - 10 * 60_000 })
        val out = skewed.syncWith("http://127.0.0.1:$port", a.key)
        assertEquals(Reason.CLOCK_SKEW, (out as SyncOutcome.Failed).reason)
    }

    @Test
    fun unreachablePeerReturnsFailedAndLeavesStoreUntouched() = runBlocking {
        b.pantry.replaceAll(listOf(item("Bleibt")))
        val out = b.client.syncWith("http://127.0.0.1:1", b.key)
        assertEquals(Reason.UNREACHABLE, (out as SyncOutcome.Failed).reason)
        assertEquals(listOf("Bleibt"), b.store.snapshot("B").pantry.map { it.name })
    }

    @Test
    fun applyDoesNotEmitChanges() = runBlocking {
        var emitted = 0
        val job = kotlinx.coroutines.GlobalScope.launch(kotlinx.coroutines.Dispatchers.Unconfined) { b.store.changes.collect { emitted++ } }
        a.pantry.replaceAll(listOf(item("X")))
        val port = a.server.start()
        b.client.syncWith("http://127.0.0.1:$port", a.key)
        job.cancel()
        assertEquals(0, emitted)
    }
}
