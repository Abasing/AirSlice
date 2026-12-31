package com.abasing.airslice.data.camera

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCharacteristics
import android.hardware.display.DisplayManager
import android.os.PowerManager
import android.view.OrientationEventListener
import android.util.Log
import android.util.Range
import android.util.Size
import android.view.Surface
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.qualifiers.ApplicationContext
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
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executor
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Orchestrates the Live Camera pipeline: CameraX capture, hardware encoding,
 * the client TCP server and the state the phone UI renders.
 *
 * Camera ownership lives with the foreground service's lifecycle
 * ([LifecycleOwner] passed to [start]) so streaming survives the app going to
 * background and the screen turning off, while every binding operation runs
 * on the main thread as CameraX requires.
 *
 * Binding falls back in priority order: display + encoder previews, then
 * encoder only (the phone shows a placeholder), then display only (the
 * feature reports that this device cannot stream) — the desktop stream wins
 * over the local preview when the hardware cannot serve both.
 *
 * Only one desktop streams at a time. A stalled session (no traffic for
 * [STALL_PREEMPT_MS]) is preempted by a fresh client so a reconnecting
 * desktop never locks itself out.
 */
@Singleton
class LiveCameraManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val connectedSessionManager: com.abasing.airslice.data.ConnectedSessionManager
) {
    companion object {
        private const val TAG = "LiveCameraManager"
        private const val STALL_PREEMPT_MS = 3_000L
        private const val STATS_INTERVAL_MS = 500L
        const val CAMERA_FRONT = "front"
        const val CAMERA_BACK = "back"
        private const val PROTOCOL_VERSION = 1
    }

    enum class Phase { IDLE, STARTING, WAITING_FOR_CLIENT, STREAMING, ERROR }

    data class LiveCameraState(
        val phase: Phase = Phase.IDLE,
        val error: String? = null,
        val cameraId: String = CAMERA_FRONT,
        val availableCameras: List<String> = listOf(CAMERA_FRONT, CAMERA_BACK),
        val mirrorPreview: Boolean = true,
        val torchOn: Boolean = false,
        val torchAvailable: Boolean = false,
        val profileId: String = LiveCameraProfiles.DEFAULT_PROFILE_ID,
        val qualityId: String = LiveCameraProfiles.DEFAULT_QUALITY_ID,
        val supportedProfiles: List<LiveCameraProfiles.Profile> = emptyList(),
        val port: Int? = null,
        val clientName: String? = null,
        val clientAddress: String? = null,
        val streamWidth: Int = 0,
        val streamHeight: Int = 0,
        val streamFps: Int = 0,
        val rotationDegrees: Int = 0,
        val encodedFps: Double = 0.0,
        val bitrateMbps: Double = 0.0,
        val droppedFrames: Long = 0,
        val totalFrames: Long = 0,
        val localPreviewAvailable: Boolean = false,
        val deviceName: String = android.os.Build.MODEL
    )

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.w(TAG, "Camera task failed: ${throwable.message}")
        transition { copy(phase = Phase.ERROR, error = throwable.message ?: "Unexpected camera error") }
    }
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob() + exceptionHandler)
    private val mainExecutor: Executor = ContextCompat.getMainExecutor(context)

    private val _state = MutableStateFlow(LiveCameraState())
    val state: StateFlow<LiveCameraState> = _state.asStateFlow()

    val grantManager = LiveCameraGrantManager()
    private val sessionListener: LiveCameraSession.Listener = object : LiveCameraSession.Listener {
        @Synchronized
        override fun onHello(session: LiveCameraSession, hello: JSONObject): LiveCameraSession.WelcomeResult {
            val s = _state.value
            if (!isRunning) {
                return LiveCameraSession.WelcomeResult.reject("Live Camera is not running on this device")
            }
            // Grant tokens gate the TCP handshake; they are only obtainable
            // through the authenticated HTTP API.
            if (!grantManager.redeem(hello.optString("token"))) {
                return LiveCameraSession.WelcomeResult.reject("Invalid or expired camera grant")
            }
            val protocol = hello.optInt("protocol", 0)
            if (protocol > PROTOCOL_VERSION) {
                return LiveCameraSession.WelcomeResult.reject("Client protocol $protocol is not supported")
            }
            val current = activeSession
            if (current != null && current.isOpen) {
                val stalled = System.currentTimeMillis() - current.lastActivityMs > STALL_PREEMPT_MS
                if (!stalled) {
                    return LiveCameraSession.WelcomeResult.reject(
                        "Camera is already streaming to another device"
                    )
                }
                Log.i(TAG, "Preempting stalled session from ${current.clientAddress}")
                current.close()
            }
            if (guestSink?.isOpen == true) {
                return LiveCameraSession.WelcomeResult.reject(
                    "Camera is already streaming to another device"
                )
            }
            activeSession = session
            session.authenticated = true
            _state.value = s.copy(
                phase = Phase.STREAMING,
                clientName = session.clientName,
                clientAddress = session.clientAddress
            )
            // The camera client is the same LAN peer that paired over HTTP;
            // surface it in the host UI as actively streaming.
            try {
                connectedSessionManager.updateClientActivity(
                    session.clientAddress,
                    com.abasing.airslice.domain.model.ClientActivityType.STREAMING_VIDEO,
                    "Live Camera"
                )
            } catch (_: Exception) {
                // Activity tracking is cosmetic; never block the stream.
            }
            return LiveCameraSession.WelcomeResult.ok(welcomeJson())
        }

        override fun onControlMessage(session: LiveCameraSession, message: JSONObject) {
            // Only the active session drives the camera; a superseded client
            // (preempted mid-handshake race) must not steer the stream.
            if (session !== activeSession) return
            when (message.optString("type")) {
                "start" -> {
                    val camera = message.optString("camera").ifBlank { _state.value.cameraId }
                    if (camera != _state.value.cameraId && _state.value.availableCameras.contains(camera)) {
                        _state.value = _state.value.copy(cameraId = camera)
                    }
                    message.optString("profile").takeIf { it.isNotBlank() }?.let { setProfile(it) }
                    message.optString("quality").takeIf { it.isNotBlank() }?.let { setQuality(it) }
                    scope.launch { bindCamera(includeEncoder = true) }
                }
                "switch-camera" -> {
                    switchCamera(message.optString("camera").ifBlank { null })
                }
                "set-profile" -> {
                    message.optString("profile").takeIf { it.isNotBlank() }?.let { setProfile(it) }
                    message.optString("quality").takeIf { it.isNotBlank() }?.let { setQuality(it) }
                }
                "set-mirror" -> setMirrorPreview(message.optBoolean("mirror", true))
                "set-torch" -> setTorch(message.optBoolean("on", false))
                "request-keyframe" -> encoder?.requestKeyframe()
            }
        }

        @Synchronized
        override fun onSessionClosed(session: LiveCameraSession) {
            if (activeSession === session) {
                activeSession = null
                encoder?.release()
                encoder = null
                resetStatsWindow()
                val stillListening = server.port != null
                _state.value = _state.value.copy(
                    phase = if (stillListening) Phase.WAITING_FOR_CLIENT else Phase.IDLE,
                    clientName = null,
                    clientAddress = null,
                    streamWidth = 0,
                    streamHeight = 0,
                    streamFps = 0,
                    encodedFps = 0.0,
                    bitrateMbps = 0.0
                )
                if (stillListening) {
                    scope.launch { rebindForStreaming() }
                }
            }
        }
    }

    private val server = LiveCameraServer(grantManager, sessionListener)
    private val encoderExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "AirSliceCameraEncoderSetup").apply { isDaemon = true }
    }
    // Guest JPEG conversion runs here: compressing frames on the main thread
    // would jank the phone UI at stream frame rates.
    private val guestFrameExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "AirSliceCameraGuestFrames").apply { isDaemon = true }
    }

    private var lifecycleOwner: LifecycleOwner? = null
    private var cameraProvider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var displayPreview: Preview? = null
    private var encoderPreview: Preview? = null
    @Volatile
    private var analysis: ImageAnalysis? = null
    private var attachedPreviewView: PreviewView? = null
    // Encoder and session are touched from the session IO threads, the
    // encoder executor and the main thread; reads are identity-checked so a
    // stale value only skips an operation, but make cross-thread writes
    // visible immediately.
    @Volatile
    private var encoder: LiveCameraEncoder? = null

    @Volatile
    private var activeSession: LiveCameraSession? = null

    /**
     * Browser-guest viewer for Live Camera. The guest web UI cannot open the
     * camera TCP port, so it consumes a JPEG preview instead: frames come
     * from an ImageAnalysis use case on the same camera, encoded straight
     * from the camera's own pixels (no H.264 decode/re-encode). WebCodecs is
     * not usable here because the phone serves plain HTTP, and browsers gate
     * that API to secure contexts.
     */
    interface GuestCameraSink {
        /** True while the consumer still reads the stream. */
        val isOpen: Boolean
        /** One JPEG frame, already rotated upright for display. */
        fun onJpeg(bytes: ByteArray)
    }

    @Volatile
    private var guestSink: GuestCameraSink? = null

    /** Horizontal flip applied to the guest JPEG stream at render time. */
    @Volatile
    private var guestMirror: Boolean = true

    /** Torch state of the active camera; reset whenever the camera rebinds. */
    @Volatile
    private var torchOn: Boolean = false
    private var statsJob: Job? = null
    private var displayListener: DisplayManager.DisplayListener? = null
    /**
     * Physical device tilt as a display-rotation equivalent. The DisplayManager
     * listener only fires when the system actually rotates the app (auto-rotate
     * on); with the rotation lock off the physical orientation still changes, so
     * the desktop view must follow the sensor instead.
     */
    private var orientationListener: OrientationEventListener? = null
    @Volatile
    private var sensorDisplayRotation: Int = -1
    private var thermalListener: PowerManager.OnThermalStatusChangedListener? = null

    // Encoder output statistics window.
    private var statsWindowFrames = 0L
    private var statsWindowBytes = 0L
    private var statsWindowStartMs = System.currentTimeMillis()

    /** Current adaptive bitrate scale relative to the profile base rate. */
    @Volatile
    private var adaptiveScale = 1.0
    /** Thermal ceiling applied on top of [adaptiveScale]. */
    @Volatile
    private var thermalCap = 1.0
    private var lastDropEpisodeAt = 0L

    // ---------------------------------------------------------------------
    // Lifecycle
    // ---------------------------------------------------------------------

    /**
     * Starts Live Camera: binds the camera to [owner]'s lifecycle and opens
     * the client TCP server. Camera permission must be granted by the caller.
     */
    @SuppressLint("MissingPermission")
    suspend fun start(owner: LifecycleOwner) {
        if (_state.value.phase != Phase.IDLE && _state.value.phase != Phase.ERROR) return
        _state.value = _state.value.copy(phase = Phase.STARTING, error = null)
        lifecycleOwner = owner
        try {
            val provider = withContext(Dispatchers.Main) {
                ProcessCameraProvider.getInstance(context).awaitCameraFuture()
            }
            cameraProvider = provider

            val cameras = availableCameras(provider)
            if (cameras.isEmpty()) {
                throw IllegalStateException("No camera is available on this device")
            }
            val initialCamera = cameras.firstOrNull { it == CAMERA_FRONT } ?: cameras.first()
            // The size gate reads the selected camera from the state, so
            // commit the initial camera before asking which profiles this
            // hardware can actually stream (otherwise a device without a
            // front camera would gate against the wrong lens and advertise
            // more than it supports).
            _state.value = _state.value.copy(cameraId = initialCamera)
            val profiles = supportedProfiles(DeviceEncoderCapabilities(), cameraSizeGate(provider))

            val port = withContext(Dispatchers.IO) { server.start() }
                ?: throw IllegalStateException("Could not open the camera stream port (8090-8110 busy)")

            _state.value = _state.value.copy(
                phase = Phase.WAITING_FOR_CLIENT,
                supportedProfiles = profiles,
                availableCameras = cameras,
                cameraId = initialCamera,
                port = port
            )
            bindCamera(includeEncoder = false)
            observeRotation()
            observeThermalStatus()
            startStatsLoop()
            Log.i(TAG, "Live camera started on port $port")
        } catch (e: Exception) {
            Log.w(TAG, "Live camera start failed: ${e.message}")
            server.stop()
            _state.value = _state.value.copy(phase = Phase.ERROR, error = friendlyStartError(e))
        }
    }

    /** Stops everything and releases the camera, encoder and server. */
    fun stop() {
        val session = activeSession
        activeSession = null
        session?.close()
        val guest = guestSink
        guestSink = null
        guest?.let { _ ->
            // The sink's socket is closed by its HTTP handler when it sees
            // the connection refused on the next write; nothing to call here
            // beyond dropping the reference so the analyzer stops.
        }
        val provider = cameraProvider
        if (provider != null) {
            val owner = lifecycleOwner
            scope.launch(Dispatchers.Main) {
                try {
                    provider.unbindAll()
                } catch (_: Exception) {
                    // Provider already gone.
                }
            }
        }
        cameraProvider = null
        lifecycleOwner = null
        camera = null
        displayPreview = null
        encoderPreview = null
        encoder?.release()
        encoder = null
        attachedPreviewView = null
        statsJob?.cancel()
        statsJob = null
        unregisterRotationListener()
        unregisterThermalListener()
        server.stop()
        grantManager.revokeAll()
        _state.value = LiveCameraState(deviceName = _state.value.deviceName)
        Log.i(TAG, "Live camera stopped")
    }

    // ---------------------------------------------------------------------
    // UI-driven controls
    // ---------------------------------------------------------------------

    /** Attaches the on-screen preview; safe to call repeatedly. */
    fun attachPreviewView(view: PreviewView) {
        attachedPreviewView = view
        displayPreview?.setSurfaceProvider(mainExecutor, view.surfaceProvider)
        transition { copy(localPreviewAvailable = displayPreview != null) }
    }

    fun detachPreviewView() {
        attachedPreviewView = null
        displayPreview?.setSurfaceProvider(null)
        transition { copy(localPreviewAvailable = false) }
    }

    /** Switches between the front and rear camera (rebinds the pipeline). */
    fun switchCamera(targetCamera: String? = null) {
        val current = _state.value
        if (current.phase != Phase.WAITING_FOR_CLIENT && current.phase != Phase.STREAMING) return
        val next = targetCamera ?: current.availableCameras.firstOrNull { it != current.cameraId }
        if (next == null || next == current.cameraId) return
        _state.value = current.copy(cameraId = next)
        scope.launch { rebindForStreaming() }
    }

    /**
     * Mirrors the phone's own preview and broadcasts the new state to the
     * streaming desktop. Mirror is one shared session setting: flipping on
     * either device (phone Flip button, desktop Mirror button) updates both
     * views — the desktop applies it at render time, so the encoded stream
     * itself is never re-encoded.
     */
    fun setMirrorPreview(mirror: Boolean) {
        transition { copy(mirrorPreview = mirror) }
        pushMirrorToClients()
    }

    fun toggleMirrorPreview() = setMirrorPreview(!_state.value.mirrorPreview)

    fun setProfile(profileId: String) {
        val current = _state.value
        if (current.supportedProfiles.none { it.id == profileId } || profileId == current.profileId) return
        _state.value = current.copy(profileId = profileId)
        if (current.phase == Phase.STREAMING) {
            scope.launch { rebindForStreaming() }
        }
    }

    fun setQuality(qualityId: String) {
        val current = _state.value
        if (LiveCameraProfiles.QUALITY_PRESETS.none { it.id == qualityId } || qualityId == current.qualityId) return
        _state.value = current.copy(qualityId = qualityId)
        applyEncoderBitrate()
    }

    /** True when the camera TCP server is listening for clients. */
    val isRunning: Boolean
        get() = _state.value.phase == Phase.WAITING_FOR_CLIENT || _state.value.phase == Phase.STREAMING

    /** Snapshot for the HTTP info endpoint. */
    fun infoJson(): JSONObject {
        val s = _state.value
        return JSONObject().apply {
            put("active", isRunning)
            if (isRunning) {
                put("port", server.port ?: 0)
                put("deviceName", s.deviceName)
                put("cameras", JSONArray(s.availableCameras))
                put("camera", s.cameraId)
                put("guestMirror", guestMirror)
                put("torchAvailable", torchAvailable())
                put("torch", torchOn)
                put("streamingToGuest", guestSink?.isOpen == true)
                put("rotation", s.rotationDegrees)
                put("profiles", profilesJsonArray(s.supportedProfiles))
                put("qualities", qualitiesJsonArray())
            }
        }
    }

    /** Issues a stream grant for an already-authenticated HTTP client. */
    fun issueGrant(): String? = if (isRunning) grantManager.issue() else null

    /**
     * Attaches a browser-guest JPEG viewer. Only one client streams at a
     * time: the guest is refused while a desktop session (or another guest)
     * owns the camera. Attaching rebinds the camera with an ImageAnalysis
     * use case that feeds the sink.
     */
    fun attachGuestSink(sink: GuestCameraSink, clientIp: String): Boolean {
        if (!isRunning) return false
        synchronized(this) {
            if (activeSession?.isOpen == true) return false
            if (guestSink?.isOpen == true) return false
            guestSink = sink
        }
        _state.value = _state.value.copy(
            phase = Phase.STREAMING,
            clientName = "Browser guest",
            clientAddress = clientIp
        )
        try {
            connectedSessionManager.updateClientActivity(
                clientIp,
                com.abasing.airslice.domain.model.ClientActivityType.STREAMING_VIDEO,
                "Live Camera"
            )
        } catch (_: Exception) {
            // Activity tracking is cosmetic; never block the stream.
        }
        scope.launch { bindCamera(includeEncoder = false, includeAnalysis = true) }
        return true
    }

    /** Removes a finished guest viewer and rebinds back to preview-only. */
    fun detachGuestSink(sink: GuestCameraSink) {
        synchronized(this) {
            if (guestSink === sink) {
                guestSink = null
            } else {
                return
            }
        }
        if (_state.value.phase == Phase.STREAMING) {
            _state.value = _state.value.copy(phase = Phase.WAITING_FOR_CLIENT, clientName = null, clientAddress = null)
        }
        scope.launch { rebindForStreaming() }
    }

    /** Mirror state of the guest JPEG stream (flipped at render time). */
    fun setGuestMirror(mirror: Boolean) {
        guestMirror = mirror
    }

    fun guestMirror(): Boolean = guestMirror

    /**
     * Torch for the active camera, driven from the phone UI or the streaming
     * desktop. Only meaningful when the active lens has a flash unit; the
     * state is reset on every camera rebind (a new Camera instance starts
     * dark) and broadcast to the viewer so both toggles agree.
     */
    fun setTorch(on: Boolean) {
        val cam = camera ?: return
        if (!cam.cameraInfo.hasFlashUnit()) return
        if (torchOn == on) return
        cam.cameraControl.enableTorch(on)
        torchOn = on
        transition { copy(torchOn = on) }
        pushTorchToClients()
    }

    /** Torch availability of the currently bound camera. */
    fun torchAvailable(): Boolean =
        camera?.cameraInfo?.hasFlashUnit() == true

    private fun pushTorchToClients() {
        val session = activeSession ?: return
        if (!session.isOpen) return
        session.sendControl(
            JSONObject().put("type", "torch").put("on", torchOn)
        )
    }

    // ---------------------------------------------------------------------
    // Camera binding
    // ---------------------------------------------------------------------

    private fun newDisplayPreview(): Preview {
        val preview = Preview.Builder().build()
        attachedPreviewView?.let { view ->
            preview.setSurfaceProvider(mainExecutor, view.surfaceProvider)
        }
        return preview
    }

    private fun newEncoderPreview(profile: LiveCameraProfiles.Profile): Preview {
        val builder = Preview.Builder()
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            Size(profile.width, profile.height),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                        )
                    )
                    .build()
            )
        if (profile.fps >= 60) {
            // High frame-rate capture needs the explicit target; 30 fps is the
            // default AE behavior and forcing it can hurt low-light exposure.
            builder.setTargetFrameRate(Range(60, 60))
        }
        val preview = builder.build()
        preview.setSurfaceProvider(encoderExecutor, encoderSurfaceProvider)
        return preview
    }

    /**
     * Binds the camera with the requested use-case combination, falling back
     * by priority. For a desktop session: display+encoder -> encoder-only ->
     * display-only. For a browser guest: display+analysis -> analysis-only.
     * Hardware that cannot serve both surfaces still streams.
     */
    private suspend fun bindCamera(includeEncoder: Boolean, includeAnalysis: Boolean = false) {
        val provider = cameraProvider ?: return
        val owner = lifecycleOwner ?: return
        withContext(Dispatchers.Main) {
            val cameraId = _state.value.cameraId
            val selector = selectorFor(cameraId)
            val profile = LiveCameraProfiles.profileByIdOrDefault(_state.value.profileId)

            provider.unbindAll()
            displayPreview = null
            encoderPreview = null
            analysis = null

            if (includeAnalysis) {
                // Guest JPEG path: analysis + display, then analysis-only.
                val display = newDisplayPreview()
                val guestCase = newGuestAnalysis()
                val first = runCatching {
                    provider.bindToLifecycle(owner, selector, display, guestCase)
                }
                if (first.isSuccess) {
                    acceptBinding(display, null, first.getOrThrow())
                    return@withContext
                }
                Log.w(TAG, "Guest display+analysis bind failed (${first.exceptionOrNull()?.message}); analysis only")
                provider.unbindAll()
                val guestOnly = newGuestAnalysis()
                val second = runCatching {
                    provider.bindToLifecycle(owner, selector, guestOnly)
                }
                if (second.isSuccess) {
                    acceptBinding(null, null, second.getOrThrow())
                    return@withContext
                }
                _state.value = _state.value.copy(
                    phase = Phase.ERROR,
                    error = friendlyBindError(second.exceptionOrNull() ?: IllegalStateException("bind failed"))
                )
                return@withContext
            }

            if (includeEncoder) {
                // 1. Display + encoder.
                val display = newDisplayPreview()
                val encoderCase = newEncoderPreview(profile)
                val first = runCatching {
                    provider.bindToLifecycle(owner, selector, display, encoderCase)
                }
                if (first.isSuccess) {
                    acceptBinding(display, encoderCase, first.getOrThrow())
                    return@withContext
                }
                Log.w(TAG, "Dual preview bind failed (${first.exceptionOrNull()?.message}); encoder only")

                // 2. Encoder only — the desktop stream outranks the phone preview.
                provider.unbindAll()
                val encoderOnly = newEncoderPreview(profile)
                val second = runCatching {
                    provider.bindToLifecycle(owner, selector, encoderOnly)
                }
                if (second.isSuccess) {
                    acceptBinding(null, encoderOnly, second.getOrThrow())
                    return@withContext
                }
                Log.w(TAG, "Encoder-only bind failed (${second.exceptionOrNull()?.message})")

                // 3. Display only; the pending client is told it cannot stream.
                provider.unbindAll()
                val displayOnly = newDisplayPreview()
                val third = runCatching {
                    provider.bindToLifecycle(owner, selector, displayOnly)
                }
                if (third.isSuccess) {
                    acceptBinding(displayOnly, null, third.getOrThrow())
                    reportSessionBindFailure(first.exceptionOrNull() ?: second.exceptionOrNull())
                    return@withContext
                }
                _state.value = _state.value.copy(
                    phase = Phase.ERROR,
                    error = friendlyBindError(third.exceptionOrNull() ?: IllegalStateException("bind failed"))
                )
                return@withContext
            }

            // Display-only path (no client yet).
            val display = newDisplayPreview()
            try {
                val bound = provider.bindToLifecycle(owner, selector, display)
                acceptBinding(display, null, bound)
            } catch (e: Exception) {
                _state.value = _state.value.copy(phase = Phase.ERROR, error = friendlyBindError(e))
            }
        }
    }

    private fun acceptBinding(display: Preview?, encoderCase: Preview?, camera: Camera) {
        displayPreview = display
        encoderPreview = encoderCase
        this.camera = camera
        // A new Camera instance starts with the torch off.
        torchOn = false
        transition {
            copy(
                localPreviewAvailable = display != null && attachedPreviewView != null,
                rotationDegrees = currentRotationDegrees(),
                torchOn = false,
                torchAvailable = torchAvailable()
            )
        }
        pushRotationToClients()
    }

    private fun reportSessionBindFailure(cause: Throwable?) {
        val session = activeSession ?: return
        Log.w(TAG, "Streaming bind rejected on this device: ${cause?.message}")
        if (session.isOpen) {
            session.sendControl(
                JSONObject()
                    .put("type", "error")
                    .put("error", "This device cannot stream the camera while the phone preview is active")
                    .put("fatal", true)
            )
            session.close()
        }
    }

    /** Rebinds with the encoder attached iff a desktop streams, or the
     *  guest analysis attached iff a browser guest streams. */
    private suspend fun rebindForStreaming() {
        val guest = guestSink?.isOpen == true
        bindCamera(
            includeEncoder = !guest && activeSession?.isOpen == true,
            includeAnalysis = guest
        )
    }

    private fun selectorFor(cameraId: String): CameraSelector = when (cameraId) {
        CAMERA_BACK -> CameraSelector.DEFAULT_BACK_CAMERA
        else -> CameraSelector.DEFAULT_FRONT_CAMERA
    }

    /** Analysis use case feeding the browser-guest JPEG stream. */
    private fun newGuestAnalysis(): ImageAnalysis {
        val analysis = ImageAnalysis.Builder()
            .setTargetResolution(android.util.Size(640, 480))
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
        // KEEP_ONLY_LATEST already drops backlog; the dedicated thread keeps
        // the conversion off the main loop.
        analysis.setAnalyzer(guestFrameExecutor) { image ->
            try {
                deliverGuestFrame(image)
            } catch (e: Exception) {
                Log.w(TAG, "Guest frame failed: ${e.message}")
            } finally {
                image.close()
            }
        }
        this.analysis = analysis
        return analysis
    }

    /**
     * Converts the latest camera frame to an upright JPEG for the guest:
     * CameraX gives a display-corrected bitmap, the manager's rotation makes
     * it upright for a landscape viewer, and the guest mirror flips it at
     * render time on the browser side (the sink carries an upright image).
     */
    private fun deliverGuestFrame(image: ImageProxy) {
        val sink = guestSink ?: return
        if (!sink.isOpen) return
        val bitmap = image.toBitmap()
        val rotation = currentRotationDegrees()
        val matrix = android.graphics.Matrix()
        if (rotation != 0) matrix.postRotate(rotation.toFloat())
        if (guestMirror) {
            matrix.postScale(-1f, 1f)
        }
        val upright = if (rotation != 0 || guestMirror) {
            android.graphics.Bitmap.createBitmap(
                bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true
            )
        } else {
            bitmap
        }
        val buffer = java.io.ByteArrayOutputStream()
        upright.compress(android.graphics.Bitmap.CompressFormat.JPEG, 72, buffer)
        sink.onJpeg(buffer.toByteArray())
    }

    /**
     * CameraX surface request for the encoder path: create the AVC encoder at
     * exactly the requested size, tell the client what is coming, and feed
     * samples to the active session. Each request owns a fresh encoder — a
     * rebind cancels the previous request, whose callback releases its encoder.
     */
    private val encoderSurfaceProvider = Preview.SurfaceProvider { request ->
        val session = activeSession
        if (session == null || !session.isOpen) {
            request.willNotProvideSurface()
            return@SurfaceProvider
        }
        val size = request.resolution
        val s = _state.value
        val profile = LiveCameraProfiles.profileByIdOrDefault(s.profileId)
        val quality = LiveCameraProfiles.qualityById(s.qualityId)
        val bitrate = LiveCameraProfiles.bitrateFor(profile, quality)
        encoderExecutor.execute {
            encoder?.release()
            val fresh = LiveCameraEncoder(
                width = size.width,
                height = size.height,
                fps = profile.fps,
                bitrateBps = bitrate,
                onSample = { sample -> onEncodedSample(sample, session) },
                onError = { message -> scope.launch { handleEncoderError(message) } }
            )
            val surface = fresh.start()
            if (surface == null) {
                request.willNotProvideSurface()
                if (encoder === fresh) encoder = null
                scope.launch {
                    session.sendControl(
                        JSONObject()
                            .put("type", "error")
                            .put("error", "The camera encoder failed to start")
                            .put("fatal", true)
                    )
                    session.close()
                }
                return@execute
            }
            encoder = fresh
            adaptiveScale = 1.0
            resetStatsWindow()
            transition { copy(streamWidth = size.width, streamHeight = size.height, streamFps = profile.fps) }
            session.sendControl(streamStartJson(size.width, size.height, profile.fps, bitrate))
            request.provideSurface(surface, encoderExecutor) { result ->
                // Surface returned: session reconfigured or client gone.
                if (encoder === fresh) {
                    fresh.release()
                    encoder = null
                }
            }
        }
    }

    private fun streamStartJson(width: Int, height: Int, fps: Int, bitrate: Int): JSONObject {
        val s = _state.value
        return JSONObject().apply {
            put("type", "stream-start")
            put("camera", s.cameraId)
            put("width", width)
            put("height", height)
            put("fps", fps)
            put("rotation", currentRotationDegrees())
            put("bitrate", bitrate)
            put("mirrorPreview", s.mirrorPreview)
            put("torchAvailable", torchAvailable())
            put("torch", torchOn)
        }
    }

    private fun onEncodedSample(sample: LiveCameraWire.H264Sample, session: LiveCameraSession) {
        if (!session.isOpen) return
        session.enqueueSample(sample)
        // The drain thread counts; the Main stats loop snapshots and resets.
        synchronized(this) {
            statsWindowFrames++
            statsWindowBytes += sample.data.size
        }
        // Backpressure feedback: step the encoder bitrate down when frames
        // are being dropped; the stats loop steps it back up when stable.
        if (session.sendQueue.isDropping()) {
            val now = System.currentTimeMillis()
            if (now - lastDropEpisodeAt > 1_000) {
                lastDropEpisodeAt = now
                if (adaptiveScale > 0.2) {
                    adaptiveScale = (adaptiveScale * 0.7).coerceAtLeast(0.2)
                    applyEncoderBitrate()
                }
            }
        }
    }

    private fun applyEncoderBitrate() {
        val s = _state.value
        val profile = LiveCameraProfiles.profileByIdOrDefault(s.profileId)
        val quality = LiveCameraProfiles.qualityById(s.qualityId)
        val scale = adaptiveScale.coerceAtMost(thermalCap)
        val target = (LiveCameraProfiles.bitrateFor(profile, quality) * scale).toInt()
        encoder?.setBitrate(target)
    }

    private fun handleEncoderError(message: String) {
        Log.w(TAG, "Encoder error: $message")
        val session = activeSession
        if (session != null && session.isOpen) {
            session.sendControl(
                JSONObject().put("type", "error").put("error", message).put("fatal", true)
            )
            session.close()
        }
        _state.value = _state.value.copy(
            phase = Phase.WAITING_FOR_CLIENT,
            streamWidth = 0, streamHeight = 0, streamFps = 0
        )
    }

    // ---------------------------------------------------------------------
    // Session handling
    // ---------------------------------------------------------------------

    private fun welcomeJson(): JSONObject {
        val s = _state.value
        return JSONObject().apply {
            put("type", "welcome")
            put("protocol", PROTOCOL_VERSION)
            put("device", s.deviceName)
            put("cameras", JSONArray(s.availableCameras))
            put("camera", s.cameraId)
            put("profile", s.profileId)
            put("quality", s.qualityId)
            put("mirrorPreview", s.mirrorPreview)
            put("torchAvailable", torchAvailable())
            put("torch", torchOn)
            put("profiles", profilesJsonArray(s.supportedProfiles))
            put("qualities", qualitiesJsonArray())
        }
    }

    private fun profilesJsonArray(profiles: List<LiveCameraProfiles.Profile>): JSONArray =
        JSONArray().apply {
            profiles.forEach { p ->
                put(
                    JSONObject()
                        .put("id", p.id)
                        .put("label", p.label)
                        .put("width", p.width)
                        .put("height", p.height)
                        .put("fps", p.fps)
                )
            }
        }

    private fun qualitiesJsonArray(): JSONArray = JSONArray().apply {
        LiveCameraProfiles.QUALITY_PRESETS.forEach { q ->
            put(JSONObject().put("id", q.id).put("label", q.label))
        }
    }

    // ---------------------------------------------------------------------
    // Rotation, stats, helpers
    // ---------------------------------------------------------------------

    /** Clockwise rotation the viewer applies for an upright image. */
    fun currentRotationDegrees(): Int {
        val cam = camera ?: return 0
        val sensor = try {
            cam.cameraInfo.sensorRotationDegrees
        } catch (_: Exception) {
            0
        }
        val display = displayRotationDegrees()
        return if (_state.value.cameraId == CAMERA_BACK) {
            ((sensor - display) % 360 + 360) % 360
        } else {
            ((sensor + display) % 360 + 360) % 360
        }
    }

    /**
     * The rotation a landscape viewer needs to compensate. Prefers the
     * sensor-derived tilt (works with the system rotation lock off); the
     * display value is only a fallback until the first sensor reading.
     */
    private fun displayRotationDegrees(): Int {
        val sensor = sensorDisplayRotation
        if (sensor >= 0) return sensor
        return try {
            val manager = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
            val display = manager.getDisplay(android.view.Display.DEFAULT_DISPLAY) ?: return 0
            when (display.rotation) {
                Surface.ROTATION_90 -> 90
                Surface.ROTATION_180 -> 180
                Surface.ROTATION_270 -> 270
                else -> 0
            }
        } catch (_: Exception) {
            0
        }
    }

    private fun observeRotation() {
        if (displayListener != null || orientationListener != null) return
        try {
            val manager = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
            val listener = object : DisplayManager.DisplayListener {
                override fun onDisplayAdded(displayId: Int) = Unit
                override fun onDisplayRemoved(displayId: Int) = Unit
                override fun onDisplayChanged(displayId: Int) {
                    if (displayId != android.view.Display.DEFAULT_DISPLAY) return
                    scope.launch {
                        delay(150) // Let the system settle before re-reading rotation.
                        val rotation = currentRotationDegrees()
                        if (rotation != _state.value.rotationDegrees) {
                            transition { copy(rotationDegrees = rotation) }
                            pushRotationToClients()
                        }
                    }
                }
            }
            manager.registerDisplayListener(listener, null)
            displayListener = listener
        } catch (_: Exception) {
            // Rotation updates are best effort; the stream still carries the
            // rotation captured at stream-start.
        }
        // Physical tilt, independent of the system rotation lock: the viewer
        // must rotate when the phone turns landscape even if the phone UI
        // stays portrait. Debounced, and only pushed on an actual change.
        try {
            val listener = object : OrientationEventListener(
                context.applicationContext,
                android.hardware.SensorManager.SENSOR_DELAY_NORMAL
            ) {
                override fun onOrientationChanged(orientation: Int) {
                    if (orientation == ORIENTATION_UNKNOWN) return
                    // OrientationEventListener contract (framework javadoc):
                    // 0 = natural, 90 = LEFT side up, 180 = upside down,
                    // 270 = RIGHT side up. Display.getRotation() counts the
                    // device's rotation COUNTERCLOCKWISE (ROTATION_90 = right
                    // side up), so the sensor and display values are swapped:
                    // 90 sensor -> 270 display, 270 sensor -> 90 display.
                    val displayEquivalent = when (orientation) {
                        in 45..134 -> 270
                        in 135..224 -> 180
                        in 225..314 -> 90
                        else -> 0
                    }
                    if (displayEquivalent == sensorDisplayRotation) return
                    sensorDisplayRotation = displayEquivalent
                    scope.launch {
                        delay(300) // Let the device settle before re-reading rotation.
                        val rotation = currentRotationDegrees()
                        if (rotation != _state.value.rotationDegrees) {
                            transition { copy(rotationDegrees = rotation) }
                            pushRotationToClients()
                        }
                    }
                }
            }
            listener.enable()
            orientationListener = listener
        } catch (_: Exception) {
            // Sensorless devices keep the display-based fallback above.
        }
    }

    private fun unregisterRotationListener() {
        displayListener?.let {
            try {
                val manager = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
                manager.unregisterDisplayListener(it)
            } catch (_: Exception) {
                // Already unregistered.
            }
        }
        displayListener = null
        orientationListener?.let {
            try {
                it.disable()
            } catch (_: Exception) {
                // Already disabled.
            }
        }
        orientationListener = null
        sensorDisplayRotation = -1
    }

    /**
     * Watches the device's thermal status. Prolonged camera + encode + AP
     * work throttles the SoC within minutes; the honest mitigation is to
     * spend fewer bits (buffers drain instead of filling) before the
     * hardware governor cuts frame delivery anyway.
     */
    private fun observeThermalStatus() {
        if (thermalListener != null) return
        try {
            val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            val listener = PowerManager.OnThermalStatusChangedListener { status ->
                // Listener callbacks arrive on an arbitrary thread; touch only
                // volatile state and let the stats loop apply the change.
                thermalCap = when (status) {
                    PowerManager.THERMAL_STATUS_SEVERE -> 0.6
                    PowerManager.THERMAL_STATUS_CRITICAL -> 0.4
                    PowerManager.THERMAL_STATUS_EMERGENCY,
                    PowerManager.THERMAL_STATUS_SHUTDOWN -> 0.25
                    else -> 1.0
                }
                applyEncoderBitrate()
            }
            power.addThermalStatusListener(listener)
            thermalListener = listener
        } catch (_: Exception) {
            // Thermal signals are best effort.
        }
    }

    private fun unregisterThermalListener() {
        thermalListener?.let {
            try {
                val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
                power.removeThermalStatusListener(it)
            } catch (_: Exception) {
                // Already unregistered.
            }
        }
        thermalListener = null
        thermalCap = 1.0
    }

    private fun pushRotationToClients() {
        val session = activeSession ?: return
        if (!session.isOpen) return
        session.sendControl(
            JSONObject().put("type", "rotation").put("rotation", _state.value.rotationDegrees)
        )
    }

    private fun pushMirrorToClients() {
        val session = activeSession ?: return
        if (!session.isOpen) return
        session.sendControl(
            JSONObject().put("type", "mirror").put("mirror", _state.value.mirrorPreview)
        )
    }

    @Synchronized
    private fun resetStatsWindow() {
        statsWindowFrames = 0
        statsWindowBytes = 0
        statsWindowStartMs = System.currentTimeMillis()
    }

    /** Atomically reads and clears the stats window (drain thread counts in). */
    @Synchronized
    private fun snapshotAndResetStatsWindow(): Triple<Long, Long, Long> {
        val frames = statsWindowFrames
        val bytes = statsWindowBytes
        val startMs = statsWindowStartMs
        statsWindowFrames = 0
        statsWindowBytes = 0
        statsWindowStartMs = System.currentTimeMillis()
        return Triple(frames, bytes, startMs)
    }

    private fun startStatsLoop() {
        statsJob?.cancel()
        statsJob = scope.launch {
            while (isRunning || _state.value.phase == Phase.STARTING) {
                delay(STATS_INTERVAL_MS)
                val (windowFrames, windowBytes, windowStartMs) = snapshotAndResetStatsWindow()
                val elapsed = (System.currentTimeMillis() - windowStartMs).coerceAtLeast(1)
                val fps = windowFrames * 1000.0 / elapsed
                val mbps = windowBytes * 8.0 / 1_000_000.0 / (elapsed / 1000.0)
                val session = activeSession
                val dropped = session?.sendQueue?.stats?.dropped ?: 0
                // Stable link: gently recover bitrate after an adaptation dip.
                if (adaptiveScale < 1.0 && dropped == 0L) {
                    adaptiveScale = (adaptiveScale + 0.15).coerceAtMost(1.0)
                    applyEncoderBitrate()
                }
                transition {
                    copy(
                        encodedFps = if (phase == Phase.STREAMING) fps else 0.0,
                        bitrateMbps = if (phase == Phase.STREAMING) mbps else 0.0,
                        droppedFrames = dropped,
                        totalFrames = totalFrames + windowFrames
                    )
                }
            }
        }
    }

    private fun availableCameras(provider: ProcessCameraProvider): List<String> {
        val result = mutableListOf<String>()
        try {
            if (provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) result.add(CAMERA_FRONT)
        } catch (_: Exception) {
            // Front camera unavailable.
        }
        try {
            if (provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) result.add(CAMERA_BACK)
        } catch (_: Exception) {
            // Rear camera unavailable.
        }
        return result
    }

    /** Coarse camera-side size gate via Camera2 stream configuration maps. */
    private fun cameraSizeGate(@Suppress("UNUSED_PARAMETER") provider: ProcessCameraProvider): CameraSizeCapabilities {
        return object : CameraSizeCapabilities {
            override fun supports(width: Int, height: Int): Boolean {
                return try {
                    val manager =
                        context.getSystemService(Context.CAMERA_SERVICE) as android.hardware.camera2.CameraManager
                    val wantedFacing = if (_state.value.cameraId == CAMERA_FRONT) {
                        android.hardware.camera2.CameraCharacteristics.LENS_FACING_FRONT
                    } else {
                        android.hardware.camera2.CameraCharacteristics.LENS_FACING_BACK
                    }
                    val cameraId = manager.cameraIdList.firstOrNull { id ->
                        manager.getCameraCharacteristics(id)
                            .get(android.hardware.camera2.CameraCharacteristics.LENS_FACING) == wantedFacing
                    } ?: return true
                    val map = manager.getCameraCharacteristics(cameraId)
                        .get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: return true
                    // SurfaceTexture output sizes are the sizes CameraX can
                    // drive a Preview-into-encoder stream at.
                    val sizes = map.getOutputSizes(SurfaceTexture::class.java)
                    sizes.any { it.width >= width && it.height >= height }
                } catch (_: Exception) {
                    true
                }
            }
        }
    }

    private fun friendlyStartError(e: Exception): String = when (e) {
        is SecurityException -> "Camera permission is required for Live Camera"
        is IllegalStateException -> e.message ?: "Could not start Live Camera"
        else -> "Could not start Live Camera: ${e.message ?: e.javaClass.simpleName}"
    }

    private fun friendlyBindError(e: Throwable?): String {
        val text = e?.message ?: e?.toString() ?: "bind failed"
        return when {
            text.contains("in use", ignoreCase = true) -> "Camera is in use by another app"
            text.contains("MAX_STREAM", ignoreCase = true) -> "This device cannot stream the camera"
            else -> "Camera error: $text"
        }
    }

    private inline fun transition(update: LiveCameraState.() -> LiveCameraState) {
        _state.value = _state.value.update()
    }
}

/** Awaits a CameraX ListenableFuture without blocking a thread. */
private suspend fun <T> ListenableFuture<T>.awaitCameraFuture(): T =
    suspendCancellableCoroutine { cont ->
        addListener({
            try {
                cont.resume(get())
            } catch (e: java.util.concurrent.ExecutionException) {
                cont.resumeWithException(e.cause ?: e)
            } catch (e: Exception) {
                cont.resumeWithException(e)
            }
        }, Executor { it.run() })
    }
