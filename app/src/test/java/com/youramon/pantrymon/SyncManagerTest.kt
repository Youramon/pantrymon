package com.youramon.pantrymon

import com.youramon.pantrymon.sync.PeerDiscovery
import com.youramon.pantrymon.sync.PeerHost
import com.youramon.pantrymon.sync.Reason
import com.youramon.pantrymon.sync.SyncAuth
import com.youramon.pantrymon.sync.SyncConfig
import com.youramon.pantrymon.sync.SyncManager
import com.youramon.pantrymon.sync.SyncOutcome
import com.youramon.pantrymon.sync.SyncSettings
import com.youramon.pantrymon.sync.SyncTransport
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SyncManagerTest {
    private class FakeConfig(initial: SyncSettings) : SyncConfig {
        val state = MutableStateFlow(initial)
        override val settings = state
        override suspend fun deviceId() = "dev"
    }

    private class FakeTransport(var results: (String, Boolean) -> SyncOutcome = { _, _ -> SyncOutcome.Success }) : SyncTransport {
        val calls = mutableListOf<Pair<String, Boolean>>()
        override suspend fun syncWith(baseUrl: String, key: ByteArray, registerKey: Boolean): SyncOutcome {
            calls += baseUrl to registerKey
            return results(baseUrl, registerKey)
        }
    }

    private class FakeHost : PeerHost {
        var started = 0; var stopped = 0
        override fun start(): Int { started++; return 4711 }
        override fun stop() { stopped++ }
    }

    private class FakeDiscovery(initial: List<String> = emptyList()) : PeerDiscovery {
        override val peers: MutableStateFlow<List<String>> = MutableStateFlow(initial)
        var started: String? = null; var stopped = 0
        override fun start(port: Int, tag: String, serviceName: String) { started = tag }
        override fun stop() { stopped++ }
    }

    private val code = "ABCD-EFGH-IJKL-MNOP"
    private val on = SyncSettings(enabled = true, householdCode = code, serverUrl = "http://srv:8765", manualPeers = listOf("http://10.0.0.5:9000"))

    private fun TestScope.manager(
        config: FakeConfig, transport: FakeTransport, host: FakeHost = FakeHost(),
        discovery: FakeDiscovery = FakeDiscovery(), changes: MutableSharedFlow<Unit> = MutableSharedFlow()
    ) = SyncManager(config, transport, host, discovery, changes, backgroundScope, debounceMs = 3_000, intervalMs = 60_000, clock = { 123L })

    @Test
    fun syncNowSyncsServerManualAndDiscoveredPeers() = runTest {
        val transport = FakeTransport()
        val m = manager(FakeConfig(on), transport, discovery = FakeDiscovery(listOf("http://192.168.1.7:5000")))
        m.onForeground(); runCurrent()
        assertEquals(setOf("http://srv:8765", "http://10.0.0.5:9000", "http://192.168.1.7:5000"), transport.calls.map { it.first }.toSet())
        assertNotNull(m.status.value.lastSyncAtMs)
        assertNull(m.status.value.lastError)
    }

    @Test
    fun failureOfOneTargetDoesNotStopOthersAndSetsLastError() = runTest {
        val transport = FakeTransport { url, _ -> if (url.contains("srv")) SyncOutcome.Failed(Reason.UNREACHABLE, "boom") else SyncOutcome.Success }
        val m = manager(FakeConfig(on), transport)
        m.onForeground(); runCurrent()
        assertEquals(2, transport.calls.size)
        assertNotNull(m.status.value.lastError)
        assertNotNull(m.status.value.lastSyncAtMs)
    }

    @Test
    fun disabledSyncDoesNothing() = runTest {
        val transport = FakeTransport(); val host = FakeHost()
        val m = manager(FakeConfig(on.copy(enabled = false)), transport, host)
        m.onForeground(); runCurrent()
        assertTrue(transport.calls.isEmpty()); assertEquals(0, host.started)
    }

    @Test
    fun changeTriggersDebouncedSync() = runTest {
        val transport = FakeTransport(); val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        val m = manager(FakeConfig(on.copy(serverUrl = "", manualPeers = listOf("http://p:1"))), transport, changes = changes)
        m.onForeground(); runCurrent()
        val before = transport.calls.size
        changes.tryEmit(Unit); runCurrent(); advanceTimeBy(2_000)
        assertEquals(before, transport.calls.size)
        advanceTimeBy(1_500); runCurrent()
        assertEquals(before + 1, transport.calls.size)
    }

    @Test
    fun onBackgroundStopsServerAndDiscovery() = runTest {
        val host = FakeHost(); val discovery = FakeDiscovery()
        val m = manager(FakeConfig(on), FakeTransport(), host, discovery)
        m.onForeground(); runCurrent()
        assertEquals(1, host.started); assertEquals(SyncAuth.peerTag(SyncAuth.deriveKey(code)), discovery.started)
        m.onBackground(); runCurrent()
        assertEquals(1, host.stopped); assertEquals(1, discovery.stopped)
        assertFalse(m.status.value.running)
    }

    @Test
    fun unauthorizedServerIsRetriedOnceWithKeyRegistration() = runTest {
        val transport = FakeTransport { url, register ->
            if (url.contains("srv") && !register) SyncOutcome.Failed(Reason.UNAUTHORIZED) else SyncOutcome.Success
        }
        val m = manager(FakeConfig(on.copy(manualPeers = emptyList())), transport)
        m.onForeground(); runCurrent()
        assertEquals(listOf("http://srv:8765" to false, "http://srv:8765" to true), transport.calls)
        assertNull(m.status.value.lastError)
    }

    @Test
    fun periodicSyncRepeats() = runTest {
        val transport = FakeTransport()
        val m = manager(FakeConfig(on.copy(serverUrl = "", manualPeers = listOf("http://p:1"))), transport)
        m.onForeground(); runCurrent()
        advanceTimeBy(61_000); runCurrent()
        assertEquals(2, transport.calls.size)
    }
}
