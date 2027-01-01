package com.abasing.airslice.data.repository

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.abasing.airslice.data.LocalServerEngine
import com.abasing.airslice.data.SecurityManager
import com.abasing.airslice.domain.model.ServerStatus
import com.abasing.airslice.domain.repository.ServerRepository
import com.abasing.airslice.domain.repository.SettingsRepository
import com.abasing.airslice.service.ServerForegroundService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ServerRepositoryImpl @Inject constructor(
    private val localServerEngine: LocalServerEngine,
    private val securityManager: SecurityManager,
    private val settingsRepository: SettingsRepository
) : ServerRepository {

    override val serverStatus: StateFlow<ServerStatus>
        get() = localServerEngine.serverStatus

    override val activePort: StateFlow<Int?>
        get() = localServerEngine.activePort

    override val serverStartTimeMillis: Long
        get() = localServerEngine.serverStartTimeMillis

    override val currentPin: String
        get() = securityManager.currentPin

    override val sessionToken: String
        get() = securityManager.sessionToken

    override fun startServer(context: Context) {
        // The user-configured port must reach the service: without EXTRA_PORT the
        // service silently fell back to the build default, so a port set in
        // Settings never applied and the displayed URL disagreed with the
        // listener that actually bound.
        CoroutineScope(Dispatchers.IO).launch {
            val port = try { settingsRepository.getServerPort().first() } catch (_: Exception) { 8080 }
            val intent = Intent(context, ServerForegroundService::class.java).apply {
                action = ServerForegroundService.ACTION_START_SERVER
                putExtra(ServerForegroundService.EXTRA_PORT, port)
            }
            // Android 15/16 tighten background-start restrictions and aggressive
            // OEM builds (One UI on the Galaxy S26 series, HyperOS on Xiaomi
            // 17/18) throw ForegroundServiceStartNotAllowedException the moment
            // a start fires while the app is no longer foregrounded — the
            // 700ms-delayed restart in HomeScreen.restartServer() can land
            // after the user has already left the app. The status flow simply
            // stays STOPPED in that case, which is truthful; crashing is not.
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (_: Exception) {
            }
        }
    }

    override fun stopServer(context: Context) {
        val intent = Intent(context, ServerForegroundService::class.java).apply {
            action = ServerForegroundService.ACTION_STOP_SERVER
        }
        // Same background-start restriction applies to stopService-style
        // delivery: a stop arriving while backgrounded must not crash either.
        try {
            context.startService(intent)
        } catch (_: Exception) {
        }
    }

    override fun regeneratePairingSession() {
        // Meaningful only while the listener is serving: the PIN lives inside
        // the security manager the HTTP engine validates against.
        if (serverStatus.value == ServerStatus.RUNNING ||
            serverStatus.value == ServerStatus.RECONNECTING
        ) {
            securityManager.generateNewPairingSession()
            // Task 5.3 policy: an explicitly rotated pairing code invalidates
            // every remembered-device credential — the code the guests hold
            // is no longer the secret that admitted them, so re-pairing is
            // mandatory. Plain server restarts keep remembered devices.
            securityManager.clearRememberedDevices()
        }
    }
}
