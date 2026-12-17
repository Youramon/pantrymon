package com.youramon.pantrymon.sync

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class SyncSettings(
    val enabled: Boolean = false,
    val householdCode: String? = null,
    val serverUrl: String = "",
    val manualPeers: List<String> = emptyList()
)

data class SyncStatus(
    val running: Boolean = false,
    val lastSyncAtMs: Long? = null,
    val lastError: String? = null,
    val peersFound: Int = 0
)

interface SyncConfig {
    val settings: Flow<SyncSettings>
    suspend fun deviceId(): String
}

fun interface SyncTransport {
    suspend fun syncWith(baseUrl: String, key: ByteArray, registerKey: Boolean): SyncOutcome
}

interface PeerHost {
    fun start(): Int
    fun stop()
}

interface PeerDiscovery {
    /** Base URLs (`http://host:port`) of other devices of the same household. */
    val peers: StateFlow<List<String>>
    fun start(port: Int, tag: String, serviceName: String)
    fun stop()
}

/**
 * Orchestrates sync while the app is in the foreground: runs the peer server and discovery,
 * syncs on start, on debounced local changes and periodically. Never throws on target failures.
 */
@OptIn(FlowPreview::class)
class SyncManager(
    private val config: SyncConfig,
    private val transport: SyncTransport,
    private val host: PeerHost,
    private val discovery: PeerDiscovery,
    private val changes: Flow<Unit>,
    private val scope: CoroutineScope,
    private val debounceMs: Long = 3_000,
    private val intervalMs: Long = 60_000,
    private val clock: () -> Long = System::currentTimeMillis
) {
    private val _status = MutableStateFlow(SyncStatus())
    val status: StateFlow<SyncStatus> = _status

    private val syncMutex = Mutex()
    private var runJob: Job? = null
    private var currentSettings: SyncSettings = SyncSettings()

    fun onForeground() {
        if (runJob?.isActive == true) return
        runJob = scope.launch {
            config.settings.collectLatest { s ->
                currentSettings = s
                val code = s.householdCode
                if (!s.enabled || code.isNullOrBlank()) {
                    _status.update { it.copy(running = false) }
                    return@collectLatest
                }
                val key = SyncAuth.deriveKey(code)
                try {
                    val port = host.start()
                    discovery.start(port, SyncAuth.peerTag(key), "pantrymon-" + config.deviceId().take(8))
                    _status.update { it.copy(running = true) }
                    val peersJob = launch { discovery.peers.collect { p -> _status.update { it.copy(peersFound = p.size) } } }
                    val changesJob = launch { changes.debounce(debounceMs).collect { runSync() } }
                    try {
                        while (true) {
                            runSync()
                            delay(intervalMs)
                        }
                    } finally {
                        peersJob.cancel(); changesJob.cancel()
                    }
                } finally {
                    discovery.stop()
                    host.stop()
                    _status.update { it.copy(running = false) }
                }
            }
        }
    }

    fun onBackground() {
        runJob?.cancel()
        runJob = null
    }

    /** Runs one sync round now (if sync is enabled). */
    fun syncNow() {
        scope.launch { runSync() }
    }

    private suspend fun runSync() = syncMutex.withLock {
        val s = currentSettings
        val code = s.householdCode
        if (!s.enabled || code.isNullOrBlank()) return@withLock
        val key = SyncAuth.deriveKey(code)
        val errors = mutableListOf<String>()
        var anySuccess = false

        suspend fun target(url: String, isServer: Boolean) {
            var outcome = transport.syncWith(url, key, false)
            if (isServer && outcome is SyncOutcome.Failed && outcome.reason == Reason.UNAUTHORIZED) {
                outcome = transport.syncWith(url, key, true)
            }
            when (outcome) {
                SyncOutcome.Success -> anySuccess = true
                is SyncOutcome.Failed -> errors += "$url: ${outcome.reason}${outcome.detail?.let { " ($it)" } ?: ""}"
            }
        }

        val server = s.serverUrl.trim()
        if (server.isNotEmpty()) target(server, true)
        val others = (s.manualPeers.map { it.trim() }.filter { it.isNotEmpty() } + discovery.peers.value).distinct()
        for (url in others) target(url, false)

        _status.update {
            it.copy(
                lastSyncAtMs = if (anySuccess) clock() else it.lastSyncAtMs,
                lastError = errors.firstOrNull()
            )
        }
    }
}
