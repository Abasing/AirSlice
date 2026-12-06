package com.abasing.airslice.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.abasing.airslice.BuildConfig
import com.abasing.airslice.R
import com.abasing.airslice.presentation.MainActivity
import com.abasing.airslice.data.ActiveServerPort
import com.abasing.airslice.data.ConnectionApprovalManager
import com.abasing.airslice.data.ConnectedSessionManager
import com.abasing.airslice.data.DiscoveryBroadcaster
import com.abasing.airslice.data.LocalServerEngine
import com.abasing.airslice.data.LockManager
import com.abasing.airslice.data.NetworkInfoProvider
import com.abasing.airslice.data.UploadApprovalManager
import com.abasing.airslice.domain.model.PendingUploadRequest
import com.abasing.airslice.domain.repository.SettingsRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class ServerForegroundService : Service() {

    @Inject
    lateinit var networkInfoProvider: NetworkInfoProvider

    @Inject
    lateinit var lockManager: LockManager

    @Inject
    lateinit var localServerEngine: LocalServerEngine

    @Inject
    lateinit var discoveryBroadcaster: DiscoveryBroadcaster

    @Inject
    lateinit var settingsRepository: SettingsRepository

    @Inject
    lateinit var uploadApprovalManager: UploadApprovalManager

    @Inject
    lateinit var connectionApprovalManager: ConnectionApprovalManager

    @Inject
    lateinit var connectedSessionManager: ConnectedSessionManager

    // Contained failures: any of the service's monitor loops (idle auto-off,
    // reconnect, URL watcher) throwing must neither cancel its siblings nor
    // kill the process — with a plain Job one exception silently disabled
    // every background loop of the running server.
    private val serviceExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        android.util.Log.w("ServerForegroundService", "Service task failed: ${throwable.message}")
    }
    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob() + serviceExceptionHandler)
    private var networkMonitorJob: Job? = null
    private var reconnectJob: Job? = null
    private var uploadApprovalObserverJob: Job? = null
    private var connectionApprovalObserverJob: Job? = null
    private var idleAutoOffJob: Job? = null
    private var clientSeenJob: Job? = null
    private var urlChangeConfirmJob: Job? = null
    private var discoveryPrivacyJob: Job? = null
    private var portChangeJob: Job? = null

    /** Wall-clock moment the last guest was seen — the idle auto-off baseline. */
    @Volatile
    private var lastClientSeenMillis: Long = 0L

    @Volatile
    private var isUserStopping = false

    @Volatile
    private var currentActiveServerUrl: String = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        handleStopServer()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_SERVER -> {
                val requestedPort = intent.getIntExtra(EXTRA_PORT, BuildConfig.DEFAULT_SERVER_PORT)
                handleStartServer(requestedPort)
            }
            ACTION_STOP_SERVER -> {
                handleStopServer()
            }
        }
        return START_NOT_STICKY
    }

    private fun handleStartServer(port: Int) {
        // 1. Create Notification Channel & startForeground FIRST to fulfill OS requirement
        createNotificationChannel()
        currentActiveServerUrl = "http://localhost:$port"
        val initialNotification = buildServerNotification(currentActiveServerUrl)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                initialNotification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, initialNotification)
        }

        // 2. Check network connectivity
        val networkState = networkInfoProvider.getNetworkState(overridePort = port)
        if (!networkState.isConnected || networkState.selectedIpAddress == null) {
            handleStopServer()
            return
        }

        // 3. Update notification with active IP URL
        currentActiveServerUrl = networkState.serverUrl ?: "http://${networkState.selectedIpAddress}:$port"
        val activeNotification = buildServerNotification(currentActiveServerUrl)
        val notificationManager = getSystemService(NOTIFICATION_SERVICE) as? NotificationManager
        notificationManager?.notify(NOTIFICATION_ID, activeNotification)

        // 4. Acquire CPU Wake Lock and Wi-Fi Lock
        lockManager.acquireLocks()

        // 5. Start HTTP Server Engine
        val started = localServerEngine.startServer(networkState.selectedPort)
        if (!started) {
            handleStopServer()
            return
        }

        // 5b. Publish the bound port so the in-app guest screen can offer a
        //     "My host — this device" preview of our own share. Cleared on
        //     every stop path in handleStopServer().
        ActiveServerPort.set(networkState.selectedPort)

        // 6. Announce the server on the LAN (UDP + mDNS) so peers find it —
        //    unless the host enabled Private Stream, which keeps this phone
        //    invisible to automatic discovery. The privacy toggle and the
        //    share name are observed live: both take effect immediately.
        observeDiscoveryState(networkState.selectedPort)

        // 7. Reset stop flag and monitor the network
        isUserStopping = false
        startNetworkMonitoring(networkState.selectedPort)
        startPortMonitoring(networkState.selectedPort)
        startUploadApprovalMonitoring()
        startConnectionApprovalMonitoring()
        startIdleAutoOffMonitoring()
    }

    /** Mirrors the Private Stream toggle and the share name onto the LAN
     *  announcer in real time: private = silent, public = announcing on [port]. */
    private fun observeDiscoveryState(port: Int) {
        discoveryPrivacyJob?.cancel()
        discoveryPrivacyJob = serviceScope.launch {
            combine(
                settingsRepository.getPrivateStream(),
                settingsRepository.getDeviceName()
            ) { privateStream, deviceName -> privateStream to deviceName }
                .collectLatest { (privateStream, deviceName) ->
                    val name = deviceName.trim().ifEmpty { Build.MODEL }
                    if (privateStream) {
                        discoveryBroadcaster.stop()
                        discoveryBroadcaster.rename(name)
                    } else {
                        discoveryBroadcaster.start(port, name)
                    }
                }
        }
    }

    /** Live port switching: while the server is running, a port saved in
     *  Settings or on Home rebinds the listener, discovery and the network
     *  monitor immediately — no "applies on next start" anymore. */
    private fun startPortMonitoring(activePort: Int) {
        portChangeJob?.cancel()
        portChangeJob = serviceScope.launch {
            var boundPort = activePort
            settingsRepository.getServerPort().collect { configuredPort ->
                if (configuredPort != boundPort && !isUserStopping) {
                    if (restartEngineOnPort(configuredPort)) {
                        boundPort = configuredPort
                    }
                }
            }
        }
    }

    /** Stops the HTTP engine and discovery for a port handover, then rebinds
     *  everything on [newPort]. Returns false when the rebind failed — the
     *  caller keeps the previous port as the bound one. */
    private fun restartEngineOnPort(newPort: Int): Boolean {
        return try {
            localServerEngine.stopServer("Port changed")
            discoveryBroadcaster.stop()
            reconnectJob?.cancel()
            reconnectJob = null

            val networkState = networkInfoProvider.getNetworkState(overridePort = newPort)
            if (!networkState.isConnected || networkState.selectedIpAddress == null) {
                return false
            }
            val started = localServerEngine.startServer(networkState.selectedPort)
            if (!started) {
                return false
            }

            ActiveServerPort.set(networkState.selectedPort)
            currentActiveServerUrl = networkState.serverUrl
                ?: "http://${networkState.selectedIpAddress}:${networkState.selectedPort}"
            val notificationManager = getSystemService(NOTIFICATION_SERVICE) as? NotificationManager
            notificationManager?.notify(NOTIFICATION_ID, buildServerNotification(currentActiveServerUrl))

            observeDiscoveryState(networkState.selectedPort)
            startNetworkMonitoring(networkState.selectedPort)
            true
        } catch (e: Exception) {
            android.util.Log.w("ServerForegroundService", "Port change to $newPort failed: ${e.message}")
            false
        }
    }

    /**
     * One-tap sign-in in the background: when the app is not on screen the
     * approval prompt cannot be seen, so a high-priority notification carries
     * it instead — one tap on the notification opens the approval dialog.
     */
    private fun startConnectionApprovalMonitoring() {
        connectionApprovalObserverJob?.cancel()
        connectionApprovalObserverJob = serviceScope.launch {
            connectionApprovalManager.pendingRequest.collectLatest { request ->
                val notificationManager = getSystemService(NOTIFICATION_SERVICE) as? NotificationManager
                if (request != null && isAppBackgrounded()) {
                    createApprovalNotificationChannel()
                    val openAppIntent = Intent(this@ServerForegroundService, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    }
                    val openAppPendingIntent = PendingIntent.getActivity(
                        this@ServerForegroundService,
                        4,
                        openAppIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    val approvalNotification = NotificationCompat.Builder(this@ServerForegroundService, APPROVAL_CHANNEL_ID)
                        .setContentTitle("Device wants to connect")
                        .setContentText("${request.userAgentSummary} • ${request.clientIp} • Tap to approve")
                        .setStyle(NotificationCompat.BigTextStyle()
                            .bigText("${request.userAgentSummary} (${request.clientIp}) wants to join this phone's shared folders. Tap to approve or deny the connection."))
                        .setSmallIcon(R.drawable.ic_server_notification)
                        .setContentIntent(openAppPendingIntent)
                        .setOngoing(false)
                        .setAutoCancel(true)
                        .setPriority(NotificationCompat.PRIORITY_HIGH)
                        .setCategory(NotificationCompat.CATEGORY_CALL)
                        .build()
                    notificationManager?.notify(CONNECTION_APPROVAL_NOTIFICATION_ID, approvalNotification)
                } else {
                    notificationManager?.cancel(CONNECTION_APPROVAL_NOTIFICATION_ID)
                }
            }
        }
    }

    private fun isAppBackgrounded(): Boolean {
        return try {
            val activityManager = getSystemService(ACTIVITY_SERVICE) as? android.app.ActivityManager
            val processInfo = activityManager?.runningAppProcesses
                ?.firstOrNull { it.pid == android.os.Process.myPid() }
            processInfo == null ||
                processInfo.importance > android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE
        } catch (_: Exception) {
            true
        }
    }

    /**
     * Auto-off: when nobody is connected, the server politely shuts itself down
     * after the configured idle window so it never burns battery or stays
     * reachable overnight. Any guest resets the countdown by connecting.
     */
    private fun startIdleAutoOffMonitoring() {
        idleAutoOffJob?.cancel()
        idleAutoOffJob = serviceScope.launch {
            while (true) {
                delay(IDLE_CHECK_INTERVAL_MS)
                if (isUserStopping) break
                val idleMinutes = settingsRepository.getAutoOffIdleMinutes().first()
                if (idleMinutes <= 0) continue
                if (connectedSessionManager.connectedClients.value.isNotEmpty()) continue
                val idleFor = System.currentTimeMillis() - lastClientSeenMillis
                if (lastClientSeenMillis > 0L && idleFor >= idleMinutes * 60_000L) {
                    autoStopServer()
                    break
                }
            }
        }

        // Keep the idle baseline fresh: any connected guest keeps pushing the
        // moment forward, and the first guestless observation starts the clock.
        clientSeenJob?.cancel()
        clientSeenJob = serviceScope.launch {
            connectedSessionManager.connectedClients.collect { clients ->
                if (clients.isNotEmpty()) {
                    lastClientSeenMillis = System.currentTimeMillis()
                } else if (lastClientSeenMillis == 0L) {
                    lastClientSeenMillis = System.currentTimeMillis()
                }
            }
        }
    }

    private fun autoStopServer() {
        createNotificationChannel()
        val notificationManager = getSystemService(NOTIFICATION_SERVICE) as? NotificationManager
        val doneNotification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Server turned off automatically")
            .setContentText("No devices were connected, so AirSlice stopped sharing to save battery.")
            .setSmallIcon(R.drawable.ic_server_notification)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        notificationManager?.notify(AUTO_OFF_NOTIFICATION_ID, doneNotification)
        handleStopServer()
    }

    private fun startUploadApprovalMonitoring() {
        uploadApprovalObserverJob?.cancel()
        uploadApprovalObserverJob = serviceScope.launch {
            uploadApprovalManager.pendingRequest.collectLatest { request ->
                val notificationManager = getSystemService(NOTIFICATION_SERVICE) as? NotificationManager
                if (request != null) {
                    val openAppIntent = Intent(this@ServerForegroundService, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    }
                    val openAppPendingIntent = PendingIntent.getActivity(
                        this@ServerForegroundService,
                        3,
                        openAppIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    val sizeText = if (request.sizeBytes > 0) " (${formatNotificationSize(request.sizeBytes)})" else ""
                    val incomingNotification = NotificationCompat.Builder(this@ServerForegroundService, CHANNEL_ID)
                        .setContentTitle("Incoming file request")
                        .setContentText("${request.fileName}$sizeText from ${request.clientIp} • Tap to approve")
                        .setStyle(NotificationCompat.BigTextStyle()
                            .bigText("\"${request.fileName}\"$sizeText from ${request.clientIp}. Tap to approve or deny this transfer."))
                        .setSmallIcon(R.drawable.ic_server_notification)
                        .setContentIntent(openAppPendingIntent)
                        .setOngoing(false)
                        .setAutoCancel(true)
                        .setPriority(NotificationCompat.PRIORITY_HIGH)
                        .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                        .build()
                    notificationManager?.notify(INCOMING_FILE_NOTIFICATION_ID, incomingNotification)
                } else {
                    notificationManager?.cancel(INCOMING_FILE_NOTIFICATION_ID)
                }
            }
        }
    }

    private fun formatNotificationSize(bytes: Long): String {
        return when {
            bytes >= 1_000_000_000 -> String.format(java.util.Locale.US, "%.1f GB", bytes / 1e9)
            bytes >= 1_000_000 -> String.format(java.util.Locale.US, "%.1f MB", bytes / 1e6)
            bytes >= 1_000 -> String.format(java.util.Locale.US, "%.0f KB", bytes / 1e3)
            else -> "$bytes B"
        }
    }

    private fun startNetworkMonitoring(activePort: Int) {
        networkMonitorJob?.cancel()
        networkMonitorJob = serviceScope.launch {
            // The flow always reports the port the server is actually bound to, so
            // the URL can never flap to a phantom alternate port and trigger a
            // bogus session teardown.
            networkInfoProvider.observeNetworkState(activePort).collectLatest { state ->
                if (state.isConnected && state.selectedIpAddress != null) {
                    // Network is healthy / recovered!
                    reconnectJob?.cancel()
                    reconnectJob = null
                    localServerEngine.setReconnectingStatus(false)

                    val newUrl = state.serverUrl ?: "http://${state.selectedIpAddress}:$activePort"

                    if (currentActiveServerUrl.isEmpty()) {
                        // First healthy observation after start: settle immediately, there are
                        // no established guest sessions to protect
                        urlChangeConfirmJob?.cancel()
                        urlChangeConfirmJob = null
                        currentActiveServerUrl = newUrl
                    } else if (currentActiveServerUrl != newUrl) {
                        // Candidate handover: only tear sessions down once the new URL is still
                        // reported after a short settle delay AND the host IP truly changed.
                        // A cosmetic URL difference (same IP, port or label churn) or a
                        // transient mode flicker must never rotate pairing tokens or rip
                        // guest sockets away mid-transfer.
                        val currentIp = currentActiveServerUrl.substringAfter("://").substringBefore(":")
                        val ipActuallyChanged = state.selectedIpAddress != currentIp
                        if (ipActuallyChanged && urlChangeConfirmJob?.isActive != true) {
                            urlChangeConfirmJob = serviceScope.launch {
                                delay(URL_CHANGE_SETTLE_MS)
                                if (isUserStopping) return@launch
                                val confirmed = networkInfoProvider.getNetworkState(overridePort = activePort)
                                val confirmedUrl = confirmed.serverUrl
                                    ?: "http://${confirmed.selectedIpAddress}:$activePort"
                                if (confirmed.selectedIpAddress != null &&
                                    confirmed.selectedIpAddress != currentIp &&
                                    confirmedUrl == newUrl &&
                                    confirmedUrl != currentActiveServerUrl
                                ) {
                                    localServerEngine.onHostUrlChanged(confirmed.selectedIpAddress)
                                    currentActiveServerUrl = confirmedUrl
                                }
                            }
                        }
                    } else {
                        // The reported URL settled back before the confirmation fired
                        urlChangeConfirmJob?.cancel()
                        urlChangeConfirmJob = null
                    }

                    val activeNotification = buildServerNotification(newUrl)
                    val notificationManager = getSystemService(NOTIFICATION_SERVICE) as? NotificationManager
                    notificationManager?.notify(NOTIFICATION_ID, activeNotification)
                } else if (!isUserStopping && reconnectJob == null) {
                    // Connection lost: keep listening (the server socket is bound to
                    // 0.0.0.0 and does not depend on any interface), notify the user
                    // with a reconnecting badge, and flip back to RUNNING as soon as
                    // any interface returns. The server is never auto-stopped here —
                    // killing a healthy listener because USB/Wi-Fi blipped used to
                    // drop every guest session.
                    startReconnectionBackoff(activePort)
                }
            }
        }
    }

    private fun startReconnectionBackoff(activePort: Int) {
        reconnectJob?.cancel()
        reconnectJob = serviceScope.launch {
            localServerEngine.setReconnectingStatus(true)

            val backoffDelays = listOf(2_000L, 4_000L, 8_000L, 16_000L)
            val totalAttempts = backoffDelays.size

            for ((index, delayMs) in backoffDelays.withIndex()) {
                val attempt = index + 1

                val reconnectNotification = buildReconnectingNotification(attempt, totalAttempts)
                val notificationManager = getSystemService(NOTIFICATION_SERVICE) as? NotificationManager
                notificationManager?.notify(NOTIFICATION_ID, reconnectNotification)

                kotlinx.coroutines.delay(kotlin.time.Duration.parse("${delayMs}ms"))

                if (isUserStopping) return@launch

                val currentState = networkInfoProvider.getNetworkState(overridePort = activePort)
                if (currentState.isConnected && currentState.selectedIpAddress != null) {
                    localServerEngine.setReconnectingStatus(false)

                    currentActiveServerUrl = currentState.serverUrl ?: "http://${currentState.selectedIpAddress}:$activePort"
                    val activeNotification = buildServerNotification(currentActiveServerUrl)
                    notificationManager?.notify(NOTIFICATION_ID, activeNotification)
                    return@launch
                }
            }

            // All backoff attempts exhausted: keep the server RUNNING and keep the
            // reconnecting badge up. The HTTP listener is bound to the wildcard
            // address and stays fully functional; the moment an interface comes
            // back the network observer flips the status automatically.
            if (!isUserStopping) {
                val stillWaiting = buildReconnectingNotification(totalAttempts, totalAttempts)
                val notificationManager = getSystemService(NOTIFICATION_SERVICE) as? NotificationManager
                notificationManager?.notify(NOTIFICATION_ID, stillWaiting)
            }

            reconnectJob = null
        }
    }

    private fun handleStopServer() {
        isUserStopping = true

        // 0. The own-host preview target is gone the moment the listener stops
        ActiveServerPort.clear()

        // 1. Cancel observers & jobs
        networkMonitorJob?.cancel()
        networkMonitorJob = null
        reconnectJob?.cancel()
        reconnectJob = null
        uploadApprovalObserverJob?.cancel()
        uploadApprovalObserverJob = null
        connectionApprovalObserverJob?.cancel()
        connectionApprovalObserverJob = null
        idleAutoOffJob?.cancel()
        idleAutoOffJob = null
        clientSeenJob?.cancel()
        clientSeenJob = null
        portChangeJob?.cancel()
        portChangeJob = null

        // 2. Stop server engine safely (flushes & closes all open sockets)
        localServerEngine.stopServer("Stop Requested")

        // 2b. Stop LAN discovery announcements together with the HTTP listener
        discoveryBroadcaster.stop()
        discoveryPrivacyJob?.cancel()
        discoveryPrivacyJob = null

        // 3. Release CPU & Wi-Fi Locks
        lockManager.releaseLocks()

        // 4. Remove notification & stop service
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "AirSlice Local Server Service",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Maintains AirSlice background HTTP server and network connectivity"
            setShowBadge(false)
        }
        val manager = getSystemService(NOTIFICATION_SERVICE) as? NotificationManager
        manager?.createNotificationChannel(channel)
    }

    /** Distinct high-importance channel so one-tap approval prompts surface. */
    private fun createApprovalNotificationChannel() {
        val channel = NotificationChannel(
            APPROVAL_CHANNEL_ID,
            "Connection approvals",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Guests asking to connect to this phone"
            setShowBadge(true)
        }
        val manager = getSystemService(NOTIFICATION_SERVICE) as? NotificationManager
        manager?.createNotificationChannel(channel)
    }

    private fun buildServerNotification(serverUrl: String): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openAppPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, ServerForegroundService::class.java).apply {
            action = ACTION_STOP_SERVER
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Local Web Server Active")
            .setContentText("Listening on $serverUrl • Tap to open dashboard")
            .setSmallIcon(R.drawable.ic_server_notification)
            .setContentIntent(openAppPendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(
                R.drawable.ic_server_notification,
                "Stop Server",
                stopPendingIntent
            )

        return builder.build()
    }

    private fun buildReconnectingNotification(attempt: Int, totalAttempts: Int): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openAppPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, ServerForegroundService::class.java).apply {
            action = ACTION_STOP_SERVER
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Reconnecting Network…")
            .setContentText("Searching for Wi-Fi or Hotspot (attempt $attempt/$totalAttempts)")
            .setSmallIcon(R.drawable.ic_server_notification)
            .setContentIntent(openAppPendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(
                R.drawable.ic_server_notification,
                "Stop Server",
                stopPendingIntent
            )
            .build()
    }

    override fun onDestroy() {
        handleStopServer()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START_SERVER = "com.abasing.airslice.action.START_SERVER"
        const val ACTION_STOP_SERVER = "com.abasing.airslice.action.STOP_SERVER"
        const val EXTRA_PORT = "extra_port"

        // How long a newly reported host URL must stay stable before guest sessions are torn
        // down for a handover. Keeps transient connection-mode flickers from churning the PIN
        // and resetting active streams.
        const val URL_CHANGE_SETTLE_MS = 3_000L

        val CHANNEL_ID = BuildConfig.NOTIFICATION_CHANNEL_ID
        val NOTIFICATION_ID = BuildConfig.NOTIFICATION_ID
        const val INCOMING_FILE_NOTIFICATION_ID = 1002
        const val CONNECTION_APPROVAL_NOTIFICATION_ID = 1003
        const val AUTO_OFF_NOTIFICATION_ID = 1004
        const val APPROVAL_CHANNEL_ID = "airslice_approvals"
        const val IDLE_CHECK_INTERVAL_MS = 30_000L
    }
}
