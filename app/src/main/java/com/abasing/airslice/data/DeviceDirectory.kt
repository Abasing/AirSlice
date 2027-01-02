package com.abasing.airslice.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** What a per-device audit entry records. */
data class DeviceAuditEvent(
    val kind: String,
    val detail: String,
    val timestampMillis: Long
)

/**
 * One known guest device. Identity is the normalized client IP — the same
 * key every serving path already uses — so directory entries always line up
 * with live sessions, per-device folder access and the blocklist.
 */
data class KnownDevice(
    val ipAddress: String,
    /** Friendly stable alias (a fruit), renameable by the user. */
    val alias: String,
    val deviceAndBrowser: String,
    val firstSeenMillis: Long,
    val lastSeenMillis: Long,
    val userRenamed: Boolean = false
)

/**
 * Audit sink the session manager feeds. An interface so tests can supply a
 * no-op fake without dragging Android storage into the JVM.
 */
interface DeviceAuditSink {
    fun touchDevice(clientIp: String, userAgentSummary: String, aliasSeedUserAgent: String)
    fun recordEvent(clientIp: String, kind: String, detail: String)
}

/**
 * Persistent guest-device directory: remembers every device that ever
 * connected (so past devices can be listed, audited, blocked or renamed
 * after they leave), keeps a bounded per-device audit history, and assigns
 * the friendly fruit alias the UI shows instead of raw IPs. Alias choice is
 * deterministic per (IP, user agent) so the same device keeps its name
 * across restarts; an explicit rename always wins.
 */
@Singleton
class DeviceDirectory @Inject constructor(
    @param:ApplicationContext private val context: Context
) : DeviceAuditSink {
    private val prefs = context.getSharedPreferences("airslice_device_directory", Context.MODE_PRIVATE)
    private val storeExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        android.util.Log.w("DeviceDirectory", "Directory task failed: ${throwable.message}")
    }
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob() + storeExceptionHandler)

    private companion object {
        const val MAX_DEVICES = 32
        const val MAX_EVENTS_PER_DEVICE = 40
        const val KEY_DEVICES = "devices_json"
        const val KEY_EVENTS_PREFIX = "events_"
        val FRUITS = listOf(
            "Apple", "Cherry", "Mango", "Peach", "Kiwi", "Orange", "Blueberry",
            "Papaya", "Melon", "Lemon", "Fig", "Plum", "Apricot", "Guava",
            "Lychee", "Quince", "Persimmon", "Tangerine", "Banana", "Pomelo",
            "Durian", "Carambola", "Longan", "Rambutan"
        )
    }

    private val devices = ConcurrentHashMap<String, KnownDevice>()
    private val events = ConcurrentHashMap<String, MutableList<DeviceAuditEvent>>()

    private val _knownDevices = MutableStateFlow<List<KnownDevice>>(emptyList())
    val knownDevices: StateFlow<List<KnownDevice>> = _knownDevices.asStateFlow()

    init {
        loadFromDisk()
    }

    /** Deterministic fruit alias for a device identity; stable across restarts. */
    fun aliasFor(clientIp: String, userAgent: String): String {
        val normalized = clientIp.trim().removePrefix("::ffff:")
        devices[normalized]?.let { return it.alias }
        val seed = (normalized + "|" + userAgent).fold(0) { acc, c -> acc * 31 + c.code }
        return FRUITS[Math.floorMod(seed, FRUITS.size)]
    }

    /** Explicit rename; wins over the deterministic alias forever. */
    fun renameDevice(clientIp: String, newName: String) {
        val normalized = clientIp.trim().removePrefix("::ffff:")
        val existing = devices[normalized] ?: return
        val trimmed = newName.trim().take(24)
        if (trimmed.isEmpty()) return
        devices[normalized] = existing.copy(alias = trimmed, userRenamed = true)
        persistAsync()
        emit()
    }

    /** Upsert on session activity: refreshes lastSeen and remembers the UA summary. */
    override fun touchDevice(clientIp: String, userAgentSummary: String, aliasSeedUserAgent: String) {
        val normalized = clientIp.trim().removePrefix("::ffff:")
        if (normalized.isBlank() || normalized == "127.0.0.1" || normalized == "::1") return
        val now = System.currentTimeMillis()
        val existing = devices[normalized]
        val alias = if (existing?.userRenamed == true) {
            existing.alias
        } else {
            aliasFor(normalized, aliasSeedUserAgent)
        }
        devices[normalized] = KnownDevice(
            ipAddress = normalized,
            alias = alias,
            deviceAndBrowser = userAgentSummary.ifBlank { existing?.deviceAndBrowser ?: "Web Browser" },
            firstSeenMillis = existing?.firstSeenMillis ?: now,
            lastSeenMillis = now,
            userRenamed = existing?.userRenamed ?: false
        )
        enforceDeviceCap()
        persistAsync()
        emit()
    }

    /** Append one audit event for [clientIp]; bounded per device, persisted. */
    override fun recordEvent(clientIp: String, kind: String, detail: String) {
        val normalized = clientIp.trim().removePrefix("::ffff:")
        if (normalized.isBlank() || normalized == "127.0.0.1" || normalized == "::1") return
        val list = events.getOrPut(normalized) { mutableListOf() }
        synchronized(list) {
            list.add(0, DeviceAuditEvent(kind, detail, System.currentTimeMillis()))
            while (list.size > MAX_EVENTS_PER_DEVICE) list.removeAt(list.size - 1)
        }
        persistEventsAsync(normalized)
    }

    /** Newest-first audit history for one device (may be empty). */
    fun auditFor(clientIp: String): List<DeviceAuditEvent> {
        val normalized = clientIp.trim().removePrefix("::ffff:")
        val list = events[normalized] ?: return emptyList()
        return synchronized(list) { list.toList() }
    }

    /** Every remembered device, newest contact first. */
    fun snapshot(): List<KnownDevice> = _knownDevices.value

    fun forgetDevice(clientIp: String) {
        val normalized = clientIp.trim().removePrefix("::ffff:")
        devices.remove(normalized)
        events.remove(normalized)
        prefs.edit().remove(KEY_EVENTS_PREFIX + normalized).apply()
        persistAsync()
        emit()
    }

    private fun enforceDeviceCap() {
        while (devices.size > MAX_DEVICES) {
            val oldest = devices.values.minByOrNull { it.lastSeenMillis } ?: break
            devices.remove(oldest.ipAddress)
            events.remove(oldest.ipAddress)
            prefs.edit().remove(KEY_EVENTS_PREFIX + oldest.ipAddress).apply()
        }
    }

    private fun emit() {
        _knownDevices.value = devices.values.sortedByDescending { it.lastSeenMillis }
    }

    private fun persistAsync() {
        scope.launch {
            try {
                val arr = JSONArray()
                devices.values.forEach { d ->
                    arr.put(
                        JSONObject()
                            .put("ip", d.ipAddress)
                            .put("alias", d.alias)
                            .put("ua", d.deviceAndBrowser)
                            .put("first", d.firstSeenMillis)
                            .put("last", d.lastSeenMillis)
                            .put("renamed", d.userRenamed)
                    )
                }
                prefs.edit().putString(KEY_DEVICES, arr.toString()).apply()
            } catch (_: Exception) {
                // Persistence is best-effort; the in-memory directory keeps working
            }
        }
    }

    private fun persistEventsAsync(clientIp: String) {
        scope.launch {
            try {
                val list = events[clientIp] ?: return@launch
                val arr = JSONArray()
                synchronized(list) {
                    list.forEach { e ->
                        arr.put(
                            JSONObject()
                                .put("k", e.kind)
                                .put("d", e.detail)
                                .put("t", e.timestampMillis)
                        )
                    }
                }
                prefs.edit().putString(KEY_EVENTS_PREFIX + clientIp, arr.toString()).apply()
            } catch (_: Exception) {
                // Best-effort
            }
        }
    }

    private fun loadFromDisk() {
        try {
            val raw = prefs.getString(KEY_DEVICES, null) ?: return
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val device = KnownDevice(
                    ipAddress = o.optString("ip"),
                    alias = o.optString("alias"),
                    deviceAndBrowser = o.optString("ua"),
                    firstSeenMillis = o.optLong("first"),
                    lastSeenMillis = o.optLong("last"),
                    userRenamed = o.optBoolean("renamed", false)
                )
                if (device.ipAddress.isNotBlank()) devices[device.ipAddress] = device
            }
            for ((key, value) in prefs.all) {
                if (!key.startsWith(KEY_EVENTS_PREFIX) || value !is String) continue
                val ip = key.removePrefix(KEY_EVENTS_PREFIX)
                val arr2 = JSONArray(value)
                val list = mutableListOf<DeviceAuditEvent>()
                for (i in 0 until arr2.length()) {
                    val o = arr2.getJSONObject(i)
                    list.add(DeviceAuditEvent(o.optString("k"), o.optString("d"), o.optLong("t")))
                }
                events[ip] = list
            }
            emit()
        } catch (_: Exception) {
            // Corrupt or empty store — start fresh
        }
    }
}
