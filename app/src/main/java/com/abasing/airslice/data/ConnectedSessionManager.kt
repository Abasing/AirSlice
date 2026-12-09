package com.abasing.airslice.data

import com.abasing.airslice.domain.model.ActivityLogEntry
import com.abasing.airslice.domain.model.ActivityLogKind
import com.abasing.airslice.domain.model.ClientActivity
import com.abasing.airslice.domain.model.ClientActivityType
import com.abasing.airslice.domain.model.ConnectedClient
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ConnectedSessionManager @Inject constructor(
    private val deviceDirectory: DeviceAuditSink
) {
    private val sessionsMap = ConcurrentHashMap<String, ConnectedClient>()
    private val activityJobs = ConcurrentHashMap<String, Job>()
    // SupervisorJob + handler: the 4s session ticker and per-client activity
    // jobs are siblings — one malformed session update must not cancel the
    // ticker (which froze the connected-devices list) nor crash the app.
    private val sessionExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        android.util.Log.w("ConnectedSessionManager", "Session task failed: ${throwable.message}")
    }
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob() + sessionExceptionHandler)

    private companion object {
        const val MAX_ACTIVITY_LOG_ENTRIES = 24
        /** A guest counts toward the concurrency limit while it made a request
         *  inside this window; silence past it frees the slot naturally. */
        const val GUEST_ACTIVE_WINDOW_MS = 30_000L
    }

    /** Server-enforced concurrent-guest cap (Settings, clamped 1..4, default 2). */
    @Volatile
    private var maxConcurrentGuests: Int = 2

    fun setMaxConcurrentGuests(limit: Int) {
        maxConcurrentGuests = limit.coerceIn(1, 4)
    }

    /** Distinct devices with session activity inside the recency window. */
    fun activeGuestCount(): Int {
        val now = System.currentTimeMillis()
        return sessionsMap.values.count { now - it.lastActiveMillis <= GUEST_ACTIVE_WINDOW_MS }
    }

    /** Can [clientIp] open a guest session? A device whose own session is
     *  already registered never blocks itself — only NEW devices are gated. */
    fun canAcceptNewGuest(clientIp: String): Boolean {
        if (sessionsMap.containsKey(normalizeIp(clientIp))) return true
        return activeGuestCount() < maxConcurrentGuests
    }

    private val _connectedClients = MutableStateFlow<List<ConnectedClient>>(emptyList())
    val connectedClients: StateFlow<List<ConnectedClient>> = _connectedClients.asStateFlow()

    /** Recent activity feed (connect / disconnect / media events), newest first.
     *  In-memory and capped — the host home screen renders it with a Clear action. */
    private val _activityLog = MutableStateFlow<List<ActivityLogEntry>>(emptyList())
    val activityLog: StateFlow<List<ActivityLogEntry>> = _activityLog.asStateFlow()

    fun clearActivityLog() {
        _activityLog.value = emptyList()
    }

    private fun appendActivity(
        kind: ActivityLogKind,
        clientIp: String,
        deviceAndBrowser: String,
        targetFileName: String? = null
    ) {
        val entry = ActivityLogEntry(
            deviceAndBrowser = deviceAndBrowser,
            clientIp = clientIp,
            kind = kind,
            targetFileName = targetFileName,
            timestampMillis = System.currentTimeMillis()
        )
        _activityLog.value = (listOf(entry) + _activityLog.value).take(MAX_ACTIVITY_LOG_ENTRIES)
    }

    fun registerSession(token: String, clientIp: String, userAgent: String) {
        val normalizedIp = normalizeIp(clientIp)
        val summary = parseUserAgentSummary(userAgent)
        val now = System.currentTimeMillis()

        val existing = sessionsMap[normalizedIp]
        // Emit-dedupe: heartbeats, thumbnails and streams re-register the SAME
        // client every few seconds. Activity-only changes are written to the map
        // SILENTLY — the connected list re-renders on its own one-second ticker,
        // so emitting here recomposed the host UI on every single request and
        // made the device list look like connection churn.
        if (existing != null &&
            existing.sessionId == token &&
            existing.deviceAndBrowser == summary
        ) {
            if (now - existing.lastActiveMillis > 500L) {
                sessionsMap[normalizedIp] = existing.copy(lastActiveMillis = now)
                deviceDirectory.touchDevice(normalizedIp, summary, userAgent)
            }
            return
        }
        val updatedClient = if (existing == null) {
            ConnectedClient(
                sessionId = token,
                ipAddress = normalizedIp,
                deviceAndBrowser = summary,
                connectedAtMillis = now,
                lastActiveMillis = now
            )
        } else {
            existing.copy(
                sessionId = token,
                deviceAndBrowser = summary,
                lastActiveMillis = now
            )
        }
        sessionsMap[normalizedIp] = updatedClient
        if (existing == null) {
            appendActivity(ActivityLogKind.CONNECTED, normalizedIp, summary)
            deviceDirectory.touchDevice(normalizedIp, summary, userAgent)
            deviceDirectory.recordEvent(normalizedIp, "CONNECTED", summary)
        }
        emitStateFlow()
    }

    fun isSessionValid(token: String, clientIp: String): Boolean {
        val normalizedIp = normalizeIp(clientIp)
        val client = sessionsMap[normalizedIp] ?: return false
        // The cookie token must belong to the session registered for this IP —
        // a stale token after a handover must not ride on another device's entry.
        if (client.sessionId != token) return false
        // Activity refresh stays silent: a StateFlow emission per request made
        // the host UI churn while guests simply browsed.
        if (System.currentTimeMillis() - client.lastActiveMillis > 500L) {
            sessionsMap[normalizedIp] = client.copy(lastActiveMillis = System.currentTimeMillis())
        }
        return true
    }

    fun updateClientActivity(clientIp: String, type: ClientActivityType, fileName: String? = null) {
        val normalizedIp = normalizeIp(clientIp)
        val client = sessionsMap[normalizedIp] ?: return
        val now = System.currentTimeMillis()

        // Priority Shield: Do not overwrite active media ops with low-priority browsing
        val currentType = client.currentActivity.type
        if ((type == ClientActivityType.BROWSING || type == ClientActivityType.IDLE) &&
            (currentType == ClientActivityType.STREAMING_VIDEO ||
             currentType == ClientActivityType.DOWNLOADING ||
             currentType == ClientActivityType.UPLOADING)) {
            val touched = client.copy(lastActiveMillis = now)
            sessionsMap[normalizedIp] = touched
            emitStateFlow()
            return
        }

        // Cancel previous pending idle reset job for this client
        activityJobs[normalizedIp]?.cancel()

        val newActivity = ClientActivity(
            type = type,
            targetFileName = fileName,
            updatedAtMillis = now
        )
        val updatedClient = client.copy(
            lastActiveMillis = now,
            rawActivity = newActivity
        )
        sessionsMap[normalizedIp] = updatedClient
        when (type) {
            ClientActivityType.STREAMING_VIDEO -> appendActivity(
                ActivityLogKind.STREAMING_VIDEO, normalizedIp, client.deviceAndBrowser, fileName
            )
            ClientActivityType.DOWNLOADING -> appendActivity(
                ActivityLogKind.DOWNLOADING, normalizedIp, client.deviceAndBrowser, fileName
            )
            ClientActivityType.UPLOADING -> appendActivity(
                ActivityLogKind.UPLOADING, normalizedIp, client.deviceAndBrowser, fileName
            )
            ClientActivityType.VIEWING_MEDIA -> appendActivity(
                ActivityLogKind.VIEWING_MEDIA, normalizedIp, client.deviceAndBrowser, fileName
            )
            else -> Unit
        }
        // Per-device audit trail: the same media events land in the device's
        // own history (persisted), so the audit sheet survives restarts.
        when (type) {
            ClientActivityType.STREAMING_VIDEO -> deviceDirectory.recordEvent(
                normalizedIp, "STREAMED", fileName ?: "video"
            )
            ClientActivityType.DOWNLOADING -> deviceDirectory.recordEvent(
                normalizedIp, "DOWNLOADED", fileName ?: "file"
            )
            ClientActivityType.UPLOADING -> deviceDirectory.recordEvent(
                normalizedIp, "UPLOADED", fileName ?: "file"
            )
            ClientActivityType.VIEWING_MEDIA -> deviceDirectory.recordEvent(
                normalizedIp, "VIEWED", fileName ?: "media"
            )
            else -> Unit
        }
        emitStateFlow()

        // Schedule automatic 4-second hold timer before returning to IDLE
        if (type != ClientActivityType.IDLE) {
            activityJobs[normalizedIp] = scope.launch {
                delay(4000L)
                clearClientActivity(normalizedIp)
            }
        }
    }

    fun clearClientActivity(clientIp: String) {
        val normalizedIp = normalizeIp(clientIp)
        val client = sessionsMap[normalizedIp] ?: return
        if (client.currentActivity.type == ClientActivityType.IDLE) return

        activityJobs[normalizedIp]?.cancel()
        val now = System.currentTimeMillis()
        val updatedClient = client.copy(
            lastActiveMillis = now,
            rawActivity = ClientActivity(type = ClientActivityType.IDLE, updatedAtMillis = now)
        )
        sessionsMap[normalizedIp] = updatedClient
        emitStateFlow()
    }

    fun revokeSession(sessionId: String) {
        val entry = sessionsMap.entries.firstOrNull { it.value.sessionId == sessionId || it.key == sessionId }
        if (entry != null) {
            activityJobs[entry.key]?.cancel()
            activityJobs.remove(entry.key)
            appendActivity(
                ActivityLogKind.DISCONNECTED,
                entry.key,
                entry.value.deviceAndBrowser
            )
            deviceDirectory.recordEvent(entry.key, "DISCONNECTED", entry.value.deviceAndBrowser)
            sessionsMap.remove(entry.key)
            emitStateFlow()
        }
    }

    /** Kick a guest by address — the Block action revokes the live session of
     *  a blocked IP so the guest drops the moment they are blacklisted. */
    fun revokeSessionForIp(clientIp: String) {
        val normalizedIp = normalizeIp(clientIp)
        val client = sessionsMap[normalizedIp] ?: return
        activityJobs[normalizedIp]?.cancel()
        activityJobs.remove(normalizedIp)
        appendActivity(ActivityLogKind.DISCONNECTED, normalizedIp, client.deviceAndBrowser)
        deviceDirectory.recordEvent(normalizedIp, "DISCONNECTED", client.deviceAndBrowser)
        sessionsMap.remove(normalizedIp)
        emitStateFlow()
    }

    fun clearAllSessions() {
        activityJobs.values.forEach { it.cancel() }
        activityJobs.clear()
        sessionsMap.values.forEach { client ->
            appendActivity(ActivityLogKind.DISCONNECTED, client.ipAddress, client.deviceAndBrowser)
        }
        sessionsMap.clear()
        emitStateFlow()
    }

    private fun emitStateFlow() {
        _connectedClients.value = sessionsMap.values.sortedByDescending { it.lastActiveMillis }
    }

    private fun normalizeIp(ip: String): String {
        return ip.trim().removePrefix("::ffff:")
    }

    private fun parseUserAgentSummary(ua: String): String {
        if (ua.isBlank()) return "Web Browser"
        val lower = ua.lowercase()

        val browser = when {
            lower.contains("edg") -> "Edge"
            lower.contains("chrome") -> "Chrome"
            lower.contains("firefox") -> "Firefox"
            lower.contains("safari") -> "Safari"
            lower.contains("opera") || lower.contains("opr") -> "Opera"
            else -> "Browser"
        }

        val os = when {
            lower.contains("windows") -> "Windows"
            lower.contains("macintosh") || lower.contains("mac os") -> "Mac"
            lower.contains("android") -> "Android"
            lower.contains("iphone") || lower.contains("ipad") -> "iOS"
            lower.contains("linux") -> "Linux"
            else -> "Device"
        }

        return "$browser • $os"
    }
}
