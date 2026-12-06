package com.abasing.airslice.data

import com.abasing.airslice.domain.repository.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Per-connected-device folder access control (the 2026 redesign's
 * "Folders • X/Y" pill).
 *
 * Keyed by the client IP (same normalization ConnectedSessionManager uses),
 * so a guest that re-pairs keeps its tailored folder set. A device WITHOUT
 * an entry sees the host's standard share; an entry restricts the device to
 * exactly those folders. The HTTP engine consults this map on every listing,
 * search, view, stream and thumbnail request, so a revoked folder disappears
 * from that device immediately.
 *
 * When the host's global share selection changes, every restricted device is
 * synced: newly shared folders default to enabled (so the X/Y counts never go
 * stale) and revoked folders are pulled back from every device.
 */
@Singleton
class DeviceFolderAccessManager @Inject constructor(
    private val settingsRepository: SettingsRepository
) {

    private val overrides = ConcurrentHashMap<String, Set<String>>()

    private val _deviceFolders = MutableStateFlow<Map<String, Set<String>>>(emptyMap())
    val deviceFolders: StateFlow<Map<String, Set<String>>> = _deviceFolders.asStateFlow()

    /** Previous global share selection, so "newly shared" is distinguishable. */
    private var lastSharedFolders: Set<String>? = null

    init {
        settingsRepository.getSharedFolders().onEach { shared ->
            syncWithSharedFolders(shared)
        }.launchIn(CoroutineScope(Dispatchers.IO + SupervisorJob() + CoroutineExceptionHandler { _, _ -> }))
    }

    fun normalizeIp(ip: String): String = ip.trim().removePrefix("::ffff:")

    /**
     * Folders [ip] may browse: null when the device has no explicit restriction
     * (it simply sees whatever the host shares), non-null = explicit allow list.
     */
    fun allowedFoldersFor(ip: String): Set<String>? = overrides[normalizeIp(ip)]

    fun setAllowedFolders(ip: String, folders: Set<String>) {
        val key = normalizeIp(ip)
        overrides[key] = folders
        _deviceFolders.value = overrides.toMap()
    }

    /** Drops a device entry — used when its session is revoked/disconnected. */
    fun clearFor(ip: String) {
        val key = normalizeIp(ip)
        if (overrides.remove(key) != null) {
            _deviceFolders.value = overrides.toMap()
        }
    }

    private fun syncWithSharedFolders(current: Set<String>) {
        val previous = lastSharedFolders
        lastSharedFolders = current
        if (previous == null) return
        val added = current - previous
        val removed = previous - current
        if (added.isEmpty() && removed.isEmpty()) return

        var changed = false
        for ((ip, allowed) in overrides) {
            val updated = (allowed - removed) + added
            if (updated != allowed) {
                overrides[ip] = updated
                changed = true
            }
        }
        if (changed) _deviceFolders.value = overrides.toMap()
    }
}
