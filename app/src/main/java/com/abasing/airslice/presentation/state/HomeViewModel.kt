package com.abasing.airslice.presentation.state

import android.content.Context
import android.graphics.Bitmap
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.abasing.airslice.R
import com.abasing.airslice.data.DeviceAuditEvent
import com.abasing.airslice.data.KnownDevice
import com.abasing.airslice.data.DeviceFolderAccessManager
import com.abasing.airslice.data.FileManager
import com.abasing.airslice.data.LockManager
import com.abasing.airslice.data.QrCodeGenerator
import com.abasing.airslice.data.qr.QrLogoPixels
import com.abasing.airslice.data.SecurityManager
import com.abasing.airslice.data.ThumbnailGenerator
import com.abasing.airslice.data.UploadApprovalManager
import com.abasing.airslice.data.WatchResumeStore
import com.abasing.airslice.domain.model.ActivityLogEntry
import com.abasing.airslice.domain.model.ActivityLogKind
import com.abasing.airslice.domain.model.ConnectedClient
import com.abasing.airslice.domain.model.NetworkState
import com.abasing.airslice.domain.model.PendingClientRequest
import com.abasing.airslice.domain.model.PendingUploadRequest
import com.abasing.airslice.domain.model.ServerStatus
import com.abasing.airslice.domain.repository.NetworkRepository
import com.abasing.airslice.domain.repository.ServerRepository
import com.abasing.airslice.domain.repository.SessionRepository
import com.abasing.airslice.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds

data class HomeUiState(
    val networkState: NetworkState = NetworkState(),
    val serverStatus: ServerStatus = ServerStatus.STOPPED,
    val activeServerPort: Int? = null,
    val isCpuLockHeld: Boolean = false,
    val isWifiLockHeld: Boolean = false,
    val hasStorageAccess: Boolean = false,
    /** False when the OS reports the storage grant but an actual probe scan of the
     *  storage root still comes back empty — the classic "permission not bound to
     *  the running process" OEM quirk. The host then tells the user to restart
     *  the server instead of letting guests stare at an empty folder. */
    val storageScanHealthy: Boolean = true,
    val pinCode: String = "",
    val qrTargetUrl: String? = null,
    val qrCodeBitmap: android.graphics.Bitmap? = null,
    val qrCodeImage: ImageBitmap? = null,
    val pendingClientRequest: PendingClientRequest? = null,
    val pendingUploadRequest: PendingUploadRequest? = null,
    val acceptIncomingFiles: Boolean = false,
    val allowedSenderIps: Set<String> = emptySet(),
    val connectedClients: List<ConnectedClient> = emptyList(),
    /** Remembered devices not currently connected — the Past Devices list. */
    val pastDevices: List<KnownDevice> = emptyList(),
    /** IP -> friendly alias for every known device (connected cards included). */
    val deviceAliases: Map<String, String> = emptyMap(),
    val thumbnailCacheSizeBytes: Long = 0L,
    val formattedUptime: String = "00:00",
    val isPinRequired: Boolean = true,
    /** Global guest-visible folders. Empty = share the whole storage. */
    val sharedFolders: Set<String> = emptySet(),
    /** Top-level storage folders offered in the scoped folders sheet. */
    val topLevelFolders: List<String> = emptyList(),
    /** Per-device folder restrictions keyed by normalized client IP. */
    val deviceFolderMap: Map<String, Set<String>> = emptyMap(),
    /** Private Stream: this phone stays out of other devices' discovery list. */
    val privateStream: Boolean = false,
    /** One-tap sign-in: the host approves each new guest after the PIN phase. */
    val connectionApprovalRequired: Boolean = false,
    /** Auto-off: stop the server after N idle minutes with no guest (0 = off). */
    val autoOffIdleMinutes: Int = 0,
    /** Guest IPs the host blacklisted — they are refused before the login page. */
    val blockedClientIps: Set<String> = emptySet(),
    /** Recent activity feed (newest first), rendered below Connected devices. */
    val activityLog: List<ActivityLogEntry> = emptyList(),
    /** Most recent guest playback, powering the Home "Continue" chip. */
    val lastWatched: WatchResumeStore.Entry? = null,
    /** Port the host will use when started (or is bound to while running). */
    val configuredServerPort: Int = 8080,
    /** Share name slug shown by the network inspector — tap to copy. */
    val deviceHostname: String = ""
)

/** The four server streams bundled for the nested combine above. */
private data class ServerSnapshot(
    val network: NetworkState,
    val status: ServerStatus,
    val activePort: Int?,
    val pendingRequest: PendingClientRequest?
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
    private val serverRepository: ServerRepository,
    private val networkRepository: NetworkRepository,
    private val sessionRepository: SessionRepository,
    private val settingsRepository: SettingsRepository,
    private val securityManager: SecurityManager,
    private val lockManager: LockManager,
    private val qrCodeGenerator: QrCodeGenerator,
    private val thumbnailGenerator: ThumbnailGenerator,
    private val uploadApprovalManager: UploadApprovalManager,
    private val fileManager: FileManager,
    private val deviceFolderAccessManager: DeviceFolderAccessManager,
    private val watchResumeStore: WatchResumeStore
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    init {
        // The configured port feeds the stopped-state display and the port
        // editor; while running the engine's bound port takes precedence.
        settingsRepository.getServerPort().onEach { port ->
            _uiState.value = _uiState.value.copy(configuredServerPort = port)
        }.launchIn(viewModelScope)

        // The share name guests see in their discovery list. Empty = the
        // phone model slug. Editing it in Settings takes effect immediately.
        settingsRepository.getDeviceName().onEach { name ->
            _uiState.value = _uiState.value.copy(deviceHostname = slugifyShareName(name))
        }.launchIn(viewModelScope)
    }

    /**
     * A copyable share-name slug for this phone. The Settings "Name" field
     * wins; without one the marketing device name is slugged instead
     * (e.g. "SM-S908U1" → "sm-s908u1").
     */
    private fun slugifyShareName(name: String): String {
        val source = name.trim().ifEmpty { android.os.Build.MODEL?.trim().orEmpty() }
        return if (source.isEmpty()) "android-device"
        else source.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "-")
            .trim('-').ifEmpty { "android-device" }
    }

    /** Home port editor: change the listening port (default stays 8080). */
    fun setServerPort(port: Int) {
        viewModelScope.launch {
            settingsRepository.setServerPort(port)
        }
    }

    /**
     * Home PIN toggle: flip between PIN-gated and pinless pairing straight
     * from the share card — the same setting the Security page exposes.
     */
    fun setPinRequired(required: Boolean) {
        viewModelScope.launch {
            settingsRepository.setRequirePinAuth(required)
        }
    }

    private val tickerFlow = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(1000L.milliseconds)
        }
    }

    private val clientsWithTickerFlow = combine(sessionRepository.connectedClients, tickerFlow) { clients, _ -> clients }

    // Last-rendered QR identity. The combine re-emits every second (uptime
    // ticker); keeping the bitmap for an unchanged URL keeps the tile's
    // AnimatedContent from re-triggering its entrance — the blink fix.
    private var cachedQrUrl: String? = null
    private var cachedQrBitmap: Bitmap? = null
    private var cachedQrImage: ImageBitmap? = null

    // The embedded QR logo is the actual AirSlice app icon (ic_app_logo);
    // its pixel buffer is decoded once and reused for every branded render.
    @Volatile
    private var cachedQrLogo: QrLogoPixels? = null

    private fun loadQrLogo(): QrLogoPixels? {
        cachedQrLogo?.let { return it }
        return runCatching {
            val drawable = ContextCompat.getDrawable(appContext, R.drawable.ic_app_logo)
                ?: return@runCatching null
            val side = 384
            val bmp = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bmp)
            drawable.setBounds(0, 0, side, side)
            drawable.draw(canvas)
            val pixels = IntArray(side * side)
            bmp.getPixels(pixels, 0, side, 0, 0, side, side)
            QrLogoPixels(pixels, side, side)
        }.getOrNull()?.also { cachedQrLogo = it }
    }

    init {
        // Collect reactive cache size emissions directly from ThumbnailGenerator
        thumbnailGenerator.cacheSizeBytesFlow.onEach { sizeBytes ->
            _uiState.value = _uiState.value.copy(
                thumbnailCacheSizeBytes = sizeBytes
            )
        }.launchIn(viewModelScope)

        // Collect reactive PIN requirement setting
        settingsRepository.getRequirePinAuth().onEach { pinRequired ->
            _uiState.value = _uiState.value.copy(
                isPinRequired = pinRequired
            )
        }.launchIn(viewModelScope)

        // Incoming-file controls: global accept switch + per-device allowlist +
        // the live approval request a guest's upload raises on the host.
        settingsRepository.getAcceptIncomingFiles().onEach { accept ->
            _uiState.value = _uiState.value.copy(acceptIncomingFiles = accept)
        }.launchIn(viewModelScope)
        settingsRepository.getAllowedSenderIps().onEach { ips ->
            _uiState.value = _uiState.value.copy(allowedSenderIps = ips)
        }.launchIn(viewModelScope)
        uploadApprovalManager.pendingRequest.onEach { pending ->
            _uiState.value = _uiState.value.copy(pendingUploadRequest = pending)
        }.launchIn(viewModelScope)

        // 2026 redesign state: global share scope, per-device folder access,
        // Private Stream visibility and the synced "Continue" chip.
        settingsRepository.getSharedFolders().onEach { folders ->
            _uiState.value = _uiState.value.copy(sharedFolders = folders)
        }.launchIn(viewModelScope)
        settingsRepository.getPrivateStream().onEach { privateStream ->
            _uiState.value = _uiState.value.copy(privateStream = privateStream)
        }.launchIn(viewModelScope)
        settingsRepository.getConnectionApprovalRequired().onEach { required ->
            _uiState.value = _uiState.value.copy(connectionApprovalRequired = required)
        }.launchIn(viewModelScope)
        settingsRepository.getAutoOffIdleMinutes().onEach { minutes ->
            _uiState.value = _uiState.value.copy(autoOffIdleMinutes = minutes)
        }.launchIn(viewModelScope)
        sessionRepository.knownDevices.onEach { known ->
            val connectedIps = sessionRepository.connectedClients.value.map { it.ipAddress }.toSet()
            _uiState.value = _uiState.value.copy(
                pastDevices = known.filter { it.ipAddress !in connectedIps },
                deviceAliases = known.associate { it.ipAddress to it.alias }
            )
        }.launchIn(viewModelScope)

        sessionRepository.activityLog.onEach { log ->
            _uiState.value = _uiState.value.copy(activityLog = log)
        }.launchIn(viewModelScope)
        deviceFolderAccessManager.deviceFolders.onEach { map ->
            _uiState.value = _uiState.value.copy(deviceFolderMap = map)
        }.launchIn(viewModelScope)
        watchResumeStore.entries.onEach { _ ->
            _uiState.value = _uiState.value.copy(lastWatched = watchResumeStore.lastWatched())
        }.launchIn(viewModelScope)
        settingsRepository.getBlockedClientIps().onEach { blocked ->
            _uiState.value = _uiState.value.copy(blockedClientIps = blocked)
        }.launchIn(viewModelScope)
        viewModelScope.launch(Dispatchers.IO) {
            val folders = fileManager.listTopLevelFolders().map { it.absolutePath }
            _uiState.value = _uiState.value.copy(topLevelFolders = folders)
        }

        // combine() has typed overloads up to five flows, so the four server
        // streams ride together in a snapshot and the ticker + configured port
        // join on the outside.
        combine(
            combine(
                networkRepository.observeNetworkState(),
                serverRepository.serverStatus,
                serverRepository.activePort,
                sessionRepository.pendingRequest
            ) { observedNetwork, serverStatus, activePort, pendingRequest ->
                ServerSnapshot(observedNetwork, serverStatus, activePort, pendingRequest)
            },
            clientsWithTickerFlow,
            settingsRepository.getServerPort()
        ) { snapshot, connectedClients, configuredPort ->

            val observedNetwork = snapshot.network
            val serverStatus = snapshot.status
            val activePort = snapshot.activePort
            val pendingRequest = snapshot.pendingRequest

            val isRunning = serverStatus == ServerStatus.RUNNING || serverStatus == ServerStatus.RECONNECTING
            val pin = if (isRunning) serverRepository.currentPin else ""
            val token = if (isRunning) serverRepository.sessionToken else ""
            val ip = observedNetwork.selectedIpAddress
            // The engine's bound port wins while running; otherwise show the
            // configured one so a port edit on a stopped server is visible.
            val port = activePort ?: configuredPort

            // The generic network observation has no knowledge of the bound
            // listener, so its serverUrl can point at a phantom alternate port
            // (findAvailablePort sees OUR OWN socket and reports the next one).
            // Rewire it to the port the server is actually bound to — the URL the
            // UI displays must never disagree with the real listener.
            val networkState = if (activePort != null &&
                observedNetwork.selectedPort != activePort &&
                ip != null
            ) {
                observedNetwork.copy(
                    selectedPort = activePort,
                    serverUrl = "http://$ip:$activePort",
                    isPortAvailable = false
                )
            } else {
                observedNetwork
            }

            val startTime = serverRepository.serverStartTimeMillis
            val uptimeStr = if (isRunning && startTime > 0L) {
                val elapsedSec =
                    0L.coerceAtLeast((System.currentTimeMillis() - startTime) / 1000)
                val mins = elapsedSec / 60
                val secs = elapsedSec % 60
                String.format(Locale.US, "%02d:%02d", mins, secs)
            } else {
                "00:00"
            }

            val qrUrl = if (isRunning && (ip != null)) {
                if (token.isNotEmpty()) {
                    "http://$ip:$port?token=$token"
                } else {
                    "http://$ip:$port"
                }
            } else null

            // The uptime ticker re-runs this combine EVERY second. Rendering the
            // QR from scratch each tick produced a new Bitmap instance each time,
            // and the tile's AnimatedContent then replayed its spring-in once a
            // second — the "QR keeps blinking" bug. Cache by URL: the bitmap is
            // only re-rendered when the encoded URL actually changes.
            val qrImage: ImageBitmap?
            val qrBitmap: Bitmap?
            if (qrUrl != null && qrUrl == cachedQrUrl && cachedQrImage != null) {
                qrBitmap = cachedQrBitmap
                qrImage = cachedQrImage
            } else {
                // The branded render is a real rasterization pass (fluid
                // modules + logo composite), so run it off the main thread.
                // The URL cache keeps it to one pass per connection change,
                // not once per uptime tick.
                val built = if (qrUrl != null) {
                    withContext(Dispatchers.Default) {
                        val bmp = qrCodeGenerator.generateQrCodeBitmap(
                            qrUrl, QR_RENDER_SIZE_PX, loadQrLogo()
                        )
                        bmp to bmp?.asImageBitmap()
                    }
                } else {
                    null
                }
                qrBitmap = built?.first
                qrImage = built?.second
                cachedQrUrl = qrUrl
                cachedQrBitmap = qrBitmap
                cachedQrImage = qrImage
            }

            _uiState.value.copy(
                networkState = networkState,
                serverStatus = serverStatus,
                activeServerPort = activePort,
                configuredServerPort = configuredPort,
                isCpuLockHeld = lockManager.isCpuLockHeld,
                isWifiLockHeld = lockManager.isWifiLockHeld,
                hasStorageAccess = checkStoragePermission(),
                pinCode = pin,
                qrTargetUrl = qrUrl,
                qrCodeBitmap = qrBitmap,
                qrCodeImage = qrImage,
                pendingClientRequest = pendingRequest,
                connectedClients = if (isRunning) connectedClients else emptyList(),
                thumbnailCacheSizeBytes = thumbnailGenerator.cacheSizeBytesFlow.value,
                formattedUptime = uptimeStr,
                isPinRequired = _uiState.value.isPinRequired
            )
        }.onEach { updatedUiState ->
            _uiState.value = updatedUiState
        }.launchIn(viewModelScope)

        // Initial background cache size calculation
        refreshCacheSize()
    }

    fun refreshCacheSize() {
        viewModelScope.launch(Dispatchers.IO) {
            thumbnailGenerator.recalculateCacheSize()
        }
    }

    fun checkStoragePermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            // Android 10 and below: scoped storage still applies to apps targeting
            // API 29+, so the legacy runtime read permission is mandatory. Claiming
            // "granted" here made the server start with zero read access, which is
            // exactly the empty-folder trap.
            ContextCompat.checkSelfPermission(
                appContext,
                android.Manifest.permission.READ_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun requestStorageAccess(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                    data = "package:${context.packageName}".toUri()
                }
                context.startActivity(intent)
            } catch (_: Exception) {
                val intent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                context.startActivity(intent)
            }
        } else if (context is android.app.Activity) {
            androidx.core.app.ActivityCompat.requestPermissions(
                context,
                arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE),
                STORAGE_PERMISSION_REQUEST_CODE
            )
        }
    }

    fun refreshNetworkState() {
        val currentNetwork = networkRepository.getNetworkState()
        _uiState.value = _uiState.value.copy(
            networkState = currentNetwork,
            isCpuLockHeld = lockManager.isCpuLockHeld,
            isWifiLockHeld = lockManager.isWifiLockHeld,
            hasStorageAccess = checkStoragePermission()
        )
        refreshCacheSize()
        probeStorageScanHealthy()
    }

    /**
     * Live probe: the OS can report All-Files-Access while the actual FUSE scan
     * of the storage root still returns nothing (the grant not being bound to the
     * already-running process — a documented OEM quirk). Guests would then see an
     * empty folder for hours. The host detects that state itself and tells the
     * user to restart the server. Runs off the main thread: the probe performs a
     * real directory scan.
     */
    private fun probeStorageScanHealthy() {
        viewModelScope.launch(Dispatchers.IO) {
            val healthy = try {
                // Anything listable (raw scan, MediaStore fallback or shared
                // folders) means guests will see content. Zero items = the
                // broken-permission state the banner must warn about.
                fileManager.getDirectoryContent(null).totalItems > 0
            } catch (_: Exception) {
                false
            }
            _uiState.value = _uiState.value.copy(storageScanHealthy = healthy)
        }
    }

    fun setPort(port: Int) {
        val currentNetwork = networkRepository.getNetworkState(overridePort = port)
        _uiState.value = _uiState.value.copy(networkState = currentNetwork)
    }

    fun approveConnectionRequest(requestId: String) {
        sessionRepository.approveConnectionRequest(requestId)
    }

    fun denyConnectionRequest(requestId: String) {
        sessionRepository.denyConnectionRequest(requestId)
    }

    /** Approve AND trust: this device never sees the one-tap prompt again. */
    fun trustConnectionDevice(requestId: String, clientIp: String) {
        sessionRepository.approveConnectionRequest(requestId)
        viewModelScope.launch {
            val normalized = clientIp.trim().removePrefix("::ffff:")
            val current = settingsRepository.getTrustedApprovalIps().first()
            settingsRepository.setTrustedApprovalIps(current + normalized)
        }
    }

    /** Master switch for the one-tap connection approval. */
    fun setConnectionApprovalRequired(required: Boolean) {
        viewModelScope.launch {
            settingsRepository.setConnectionApprovalRequired(required)
        }
    }

    /** Auto-off window in idle minutes; 0 disables the auto stop. */
    fun setAutoOffIdleMinutes(minutes: Int) {
        viewModelScope.launch {
            settingsRepository.setAutoOffIdleMinutes(minutes)
        }
    }

    /** Wipes the Recent Activity feed under the Connected devices card. */
    fun clearActivityLog() {
        sessionRepository.clearActivityLog()
    }

    /** Host approves one incoming guest file — the guest's browser may transmit. */
    fun approveUploadRequest(requestId: String) {
        uploadApprovalManager.approve(requestId)
    }

    /** Host denies one incoming guest file. */
    fun denyUploadRequest(requestId: String) {
        uploadApprovalManager.deny(requestId)
    }

    /** Master switch: may guests send files to this phone at all? */
    fun setAcceptIncomingFiles(accept: Boolean) {
        viewModelScope.launch {
            settingsRepository.setAcceptIncomingFiles(accept)
        }
    }

    /** Per-device send permission: "stop annoying people from annoying you". */
    fun toggleDeviceSendPermission(ip: String) {
        viewModelScope.launch {
            val current = _uiState.value.allowedSenderIps
            val granting = ip !in current
            settingsRepository.setAllowedSenderIps(
                if (granting) current + ip else current - ip
            )
            // Granting a device only means something once the host accepts
            // incoming files at all, so the first per-device grant flips the
            // master switch too — the pill then takes effect on its own.
            if (granting && !_uiState.value.acceptIncomingFiles) {
                settingsRepository.setAcceptIncomingFiles(true)
            }
        }
    }

    fun revokeClientSession(sessionId: String) {
        // Also drop the per-device folder override so a returning guest starts
        // with the host's standard share instead of a stale restriction.
        _uiState.value.connectedClients
            .firstOrNull { it.sessionId == sessionId }
            ?.let { deviceFolderAccessManager.clearFor(it.ipAddress) }
        sessionRepository.revokeClientSession(sessionId)
    }

    /** Blocklist: drop the guest's live session AND refuse them at the gate
     *  forever — a blocked IP answers 403 before the login page even loads.
     *  Task 5.3: the block also revokes the remembered-device credential, so
     *  blocking a guest really closes every door it had open. */
    fun blockClient(ip: String) {
        val normalized = ip.trim().removePrefix("::ffff:")
        viewModelScope.launch {
            settingsRepository.blockClientIp(normalized)
            sessionRepository.revokeClientIp(normalized)
            deviceFolderAccessManager.clearFor(normalized)
            securityManager.revokeRememberedDevice(normalized)
        }
    }

    /** Remove an address from the blocklist; they can pair again like new. */
    fun unblockClient(ip: String) {
        viewModelScope.launch {
            settingsRepository.unblockClientIp(ip.trim().removePrefix("::ffff:"))
        }
    }

    /** Per-device audit history for the audit sheet. */
    fun auditFor(ip: String): List<DeviceAuditEvent> {
        return sessionRepository.auditFor(ip)
    }

    /** Friendly-name override from the device card's rename action. */
    fun renameDevice(ip: String, name: String) {
        viewModelScope.launch {
            sessionRepository.renameDevice(ip.trim().removePrefix("::ffff:"), name)
        }
    }

    /** Forget one past device: drops its directory entry, audit trail AND its
     *  remembered-device credential (Task 5.3 revocation surface). */
    fun forgetDevice(ip: String) {
        viewModelScope.launch {
            val normalized = ip.trim().removePrefix("::ffff:")
            sessionRepository.forgetDevice(normalized)
            securityManager.revokeRememberedDevice(normalized)
        }
    }

    /** Swipe the Continue chip away: forget that resume position for good. */
    fun clearWatchEntry(entry: WatchResumeStore.Entry) {
        watchResumeStore.clearPosition(entry.host, entry.path)
        _uiState.value = _uiState.value.copy(lastWatched = watchResumeStore.lastWatched())
    }

    /** Subfolders of [path] for the share picker's drill-down browsing. */
    suspend fun listSubfolders(path: String): List<String> = withContext(Dispatchers.IO) {
        fileManager.listSubFolders(path).map { it.absolutePath }
    }

    /** Segmented Public/Private pill: Private = invisible to LAN discovery. */
    fun setPrivateStream(privateStream: Boolean) {
        viewModelScope.launch {
            settingsRepository.setPrivateStream(privateStream)
        }
    }

    /** Tap-to-regenerate the 4-digit pairing PIN (server must be running). */
    fun regeneratePin() {
        serverRepository.regeneratePairingSession()
    }

    /** Per-device folder allow-list from the Device Folder Access sheet. */
    fun setDeviceFolderAccess(ip: String, folders: Set<String>) {
        deviceFolderAccessManager.setAllowedFolders(ip, folders)
    }

    /** Global share scope toggle from the Scoped shared folders sheet. */
    fun toggleSharedFolder(path: String) {
        viewModelScope.launch {
            val current = _uiState.value.sharedFolders
            settingsRepository.setSharedFolders(
                if (path in current) current - path else current + path
            )
        }
    }

    /** Back to sharing the whole storage root. */
    fun clearSharedFolders() {
        viewModelScope.launch {
            settingsRepository.setSharedFolders(emptySet())
        }
    }

    fun clearThumbnailCache() {
        viewModelScope.launch(Dispatchers.IO) {
            thumbnailGenerator.clearThumbnailCache()
            refreshCacheSize()
        }
    }

    fun startServer(context: Context) {
        serverRepository.startServer(context)
    }

    fun stopServer(context: Context) {
        serverRepository.stopServer(context)
    }

    private companion object {
        const val STORAGE_PERMISSION_REQUEST_CODE = 4201

        /**
         * Master render size for the branded QR. Deliberately above every display
         * size the tile (116dp) or the enlarge sheet (240dp) can hit even on 4K
         * flagships, so the Image never upscales and the code never goes blurry.
         */
        const val QR_RENDER_SIZE_PX = 1024
    }
}
