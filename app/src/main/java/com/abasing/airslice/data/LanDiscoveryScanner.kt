package com.abasing.airslice.data

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.SocketTimeoutException
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Guest-side peer scanner: the listening counterpart of [DiscoveryBroadcaster].
 * While the "Watch another device" page is open it keeps a live, deduplicated
 * list of every AirSlice host announcing on the LAN, so guests never have to
 * type an address by hand.
 *
 * Two complementary channels, exactly mirroring the announcer:
 *  - UDP: listens on 51234 for the periodic JSON announces (multicast group
 *    224.0.0.167 plus a subnet-broadcast copy) and, for instant results, sends
 *    {"type":"probe"} datagrams every couple of seconds — the broadcaster
 *    answers those with a unicast announce immediately.
 *  - NSD: browses "_airslice._tcp." as a fallback channel for APs that filter
 *    multicast and broadcast UDP traffic.
 *
 * Reliability rules:
 *  - A Wi-Fi MulticastLock is held while scanning; without it many chipsets
 *    silently drop multicast/broadcast frames and the list looks empty.
 *  - Hosts are deduplicated by their stable device id, and a phone that is
 *    both host and guest filters its own announces using the same persisted
 *    device id the broadcaster writes.
 *  - UDP entries expire when announces stop arriving (host stopped or left);
 *    NSD entries are event-driven and drop on onServiceLost.
 *
 * Everything fails silently by design — discovery is a convenience layer and
 * must never crash or distract the guest UI it feeds.
 */
class LanDiscoveryScanner(private val context: Context) {

    data class DiscoveredHost(
        val id: String,
        val name: String,
        val host: String,
        val port: Int,
        val lastSeenMillis: Long,
        /** The announce carries the host's PIN requirement so the guest list can
         *  show a lock icon before connecting. Legacy announcers report false. */
        val requiresPin: Boolean = false
    )

    companion object {
        private const val TAG = "LanDiscoveryScanner"

        private const val UDP_PORT = 51234
        private const val MULTICAST_GROUP = "224.0.0.167"
        private const val BROADCAST_ADDRESS = "255.255.255.255"
        private const val PROBE_INTERVAL_MS = 2_000L
        private const val STALE_AFTER_MS = 12_000L
        private const val RECEIVE_PACING_MS = 400
        private const val MAX_PACKET_BYTES = 4096

        private const val MDNS_SERVICE_TYPE = "_airslice._tcp."

        private const val PREFS_NAME = "airslice_discovery"
        private const val PREF_DEVICE_ID = "device_id"
    }

    private val peers = MutableStateFlow<List<DiscoveredHost>>(emptyList())

    /** Live deduplicated peer list, most recently seen first. */
    val peersFlow: StateFlow<List<DiscoveredHost>> = peers.asStateFlow()

    private val running = AtomicBoolean(false)

    // id -> host, fed by UDP announces; pruned by wall clock
    private val udpPeers = LinkedHashMap<String, DiscoveredHost>()

    // NSD service name -> host, purely event driven
    private val nsdPeers = LinkedHashMap<String, DiscoveredHost>()

    private var listenThread: Thread? = null
    private var socket: MulticastSocket? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private var nsdManager: NsdManager? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null

    // Random per-scan identity: the broadcaster ignores probe ids equal to its
    // own device id, and this one never collides with a host's install id.
    private val scanId: String = UUID.randomUUID().toString()

    // This device's own broadcaster id, so a phone hosting a stream never
    // discovers itself. Read from the same prefs the broadcaster persists.
    private val selfDeviceId: String? by lazy {
        try {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(PREF_DEVICE_ID, null)
        } catch (_: Exception) {
            null
        }
    }

    @Synchronized
    fun start() {
        if (running.get()) return
        running.set(true)
        udpPeers.clear()
        nsdPeers.clear()
        publishPeers()

        acquireMulticastLock()
        startUdpListener()
        startNsdDiscovery()
    }

    @Synchronized
    fun stop() {
        if (!running.get()) return
        running.set(false)

        listenThread?.interrupt()
        listenThread = null

        try {
            socket?.close()
        } catch (_: Exception) {
            // May already be closed by the dying listener thread
        }
        socket = null

        try {
            multicastLock?.release()
        } catch (_: Exception) {
            // Already released or not held on this build
        }
        multicastLock = null

        val manager = nsdManager
        val listener = discoveryListener
        nsdManager = null
        discoveryListener = null
        if (manager != null && listener != null) {
            try {
                manager.stopServiceDiscovery(listener)
            } catch (e: Exception) {
                Log.w(TAG, "NSD stopDiscovery failed: ${e.message}")
            }
        }

        udpPeers.clear()
        nsdPeers.clear()
        publishPeers()
    }

    private fun acquireMulticastLock() {
        try {
            val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                ?: return
            val lock = wifi.createMulticastLock("AirSliceGuestDiscovery")
            lock.setReferenceCounted(false)
            lock.acquire()
            multicastLock = lock
        } catch (e: Exception) {
            // Missing CHANGE_WIFI_MULTICAST_STATE or no Wi-Fi service: announce
            // listening degrades but NSD and unicast probe replies still work
            Log.w(TAG, "MulticastLock unavailable: ${e.message}")
        }
    }

    private fun startUdpListener() {
        val thread = Thread {
            var localSocket: MulticastSocket? = null
            try {
                val created = MulticastSocket(null)
                created.reuseAddress = true
                try {
                    // Prefer the well-known announce port; a host+guest phone or
                    // another listener may already hold it — fall back to an
                    // ephemeral port that still sends probes and receives their
                    // unicast replies.
                    created.bind(InetSocketAddress(UDP_PORT))
                } catch (_: Exception) {
                    created.bind(InetSocketAddress(0))
                }
                created.soTimeout = RECEIVE_PACING_MS
                localSocket = created
                socket = created

                val group = InetAddress.getByName(MULTICAST_GROUP)
                try {
                    created.joinGroup(group)
                } catch (_: Exception) {
                    // Some APs reject multicast joins; broadcast announces and
                    // unicast probe replies still arrive
                }

                Log.i(TAG, "Guest discovery listening (local port ${created.localPort})")

                var lastProbeSent = 0L
                while (running.get() && !created.isClosed) {
                    val now = System.currentTimeMillis()
                    if (now - lastProbeSent >= PROBE_INTERVAL_MS) {
                        sendProbe(created, group)
                        lastProbeSent = now
                    }

                    val buffer = ByteArray(MAX_PACKET_BYTES)
                    val packet = DatagramPacket(buffer, buffer.size)
                    try {
                        created.receive(packet)
                        handleDatagram(packet)
                    } catch (_: SocketTimeoutException) {
                        // Quiet window — loop back around
                    }

                    pruneStalePeers()
                }
            } catch (e: Exception) {
                // Expected when stop() closes the socket under a blocked receive
                if (running.get()) {
                    Log.w(TAG, "Guest discovery listener aborted: ${e.message}")
                }
            } finally {
                try {
                    localSocket?.close()
                } catch (_: Exception) {
                    // Nothing left to clean up
                }
                Log.i(TAG, "Guest discovery listener stopped")
            }
        }
        thread.name = "AirSliceGuestDiscovery"
        thread.isDaemon = true
        thread.start()
        listenThread = thread
    }

    private fun sendProbe(sock: MulticastSocket, group: InetAddress) {
        try {
            val payload = JSONObject()
                .put("type", "probe")
                .put("id", scanId)
                .toString()
                .toByteArray(Charsets.UTF_8)
            sock.send(DatagramPacket(payload, payload.size, group, UDP_PORT))
            sock.send(
                DatagramPacket(payload, payload.size, InetAddress.getByName(BROADCAST_ADDRESS), UDP_PORT)
            )
        } catch (_: Exception) {
            // AP may block multicast/broadcast sends; periodic announces from
            // hosts are still heard on the listen path
        }
    }

    private fun handleDatagram(packet: DatagramPacket) {
        try {
            val payload = String(packet.data, packet.offset, packet.length, Charsets.UTF_8)
            val json = JSONObject(payload)
            if (json.optString("type") != "announce") return

            val id = json.optString("id")
            if (id.isEmpty()) return
            if (id == selfDeviceId) return // never list ourselves

            val senderAddress = packet.address?.hostAddress ?: return
            val port = json.optInt("port", 0)
            if (port <= 0) return

            val name = json.optString("name").ifBlank { senderAddress }

            synchronized(udpPeers) {
                udpPeers[id] = DiscoveredHost(
                    id = id,
                    name = name,
                    host = senderAddress,
                    port = port,
                    lastSeenMillis = System.currentTimeMillis(),
                    requiresPin = json.optBoolean("pin", false)
                )
            }
            publishPeers()
        } catch (_: Exception) {
            // Malformed datagram from a foreign sender — ignore
        }
    }

    private fun pruneStalePeers() {
        val now = System.currentTimeMillis()
        var changed = false
        synchronized(udpPeers) {
            val iterator = udpPeers.entries.iterator()
            while (iterator.hasNext()) {
                if (now - iterator.next().value.lastSeenMillis > STALE_AFTER_MS) {
                    iterator.remove()
                    changed = true
                }
            }
        }
        if (changed) publishPeers()
    }

    // ---------------- NSD fallback channel ----------------

    private fun startNsdDiscovery() {
        try {
            val manager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
            if (manager == null) {
                Log.w(TAG, "NsdManager unavailable; NSD discovery skipped")
                return
            }
            nsdManager = manager

            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(serviceType: String) {
                    Log.i(TAG, "NSD discovery started for $serviceType")
                }

                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                    Log.w(TAG, "NSD startDiscovery failed: $errorCode")
                    discoveryListener = null
                }

                override fun onDiscoveryStopped(serviceType: String) {
                    // Scanner is shutting down
                }

                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                    Log.w(TAG, "NSD stopDiscovery failed: $errorCode")
                }

                override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                    if (!running.get()) return
                    resolveNext(manager, serviceInfo)
                }

                override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                    synchronized(nsdPeers) {
                        nsdPeers.remove(serviceInfo.serviceName)
                    }
                    publishPeers()
                }
            }
            discoveryListener = listener

            // The legacy 3-arg discoverServices is deprecated on newer APIs but
            // still present and functional in every SDK level this app runs on;
            // the executor overloads on SDK 37 take DiscoveryRequest/Network
            // objects that older devices cannot build.
            @Suppress("DEPRECATION")
            manager.discoverServices(MDNS_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (e: Exception) {
            Log.w(TAG, "NSD discovery error: ${e.message}")
            nsdManager = null
            discoveryListener = null
        }
    }

    /** NSD resolves one service at a time; each resolution chains the next. */
    private fun resolveNext(manager: NsdManager, serviceInfo: NsdServiceInfo) {
        val resolveListener = object : NsdManager.ResolveListener {
            override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                // Leave this one unresolved; the next announce cycle re-fires onServiceFound
            }

            override fun onServiceResolved(info: NsdServiceInfo) {
                if (!running.get()) return
                applyResolvedService(info)
                // Continue the queue: any further finds arrive as new callbacks
            }
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                manager.resolveService(serviceInfo, context.mainExecutor, resolveListener)
            } else {
                @Suppress("DEPRECATION")
                manager.resolveService(serviceInfo, resolveListener)
            }
        } catch (e: Exception) {
            Log.w(TAG, "NSD resolve error: ${e.message}")
        }
    }

    private fun applyResolvedService(info: NsdServiceInfo) {
        val port = info.port
        if (port <= 0) return
        val address = try {
            @Suppress("DEPRECATION")
            info.host?.hostAddress
        } catch (_: Exception) {
            null
        } ?: return

        synchronized(nsdPeers) {
            nsdPeers[info.serviceName] = DiscoveredHost(
                id = "nsd:${info.serviceName}",
                name = info.serviceName,
                host = address,
                port = port,
                lastSeenMillis = System.currentTimeMillis()
            )
        }
        publishPeers()
    }

    // ---------------- Publication ----------------

    private fun publishPeers() {
        val combined = LinkedHashMap<String, DiscoveredHost>()
        synchronized(udpPeers) {
            for (host in udpPeers.values) {
                combined[host.id] = host
            }
        }
        synchronized(nsdPeers) {
            for (host in nsdPeers.values) {
                // A host already seen over UDP stays under its UDP identity —
                // NSD only adds endpoints the UDP channel could not reach
                val duplicate = combined.values.any { it.host == host.host && it.port == host.port }
                if (!duplicate) combined[host.id] = host
            }
        }
        peers.value = combined.values.sortedWith(
            compareByDescending<DiscoveredHost> { it.lastSeenMillis }.thenBy { it.name }
        )
    }
}
