package com.abasing.airslice.data

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.SocketTimeoutException
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * LAN discovery announcer (LocalSend-style) so desktop peers and other phones find
 * a running AirSlice server without manual URL entry.
 *
 * Two complementary channels run while the HTTP server is up:
 *  - UDP: a daemon thread multicasts a JSON announce to 224.0.0.167:51234 every 3 s
 *    (plus a subnet-broadcast copy for listeners that never join the group), and
 *    answers unicast {"type":"probe"} datagrams with the same announce.
 *  - mDNS: an NsdManager registration of "_airslice._tcp." for zeroconf browsers.
 *
 * Everything fails silently by design — discovery is a convenience layer and must
 * never disturb the file server it advertises.
 */
@Singleton
class DiscoveryBroadcaster @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val securityManager: SecurityManager,
    private val liveCameraManager: com.abasing.airslice.data.camera.LiveCameraManager
) {

    companion object {
        private const val TAG = "DiscoveryBroadcaster"

        private const val PREFS_NAME = "airslice_discovery"
        private const val PREF_DEVICE_ID = "device_id"

        private const val UDP_PORT = 51234
        private const val MULTICAST_GROUP = "224.0.0.167"
        private const val BROADCAST_ADDRESS = "255.255.255.255"
        private const val ANNOUNCE_INTERVAL_MS = 3_000L
        private const val RECEIVE_PACING_MS = 500
        private const val MAX_PACKET_BYTES = 4096

        private const val MDNS_SERVICE_TYPE = "_airslice._tcp."
        private const val MAX_SERVICE_NAME_CHARS = 20
    }

    // Stable per-install identity so peers can deduplicate announces across restarts
    private val deviceId: String by lazy {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.getString(PREF_DEVICE_ID, null) ?: UUID.randomUUID().toString().also { generated ->
            prefs.edit().putString(PREF_DEVICE_ID, generated).apply()
        }
    }

    private val running = AtomicBoolean(false)

    // The share name guests see. Defaults to the phone model; the Settings
    // "Name" field overrides it and pushes updates live through rename().
    @Volatile
    private var displayName: String = Build.MODEL

    @Volatile
    private var announcePort: Int = 0

    private var announceThread: Thread? = null
    private var socket: MulticastSocket? = null
    private var nsdManager: NsdManager? = null
    private var registrationListener: NsdManager.RegistrationListener? = null

    /** Starts UDP announcing and mDNS registration for the HTTP server bound at [port].
     *  Re-starts automatically when [port] or [name] differ from what is on air. */
    @Synchronized
    fun start(port: Int, name: String = Build.MODEL) {
        if (running.get() && socket != null && port == announcePort && name == displayName) {
            // Already announcing exactly this endpoint
            return
        }

        stop()
        running.set(true)
        announcePort = port
        displayName = name

        startUdpAnnouncer(port)
        registerNsdService(port)
    }

    /** Updates the announced share name; takes effect on the next UDP tick, and
     *  re-registers mDNS immediately when the announcer is live. */
    @Synchronized
    fun rename(name: String) {
        if (name == displayName) return
        displayName = name
        if (running.get() && socket != null && announcePort != 0) {
            stop()
            running.set(true)
            startUdpAnnouncer(announcePort)
            registerNsdService(announcePort)
        }
    }

    /** Fully stops the announcer thread, closes the UDP socket and unregisters mDNS. */
    @Synchronized
    fun stop() {
        if (!running.get() && socket == null && registrationListener == null) {
            return
        }

        running.set(false)

        // Interrupt first, then close: closing makes any blocked receive throw immediately
        announceThread?.interrupt()
        announceThread = null

        try {
            socket?.close()
        } catch (_: Exception) {
            // Socket may already be closed by a dying thread
        }
        socket = null

        val manager = nsdManager
        val listener = registrationListener
        nsdManager = null
        registrationListener = null
        if (manager != null && listener != null) {
            try {
                manager.unregisterService(listener)
            } catch (e: Exception) {
                Log.w(TAG, "mDNS unregister failed: ${e.message}")
            }
        }
    }

    private fun startUdpAnnouncer(port: Int) {
        val thread = Thread {
            var localSocket: MulticastSocket? = null
            try {
                // SO_REUSEADDR must be set before binding so coexisting listeners can share the port
                val created = MulticastSocket(null)
                created.reuseAddress = true
                created.bind(InetSocketAddress(UDP_PORT))
                created.soTimeout = RECEIVE_PACING_MS
                localSocket = created
                socket = created

                val group = InetAddress.getByName(MULTICAST_GROUP)
                try {
                    created.joinGroup(group)
                } catch (_: Exception) {
                    // Some APs reject multicast joins; the broadcast copy below still reaches peers
                }

                Log.i(TAG, "LAN discovery announcer listening on UDP $UDP_PORT for port $port")

                var nextAnnounceAt = 0L
                while (running.get() && !created.isClosed) {
                    val now = System.currentTimeMillis()
                    if (now >= nextAnnounceAt) {
                        sendAnnounce(created, group, port)
                        nextAnnounceAt = now + ANNOUNCE_INTERVAL_MS
                    }

                    // Drain probe datagrams between announces; soTimeout paces this loop
                    val buffer = ByteArray(MAX_PACKET_BYTES)
                    val packet = DatagramPacket(buffer, buffer.size)
                    try {
                        created.receive(packet)
                        handleIncomingDatagram(created, packet, port)
                    } catch (_: SocketTimeoutException) {
                        // No probe during this window — just loop back around
                    }
                }
            } catch (e: Exception) {
                // Expected when stop() closes the socket under a blocked receive; anything
                // else while still running means discovery silently degraded
                if (running.get()) {
                    Log.w(TAG, "Discovery announcer aborted: ${e.message}")
                }
            } finally {
                try {
                    localSocket?.close()
                } catch (_: Exception) {
                    // Nothing left to clean up
                }
                Log.i(TAG, "LAN discovery announcer stopped")
            }
        }
        thread.name = "AirSliceDiscovery"
        thread.isDaemon = true
        thread.start()
        announceThread = thread
    }

    private fun sendAnnounce(sock: MulticastSocket, group: InetAddress, port: Int) {
        try {
            val payload = buildAnnounceJson(port).toByteArray(Charsets.UTF_8)
            sock.send(DatagramPacket(payload, payload.size, group, UDP_PORT))
            sock.send(
                DatagramPacket(payload, payload.size, InetAddress.getByName(BROADCAST_ADDRESS), UDP_PORT)
            )
        } catch (_: Exception) {
            // Broadcast/multicast can be blocked by the AP; retry on the next tick
        }
    }

    private fun handleIncomingDatagram(sock: MulticastSocket, packet: DatagramPacket, port: Int) {
        try {
            val payload = String(packet.data, packet.offset, packet.length, Charsets.UTF_8)
            val json = JSONObject(payload)
            if (json.optString("type") != "probe") return
            // Never answer our own announce looped back to us
            if (json.optString("id") == deviceId) return

            val reply = buildAnnounceJson(port).toByteArray(Charsets.UTF_8)
            sock.send(DatagramPacket(reply, reply.size, packet.address, packet.port))
        } catch (_: Exception) {
            // Malformed datagram from a foreign sender — ignore
        }
    }

    private fun buildAnnounceJson(port: Int): String {
        return JSONObject().apply {
            put("type", "announce")
            put("id", deviceId)
            put("name", displayName)
            put("port", port)
            put("platform", "android")
            // Guests show a lock icon on PIN-protected hosts before connecting
            put("pin", securityManager.requirePinAuth)
            // Live Camera availability rides the same announce so desktop
            // peers can surface the camera without connecting first. The
            // field is absent when the feature is off (older peers ignore it).
            if (liveCameraManager.isRunning) {
                put("camera", JSONObject().apply {
                    put("active", true)
                    put("port", liveCameraManager.state.value.port ?: 0)
                })
            }
        }.toString()
    }

    private fun registerNsdService(serverPort: Int) {
        try {
            val manager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
            if (manager == null) {
                Log.w(TAG, "NsdManager unavailable; mDNS registration skipped")
                return
            }
            nsdManager = manager

            val serviceInfo = NsdServiceInfo().apply {
                // Instance names are length-sensitive on some resolvers; keep it short
                serviceName = displayName.take(MAX_SERVICE_NAME_CHARS)
                serviceType = MDNS_SERVICE_TYPE
                port = serverPort
            }

            val listener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                    Log.i(TAG, "mDNS service registered: ${serviceInfo.serviceName}")
                }

                override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    Log.w(TAG, "mDNS registration failed: $errorCode")
                }

                override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {
                    Log.i(TAG, "mDNS service unregistered")
                }

                override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    Log.w(TAG, "mDNS unregistration failed: $errorCode")
                }
            }
            registrationListener = listener
            manager.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (e: Exception) {
            Log.w(TAG, "mDNS registration error: ${e.message}")
            registrationListener = null
            nsdManager = null
        }
    }
}
