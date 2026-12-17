package com.youramon.pantrymon

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.youramon.pantrymon.data.RoomPantryDataSource
import com.youramon.pantrymon.data.SyncStore
import com.youramon.pantrymon.data.db.PantryDatabase
import com.youramon.pantrymon.model.PantryItem
import com.youramon.pantrymon.sync.SyncAuth
import com.youramon.pantrymon.sync.SyncClient
import com.youramon.pantrymon.sync.SyncOutcome
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.net.ServerSocket
import java.net.URL

/** Real Kotlin client against the real Python server (skipped when python3 or the server script is missing). */
@RunWith(RobolectricTestRunner::class)
class SyncServerInteropTest {
    private var process: Process? = null
    private var db: PantryDatabase? = null

    @After
    fun tearDown() {
        process?.destroy(); db?.close()
    }

    @Test
    fun kotlinClientSyncsWithPythonServerIncludingKeyRegistration() = runBlocking {
        val script = listOf(File("../server/pantrymon_server.py"), File("server/pantrymon_server.py")).firstOrNull { it.exists() }
        assumeTrue("server script not found", script != null)
        val port = ServerSocket(0).use { it.localPort }
        val dbFile = File.createTempFile("pantrymon-interop", ".db").apply { delete() }
        process = runCatching {
            ProcessBuilder("python3", "-I", script!!.absolutePath)
                .apply { environment()["PANTRYMON_PORT"] = port.toString(); environment()["PANTRYMON_DB"] = dbFile.absolutePath }
                .redirectErrorStream(true).start()
        }.getOrNull()
        assumeTrue("python3 not available", process != null)
        var up = false
        repeat(50) { if (!up) runCatching { URL("http://127.0.0.1:$port/health").readText(); up = true }.onFailure { Thread.sleep(100) } }
        assumeTrue("server did not start", up)

        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(ctx, PantryDatabase::class.java).allowMainThreadQueries().build().also { db = it }
        val store = SyncStore(database)
        RoomPantryDataSource(database).replaceAll(listOf(PantryItem(name = "Milch")))
        val client = SyncClient(OkHttpClient(), store, "dev")
        val key = SyncAuth.deriveKey("ABCD-EFGH-IJKL-MNOP")
        val base = "http://127.0.0.1:$port"

        assertEquals(SyncOutcome.Success, client.syncWith(base, key, registerKey = true))
        assertEquals(SyncOutcome.Success, client.syncWith(base, key, registerKey = false))

        // a second empty device receives the item from the server
        val db2 = Room.inMemoryDatabaseBuilder(ctx, PantryDatabase::class.java).allowMainThreadQueries().build()
        try {
            val client2 = SyncClient(OkHttpClient(), SyncStore(db2), "dev2")
            assertEquals(SyncOutcome.Success, client2.syncWith(base, key, registerKey = false))
            assertEquals(listOf("Milch"), SyncStore(db2).snapshot("x").pantry.map { it.name })
        } finally {
            db2.close()
        }
    }
}
