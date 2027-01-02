package com.abasing.airslice.presentation.state

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.abasing.airslice.data.camera.LiveCameraManager
import com.abasing.airslice.domain.model.ServerStatus
import com.abasing.airslice.domain.repository.ServerRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * UI state for the Live Camera screen. Wraps the streaming manager's state
 * with the pieces that belong to the UI layer: camera permission and whether
 * the pairing server (which mints the desktop's camera grants) is up.
 */
data class LiveCameraUiState(
    val phase: LiveCameraManager.Phase = LiveCameraManager.Phase.IDLE,
    val error: String? = null,
    val cameraId: String = LiveCameraManager.CAMERA_FRONT,
    val availableCameras: List<String> = emptyList(),
    val mirrorPreview: Boolean = true,
    val torchOn: Boolean = false,
    val torchAvailable: Boolean = false,
    val profileId: String = "",
    val qualityId: String = "",
    val supportedProfiles: List<com.abasing.airslice.data.camera.LiveCameraProfiles.Profile> = emptyList(),
    val port: Int? = null,
    val clientName: String? = null,
    val streamWidth: Int = 0,
    val streamHeight: Int = 0,
    val streamFps: Int = 0,
    val encodedFps: Double = 0.0,
    val bitrateMbps: Double = 0.0,
    val droppedFrames: Long = 0,
    val localPreviewAvailable: Boolean = false,
    val deviceName: String = "",
    val hasCameraPermission: Boolean = false,
    val serverRunning: Boolean = false,
    val serverUrl: String? = null
)

@HiltViewModel
class LiveCameraViewModel @Inject constructor(
    application: Application,
    private val liveCameraManager: LiveCameraManager,
    private val serverRepository: ServerRepository
) : AndroidViewModel(application) {

    private val permissionState = MutableStateFlow(hasPermission())

    private val _uiState = MutableStateFlow(LiveCameraUiState())
    val uiState: StateFlow<LiveCameraUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                liveCameraManager.state,
                permissionState,
                serverRepository.serverStatus
            ) { camera, permission, serverStatus ->
                LiveCameraUiState(
                    phase = camera.phase,
                    error = camera.error,
                    cameraId = camera.cameraId,
                    availableCameras = camera.availableCameras,
                    mirrorPreview = camera.mirrorPreview,
                    torchOn = camera.torchOn,
                    torchAvailable = camera.torchAvailable,
                    profileId = camera.profileId,
                    qualityId = camera.qualityId,
                    supportedProfiles = camera.supportedProfiles,
                    port = camera.port,
                    clientName = camera.clientName,
                    streamWidth = camera.streamWidth,
                    streamHeight = camera.streamHeight,
                    streamFps = camera.streamFps,
                    encodedFps = camera.encodedFps,
                    bitrateMbps = camera.bitrateMbps,
                    droppedFrames = camera.droppedFrames,
                    localPreviewAvailable = camera.localPreviewAvailable,
                    deviceName = camera.deviceName,
                    hasCameraPermission = permission,
                    serverRunning = serverStatus == ServerStatus.RUNNING ||
                        serverStatus == ServerStatus.RECONNECTING,
                    serverUrl = null
                )
            }.collect { _uiState.value = it }
        }
    }

    fun refreshPermissionState() {
        permissionState.value = hasPermission()
    }

    /**
     * Starts Live Camera, bringing the pairing server up first when needed:
     * the desktop exchanges its camera grant through the authenticated HTTP
     * API, so without the server there is nothing to connect to.
     */
    fun start(context: Context) {
        if (!hasPermission()) {
            refreshPermissionState()
            return
        }
        viewModelScope.launch {
            if (serverRepository.serverStatus.value != ServerStatus.RUNNING &&
                serverRepository.serverStatus.value != ServerStatus.RECONNECTING
            ) {
                serverRepository.startServer(context)
                // Wait briefly for the engine to come up so the very first
                // grant request from the desktop does not race the socket.
                try {
                    serverRepository.serverStatus.first {
                        it == ServerStatus.RUNNING || it == ServerStatus.ERROR || it == ServerStatus.STOPPED
                    }
                } catch (_: Exception) {
                    // Status flow never settles; the camera can still start.
                }
            }
            ContextCompat.startForegroundService(
                context,
                android.content.Intent(
                    context,
                    com.abasing.airslice.service.LiveCameraService::class.java
                ).setAction(com.abasing.airslice.service.LiveCameraService.ACTION_START)
            )
        }
    }

    fun stop(context: Context) {
        context.startService(
            android.content.Intent(
                context,
                com.abasing.airslice.service.LiveCameraService::class.java
            ).setAction(com.abasing.airslice.service.LiveCameraService.ACTION_STOP)
        )
    }

    fun switchCamera() = liveCameraManager.switchCamera()

    /** Torch for the active camera; available only when the lens has a flash. */
    fun setTorch(on: Boolean) = liveCameraManager.setTorch(on)

    fun toggleMirror() = liveCameraManager.toggleMirrorPreview()

    fun setProfile(profileId: String) = liveCameraManager.setProfile(profileId)

    fun setQuality(qualityId: String) = liveCameraManager.setQuality(qualityId)

    fun attachPreviewView(view: androidx.camera.view.PreviewView) =
        liveCameraManager.attachPreviewView(view)

    fun detachPreviewView() = liveCameraManager.detachPreviewView()

    /** "PC connect" line copied to the clipboard. */
    fun connectionInfoText(): String {
        val s = _uiState.value
        val port = s.port ?: return "Live Camera is not running"
        return "AirSlice Live Camera — ${s.deviceName}\n" +
            "1. Open AirSlice on your Windows PC\n" +
            "2. Connect to this phone (${s.deviceName})\n" +
            "3. Click Live Camera\n" +
            "Camera stream port: $port"
    }

    private fun hasPermission(): Boolean = ContextCompat.checkSelfPermission(
        getApplication<Application>(),
        Manifest.permission.CAMERA
    ) == PackageManager.PERMISSION_GRANTED
}
