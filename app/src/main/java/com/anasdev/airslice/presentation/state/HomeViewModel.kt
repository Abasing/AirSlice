package com.anasdev.airslice.presentation.state

import android.content.Context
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
import com.anasdev.airslice.data.AndroidClipboardBridge
import com.anasdev.airslice.data.ClipboardReadResult
import com.anasdev.airslice.data.ClipboardSessionStore
import com.anasdev.airslice.data.FileManager
import com.anasdev.airslice.data.LockManager
import com.anasdev.airslice.data.QrCodeGenerator
import com.anasdev.airslice.data.ThumbnailGenerator
import com.anasdev.airslice.data.UploadApprovalManager
import com.anasdev.airslice.domain.model.ClipboardItem
import com.anasdev.airslice.domain.model.ClipboardMode
import com.anasdev.airslice.domain.model.ConnectedClient
import com.anasdev.airslice.domain.model.NetworkState
import com.anasdev.airslice.domain.model.PendingClientRequest
import com.anasdev.airslice.domain.model.PendingUploadRequest
import com.anasdev.airslice.domain.model.ServerStatus
import com.anasdev.airslice.domain.repository.NetworkRepository
import com.anasdev.airslice.domain.repository.ServerRepository
import com.anasdev.airslice.domain.repository.SessionRepository
import com.anasdev.airslice.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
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
    val thumbnailCacheSizeBytes: Long = 0L,
    val formattedUptime: String = "00:00",
    val isPinRequired: Boolean = true,
    val clipboardMode: ClipboardMode = ClipboardMode.OFF,
    val clipboardItems: List<ClipboardItem> = emptyList(),
    val pendingSharedText: String? = null
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
    private val serverRepository: ServerRepository,
    private val networkRepository: NetworkRepository,
    private val sessionRepository: SessionRepository,
    private val settingsRepository: SettingsRepository,
    private val lockManager: LockManager,
    private val qrCodeGenerator: QrCodeGenerator,
    private val thumbnailGenerator: ThumbnailGenerator,
    private val clipboardSessionStore: ClipboardSessionStore,
    private val clipboardBridge: AndroidClipboardBridge,
    private val uploadApprovalManager: UploadApprovalManager,
    private val fileManager: FileManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private val _clipboardActionResult = MutableSharedFlow<ClipboardReadResult>()
    val clipboardActionResult: SharedFlow<ClipboardReadResult> = _clipboardActionResult.asSharedFlow()

    private val tickerFlow = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(1000L.milliseconds)
        }
    }

    private val clientsWithTickerFlow = combine(sessionRepository.connectedClients, tickerFlow) { clients, _ -> clients }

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

        // Observe Clipboard Session Store (Mode + Items)
        combine(
            clipboardSessionStore.mode,
            clipboardSessionStore.items
        ) { mode, items ->
            Pair(mode, items)
        }.onEach { (mode, items) ->
            _uiState.value = _uiState.value.copy(
                clipboardMode = mode,
                clipboardItems = items
            )
        }.launchIn(viewModelScope)

        combine(
            networkRepository.observeNetworkState(),
            serverRepository.serverStatus,
            serverRepository.activePort,
            sessionRepository.pendingRequest,
            clientsWithTickerFlow
        ) { observedNetwork, serverStatus, activePort, pendingRequest, connectedClients ->

            val isRunning = serverStatus == ServerStatus.RUNNING || serverStatus == ServerStatus.RECONNECTING
            val pin = if (isRunning) serverRepository.currentPin else ""
            val token = if (isRunning) serverRepository.sessionToken else ""
            val ip = observedNetwork.selectedIpAddress
            val port = activePort ?: observedNetwork.selectedPort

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

            val qrBitmap = qrUrl?.let { url ->
                qrCodeGenerator.generateQrCodeBitmap(url, 320)
            }

            // Pre-convert QR Bitmap to Compose ImageBitmap off the main UI thread
            val qrImage = withContext(Dispatchers.Default) {
                qrBitmap?.asImageBitmap()
            }

            _uiState.value.copy(
                networkState = networkState,
                serverStatus = serverStatus,
                activeServerPort = activePort,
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

    fun setClipboardMode(mode: ClipboardMode) {
        clipboardSessionStore.setMode(mode)
    }

    fun pushPhoneClipboard() {
        viewModelScope.launch {
            val result = clipboardBridge.pushCurrentPhoneClipboard()
            _clipboardActionResult.emit(result)
        }
    }

    fun addCustomClipboardText(text: String) {
        if (text.isNotBlank()) {
            clipboardSessionStore.addItem(text, ClipboardSessionStore.SOURCE_PHONE)
        }
    }

    fun copyItemToSystemClipboard(text: String) {
        clipboardBridge.copyToSystemClipboard(text)
    }

    fun removeClipboardItem(id: Long) {
        clipboardSessionStore.removeItem(id)
    }

    fun clearClipboardHistory() {
        clipboardSessionStore.clear()
    }

    fun handleSharedTextReceived(text: String) {
        val isRunning = _uiState.value.serverStatus == ServerStatus.RUNNING || _uiState.value.serverStatus == ServerStatus.RECONNECTING
        if (!isRunning) {
            _uiState.value = _uiState.value.copy(pendingSharedText = text)
            viewModelScope.launch {
                _clipboardActionResult.emit(ClipboardReadResult.Error("SERVER_STOPPED"))
            }
            return
        }

        if (clipboardSessionStore.mode.value == ClipboardMode.TWO_WAY) {
            clipboardSessionStore.addItem(text, ClipboardSessionStore.SOURCE_PHONE)
            viewModelScope.launch {
                _clipboardActionResult.emit(ClipboardReadResult.Success(ClipboardItem(0L, text, ClipboardSessionStore.SOURCE_PHONE, System.currentTimeMillis())))
            }
        } else {
            // Store pending shared text so UI dialog can ask user to enable Two-Way
            _uiState.value = _uiState.value.copy(pendingSharedText = text)
        }
    }

    fun confirmEnableTwoWayAndSendSharedText() {
        val text = _uiState.value.pendingSharedText ?: return
        clipboardSessionStore.setMode(ClipboardMode.TWO_WAY)
        clipboardSessionStore.addItem(text, ClipboardSessionStore.SOURCE_PHONE)
        _uiState.value = _uiState.value.copy(pendingSharedText = null)
        viewModelScope.launch {
            _clipboardActionResult.emit(ClipboardReadResult.Success(ClipboardItem(0L, text, ClipboardSessionStore.SOURCE_PHONE, System.currentTimeMillis())))
        }
    }

    fun dismissPendingSharedText() {
        _uiState.value = _uiState.value.copy(pendingSharedText = null)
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
        sessionRepository.revokeClientSession(sessionId)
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
    }
}
