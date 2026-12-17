package com.youramon.pantrymon.sync

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.net.Inet4Address

/**
 * LAN discovery via NSD: advertises `_pantrymon._tcp` with TXT `hh=<household tag>` and
 * collects resolved services whose tag matches. Best-effort; failures only log.
 */
class NsdPeerDiscovery(context: Context) : PeerDiscovery {
    private val appContext = context.applicationContext
    private val nsd = appContext.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val found = HashMap<String, String>()
    private val _peers = MutableStateFlow<List<String>>(emptyList())
    override val peers: StateFlow<List<String>> = _peers

    private var registration: NsdManager.RegistrationListener? = null
    private var discovery: NsdManager.DiscoveryListener? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private var ownName: String = ""
    private var tag: String = ""
    private val resolveQueue = ArrayDeque<NsdServiceInfo>()
    private var resolving = false

    @Synchronized
    override fun start(port: Int, tag: String, serviceName: String) {
        stop()
        this.tag = tag
        ownName = serviceName
        runCatching {
            val wifi = appContext.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            multicastLock = wifi.createMulticastLock("pantrymon-nsd").apply { setReferenceCounted(false); acquire() }
        }
        val info = NsdServiceInfo().apply {
            this.serviceName = serviceName
            this.serviceType = SERVICE_TYPE
            this.port = port
            setAttribute("hh", tag)
        }
        val reg = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(i: NsdServiceInfo) { ownName = i.serviceName }
            override fun onRegistrationFailed(i: NsdServiceInfo, code: Int) { Log.w(TAG, "register failed $code") }
            override fun onServiceUnregistered(i: NsdServiceInfo) {}
            override fun onUnregistrationFailed(i: NsdServiceInfo, code: Int) {}
        }
        registration = reg
        runCatching { nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, reg) }.onFailure { Log.w(TAG, "register", it) }

        val disc = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(t: String) {}
            override fun onServiceFound(s: NsdServiceInfo) {
                if (s.serviceName == ownName) return
                enqueueResolve(s)
            }
            override fun onServiceLost(s: NsdServiceInfo) {
                synchronized(this@NsdPeerDiscovery) { found.remove(s.serviceName); publish() }
            }
            override fun onDiscoveryStopped(t: String) {}
            override fun onStartDiscoveryFailed(t: String, code: Int) { Log.w(TAG, "discovery failed $code") }
            override fun onStopDiscoveryFailed(t: String, code: Int) {}
        }
        discovery = disc
        runCatching { nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, disc) }.onFailure { Log.w(TAG, "discover", it) }
    }

    @Synchronized
    override fun stop() {
        registration?.let { runCatching { nsd.unregisterService(it) } }
        discovery?.let { runCatching { nsd.stopServiceDiscovery(it) } }
        registration = null
        discovery = null
        runCatching { multicastLock?.takeIf { it.isHeld }?.release() }
        multicastLock = null
        resolveQueue.clear()
        resolving = false
        found.clear()
        publish()
    }

    @Synchronized
    private fun enqueueResolve(s: NsdServiceInfo) {
        resolveQueue.addLast(s)
        if (!resolving) resolveNext()
    }

    @Synchronized
    private fun resolveNext() {
        val next = resolveQueue.removeFirstOrNull() ?: run { resolving = false; return }
        resolving = true
        @Suppress("DEPRECATION")
        runCatching {
            nsd.resolveService(next, object : NsdManager.ResolveListener {
                override fun onResolveFailed(i: NsdServiceInfo, code: Int) { done() }
                override fun onServiceResolved(i: NsdServiceInfo) {
                    val peerTag = i.attributes["hh"]?.toString(Charsets.UTF_8)
                    val host = i.host
                    if (peerTag == tag && host != null) {
                        val addr = host.hostAddress?.substringBefore('%')
                        val url = if (host is Inet4Address) "http://$addr:${i.port}" else "http://[$addr]:${i.port}"
                        synchronized(this@NsdPeerDiscovery) { found[i.serviceName] = url; publish() }
                    }
                    done()
                }
                private fun done() = synchronized(this@NsdPeerDiscovery) { resolving = false; resolveNext() }
            })
        }.onFailure { resolving = false }
    }

    private fun publish() {
        _peers.value = found.values.toList()
    }

    companion object {
        private const val TAG = "PantrymonNsd"
        const val SERVICE_TYPE = "_pantrymon._tcp."
    }
}
