package com.abasing.airslice.data

import android.content.Context
import android.util.Log
import com.abasing.airslice.data.camera.LiveCameraManager
import com.abasing.airslice.domain.model.ApprovalStatus
import com.abasing.airslice.domain.model.ClientActivityType
import com.abasing.airslice.domain.model.ServerStatus
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URLDecoder
import java.nio.channels.Channels
import java.util.Collections
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.GZIPOutputStream
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton
import com.abasing.airslice.domain.model.AppLanguage
import com.abasing.airslice.data.repository.SettingsRepositoryImpl
import com.abasing.airslice.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.first

@Singleton
class LocalServerEngine @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val fileManager: FileManager,
    private val thumbnailGenerator: ThumbnailGenerator,
    private val securityManager: SecurityManager,
    private val videoStreamDataSource: VideoStreamDataSource,
    private val networkInfoProvider: NetworkInfoProvider,
    private val connectionApprovalManager: ConnectionApprovalManager,
    private val connectedSessionManager: ConnectedSessionManager,
    private val uploadApprovalManager: UploadApprovalManager,
    private val serverDispatchers: ServerDispatchers,
    private val directBufferPool: DirectBufferPool,
    private val fileAccessTracker: FileAccessTracker,
    private val settingsRepository: SettingsRepository,
    private val hotspotClientTracker: HotspotClientTracker,
    private val mp4TrackAnalyzer: Mp4TrackAnalyzer,
    private val deviceFolderAccessManager: DeviceFolderAccessManager,
    private val liveCameraManager: com.abasing.airslice.data.camera.LiveCameraManager
) {

    private var serverSocket: ServerSocket? = null

    // SupervisorJob + a logging handler: one failed connection coroutine must
    // never cancel its siblings. With a plain Job a single unhandled exception
    // in any launched child killed the ENTIRE engine scope — the accept loop
    // died, every guest dropped, and the UI kept reporting the server as
    // RUNNING, which the field reports describe as "frequent connection lost
    // out of nowhere". Failures are now contained per connection.
    private val engineExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.w("LocalServerEngine", "Background server task failed: ${throwable.message}")
    }
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob() + engineExceptionHandler)
    private var serverJob: Job? = null

    private val _serverStatus = MutableStateFlow(ServerStatus.STOPPED)
    val serverStatus: StateFlow<ServerStatus> = _serverStatus.asStateFlow()

    private val _activePort = MutableStateFlow<Int?>(null)
    val activePort: StateFlow<Int?> = _activePort.asStateFlow()

    private var _serverStartTimeMillis: Long = 0L
    val serverStartTimeMillis: Long
        get() = _serverStartTimeMillis

    fun setReconnectingStatus(isReconnecting: Boolean) {
        if (isReconnecting && _serverStatus.value == ServerStatus.RUNNING) {
            _serverStatus.value = ServerStatus.RECONNECTING
        } else if (!isReconnecting && _serverStatus.value == ServerStatus.RECONNECTING) {
            _serverStatus.value = ServerStatus.RUNNING
        }
    }

    /**
     * Per-device folder access (2026 redesign): null = the device sees the
     * host's standard share; non-null = only those folders. Every serving
     * endpoint funnels through isWithinDeviceScope so a device with a tailored
     * list can neither list, stream, view nor upload outside it.
     */
    private fun isWithinDeviceScope(clientIp: String, target: File): Boolean {
        val allowed = deviceFolderAccessManager.allowedFoldersFor(clientIp) ?: return true
        return try {
            val canonicalTarget = target.canonicalFile
            allowed.any { root ->
                val dir = File(root).canonicalFile
                canonicalTarget.path == dir.path ||
                    FileAccessBoundary.isWithinRoot(dir.path, canonicalTarget.path)
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun sendDeviceForbidden(outputStream: OutputStream, acceptEncoding: String?) {
        sendJsonResponse(
            outputStream,
            "{\"success\":false,\"error\":\"This folder is not available to your device\"}",
            403, "Forbidden", acceptEncoding
        )
    }

    /** Page loads (not API calls) from a blocked device get the dedicated notice. */
    private fun rawPathSafeIsPageRequest(fullUrl: String): Boolean {
        val path = fullUrl.substringBefore("?")
        return path == "/" || path == "/index.html"
    }

    /**
     * Self-contained guest-limit page: a new device opening a pinless host
     * whose concurrency cap is full sees why it cannot connect, mirroring the
     * blocked-device notice. No scripts, no assets — stands on its own.
     */
    private fun sendGuestLimitPage(outputStream: OutputStream, acceptEncoding: String?) {
        val html = """
            <!DOCTYPE html>
            <html lang="en">
            <head>
            <meta charset="UTF-8">
            <meta name="viewport" content="width=device-width, initial-scale=1.0">
            <title>AirSlice — Guest limit reached</title>
            <style>
                :root { color-scheme: dark; }
                body { margin: 0; min-height: 100vh; display: flex; align-items: center; justify-content: center;
                       background: #000; color: #f5f5f7; font-family: -apple-system, 'Segoe UI', Roboto, sans-serif; }
                .card { max-width: 420px; margin: 24px; padding: 36px 32px; border-radius: 24px;
                        background: #101012; border: 1px solid #232326; text-align: center; }
                .glyph { width: 52px; height: 52px; margin: 0 auto 18px; border-radius: 16px;
                         background: rgba(255,159,10,.14); display: flex; align-items: center; justify-content: center; }
                h1 { font-size: 20px; margin: 0 0 8px; font-weight: 700; }
                p { font-size: 14px; line-height: 1.55; margin: 0; color: #a1a1a6; }
            </style>
            </head>
            <body>
            <div class="card">
                <div class="glyph">
                    <svg viewBox="0 0 24 24" width="26" height="26" fill="none" stroke="#ff9f0a" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
                        <path d="M17 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2"/>
                        <circle cx="9" cy="7" r="4"/>
                        <path d="M23 21v-2a4 4 0 0 0-3-3.87"/>
                        <path d="M16 3.13a4 4 0 0 1 0 7.75"/>
                    </svg>
                </div>
                <h1>Guest limit reached</h1>
                <p>The host's limit for connected devices is full right now. Ask the host to disconnect a device, then try again.</p>
            </div>
            </body>
            </html>
        """.trimIndent()
        val bodyBytes = html.toByteArray(Charsets.UTF_8)
        val sb = StringBuilder()
        sb.append("HTTP/1.1 403 Forbidden\r\n")
        sb.append("Content-Type: text/html; charset=UTF-8\r\n")
        sb.append("Content-Length: ").append(bodyBytes.size).append("\r\n")
        sb.append("Cache-Control: no-cache, no-store, must-revalidate, max-age=0\r\n")
        sb.append("Connection: close\r\n\r\n")
        try {
            outputStream.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
            outputStream.write(bodyBytes)
            outputStream.flush()
        } catch (_: Exception) {
            // Client already gone — nothing to recover
        }
    }

    /**
     * Self-contained blocked-device page: a blocked guest opening the host URL
     * sees a clear, styled explanation instead of raw JSON or — worse — the
     * guest interface. No scripts, no assets: the blocklist gate runs before
     * any asset route, so this page must stand entirely on its own.
     */
    private fun sendBlockedDevicePage(outputStream: OutputStream, acceptEncoding: String?) {
        val html = """
            <!DOCTYPE html>
            <html lang="en">
            <head>
            <meta charset="UTF-8">
            <meta name="viewport" content="width=device-width, initial-scale=1.0">
            <title>AirSlice — Access blocked</title>
            <style>
                :root { color-scheme: dark; }
                body { margin: 0; min-height: 100vh; display: flex; align-items: center; justify-content: center;
                       background: #000; color: #f5f5f7; font-family: -apple-system, 'Segoe UI', Roboto, sans-serif; }
                .card { max-width: 420px; margin: 24px; padding: 36px 32px; border-radius: 24px;
                        background: #101012; border: 1px solid #232326; text-align: center; }
                .glyph { width: 52px; height: 52px; margin: 0 auto 18px; border-radius: 16px;
                         background: rgba(255,69,58,.14); display: flex; align-items: center; justify-content: center; }
                h1 { font-size: 20px; margin: 0 0 8px; font-weight: 700; }
                p { font-size: 14px; line-height: 1.55; margin: 0; color: #a1a1a6; }
            </style>
            </head>
            <body>
            <div class="card">
                <div class="glyph">
                    <svg viewBox="0 0 24 24" width="26" height="26" fill="none" stroke="#ff453a" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
                        <path d="M10.29 3.86L1.82 18a2 2 0 0 0 1.71 3h16.94a2 2 0 0 0 1.71-3L13.71 3.86a2 2 0 0 0-3.42 0z"/>
                        <line x1="12" y1="9" x2="12" y2="13"/>
                        <line x1="12" y1="17" x2="12.01" y2="17"/>
                    </svg>
                </div>
                <h1>Access blocked</h1>
                <p>This device has been blocked by the host. If you believe this is a mistake, ask them to remove the block, then try pairing again.</p>
            </div>
            </body>
            </html>
        """.trimIndent()
        // 403 framing, CRLF-terminated: the keep-alive patcher must find the
        // header terminator, and the status must not lie about access.
        val bodyBytes = html.toByteArray(Charsets.UTF_8)
        val sb = StringBuilder()
        sb.append("HTTP/1.1 403 Forbidden\r\n")
        sb.append("Content-Type: text/html; charset=UTF-8\r\n")
        sb.append("Content-Length: ").append(bodyBytes.size).append("\r\n")
        sb.append("Cache-Control: no-cache, no-store, must-revalidate, max-age=0\r\n")
        sb.append("Connection: close\r\n\r\n")
        try {
            outputStream.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
            outputStream.write(bodyBytes)
            outputStream.flush()
        } catch (_: Exception) {
            // Client already gone — nothing to recover
        }
    }

    private val activeConnections: MutableSet<Closeable> =
        Collections.synchronizedSet(HashSet())

    val activeClientSockets: MutableSet<Socket> =
        Collections.newSetFromMap(ConcurrentHashMap())

    private val hostUrlChangeHandler = HostUrlChangeHandler(
        securityManager = securityManager,
        connectedSessionManager = connectedSessionManager,
        connectionApprovalManager = connectionApprovalManager,
        hotspotClientTracker = hotspotClientTracker,
        activeClientSockets = activeClientSockets
    )

    @Synchronized
    fun startServer(port: Int): Boolean {
        if (_serverStatus.value == ServerStatus.RUNNING) {
            return true
        }

        _serverStatus.value = ServerStatus.STARTING

        // Load the concurrency cap at bind time so the enforced limit always
        // matches what the Settings screen shows when the share went live.
        scope.launch {
            val limit = runCatching { settingsRepository.getMaxConcurrentGuests().first() }
                .getOrDefault(2)
            connectedSessionManager.setMaxConcurrentGuests(limit)
        }
        return try {
            // Bind ServerSocket to 0.0.0.0 (wildcard) with 1 MB Receive Buffer
            val socket = ServerSocket()
            socket.reuseAddress = true
            socket.receiveBufferSize = 1024 * 1024 // 1 MB Receive Buffer
            socket.bind(InetSocketAddress("0.0.0.0", port))
            serverSocket = socket
            _activePort.value = port

            // Silent Warm-Up: Pre-allocate 512 KB Direct Memory Buffers on background IO
            scope.launch {
                directBufferPool.warmup(2)
            }

            // Generate 4-digit PIN & Session Token for Stage 4 pairing
            securityManager.generateNewPairingSession()

            _serverStartTimeMillis = System.currentTimeMillis()
            _serverStatus.value = ServerStatus.RUNNING

            serverJob = scope.launch {
                listenForClients(socket)
            }
            true
        } catch (e: Exception) {
            e.printStackTrace()
            stopServer("Failed to bind server socket on port $port")
            _serverStatus.value = ServerStatus.ERROR
            false
        }
    }

    private fun listenForClients(socket: ServerSocket) {
        while ((_serverStatus.value == ServerStatus.RUNNING || _serverStatus.value == ServerStatus.RECONNECTING) && !socket.isClosed) {
            // Accept failures must not kill the listener: EMFILE ("too many
            // open files") and transient OEM socket quirks surface as
            // exceptions on accept(). The old code broke out of the loop on
            // every SocketException and left a dead server that the UI still
            // called RUNNING. Back off briefly and keep accepting; exit only
            // when the listener is closed or the server was actually stopped.
            val clientSocket = try {
                socket.accept()
            } catch (e: Throwable) {
                if (socket.isClosed || (_serverStatus.value != ServerStatus.RUNNING &&
                        _serverStatus.value != ServerStatus.RECONNECTING)
                ) {
                    break
                }
                Log.w("LocalServerEngine", "Accept failed, backing off: ${e.message}")
                try {
                    Thread.sleep(250)
                } catch (_: InterruptedException) {
                    break
                }
                continue
            }

            // High-Throughput Socket Tuning: 1 MB Buffers + No Nagle's delay
            try {
                clientSocket.tcpNoDelay = true
                clientSocket.sendBufferSize = 1024 * 1024 // 1 MB Send Buffer
                clientSocket.receiveBufferSize = 1024 * 1024 // 1 MB Receive Buffer
                // Drop connections whose peer never completes sending the request headers
                clientSocket.soTimeout = 30_000
            } catch (e: Throwable) {
                Log.w("LocalServerEngine", "Socket tuning failed: ${e.message}")
            }

            activeClientSockets.add(clientSocket)
            activeConnections.add(clientSocket)

            scope.launch {
                try {
                    android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_MORE_FAVORABLE)
                } catch (_: Exception) {
                    // Ignore process priority permissions if restricted
                }
                handleClientRequest(clientSocket)
            }
        }
    }

    private suspend fun handleClientRequest(clientSocket: Socket) {
        var inputStream: InputStream? = null
        var outputStream: OutputStream? = null

        try {
            inputStream = withContext(serverDispatchers.fastUiDispatcher) {
                clientSocket.getInputStream()
            }
            outputStream = withContext(serverDispatchers.fastUiDispatcher) {
                clientSocket.getOutputStream()
            }

            activeConnections.add(inputStream)
            activeConnections.add(outputStream)

            // HTTP/1.1 persistent connections. Media3 and every browser issue a
            // stream of sequential range/asset requests; answering them on one
            // warm TCP connection instead of a fresh handshake per request is
            // the fix for the Wi-Fi-router stutter — over USB tethering the
            // per-request handshake cost was invisible, over a router hop it
            // showed up as constant rebuffering. Responses are patched to
            // keep-alive only when they are safely framed (see the patcher);
            // everything else closes the connection exactly as before.
            val patcher = KeepAliveHeaderPatcher(outputStream!!)
            activeConnections.add(patcher)
            try {
                while (_serverStatus.value == ServerStatus.RUNNING ||
                    _serverStatus.value == ServerStatus.RECONNECTING
                ) {
                    val responseSent = handleSingleRequest(clientSocket, inputStream!!, patcher)
                    if (!responseSent) break
                    if (!patcher.lastResponseKeptAlive) break
                }
            } finally {
                activeConnections.remove(patcher)
            }
        } catch (_: java.net.SocketTimeoutException) {
            // Idle keep-alive socket past soTimeout — quiet close, no stack trace
        } catch (e: Exception) {
            if (e !is SocketException && e.message?.contains("Socket closed", ignoreCase = true) != true) {
                e.printStackTrace()
            }
        } finally {
            closeQuietly(inputStream)
            closeQuietly(outputStream)
            closeQuietly(clientSocket)

            inputStream?.let { activeConnections.remove(it) }
            outputStream?.let { activeConnections.remove(it) }
            activeConnections.remove(clientSocket)
            activeClientSockets.remove(clientSocket)
        }
    }

    /**
     * Handles exactly one HTTP request on a (possibly reused) connection and
     * writes the response through the keep-alive patcher. Returns true when a
     * full response was written (the loop decides via the patcher whether the
     * connection stays open), false when the connection must close.
     */
    private suspend fun handleSingleRequest(
        clientSocket: Socket,
        inputStream: InputStream,
        outputStream: KeepAliveHeaderPatcher
    ): Boolean {
        try {
            // Read HTTP headers line by line manually from socket stream
            val headersMap = mutableMapOf<String, String>()
            val requestLine = readHeaderLine(inputStream) ?: return false
            val parts = requestLine.split(" ")
            if (parts.size < 2) return false

            val method = parts[0]
            val fullUrl = parts[1]

            val rawIp = clientSocket.inetAddress?.hostAddress ?: "127.0.0.1"
            val clientIp = rawIp.trim().removePrefix("::ffff:")
            hotspotClientTracker.recordClient(clientIp)

            Log.i("HTTP_TRACE", "[RAW HTTP INCOMING] $method $fullUrl from $clientIp")

            while (true) {
                val line = readHeaderLine(inputStream) ?: return false
                if (line.isEmpty()) break // Empty line separates headers from body
                if (headersMap.size >= MAX_REQUEST_HEADERS) {
                    Log.w("LocalServerEngine", "Rejecting request with excessive headers from $clientIp")
                    return false
                }
                val colonIdx = line.indexOf(":")
                if (colonIdx > 0) {
                    val key = line.substring(0, colonIdx).trim().lowercase()
                    val value = line.substring(colonIdx + 1).trim()
                    headersMap[key] = value
                }
            }

            val cookieHeader = headersMap["cookie"]
            val acceptEncoding = headersMap["accept-encoding"]
            val userAgent = headersMap["user-agent"] ?: "Web Browser"
            val contentLength = headersMap["content-length"]?.toLongOrNull() ?: 0L

            // Keep-alive negotiation: HTTP/1.1 defaults to persistent, HTTP/1.0
            // needs the explicit request header, and "Connection: close" always
            // wins. Only GET/HEAD are reused — POST replies keep closing so the
            // body-drain semantics stay exactly as today.
            val httpVersion = (parts.getOrNull(2) ?: "HTTP/1.0").uppercase(Locale.ROOT)
            val connectionHeader = headersMap["connection"]?.lowercase(Locale.ROOT)
            val clientAllowsKeepAlive = when {
                connectionHeader?.contains("close") == true -> false
                httpVersion == "HTTP/1.1" -> true
                connectionHeader?.contains("keep-alive") == true -> true
                else -> false
            }
            val reusableMethod = method.equals("GET", ignoreCase = true) ||
                method.equals("HEAD", ignoreCase = true)
            outputStream.beginRequest(clientAllowsKeepAlive && reusableMethod)

            // Blocklist gate: a blocked guest gets a bare 403 on EVERY request —
            // before the QR auto-auth, the login page, any asset or API route.
            // The phone itself can never be blocked, so loopback stays open.
            // A blocked device gets a stable, structured rejection: API calls
            // receive JSON with code DEVICE_BLOCKED (guests map it to a clear
            // "blocked by the host" state instead of a raw Forbidden), and a
            // page load receives a small dedicated HTML notice rather than the
            // app shell — hiding the PIN modal in a browser must not conjure
            // the interface back, and a blocked guest must never see it at all.
            val isLoopbackRequest = clientIp == "127.0.0.1" || clientIp == "::1"
            if (!isLoopbackRequest && isClientBlocked(clientIp)) {
                if (rawPathSafeIsPageRequest(fullUrl)) {
                    sendBlockedDevicePage(outputStream, acceptEncoding)
                } else {
                    sendJsonResponse(
                        outputStream,
                        "{\"success\":false,\"code\":\"DEVICE_BLOCKED\",\"error\":\"This device has been blocked by the host\"}",
                        403, "Forbidden", acceptEncoding
                    )
                }
                return true
            }

            // Method whitelist: the API is read-heavy (GET/HEAD) with exactly two
            // POST endpoints (login, upload). Everything else — PUT, DELETE,
            // TRACE, CONNECT, OPTIONS — has no business on this server.
            when {
                method.equals("GET", ignoreCase = true) ||
                    method.equals("HEAD", ignoreCase = true) ||
                    method.equals("POST", ignoreCase = true) -> Unit
                else -> {
                    sendJsonResponse(
                        outputStream,
                        "{\"success\":false,\"error\":\"Method not allowed\"}",
                        405, "Method Not Allowed", acceptEncoding
                    )
                    return true
                }
            }

            val rawPath = fullUrl.substringBefore("?")
            val queryString = fullUrl.substringAfter("?", "")
            val queryParamsList = parseQueryParamsList(queryString)
            val queryParams = parseQueryParams(queryString)

            // 1. QR Code Token Auto-Auth or URL PIN Auto-Auth
            val urlToken = queryParams["token"]
            val urlPin = queryParams["pin"]

            if (!urlToken.isNullOrBlank() && securityManager.validateToken(urlToken)) {
                if (isClientTypeBlocked(null, userAgent)) {
                    sendClientTypeBlocked(outputStream, acceptEncoding)
                    return true
                }
                connectedSessionManager.registerSession(securityManager.sessionToken, clientIp, userAgent)
                val rememberToken = securityManager.issueRememberedDevice(clientIp)
                sendRedirectWithCookie(outputStream, "/", securityManager.sessionToken, rememberToken)
                return true
            } else if (!urlPin.isNullOrBlank() && securityManager.validatePin(urlPin)) {
                if (isClientTypeBlocked(null, userAgent)) {
                    sendClientTypeBlocked(outputStream, acceptEncoding)
                    return true
                }
                connectedSessionManager.registerSession(securityManager.sessionToken, clientIp, userAgent)
                val rememberToken = securityManager.issueRememberedDevice(clientIp)
                sendRedirectWithCookie(outputStream, "/", securityManager.sessionToken, rememberToken)
                return true
            }

            // 2. Handle Public Static Assets & Authentication Endpoints
            when (rawPath) {
                "/style.css" -> {
                    val cssBytes = readAssetFile("web/style.css")
                    if (cssBytes != null) {
                        sendCompressibleBytesResponse(outputStream, cssBytes, "text/css", acceptEncoding, cacheControl = "no-cache, no-store, must-revalidate, max-age=0")
                    } else {
                        send404Response(outputStream, "Asset style.css missing")
                    }
                    return true
                }

                "/app.js" -> {
                    val jsBytes = readAssetFile("web/app.js")
                    if (jsBytes != null) {
                        sendCompressibleBytesResponse(outputStream, jsBytes, "application/javascript", acceptEncoding, cacheControl = "no-cache, no-store, must-revalidate, max-age=0")
                    } else {
                        send404Response(outputStream, "Asset app.js missing")
                    }
                    return true
                }

                // Vendored third-party web libraries (ArtPlayer, MIT)
                "/vendor/artplayer.js" -> {
                    val libBytes = readAssetFile("web/vendor/artplayer.js")
                    if (libBytes != null) {
                        sendCompressibleBytesResponse(outputStream, libBytes, "application/javascript", acceptEncoding, cacheControl = "public, max-age=604800")
                    } else {
                        send404Response(outputStream, "Asset artplayer.js missing")
                    }
                    return true
                }

                // Brand assets for the web guest identity (favicon, touch icon,
                // header logo) generated from the launcher's master artwork.
                "/favicon.png" -> {
                    val iconBytes = readAssetFile("web/favicon.png")
                    if (iconBytes != null) {
                        sendFileBytesWithCache(outputStream, iconBytes, "image/png")
                    } else {
                        send404Response(outputStream, "Asset favicon.png missing")
                    }
                    return true
                }

                "/apple-touch-icon.png" -> {
                    val iconBytes = readAssetFile("web/apple-touch-icon.png")
                    if (iconBytes != null) {
                        sendFileBytesWithCache(outputStream, iconBytes, "image/png")
                    } else {
                        send404Response(outputStream, "Asset apple-touch-icon.png missing")
                    }
                    return true
                }

                "/icon-192.png" -> {
                    val iconBytes = readAssetFile("web/icon-192.png")
                    if (iconBytes != null) {
                        sendFileBytesWithCache(outputStream, iconBytes, "image/png")
                    } else {
                        send404Response(outputStream, "Asset icon-192.png missing")
                    }
                    return true
                }

                // Public Server Info Endpoint (Active Connection Mode, Device Model, PIN Auth & Active App Language)
                "/api/server-info" -> {
                    val netState = networkInfoProvider.getNetworkState()
                    val modeName = netState.connectionMode.name
                    val modelName = android.os.Build.MODEL
                    val reqPin = securityManager.requirePinAuth

                    val configuredLang = runCatching { settingsRepository.getAppLanguage().first() }.getOrDefault(AppLanguage.SYSTEM)
                    val langTag = when (configuredLang) {
                        AppLanguage.ENGLISH -> "en"
                        AppLanguage.ARABIC -> "ar"
                        AppLanguage.SYSTEM -> {
                            val sysLang = java.util.Locale.getDefault().language.lowercase(java.util.Locale.ROOT)
                            if (sysLang == "ar") "ar" else "en"
                        }
                    }
                    val isRtl = (langTag == "ar")

                    // Report the real auth state instead of the hardcoded true a
                    // previous version sent: an unauthenticated probe of this
                    // endpoint must not read as an already-paired client.
                    val isLoopbackInfoRequest = clientIp == "127.0.0.1" || clientIp == "::1"
                    val hasValidCookieForInfo = securityManager.extractSessionTokenFromCookie(cookieHeader ?: "") != null &&
                        securityManager.isCookieAuthenticated(cookieHeader)
                    val realAuthState = !reqPin || hasValidCookieForInfo || isLoopbackInfoRequest

                    // Per-device send state, polled by the guest every few seconds so
                    // the host's "May send files" switch shows up live in the browser.
                    val normalizedIp = clientIp.trim().removePrefix("::ffff:")
                    val acceptIncoming = runCatching { settingsRepository.getAcceptIncomingFiles().first() }.getOrDefault(false)
                    val allowedSenders = runCatching { settingsRepository.getAllowedSenderIps().first() }.getOrDefault(emptySet())
                    val uploadTrusted = acceptIncoming && normalizedIp in allowedSenders
                    val uploadAllowed = acceptIncoming && (allowedSenders.isEmpty() || uploadTrusted)

                    val json = serverInfoJson(
                        connectionMode = modeName,
                        deviceName = modelName,
                        requirePin = reqPin,
                        authenticated = realAuthState,
                        language = langTag,
                        isRtl = isRtl,
                        uploadAllowed = uploadAllowed,
                        uploadTrusted = uploadTrusted,
                        cameraAvailable = liveCameraManager.isRunning
                    ).toString()
                    sendJsonResponse(outputStream, json, acceptEncoding = acceptEncoding)
                    return true
                }

                // 1-Tap Connection Request Approval Endpoint
                "/auth/request-approval" -> {
                    if (isClientTypeBlocked(null, userAgent)) {
                        sendClientTypeBlocked(outputStream, acceptEncoding)
                        return true
                    }
                    val req = connectionApprovalManager.createApprovalRequest(clientIp, userAgent)
                    val json = "{\"success\":true,\"requestId\":\"${req.requestId}\"}"
                    sendJsonResponse(outputStream, json, acceptEncoding = acceptEncoding)
                    return true
                }

                // 1-Tap Connection Poll Status Check
                "/auth/check-approval" -> {
                    // The concurrency cap applies to approvals too: a guest the
                    // host approves while the limit is full gets a structured
                    // DEVICE_LIMIT answer instead of a session.
                    if (!connectedSessionManager.canAcceptNewGuest(clientIp)) {
                        sendJsonResponse(
                            outputStream,
                            "{\"status\":\"DENIED\",\"code\":\"DEVICE_LIMIT\",\"error\":\"The host's guest limit is reached\"}",
                            403, "Forbidden", acceptEncoding
                        )
                        return true
                    }
                    if (!securityManager.requirePinAuth) {
                        connectedSessionManager.registerSession(securityManager.sessionToken, clientIp, userAgent)
                        val rememberToken = securityManager.issueRememberedDevice(clientIp)
                        sendJsonResponseWithCookie(
                            outputStream, "{\"status\":\"APPROVED\",\"requirePin\":false}",
                            securityManager.sessionToken, acceptEncoding, rememberToken
                        )
                    } else {
                        val requestId = queryParams["requestId"]
                        if (requestId.isNullOrBlank()) {
                            sendJsonResponse(outputStream, "{\"status\":\"DENIED\"}", acceptEncoding = acceptEncoding)
                        } else {
                            val status = connectionApprovalManager.checkApprovalStatus(requestId)
                            if (status == ApprovalStatus.APPROVED) {
                                connectedSessionManager.registerSession(securityManager.sessionToken, clientIp, userAgent)
                                val rememberToken = securityManager.issueRememberedDevice(clientIp)
                                sendJsonResponseWithCookie(
                                    outputStream, "{\"status\":\"APPROVED\"}",
                                    securityManager.sessionToken, acceptEncoding, rememberToken
                                )
                            } else {
                                sendJsonResponse(outputStream, "{\"status\":\"${status.name}\"}", acceptEncoding = acceptEncoding)
                            }
                        }
                    }
                    return true
                }

                "/api/login" -> {
                    if (method.equals("POST", ignoreCase = true)) {
                        // Login bodies carry a pairing code (form field or JSON) and
                        // nothing else — a bigger Content-Length is hostile, so the
                        // read is capped instead of allocating attacker-sized buffers.
                        val loginBodyBytes = contentLength.coerceIn(0L, MAX_LOGIN_BODY_BYTES).toInt()
                        val bodyBytes = readExactBytes(inputStream, loginBodyBytes)
                        val bodyText = String(bodyBytes, Charsets.UTF_8)
                        val bodyParams = parseQueryParams(bodyText)
                        val inputPin = bodyParams["pin"] ?: extractJsonField(bodyText, "pin")
                        val declaredClient = bodyParams["client"] ?: extractJsonField(bodyText, "client")

                        // Client-type gate: a host may restrict pairing to the
                        // AirSlice app, desktop clients and/or the web guest.
                        if (isClientTypeBlocked(declaredClient, userAgent)) {
                            sendClientTypeBlocked(outputStream, acceptEncoding)
                            return true
                        }

                        // Loopback = this phone's own guest preview. The host trusts
                        // itself, so joining our own share never asks for the PIN.
                        val isLoopback = clientIp == "127.0.0.1" || clientIp == "::1"

                        // Brute-force guard: a 4-digit PIN falls in seconds without it.
                        if (!isLoopback && loginRateLimiter.isBlocked(clientIp)) {
                            sendJsonResponse(
                                outputStream,
                                "{\"success\":false,\"error\":\"Too many attempts — wait a minute and try again\"}",
                                429, "Too Many Requests", acceptEncoding
                            )
                            return true
                        }

                        val pinOk = isLoopback || !securityManager.requirePinAuth ||
                                (inputPin != null && securityManager.validatePin(inputPin))
                        if (!pinOk) {
                            loginRateLimiter.recordFailure(clientIp)
                            val jsonFail = "{\"success\":false,\"error\":\"Invalid pairing code\"}"
                            sendJsonResponse(outputStream, jsonFail, 401, "Unauthorized", acceptEncoding)
                            return true
                        }

                        // One-tap sign-in: after the PIN phase the host approves the
                        // device itself (foreground dialog, or a notification when the
                        // app is backgrounded). Trusted devices skip the prompt.
                        if (!isLoopback && connectionApprovalRequiredFor(clientIp)) {
                            val req = connectionApprovalManager.createApprovalRequest(clientIp, userAgent)
                            val jsonPending = "{\"success\":false,\"pending\":true,\"requestId\":\"${req.requestId}\",\"error\":\"Waiting for the host to approve this connection\"}"
                            sendJsonResponse(outputStream, jsonPending, 202, "Accepted", acceptEncoding)
                            return true
                        }

                        // Server-enforced concurrency cap: a NEW device cannot
                        // pair while the configured guest limit is already full.
                        if (!connectedSessionManager.canAcceptNewGuest(clientIp)) {
                            sendJsonResponse(
                                outputStream,
                                "{\"success\":false,\"code\":\"DEVICE_LIMIT\",\"error\":\"The host's guest limit is reached — disconnect a device and try again\"}",
                                403, "Forbidden", acceptEncoding
                            )
                            return true
                        }

                        loginRateLimiter.clear(clientIp)
                        connectedSessionManager.registerSession(securityManager.sessionToken, clientIp, userAgent)
                        // Task 5.3: every completed pairing issues a remembered-device
                        // credential so the NEXT connection skips the code entry. The
                        // host keeps only the digest; revocation paths cover the rest.
                        // The phone's own preview (loopback) never pairs, so it never
                        // consumes one of the eight slots.
                        val rememberToken = if (isLoopback) null else securityManager.issueRememberedDevice(clientIp)
                        val jsonSuccess = "{\"success\":true,\"message\":\"Pairing successful\"}"
                        sendJsonResponseWithCookie(outputStream, jsonSuccess, securityManager.sessionToken, acceptEncoding, rememberToken)
                    }
                    return true
                }

                // Remembered-device resume (Task 5.3): a guest that paired once
                // presents its long-lived device token and re-enters the share
                // without the pairing code. Still a pre-auth endpoint — it IS
                // the authentication — but gated by blocklist (earlier), client
                // type and the concurrency cap, exactly like a fresh pairing.
                "/auth/resume" -> {
                    val rememberToken = extractRememberedTokenFromCookie(cookieHeader)
                    if (!rememberToken.isNullOrBlank() &&
                        securityManager.validateRememberedDevice(clientIp, rememberToken)
                    ) {
                        if (isClientTypeBlocked(null, userAgent)) {
                            sendClientTypeBlocked(outputStream, acceptEncoding)
                            return true
                        }
                        if (!connectedSessionManager.canAcceptNewGuest(clientIp)) {
                            sendJsonResponse(
                                outputStream,
                                "{\"success\":false,\"code\":\"DEVICE_LIMIT\",\"error\":\"The host's guest limit is reached — disconnect a device and try again\"}",
                                403, "Forbidden", acceptEncoding
                            )
                            return true
                        }
                        connectedSessionManager.registerSession(securityManager.sessionToken, clientIp, userAgent)
                        sendJsonResponseWithCookie(
                            outputStream,
                            "{\"success\":true,\"resumed\":true}",
                            securityManager.sessionToken, acceptEncoding
                        )
                    } else {
                        // Identical answer for unknown/expired credentials: no
                        // oracle for which IPs hold remembered devices.
                        sendJsonResponse(
                            outputStream,
                            "{\"success\":false,\"error\":\"No remembered session for this device — pair again\"}",
                            401, "Unauthorized", acceptEncoding
                        )
                    }
                    return true
                }
            }

            // 3. Security Interceptor: Check Dynamic PIN Auth Requirement & Session Registration
            val extractedToken = securityManager.extractSessionTokenFromCookie(cookieHeader ?: "")
            val isPinRequired = securityManager.requirePinAuth

            // Loopback traffic (this phone's own guest preview) is always trusted:
            // only the device itself can address 127.0.0.1, so joining our own
            // share must never demand the pairing code.
            val isLoopbackClient = clientIp == "127.0.0.1" || clientIp == "::1"

            val isAuthenticated = isLoopbackClient || !isPinRequired || extractedToken != null &&
                    securityManager.isCookieAuthenticated(cookieHeader) &&
                    connectedSessionManager.isSessionValid(extractedToken, clientIp)

            // Session registration only happens for REAL guest traffic: a valid
            // session cookie, or the initial page load / server-info probe when
            // the PIN is disabled (guest has no cookie yet at that point). Random
            // LAN noise — SSDP/WS-Discovery/port scans against the open port —
            // never completes a handshake and must not appear as phantom
            // "rapidly connecting devices" in the host UI.
            val hasValidCookie = extractedToken != null && securityManager.isCookieAuthenticated(cookieHeader)
            val isPinlessBootTraffic = !isPinRequired &&
                (rawPath == "/" || rawPath == "/index.html" || rawPath == "/api/server-info" ||
                 rawPath == "/auth/check-approval")
            if (isAuthenticated && (hasValidCookie || isPinlessBootTraffic)) {
                val activeToken = if (!extractedToken.isNullOrBlank()) extractedToken else securityManager.sessionToken
                connectedSessionManager.registerSession(activeToken, clientIp, userAgent)
            }

            if (rawPath == "/" || rawPath == "/index.html") {
                // Pinless shares connect by opening the page itself, so the
                // concurrency cap applies here: a NEW device opening the host
                // address while the limit is full gets a clear notice instead
                // of the guest interface. Devices with an existing session are
                // never gated (refreshes and reconnects keep working).
                if (!isAuthenticated && !connectedSessionManager.canAcceptNewGuest(clientIp)) {
                    sendGuestLimitPage(outputStream, acceptEncoding)
                    return true
                }
                val htmlBytes = readAssetFile("web/index.html")
                if (htmlBytes != null) {
                    sendCompressibleBytesResponse(outputStream, htmlBytes, "text/html; charset=UTF-8", acceptEncoding, cacheControl = "no-cache, no-store, must-revalidate, max-age=0")
                } else {
                    send404Response(outputStream, "Asset index.html missing")
                }
                return true
            }

            if (!isAuthenticated) {
                Log.i("HTTP_TRACE", "[AUTH REJECTED 401] Token missing or invalid for $method $fullUrl from $clientIp")
                val json401 = "{\"success\":false,\"error\":\"Authentication required\"}"
                sendJsonResponse(outputStream, json401, 401, "Unauthorized", acceptEncoding)
                return true
            }

            // 4. Authenticated Request Routing with Real-Time Activity Reporting & File Access Tracking
            when (rawPath) {
                // Storage stats: behind the auth gate. Nothing in the pairing
                // bootstrap needs them, and an unauthenticated probe of the
                // host's port must not read its usage breakdown.
                "/api/storage" -> {
                    sendJsonResponse(outputStream, fileManager.getStorageStatsJson(), acceptEncoding = acceptEncoding)
                    return true
                }

                // Live Camera capability snapshot for paired desktop clients:
                // whether the camera stream is up, its TCP port and the
                // profiles this device's hardware can actually deliver.
                "/api/camera/info" -> {
                    sendJsonResponse(outputStream, liveCameraManager.infoJson().toString(), acceptEncoding = acceptEncoding)
                    return true
                }

                // Mints the single-use token a paired desktop exchanges for a
                // camera TCP connection. Being behind the session gate is the
                // security boundary: an unauthenticated peer can never reach
                // the camera endpoint.
                "/api/camera/grant" -> {
                    if (method.equals("POST", ignoreCase = true)) {
                        if (!liveCameraManager.isRunning) {
                            sendJsonResponse(
                                outputStream,
                                "{\"success\":false,\"error\":\"Live Camera is not running on this device\"}",
                                409, "Conflict", acceptEncoding
                            )
                            return true
                        }
                        val token = liveCameraManager.issueGrant()
                        if (token == null) {
                            sendJsonResponse(
                                outputStream,
                                "{\"success\":false,\"error\":\"Too many pending camera grants — try again shortly\"}",
                                429, "Too Many Requests", acceptEncoding
                            )
                            return true
                        }
                        connectedSessionManager.updateClientActivity(
                            clientIp,
                            ClientActivityType.BROWSING,
                            "Live Camera"
                        )
                        val grantJson = org.json.JSONObject().apply {
                            put("success", true)
                            put("token", token)
                            put("port", liveCameraManager.infoJson().optInt("port", 0))
                            put("expiresMs", com.abasing.airslice.data.camera.LiveCameraGrantManager.TTL_MS)
                        }
                        sendJsonResponse(outputStream, grantJson.toString(), acceptEncoding = acceptEncoding)
                    } else {
                        sendJsonResponse(outputStream, "{\"success\":false,\"error\":\"Method not allowed\"}", 405, "Method Not Allowed", acceptEncoding)
                    }
                    return true
                }


                // Browser-guest Live Camera: an MJPEG stream straight from the
                // camera's analysis surface. WebCodecs is not an option here —
                // the phone serves plain HTTP and browsers gate that API to
                // secure contexts — so the guest renders a JPEG preview while
                // the desktop keeps the full-quality H.264 path. One client
                // streams at a time; the attach call refuses while a desktop
                // session owns the camera.
                "/api/camera/stream" -> withContext(serverDispatchers.heavyTransferDispatcher) {
                    if (!method.equals("GET", ignoreCase = true)) {
                        sendJsonResponse(outputStream, "{\"success\":false,\"error\":\"Method not allowed\"}", 405, "Method Not Allowed", acceptEncoding)
                        return@withContext
                    }
                    if (!liveCameraManager.isRunning) {
                        sendJsonResponse(outputStream, "{\"success\":false,\"error\":\"Live Camera is not running on this device\"}", 409, "Conflict", acceptEncoding)
                        return@withContext
                    }
                    val sink = GuestMjpegSink(outputStream)
                    if (!liveCameraManager.attachGuestSink(sink, clientIp)) {
                        sendJsonResponse(outputStream, "{\"success\":false,\"error\":\"Camera is already streaming to another device\"}", 409, "Conflict", acceptEncoding)
                        return@withContext
                    }
                    connectedSessionManager.updateClientActivity(
                        clientIp,
                        ClientActivityType.STREAMING_VIDEO,
                        "Live Camera"
                    )
                    try {
                        val head = "HTTP/1.1 200 OK\r\n" +
                            "Content-Type: multipart/x-mixed-replace; boundary=airslicecam\r\n" +
                            "Cache-Control: no-cache, no-store, must-revalidate\r\n" +
                            "Connection: close\r\n\r\n"
                        outputStream.write(head.toByteArray())
                        outputStream.flush()
                        sink.start()
                        // Keep the connection (and the guest's camera claim)
                        // alive until the client leaves or the camera stops.
                        while (sink.isOpen && liveCameraManager.isRunning) {
                            Thread.sleep(250)
                        }
                    } catch (_: Exception) {
                        // Socket died: fall through to cleanup.
                    } finally {
                        liveCameraManager.detachGuestSink(sink)
                    }
                    return@withContext
                }

                // Guest viewer controls: switch camera, flip the guest stream.
                "/api/camera/switch" -> withContext(serverDispatchers.fastUiDispatcher) {
                    if (method.equals("POST", ignoreCase = true) && liveCameraManager.isRunning) {
                        val target = queryParams["camera"]
                        liveCameraManager.switchCamera(target)
                        sendJsonResponse(outputStream, liveCameraManager.infoJson().toString(), acceptEncoding = acceptEncoding)
                    } else {
                        sendJsonResponse(outputStream, "{\"success\":false,\"error\":\"Live Camera is not running\"}", 409, "Conflict", acceptEncoding)
                    }
                    return@withContext
                }

                "/api/camera/guest-mirror" -> withContext(serverDispatchers.fastUiDispatcher) {
                    if (method.equals("POST", ignoreCase = true)) {
                        val mirror = queryParams["mirror"]?.toBooleanStrictOrNull() ?: true
                        liveCameraManager.setGuestMirror(mirror)
                        sendJsonResponse(outputStream, "{\"success\":true,\"mirror\":$mirror}", acceptEncoding = acceptEncoding)
                    } else {
                        sendJsonResponse(outputStream, "{\"success\":false,\"error\":\"Method not allowed\"}", 405, "Method Not Allowed", acceptEncoding)
                    }
                    return@withContext
                }

                // Torch from the guest viewer: the same shared state the phone
                // tile and the desktop pill drive; refused when the active
                // lens has no flash unit.
                "/api/camera/torch" -> withContext(serverDispatchers.fastUiDispatcher) {
                    if (method.equals("POST", ignoreCase = true) && liveCameraManager.isRunning) {
                        val on = queryParams["on"]?.toBooleanStrictOrNull() ?: false
                        if (!liveCameraManager.torchAvailable()) {
                            sendJsonResponse(outputStream, "{\"success\":false,\"error\":\"This camera has no torch\"}", 409, "Conflict", acceptEncoding)
                        } else {
                            liveCameraManager.setTorch(on)
                            sendJsonResponse(outputStream, "{\"success\":true,\"torch\":$on}", acceptEncoding = acceptEncoding)
                        }
                    } else {
                        sendJsonResponse(outputStream, "{\"success\":false,\"error\":\"Live Camera is not running\"}", 409, "Conflict", acceptEncoding)
                    }
                    return@withContext
                }

                // NDJSON folder listing: header line, one item per line, final done line.
                // Items stream to the guest as they are read so large folders render
                // progressively instead of waiting for the whole directory scan.
                "/api/files" -> withContext(serverDispatchers.fastUiDispatcher) {
                    val targetDir = fileManager.resolveWithinStorageRoot(queryParams["path"])
                    if (targetDir == null || !targetDir.isDirectory) {
                        sendJsonResponse(outputStream, "{\"success\":false,\"error\":\"Requested path is outside the shared storage boundary\"}", 403, "Forbidden", acceptEncoding)
                        return@withContext
                    }
                    if (!isWithinDeviceScope(clientIp, targetDir)) {
                        sendDeviceForbidden(outputStream, acceptEncoding)
                        return@withContext
                    }
                    val directoryContent = fileManager.getDirectoryContent(targetDir.absolutePath)
                    // Per-device restriction: entries outside this device's allowed
                    // folders (including sibling shared folders at the root) never stream.
                    val scopedItems = if (deviceFolderAccessManager.allowedFoldersFor(clientIp) == null) {
                        directoryContent.items
                    } else {
                        directoryContent.items.filter { isWithinDeviceScope(clientIp, File(it.path)) }
                    }
                    fileAccessTracker.recordAccess(directoryContent.currentPath)
                    connectedSessionManager.updateClientActivity(
                        clientIp,
                        ClientActivityType.BROWSING,
                        directoryContent.folderName
                    )
                    Log.i("HTTP_TRACE", "[/api/files SUCCESS] Folder '${directoryContent.folderName}' returning ${scopedItems.size} items as NDJSON stream")

                    sendNdjsonStreamHeader(outputStream)
                    writeNdjsonLine(outputStream, fileManager.directoryHeaderJson(directoryContent))
                    var sentItems = 0
                    for (item in scopedItems) {
                        try {
                            writeNdjsonLine(outputStream, fileManager.itemToJson(item))
                            sentItems++
                        } catch (e: Exception) {
                            Log.w("HTTP_TRACE", "[/api/files ITEM DROPPED] '${item.name}': ${e.message}")
                        }
                    }
                    writeNdjsonLine(outputStream, "{\"done\":true,\"totalItems\":${scopedItems.size},\"sentItems\":$sentItems}")
                    Log.i("HTTP_TRACE", "[/api/files SENT] computed=${scopedItems.size} sent=$sentItems")
                    finishNdjsonStream(outputStream)
                }

                // Recursive progressive search: one match per NDJSON line as the scan runs.
                // "q" narrows by name substring, "type" narrows to video/photo/audio,
                // both are optional; results are capped to keep the phone responsive.
                "/api/search" -> withContext(serverDispatchers.fastUiDispatcher) {
                    val startDir = fileManager.resolveWithinStorageRoot(queryParams["path"])
                    if (startDir == null || !startDir.isDirectory) {
                        sendJsonResponse(outputStream, "{\"success\":false,\"error\":\"Requested path is outside the shared storage boundary\"}", 403, "Forbidden", acceptEncoding)
                        return@withContext
                    }

                    val query = queryParams["q"]?.takeIf { it.isNotBlank() }
                    val mediaType = queryParams["type"]?.takeIf { it.isNotBlank() }
                    connectedSessionManager.updateClientActivity(
                        clientIp,
                        ClientActivityType.BROWSING,
                        query ?: mediaType ?: "search"
                    )

                    sendNdjsonStreamHeader(outputStream)
                    writeNdjsonLine(
                        outputStream,
                        "{\"header\":true,\"query\":${query?.let { "\"" + fileManager.escapeJson(it) + "\"" } ?: "null"}," +
                            "\"type\":${mediaType?.let { "\"" + fileManager.escapeJson(it) + "\"" } ?: "null"}," +
                            "\"basePath\":\"${fileManager.escapeJson(startDir.absolutePath)}\"}"
                    )

                    var streamedMatches = 0
                    val summary = fileManager.searchStorage(startDir, query, mediaType) { file, dir ->
                        // Restricted sharing: matches outside the shared folders or
                        // outside this device's allowed folders never stream
                        if (fileManager.isFileWithinSharedScope(file) && isWithinDeviceScope(clientIp, file)) {
                            streamedMatches++
                            writeNdjsonLine(outputStream, fileManager.itemToJson(fileManager.buildFileMetadata(file), dir.absolutePath))
                        }
                    }
                    writeNdjsonLine(
                        outputStream,
                        "{\"done\":true,\"scannedDirs\":${summary.scannedDirectories},\"matched\":$streamedMatches}"
                    )
                    finishNdjsonStream(outputStream)
                }

                "/api/thumbnail" -> withContext(serverDispatchers.thumbnailDispatcher) {
                    val resolvedThumb = fileManager.resolveWithinStorageRoot(queryParams["path"])
                    if (resolvedThumb == null) {
                        sendJsonResponse(outputStream, "{\"success\":false,\"error\":\"Requested path is outside the shared storage boundary\"}", 403, "Forbidden", acceptEncoding)
                    } else if (!isWithinDeviceScope(clientIp, resolvedThumb)) {
                        sendDeviceForbidden(outputStream, acceptEncoding)
                    } else {
                        val filePath = resolvedThumb.absolutePath
                        val cachedThumbFile = thumbnailGenerator.getOrGenerateWebpThumbnail(filePath)
                        if (cachedThumbFile != null && cachedThumbFile.exists() && cachedThumbFile.length() > 0L) {
                            sendFileNioChannelResponse(
                                outputStream = outputStream,
                                file = cachedThumbFile,
                                mimeType = "image/webp",
                                isInline = true,
                                cacheControl = "public, max-age=86400, immutable"
                            )
                        } else {
                            send404Response(outputStream, "Thumbnail not available")
                        }
                    }
                }

                // HTTP 206 Partial Content Video Streaming Engine
                "/api/stream" -> withContext(serverDispatchers.heavyTransferDispatcher) {
                    val resolvedVideo = fileManager.resolveWithinStorageRoot(queryParams["path"])
                    if (resolvedVideo == null) {
                        sendJsonResponse(outputStream, "{\"success\":false,\"error\":\"Requested path is outside the shared storage boundary\"}", 403, "Forbidden", acceptEncoding)
                    } else if (!isWithinDeviceScope(clientIp, resolvedVideo)) {
                        sendDeviceForbidden(outputStream, acceptEncoding)
                    } else {
                        val videoFile = resolvedVideo
                        if (videoFile.exists() && videoFile.isFile && videoFile.canRead()) {
                            val rangeHeader = headersMap["range"]
                            val rangeRequest = VideoStreamDataSource.parseRangeHeader(videoFile.length(), rangeHeader)
                            val mimeType = fileManager.getMimeType(videoFile)
                            val isHeadRequest = method.equals("HEAD", ignoreCase = true)

                            fileAccessTracker.recordAccess(videoFile.absolutePath)
                            connectedSessionManager.updateClientActivity(
                                clientIp,
                                ClientActivityType.STREAMING_VIDEO,
                                videoFile.name
                            )

                            // Optional server-side audio track selection: browsers only play the
                            // first audio track of an MP4 and Chromium exposes no audioTracks API,
                            // so a chosen track is moved to the front inside a byte-identical
                            // moov patch. Chunk offsets stay untouched, so range seeking is unaffected.
                            val audioPatch = resolveAudioTrackPatch(videoFile, queryParams["audio"]?.toIntOrNull())

                            sendVideoStreamResponse(
                                outputStream = outputStream,
                                file = videoFile,
                                rangeRequest = rangeRequest,
                                mimeType = mimeType,
                                isHeadRequest = isHeadRequest,
                                audioPatch = audioPatch
                            )
                        } else {
                            send404Response(outputStream, "Video file not found or unreadable")
                        }
                    }
                }

                // Track inventory (audio languages/codecs, video codec and resolution).
                // MP4 files go through the byte-level analyzer (their tracks are switchable
                // via the moov reorder patch); every other container falls back to
                // MediaExtractor so the guest still sees a truthful track list.
                "/api/media-info" -> withContext(serverDispatchers.fastUiDispatcher) {
                    val resolvedMedia = fileManager.resolveWithinStorageRoot(queryParams["path"])
                    if (resolvedMedia == null) {
                        sendJsonResponse(outputStream, "{\"success\":false,\"error\":\"Requested path is outside the shared storage boundary\"}", 403, "Forbidden", acceptEncoding)
                    } else if (!isWithinDeviceScope(clientIp, resolvedMedia)) {
                        sendDeviceForbidden(outputStream, acceptEncoding)
                    } else {
                        val mediaFile = resolvedMedia
                        if (mediaFile.exists() && mediaFile.isFile && mediaFile.canRead()) {
                            val info = mp4TrackAnalyzer.getCachedMediaInfo(mediaFile)
                            val json = if (info != null) {
                                val audioJson = info.audioTracks.mapIndexed { index, track ->
                                    "{\"index\":$index,\"trackId\":${track.trackId},\"codec\":\"${track.codecFourcc}\",\"language\":\"${track.language}\",\"channels\":${track.channelCount ?: -1}}"
                                }.joinToString(",")
                                val videoJson = info.videoTrack?.let { track ->
                                    "{\"codec\":\"${track.codecFourcc}\",\"width\":${track.width},\"height\":${track.height}}"
                                } ?: "null"
                                "{\"container\":\"mp4\",\"switchable\":true,\"audioTracks\":[$audioJson],\"video\":$videoJson}"
                            } else {
                                extractGenericMediaInfoJson(mediaFile) ?: "{\"container\":\"other\"}"
                            }
                            sendJsonResponse(outputStream, json, acceptEncoding = acceptEncoding)
                        } else {
                            send404Response(outputStream, "File not found or unreadable")
                        }
                    }
                }

                // Inline File Stream Viewing with Background Thumbnail Pre-Caching
                "/api/view" -> withContext(serverDispatchers.fastUiDispatcher) {
                    val resolvedView = fileManager.resolveWithinStorageRoot(queryParams["path"])
                    if (resolvedView == null) {
                        sendJsonResponse(outputStream, "{\"success\":false,\"error\":\"Requested path is outside the shared storage boundary\"}", 403, "Forbidden", acceptEncoding)
                    } else if (!isWithinDeviceScope(clientIp, resolvedView)) {
                        sendDeviceForbidden(outputStream, acceptEncoding)
                    } else {
                        val viewFile = resolvedView
                        if (viewFile.exists() && viewFile.isFile && viewFile.canRead()) {
                            val mimeType = fileManager.getMimeType(viewFile)
                            fileAccessTracker.recordAccess(viewFile.absolutePath)
                            connectedSessionManager.updateClientActivity(
                                clientIp,
                                ClientActivityType.VIEWING_MEDIA,
                                viewFile.name
                            )

                            // Async background pre-caching of WebP thumbnail when media file is viewed
                            if (mimeType.startsWith("image/") || mimeType.startsWith("video/")) {
                                scope.launch(serverDispatchers.thumbnailDispatcher) {
                                    try {
                                        thumbnailGenerator.getOrCreateThumbnail(viewFile)
                                    } catch (_: Exception) {
                                        // Non-blocking background pre-cache
                                    }
                                }
                            }

                            sendFileNioChannelResponse(outputStream, viewFile, mimeType, isInline = true, isHeadRequest = method.equals("HEAD", ignoreCase = true))
                        } else {
                            send404Response(outputStream, "File not found or unreadable")
                        }
                    }
                }

                // High-Performance File Download
                "/api/download" -> withContext(serverDispatchers.heavyTransferDispatcher) {
                    val resolvedDownload = fileManager.resolveWithinStorageRoot(queryParams["path"])
                    if (resolvedDownload == null) {
                        sendJsonResponse(outputStream, "{\"success\":false,\"error\":\"Requested path is outside the shared storage boundary\"}", 403, "Forbidden", acceptEncoding)
                    } else if (!isWithinDeviceScope(clientIp, resolvedDownload)) {
                        sendDeviceForbidden(outputStream, acceptEncoding)
                    } else {
                        val downloadFile = resolvedDownload
                        if (downloadFile.exists() && downloadFile.isFile && downloadFile.canRead()) {
                            val mimeType = fileManager.getMimeType(downloadFile)
                            fileAccessTracker.recordAccess(downloadFile.absolutePath)
                            connectedSessionManager.updateClientActivity(
                                clientIp,
                                ClientActivityType.DOWNLOADING,
                                downloadFile.name
                            )
                            sendFileNioChannelResponse(outputStream, downloadFile, mimeType, isInline = false, isHeadRequest = method.equals("HEAD", ignoreCase = true))
                        } else {
                            send404Response(outputStream, "File not found or unreadable")
                        }
                    }
                }

                // On-the-Fly ZIP Streaming
                "/download-zip", "/api/zip" -> withContext(serverDispatchers.heavyTransferDispatcher) {
                    val rawPaths = queryParamsList["paths"] ?: queryParamsList["path"] ?: listOfNotNull(queryParams["path"])
                    val validatedFiles = fileManager.validateAndResolvePaths(rawPaths)

                    if (validatedFiles.isEmpty()) {
                        send404Response(outputStream, "Valid files or folders missing for ZIP download")
                    } else {
                        val zipName = if (validatedFiles.size == 1) {
                            "${validatedFiles[0].name.ifEmpty { "Storage" }}.zip"
                        } else {
                            "AirSlice_Batch_${System.currentTimeMillis()}.zip"
                        }

                        validatedFiles.forEach { fileAccessTracker.recordAccess(it.absolutePath) }
                        connectedSessionManager.updateClientActivity(
                            clientIp,
                            ClientActivityType.DOWNLOADING,
                            zipName
                        )
                        sendZipStreamResponse(outputStream, validatedFiles, zipName)
                    }
                }

                // Guest -> host file transfer: two-step, host-approved. The guest
                // first asks (/api/upload-request), the host sees a live
                // notification and approves or denies, and only then may the
                // actual bytes flow (/api/upload?requestId=...). A bare upload
                // without an approved request is rejected — a guest can never
                // just drop a file on the host.
                "/api/upload-request" -> withContext(serverDispatchers.fastUiDispatcher) {
                    if (!method.equals("POST", ignoreCase = true)) {
                        sendJsonResponse(outputStream, "{\"success\":false,\"error\":\"POST required\"}", 405, "Method Not Allowed", acceptEncoding)
                        return@withContext
                    }
                    val acceptIncoming = try {
                        settingsRepository.getAcceptIncomingFiles().first()
                    } catch (_: Exception) { false }
                    if (!acceptIncoming) {
                        sendJsonResponse(outputStream, "{\"success\":false,\"error\":\"The host is not accepting files\"}", 403, "Forbidden", acceptEncoding)
                        return@withContext
                    }
                    val allowedSenders = try {
                        settingsRepository.getAllowedSenderIps().first()
                    } catch (_: Exception) { emptySet() }
                    val normalizedIp = clientIp.trim().removePrefix("::ffff:")
                    if (allowedSenders.isNotEmpty() && normalizedIp !in allowedSenders) {
                        // Host hand-picked who may send: anyone else is denied outright.
                        sendJsonResponse(outputStream, "{\"success\":false,\"error\":\"The host did not allow this device to send files\"}", 403, "Forbidden", acceptEncoding)
                        return@withContext
                    }
                    val fileName = queryParams["filename"]?.takeIf { it.isNotBlank() } ?: "upload"
                    val sizeBytes = queryParams["size"]?.toLongOrNull() ?: contentLength
                    val request = uploadApprovalManager.createRequest(clientIp, fileName, sizeBytes)
                    // A host hand-picked sender bypasses the per-file approval tap:
                    // the request is created and approved in one step so the guest's
                    // transfer starts immediately, while everyone else still waits
                    // for the live host notification.
                    if (normalizedIp in allowedSenders) {
                        uploadApprovalManager.approve(request.requestId)
                    }
                    connectedSessionManager.updateClientActivity(
                        clientIp,
                        ClientActivityType.UPLOADING,
                        fileName
                    )
                    Log.i("HTTP_TRACE", "[UPLOAD REQUEST] '$fileName' ($sizeBytes bytes) from $clientIp -> requestId ${request.requestId}")
                    sendJsonResponse(
                        outputStream,
                        "{\"success\":true,\"requestId\":\"${request.requestId}\"}",
                        acceptEncoding = acceptEncoding
                    )
                }

                "/api/upload-status" -> withContext(serverDispatchers.fastUiDispatcher) {
                    val requestId = queryParams["requestId"] ?: ""
                    val status = uploadApprovalManager.statusOf(requestId)
                    sendJsonResponse(
                        outputStream,
                        "{\"status\":\"${status.name}\"}",
                        acceptEncoding = acceptEncoding
                    )
                }

                // Chunked Streaming File Upload — only with a host-approved request
                "/api/upload" -> withContext(serverDispatchers.heavyTransferDispatcher) {
                    if (method.equals("POST", ignoreCase = true)) {
                        val requestId = queryParams["requestId"] ?: ""
                        val approved = try {
                            uploadApprovalManager.consumeIfApproved(requestId, clientIp)
                        } catch (_: Exception) { false }
                        if (!approved) {
                            sendJsonResponse(
                                outputStream,
                                "{\"success\":false,\"error\":\"Upload was not approved by the host\"}",
                                403, "Forbidden", acceptEncoding
                            )
                            return@withContext
                        }
                        val targetDir = queryParams["dir"]
                        val fileName = queryParams["filename"] ?: "uploaded_file"
                        // Per-device folder scope also fences upload targets
                        val resolvedUploadDir = fileManager.resolveWithinStorageRoot(targetDir)
                        if (resolvedUploadDir != null && !isWithinDeviceScope(clientIp, resolvedUploadDir)) {
                            sendDeviceForbidden(outputStream, acceptEncoding)
                            return@withContext
                        }
                        connectedSessionManager.updateClientActivity(
                            clientIp,
                            ClientActivityType.UPLOADING,
                            fileName
                        )
                        handleStreamingUpload(inputStream, outputStream, targetDir, fileName, contentLength)
                    }
                }

                else -> {
                    send404Response(outputStream, "Endpoint not found")
                }
            }

            // Safety net: flush any response the patcher never recognized as
            // complete. With well-formed CRLF headers this is a no-op (the
            // terminator is found mid-write and the buffer drains there), but
            // it guarantees a handled request can never vanish into the header
            // buffer — the failure mode that blanked every small thumbnail.
            outputStream.finishRequest()
            return true
        } catch (_: java.net.SocketTimeoutException) {
            // Idle keep-alive read past soTimeout — quiet close
            return false
        } catch (e: Exception) {
            if (e !is SocketException && e.message?.contains("Socket closed", ignoreCase = true) != true) {
                e.printStackTrace()
            }
            return false
        }
    }

    /** Byte-identical-length replacement for a region of the response body. */
    private data class BodyPatch(val offset: Long, val bytes: ByteArray)

    /**
     * Connection reuse enabler. Every response builder still writes
     * `Connection: close` as before; this stream wrapper intercepts the header
     * block of each response and rewrites it to `Connection: keep-alive` — but
     * only when ALL of these hold:
     *
     *  1. the client negotiated keep-alive on a GET/HEAD request,
     *  2. the response is safely framed: an explicit Content-Length or chunked
     *     transfer encoding (or a bodyless 204/304/3xx), and
     *  3. the status is not an error we'd rather shut the door on.
     *
     * Responses that stay close-delimited (the on-the-fly ZIP stream has no
     * length framing and relies on the connection close to delimit the body)
     * and every 4xx/5xx pass through untouched, and the caller's loop closes
     * the socket for them exactly like the old single-request flow. The video
     * range requests — the actual stutter source over Wi-Fi — ride one warm
     * TCP connection for the whole playback.
     */
    private class KeepAliveHeaderPatcher(
        private val out: OutputStream
    ) : OutputStream() {

        /** Set once per request: may this connection be reused afterwards? */
        @Volatile
        var patchingEnabled: Boolean = false
            private set

        /** Set when the last response header was rewritten to keep-alive. */
        @Volatile
        var lastResponseKeptAlive: Boolean = false
            private set

        private val headerBuffer = ByteArrayOutputStream(2048)
        private var buffering = false

        /** Called at the start of every request with the negotiation result. */
        fun beginRequest(canReuse: Boolean) {
            patchingEnabled = canReuse
            lastResponseKeptAlive = false
            buffering = canReuse
            headerBuffer.reset()
        }

        /** Called after each request handler finishes. If the response header's
         *  terminator was never recognized (a malformed header that predates the
         *  CRLF fix, or a handler that never wrote one), the whole response would
         *  still sit in headerBuffer and be silently discarded when the socket
         *  closes — the guest sees zero bytes for a request the server claims to
         *  have served. Flushing whatever is buffered verbatim guarantees every
         *  handled request actually reaches the client. */
        fun finishRequest() {
            if (headerBuffer.size() > 0) {
                val bytes = headerBuffer.toByteArray()
                headerBuffer.reset()
                buffering = false
                out.write(bytes, 0, bytes.size)
            }
            buffering = false
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            if (!buffering) {
                out.write(b, off, len)
                return
            }
            headerBuffer.write(b, off, len)
            val bytes = headerBuffer.toByteArray()
            if (bytes.size > MAX_BUFFERED_HEADER_BYTES) {
                // Defensive: never buffer more than a header could be. Emit
                // everything verbatim and stop patching this response.
                buffering = false
                out.write(bytes, 0, bytes.size)
                headerBuffer.reset()
                return
            }
            val headerEnd = findHeaderEnd(bytes)
            if (headerEnd < 0) return // header still incomplete, keep buffering

            buffering = false
            headerBuffer.reset()
            val headerText = String(bytes, 0, headerEnd, Charsets.ISO_8859_1)
            if (patchingEnabled && isReusableFraming(headerText)) {
                lastResponseKeptAlive = true
                val patched = CONNECTION_CLOSE_REGEX.replace(headerText, "Connection: keep-alive")
                out.write(patched.toByteArray(Charsets.ISO_8859_1))
                out.write(END_OF_HEADER)
            } else {
                out.write(bytes, 0, headerEnd + 4)
            }
            if (headerEnd + 4 < bytes.size) {
                out.write(bytes, headerEnd + 4, bytes.size - headerEnd - 4)
            }
        }

        override fun write(b: Int) {
            write(byteArrayOf(b.toByte()), 0, 1)
        }

        override fun flush() = out.flush()

        private fun findHeaderEnd(bytes: ByteArray): Int = HttpHeaderFraming.findHeaderEnd(bytes)

        private fun isReusableFraming(headerText: String): Boolean {
            val lower = headerText.lowercase(Locale.ROOT)
            if (lower.contains("content-length:") || lower.contains("transfer-encoding:")) {
                // 4xx/5xx replies keep closing: a rejected client should not
                // hold a socket open retrying against the same rejection.
                val status = headerText.lineSequence().firstOrNull()
                    ?.split(" ")?.getOrNull(1)?.toIntOrNull() ?: 999
                return status in 200..399
            }
            // 204 No Content / 304 Not Modified: bodyless by definition
            val status = headerText.lineSequence().firstOrNull()
                ?.split(" ")?.getOrNull(1)?.toIntOrNull() ?: 999
            return status == 204 || status == 304
        }

        companion object {
            private val END_OF_HEADER = HttpHeaderFraming.END_OF_HEADER
            private val CONNECTION_CLOSE_REGEX = Regex(
                "Connection:\\s*close",
                RegexOption.IGNORE_CASE
            )
            private const val MAX_BUFFERED_HEADER_BYTES = 16 * 1024
        }
    }

    /**
     * NDJSON stream preamble: proper RFC 7230 chunked transfer encoding, so the
     * guest browser (and any middlebox on the path) always sees a self-describing
     * body length. The previous framing relied on connection close to delimit the
     * body — legal, but exactly the shape HTTP-inspecting antivirus proxies and
     * some home routers silently truncate after the first flushed segment, which
     * stranded guests on a header-only listing. Chunked keeps the progressive
     * per-line writes AND removes the ambiguity.
     */
    private fun sendNdjsonStreamHeader(outputStream: OutputStream) {
        val sb = StringBuilder()
        sb.append("HTTP/1.1 200 OK\r\n")
        sb.append("Content-Type: application/x-ndjson; charset=UTF-8\r\n")
        sb.append("Transfer-Encoding: chunked\r\n")
        sb.append("Cache-Control: no-cache, no-store, must-revalidate, max-age=0\r\n")
        sb.append("Pragma: no-cache\r\n")
        sb.append("Expires: 0\r\n")
                sb.append("X-Accel-Buffering: no\r\n")
        sb.append("Connection: close\r\n\r\n")
        outputStream.write(sb.toString().toByteArray(Charsets.UTF_8))
        outputStream.flush()
    }

    /** Writes one NDJSON record as a properly framed HTTP chunk and pushes it out.
     *  Lines end with CRLF: every line-based consumer accepts it (the browser's
     *  line splitter trims the CR, the Android guest's BufferedReader.readLine
     *  handles CRLF natively), and middleboxes that normalize line endings keep
     *  a working separator either way. */
    private fun writeNdjsonLine(outputStream: OutputStream, line: String) {
        val payload = (line + "\r\n").toByteArray(Charsets.UTF_8)
        val chunkHead = Integer.toHexString(payload.size) + "\r\n"
        outputStream.write(chunkHead.toByteArray(Charsets.US_ASCII))
        outputStream.write(payload)
        outputStream.write("\r\n".toByteArray(Charsets.US_ASCII))
        outputStream.flush()
    }

    /** Terminates a chunked NDJSON body. */
    private fun finishNdjsonStream(outputStream: OutputStream) {
        outputStream.write("0\r\n\r\n".toByteArray(Charsets.US_ASCII))
        outputStream.flush()
    }

    /**
     * Track inventory for containers the MP4 box analyzer cannot parse (MKV, WebM,
     * TS, AVI...). Browsers can only ever play the first audio track of these
     * containers, so the result is marked switchable=false and the web client
     * surfaces it as information instead of offering a fake switcher.
     */
    private fun extractGenericMediaInfoJson(file: File): String? {
        return try {
            val extractor = android.media.MediaExtractor()
            try {
                extractor.setDataSource(file.absolutePath)

                val audioTracks = mutableListOf<String>()
                var videoJson: String? = null

                for (i in 0 until extractor.trackCount) {
                    val format = extractor.getTrackFormat(i)
                    val mime = format.getString(android.media.MediaFormat.KEY_MIME) ?: continue
                    if (mime.startsWith("audio/")) {
                        val channels = if (format.containsKey(android.media.MediaFormat.KEY_CHANNEL_COUNT)) {
                            format.getInteger(android.media.MediaFormat.KEY_CHANNEL_COUNT)
                        } else -1
                        val language = if (format.containsKey(android.media.MediaFormat.KEY_LANGUAGE)) {
                            format.getString(android.media.MediaFormat.KEY_LANGUAGE) ?: "und"
                        } else "und"
                        val codec = mime.substringAfter("audio/").uppercase(java.util.Locale.ROOT)
                        audioTracks.add(
                            "{\"index\":${audioTracks.size},\"codec\":\"$codec\",\"language\":\"${fileManager.escapeJson(language)}\",\"channels\":$channels}"
                        )
                    } else if (mime.startsWith("video/") && videoJson == null) {
                        val width = if (format.containsKey(android.media.MediaFormat.KEY_WIDTH)) {
                            format.getInteger(android.media.MediaFormat.KEY_WIDTH)
                        } else 0
                        val height = if (format.containsKey(android.media.MediaFormat.KEY_HEIGHT)) {
                            format.getInteger(android.media.MediaFormat.KEY_HEIGHT)
                        } else 0
                        val codec = mime.substringAfter("video/").uppercase(java.util.Locale.ROOT)
                        videoJson = "{\"codec\":\"$codec\",\"width\":$width,\"height\":$height}"
                    }
                }

                if (audioTracks.isEmpty() && videoJson == null) return null

                val container = file.extension.lowercase(java.util.Locale.ROOT).ifEmpty { "other" }
                "{\"container\":\"$container\",\"switchable\":false,\"audioTracks\":[${audioTracks.joinToString(",")}],\"video\":${videoJson ?: "null"}}"
            } finally {
                extractor.release()
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Prepares a moov patch that makes the requested audio track the default, or null
     * when no selection is requested, the index is unknown, or the file is not a
     * patchable MP4. audioIndex follows the /api/media-info audioTracks order;
     * 0 means the file already plays the requested track.
     */
    private fun resolveAudioTrackPatch(videoFile: File, audioIndex: Int?): BodyPatch? {
        if (audioIndex == null || audioIndex <= 0) return null
        val info = mp4TrackAnalyzer.getCachedMediaInfo(videoFile) ?: return null
        val track = info.audioTracks.getOrNull(audioIndex) ?: return null
        val reordered = mp4TrackAnalyzer.getReorderedMoov(videoFile, info, track.trackId) ?: return null
        return BodyPatch(offset = info.moovOffset, bytes = reordered)
    }

    private suspend fun sendVideoStreamResponse(
        outputStream: OutputStream,
        file: File,
        rangeRequest: VideoRangeRequest,
        mimeType: String,
        isHeadRequest: Boolean,
        audioPatch: BodyPatch? = null
    ) {
        try {
            val headers = when (rangeRequest) {
                is VideoRangeRequest.Unsatisfiable -> {
                    """
                        HTTP/1.1 416 Range Not Satisfiable
                        Content-Range: bytes */${rangeRequest.fileLength}
                        Content-Length: 0
                        Content-Type: $mimeType
                        Accept-Ranges: bytes
                        Cache-Control: no-cache, no-store, must-revalidate, max-age=0
                        Connection: close

                    """.trimIndent() + "\r\n"
                }

                is VideoRangeRequest.FullFile -> {
                    """
                        HTTP/1.1 200 OK
                        Content-Type: $mimeType
                        Content-Length: ${rangeRequest.fileLength}
                        Accept-Ranges: bytes
                        Cache-Control: no-cache, no-store, must-revalidate, max-age=0
                        Connection: close

                    """.trimIndent() + "\r\n"
                }

                is VideoRangeRequest.Partial -> {
                    """
                        HTTP/1.1 206 Partial Content
                        Accept-Ranges: bytes
                        Content-Range: bytes ${rangeRequest.spec.startByte}-${rangeRequest.spec.endByte}/${rangeRequest.spec.fileLength}
                        Content-Length: ${rangeRequest.spec.contentLength}
                        Content-Type: $mimeType
                        Cache-Control: no-cache, no-store, must-revalidate, max-age=0
                        Connection: close

                    """.trimIndent() + "\r\n"
                }
            }

            withContext(Dispatchers.IO) {
                outputStream.write(headers.toByteArray(Charsets.UTF_8))
            }

            if (isHeadRequest) return

            when (rangeRequest) {
                is VideoRangeRequest.Unsatisfiable -> Unit
                is VideoRangeRequest.FullFile -> streamBodyRange(
                    file = file,
                    startByte = 0L,
                    endByteExclusive = rangeRequest.fileLength.coerceAtLeast(0L),
                    audioPatch = audioPatch,
                    outputStream = outputStream
                )

                is VideoRangeRequest.Partial -> streamBodyRange(
                    file = file,
                    startByte = rangeRequest.spec.startByte,
                    endByteExclusive = rangeRequest.spec.endByte + 1L,
                    audioPatch = audioPatch,
                    outputStream = outputStream
                )
            }
        } catch (_: Exception) {
            // Graceful handling of client-abort during video seeking
        }
    }

    /**
     * Streams the byte range [startByte, endByteExclusive) of [file], substituting
     * the patched moov region from [audioPatch] where the two overlap. The patch is
     * the same length as the region it replaces, so offsets and Content-Length are
     * unaffected and everything outside moov is served zero-copy as before.
     */
    private suspend fun streamBodyRange(
        file: File,
        startByte: Long,
        endByteExclusive: Long,
        audioPatch: BodyPatch?,
        outputStream: OutputStream
    ) {
        if (audioPatch == null) {
            if (endByteExclusive > startByte) {
                videoStreamDataSource.streamByteRange(
                    file = file,
                    rangeSpec = ByteRangeSpec(
                        startByte = startByte,
                        endByte = endByteExclusive - 1L,
                        contentLength = endByteExclusive - startByte,
                        fileLength = file.length()
                    ),
                    outputStream = outputStream
                )
            }
            return
        }

        val patchStart = audioPatch.offset
        val patchEnd = audioPatch.offset + audioPatch.bytes.size

        // Segment before the patch region: plain file bytes
        if (startByte < patchStart) {
            val segmentEnd = endByteExclusive.coerceAtMost(patchStart)
            if (segmentEnd > startByte) {
                videoStreamDataSource.streamByteRange(
                    file = file,
                    rangeSpec = ByteRangeSpec(
                        startByte = startByte,
                        endByte = segmentEnd - 1L,
                        contentLength = segmentEnd - startByte,
                        fileLength = file.length()
                    ),
                    outputStream = outputStream
                )
            }
        }

        // Segment inside the patch region: patched moov bytes
        val patchFrom = startByte.coerceAtLeast(patchStart)
        val patchTo = endByteExclusive.coerceAtMost(patchEnd)
        if (patchFrom < patchTo) {
            withContext(Dispatchers.IO) {
                outputStream.write(
                    audioPatch.bytes,
                    (patchFrom - patchStart).toInt(),
                    (patchTo - patchFrom).toInt()
                )
                outputStream.flush()
            }
        }

        // Segment after the patch region: plain file bytes again
        if (endByteExclusive > patchEnd) {
            val segmentStart = startByte.coerceAtLeast(patchEnd)
            if (segmentStart < endByteExclusive) {
                videoStreamDataSource.streamByteRange(
                    file = file,
                    rangeSpec = ByteRangeSpec(
                        startByte = segmentStart,
                        endByte = endByteExclusive - 1L,
                        contentLength = endByteExclusive - segmentStart,
                        fileLength = file.length()
                    ),
                    outputStream = outputStream
                )
            }
        }
    }

    private suspend fun sendFileNioChannelResponse(
        outputStream: OutputStream,
        file: File,
        mimeType: String,
        isInline: Boolean,
        isHeadRequest: Boolean = false,
        cacheControl: String = "no-cache, no-store, must-revalidate, max-age=0"
    ) = withContext(serverDispatchers.heavyTransferDispatcher) {
        try {
            val fileName = file.name
            val encodedFileName = java.net.URLEncoder.encode(fileName, "UTF-8").replace("+", "%20")
            val dispositionType = if (isInline) "inline" else "attachment"

            // Header bytes must be CRLF-terminated and free of the leading newline
            // the old raw-string template emitted. The keep-alive patcher delimits
            // headers with CRLFCRLF: LF-only lines made findHeaderEnd miss the
            // terminator, so every response smaller than its 16 KB header window
            // (256 px WebP thumbnails, small text views, small downloads) stayed
            // buffered until the request ended and was then discarded — the guest
            // browser received zero bytes and rendered fallback icons instead of
            // thumbnails. HttpHeaderFraming keeps the framing valid by construction.
            val headers = HttpHeaderFraming.buildFileResponseHeaders(
                mimeType = mimeType,
                contentLength = file.length(),
                contentDisposition = "$dispositionType; filename=\"$fileName\"; filename*=UTF-8''$encodedFileName",
                cacheControl = cacheControl
            )

            outputStream.write(headers.toByteArray(Charsets.UTF_8))
            if (isHeadRequest) return@withContext

            // Zero-GC Direct Memory Mapped NIO FileChannel stream transfer with 512 KB Reusable Direct Buffer
            FileInputStream(file).use { fis ->
                val channel = fis.channel
                val outChannel = Channels.newChannel(outputStream)

                directBufferPool.useBuffer { buffer ->
                    while (channel.read(buffer) != -1) {
                        buffer.flip()
                        outChannel.write(buffer)
                        buffer.clear()
                    }
                    outputStream.flush()
                }
            }
        } catch (_: Exception) {
            // Graceful handling of client disconnects
        }
    }

    private fun sendZipStreamResponse(outputStream: OutputStream, targets: List<File>, zipName: String) {
        try {
            val encodedZipName = java.net.URLEncoder.encode(zipName, "UTF-8").replace("+", "%20")
            val sb = StringBuilder()
            sb.append("HTTP/1.1 200 OK\r\n")
            sb.append("Content-Type: application/zip\r\n")
            sb.append("Content-Disposition: attachment; filename=\"").append(zipName).append("\"; filename*=UTF-8''").append(encodedZipName).append("\r\n")
            sb.append("Cache-Control: no-cache, no-store, must-revalidate, max-age=0\r\n")
            sb.append("Connection: close\r\n\r\n")

            outputStream.write(sb.toString().toByteArray(Charsets.UTF_8))

            if (targets.size == 1 && targets[0].isDirectory) {
                fileManager.streamDirectoryAsZip(targets[0].absolutePath, outputStream)
            } else {
                fileManager.streamPathsAsZip(targets, outputStream)
            }
            outputStream.flush()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun handleStreamingUpload(
        inputStream: InputStream,
        outputStream: OutputStream,
        targetDirPath: String?,
        fileName: String,
        totalBytesToRead: Long
    ) {
        if (totalBytesToRead <= 0L) {
            val jsonError = "{\"success\":false,\"error\":\"Invalid or missing Content-Length header\"}"
            sendJsonResponse(outputStream, jsonError, 400, "Bad Request")
            return
        }

        val destFolder = fileManager.resolveWithinStorageRoot(targetDirPath)
        if (destFolder == null || !destFolder.isDirectory) {
            sendJsonResponse(outputStream, "{\"success\":false,\"error\":\"Upload target is outside the shared storage boundary\"}", 403, "Forbidden")
            return
        }
        // Restricted sharing: uploads may only land inside the shared folders
        if (fileManager.isShareScopeActive() && !fileManager.isFileWithinSharedScope(destFolder)) {
            sendJsonResponse(outputStream, "{\"success\":false,\"error\":\"Upload target is outside the shared folders\"}", 403, "Forbidden")
            return
        }

        val safeFileName = File(fileName).name
        if (safeFileName.isBlank() || safeFileName == "." || safeFileName == "..") {
            sendJsonResponse(outputStream, "{\"success\":false,\"error\":\"Invalid upload file name\"}", 400, "Bad Request")
            return
        }

        val destFile = File(destFolder, safeFileName)

        try {
            FileOutputStream(destFile).use { fos ->
                val channel = fos.channel
                val buffer = directBufferPool.acquireBuffer()

                try {
                    val tempArray = ByteArray(buffer.capacity())
                    var totalRead = 0L

                    while (totalRead < totalBytesToRead) {
                        val remaining = totalBytesToRead - totalRead
                        val bytesToRead = tempArray.size.toLong().coerceAtMost(remaining).toInt()

                        val read = inputStream.read(tempArray, 0, bytesToRead)
                        if (read == -1) break

                        buffer.clear()
                        buffer.put(tempArray, 0, read)
                        buffer.flip()
                        channel.write(buffer)

                        totalRead += read
                    }
                    fos.flush()
                } finally {
                    directBufferPool.releaseBuffer(buffer)
                }
            }

            val jsonSuccess = "{\"success\":true,\"message\":\"File uploaded successfully\"}"
            sendJsonResponse(outputStream, jsonSuccess)

        } catch (e: Exception) {
            e.printStackTrace()
            val jsonError = "{\"success\":false,\"error\":\"Upload failed: ${e.message}\"}"
            sendJsonResponse(outputStream, jsonError, 500, "Internal Server Error")
        }
    }

    private fun readHeaderLine(inputStream: InputStream): String? {
        val sb = java.lang.StringBuilder()
        while (true) {
            val b = inputStream.read()
            if (b == -1) {
                if (sb.isEmpty()) return null
                break
            }
            if (sb.length >= MAX_HEADER_LINE_BYTES) {
                return null
            }
            if (b == '\r'.code) {
                val next = inputStream.read()
                if (next == '\n'.code) break
                else if (next != -1) sb.append(next.toChar())
            } else if (b == '\n'.code) {
                break
            } else {
                sb.append(b.toChar())
            }
        }
        return sb.toString()
    }

    private fun readExactBytes(inputStream: InputStream, count: Int): ByteArray {
        if (count <= 0) return ByteArray(0)
        val result = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val read = inputStream.read(result, offset, count - offset)
            if (read == -1) break
            offset += read
        }
        return result
    }

    private fun readAssetFile(assetPath: String): ByteArray? {
        return try {
            context.assets.open(assetPath).use { it.readBytes() }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Small binary asset (PNG brand icons): CRLF-framed via HttpHeaderFraming
     * with long-lived caching — these bytes are generated from the master
     * artwork and effectively never change for a given build.
     */
    private fun sendFileBytesWithCache(
        outputStream: OutputStream,
        bytes: ByteArray,
        mimeType: String,
        cacheControl: String = "public, max-age=604800"
    ) {
        val headers = HttpHeaderFraming.buildFileResponseHeaders(
            mimeType = mimeType,
            contentLength = bytes.size.toLong(),
            contentDisposition = "inline",
            cacheControl = cacheControl
        )
        try {
            outputStream.write(headers.toByteArray(Charsets.ISO_8859_1))
            outputStream.write(bytes)
            outputStream.flush()
        } catch (_: Exception) {
            // Client disconnected mid-asset — nothing to recover
        }
    }

    private fun sendCompressibleBytesResponse(
        outputStream: OutputStream,
        bytes: ByteArray,
        mimeType: String,
        acceptEncoding: String?,
        cacheControl: String = "no-cache, no-store, must-revalidate, max-age=0"
    ) {
        val isTextOrJson = mimeType.startsWith("text/") ||
                mimeType.contains("json") ||
                mimeType.contains("javascript") ||
                mimeType.contains("css") ||
                mimeType.contains("html")

        if (isTextOrJson && acceptEncoding?.contains("gzip", ignoreCase = true) == true && bytes.size > 256) {
            sendGzipBytesResponse(outputStream, bytes, mimeType, cacheControl = cacheControl)
        } else {
            sendRawBytesResponse(outputStream, bytes, mimeType, cacheControl = cacheControl)
        }
    }

    private fun sendGzipBytesResponse(
        outputStream: OutputStream,
        bytes: ByteArray,
        mimeType: String,
        statusCode: Int = 200,
        statusText: String = "OK",
        cookieToken: String? = null,
        cacheControl: String = "no-cache, no-store, must-revalidate, max-age=0",
        extraCookieAttribute: String? = null
    ) {
        try {
            val baos = ByteArrayOutputStream()
            GZIPOutputStream(baos).use { gzip ->
                gzip.write(bytes)
                gzip.finish()
            }
            val compressedBytes = baos.toByteArray()

            val sb = StringBuilder()
            sb.append("HTTP/1.1 ").append(statusCode).append(" ").append(statusText).append("\r\n")
            sb.append("Content-Type: ").append(mimeType).append("\r\n")
            sb.append("Content-Encoding: gzip\r\n")
            sb.append("Content-Length: ").append(compressedBytes.size).append("\r\n")
            if (cookieToken != null) {
                sb.append("Set-Cookie: ").append(SecurityManager.COOKIE_NAME).append("=").append(cookieToken).append("; Path=/; SameSite=Lax; HttpOnly\r\n")
            }
            if (extraCookieAttribute != null) {
                sb.append("Set-Cookie: ").append(extraCookieAttribute).append("\r\n")
            }
            sb.append("Cache-Control: ").append(cacheControl).append("\r\n")
            sb.append("Pragma: no-cache\r\n")
            sb.append("Expires: 0\r\n")
            sb.append("Connection: close\r\n\r\n")

            outputStream.write(sb.toString().toByteArray(Charsets.UTF_8))
            outputStream.write(compressedBytes)
            outputStream.flush()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun sendRawBytesResponse(
        outputStream: OutputStream,
        bytes: ByteArray,
        mimeType: String,
        cacheControl: String = "no-cache, no-store, must-revalidate, max-age=0"
    ) {
        val sb = StringBuilder()
        sb.append("HTTP/1.1 200 OK\r\n")
        sb.append("Content-Type: ").append(mimeType).append("\r\n")
        sb.append("Content-Length: ").append(bytes.size).append("\r\n")
        sb.append("Cache-Control: ").append(cacheControl).append("\r\n")
        sb.append("Pragma: no-cache\r\n")
        sb.append("Expires: 0\r\n")
        sb.append("Connection: close\r\n\r\n")

        outputStream.write(sb.toString().toByteArray(Charsets.UTF_8))
        outputStream.write(bytes)
        outputStream.flush()
    }

    private fun sendRedirectWithCookie(
        outputStream: OutputStream,
        redirectUrl: String,
        sessionToken: String,
        rememberedToken: String? = null
    ) {
        val sb = StringBuilder()
        sb.append("HTTP/1.1 302 Found\r\n")
        sb.append("Location: ").append(redirectUrl).append("\r\n")
        sb.append("Set-Cookie: ").append(SecurityManager.COOKIE_NAME).append("=").append(sessionToken).append("; Path=/; SameSite=Lax; HttpOnly\r\n")
        if (rememberedToken != null) {
            sb.append("Set-Cookie: ").append(rememberedCookieAttribute(rememberedToken)).append("\r\n")
        }
        sb.append("Content-Length: 0\r\n")
        sb.append("Connection: close\r\n\r\n")

        outputStream.write(sb.toString().toByteArray(Charsets.UTF_8))
        outputStream.flush()
    }

    private fun sendJsonResponseWithCookie(
        outputStream: OutputStream,
        json: String,
        sessionToken: String,
        acceptEncoding: String? = null,
        rememberedToken: String? = null
    ) {
        val extraCookie = rememberedToken?.let { rememberedCookieAttribute(it) }
        val bytes = json.toByteArray(Charsets.UTF_8)
        if (acceptEncoding?.contains("gzip", ignoreCase = true) == true && bytes.size > 256) {
            sendGzipBytesResponse(
                outputStream, bytes, "application/json; charset=UTF-8", 200, "OK",
                sessionToken, extraCookieAttribute = extraCookie
            )
        } else {
            val sb = StringBuilder()
            sb.append("HTTP/1.1 200 OK\r\n")
            sb.append("Content-Type: application/json; charset=UTF-8\r\n")
            sb.append("Set-Cookie: ").append(SecurityManager.COOKIE_NAME).append("=").append(sessionToken).append("; Path=/; SameSite=Lax; HttpOnly\r\n")
            if (extraCookie != null) {
                sb.append("Set-Cookie: ").append(extraCookie).append("\r\n")
            }
            sb.append("Content-Length: ").append(bytes.size).append("\r\n")
            sb.append("Cache-Control: no-cache, no-store, must-revalidate, max-age=0\r\n")
            sb.append("Pragma: no-cache\r\n")
            sb.append("Expires: 0\r\n")
            sb.append("Connection: close\r\n\r\n")

            outputStream.write(sb.toString().toByteArray(Charsets.UTF_8))
            outputStream.write(bytes)
            outputStream.flush()
        }
    }

    private fun sendJsonResponse(
        outputStream: OutputStream,
        json: String,
        statusCode: Int = 200,
        statusText: String = "OK",
        acceptEncoding: String? = null
    ) {
        val bytes = json.toByteArray(Charsets.UTF_8)
        if (acceptEncoding?.contains("gzip", ignoreCase = true) == true && bytes.size > 256) {
            sendGzipBytesResponse(outputStream, bytes, "application/json; charset=UTF-8", statusCode, statusText)
        } else {
            val sb = StringBuilder()
            sb.append("HTTP/1.1 ").append(statusCode).append(" ").append(statusText).append("\r\n")
            sb.append("Content-Type: application/json; charset=UTF-8\r\n")
            sb.append("Content-Length: ").append(bytes.size).append("\r\n")
                        sb.append("Cache-Control: no-cache, no-store, must-revalidate, max-age=0\r\n")
            sb.append("Pragma: no-cache\r\n")
            sb.append("Expires: 0\r\n")
            sb.append("Connection: close\r\n\r\n")

            outputStream.write(sb.toString().toByteArray(Charsets.UTF_8))
            outputStream.write(bytes)
            outputStream.flush()
        }
    }

    private fun send404Response(outputStream: OutputStream, message: String) {
        val html = "<html><body><h1>404 Not Found</h1><p>$message</p></body></html>"
        val bytes = html.toByteArray(Charsets.UTF_8)
        val sb = StringBuilder()
        sb.append("HTTP/1.1 404 Not Found\r\n")
        sb.append("Content-Type: text/html; charset=UTF-8\r\n")
        sb.append("Content-Length: ").append(bytes.size).append("\r\n")
        sb.append("Cache-Control: no-cache, no-store, must-revalidate, max-age=0\r\n")
        sb.append("Pragma: no-cache\r\n")
        sb.append("Expires: 0\r\n")
        sb.append("Connection: close\r\n\r\n")

        outputStream.write(sb.toString().toByteArray(Charsets.UTF_8))
        outputStream.write(bytes)
        outputStream.flush()
    }

    private fun parseQueryParamsList(queryString: String): Map<String, List<String>> {
        if (queryString.isBlank()) return emptyMap()
        val params = mutableMapOf<String, MutableList<String>>()
        for (pair in queryString.split("&")) {
            val parts = pair.split("=")
            if (parts.size == 2) {
                val key = parseUrlComponent(parts[0])
                val rawVal = parseUrlComponent(parts[1])
                val values = rawVal.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                params.getOrPut(key) { mutableListOf() }.addAll(values)
            }
        }
        return params
    }

    private fun parseQueryParams(queryString: String): Map<String, String> {
        if (queryString.isBlank()) return emptyMap()
        val params = mutableMapOf<String, String>()
        for (pair in queryString.split("&")) {
            val parts = pair.split("=")
            if (parts.size == 2) {
                val key = parseUrlComponent(parts[0])
                val value = parseUrlComponent(parts[1])
                params[key] = value
            }
        }
        return params
    }

    private fun parseUrlComponent(component: String): String {
        return try {
            val percentEncoded = component.replace("+", "%2B")
            URLDecoder.decode(percentEncoded, "UTF-8")
        } catch (_: Exception) {
            component
        }
    }

    private fun extractJsonField(json: String, fieldName: String): String? {
        return extractJsonStringField(json, fieldName)
    }

    fun extractJsonStringField(json: String, fieldName: String): String? {
        val keyPattern = "\"$fieldName\""
        val keyIndex = json.indexOf(keyPattern)
        if (keyIndex == -1) return null

        var index = keyIndex + keyPattern.length

        // Skip whitespace up to ':'
        while (index < json.length && json[index].isWhitespace()) {
            index++
        }
        if (index >= json.length || json[index] != ':') return null
        index++ // skip ':'

        // Skip whitespace up to opening quote '"'
        while (index < json.length && json[index].isWhitespace()) {
            index++
        }
        if (index >= json.length || json[index] != '"') return null
        index++ // skip opening quote

        // Read string content handling RFC 8259 escape sequences
        val sb = StringBuilder()
        var isEscaped = false

        while (index < json.length) {
            val ch = json[index]
            if (isEscaped) {
                when (ch) {
                    '"' -> sb.append('"')
                    '\\' -> sb.append('\\')
                    '/' -> sb.append('/')
                    'b' -> sb.append('\b')
                    'f' -> sb.append('\u000C')
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    'u' -> {
                        if (index + 4 < json.length) {
                            val hex = json.substring(index + 1, index + 5)
                            try {
                                val codePoint = hex.toInt(16)
                                sb.append(codePoint.toChar())
                                index += 4
                            } catch (_: NumberFormatException) {
                                sb.append("\\u")
                            }
                        } else {
                            sb.append("\\u")
                        }
                    }
                    else -> sb.append(ch)
                }
                isEscaped = false
            } else {
                if (ch == '\\') {
                    isEscaped = true
                } else if (ch == '"') {
                    // Reached terminating unescaped quote
                    return sb.toString()
                } else {
                    sb.append(ch)
                }
            }
            index++
        }

        return null // Unterminated string
    }

    @Synchronized
    fun stopServer(reason: String = "Normal Shutdown") {
        if (_serverStatus.value == ServerStatus.STOPPED) return

        _serverStatus.value = ServerStatus.STOPPING

        // 1. Wipe all active session tokens and PINs
        securityManager.clearSessions()
        connectionApprovalManager.clearPendingRequest()
        connectedSessionManager.clearAllSessions()
        uploadApprovalManager.clearAll()
        hotspotClientTracker.reset()

        try {
            serverSocket?.close()
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            serverSocket = null
        }

        synchronized(activeConnections) {
            val connectionsCopy = ArrayList(activeConnections)
            for (conn in connectionsCopy) {
                closeQuietly(conn)
            }
            activeConnections.clear()
        }
        activeClientSockets.clear()

        serverJob?.cancel()
        serverJob = null

        _serverStartTimeMillis = 0L
        _activePort.value = null
        _serverStatus.value = ServerStatus.STOPPED
    }

    @Synchronized
    fun onHostUrlChanged(newHostIp: String) {
        if (_serverStatus.value != ServerStatus.RUNNING && _serverStatus.value != ServerStatus.RECONNECTING) {
            return
        }
        hostUrlChangeHandler.handleHostUrlChanged(newHostIp)
    }

    fun hasConnectedHotspotClient(hotspotIp: String?, hotspotInterfaceName: String?): Boolean {
        return hotspotClientTracker.hasConnectedHotspotClient(hotspotIp, hotspotInterfaceName)
    }

    fun escapeJson(str: String): String {
        val sb = StringBuilder(str.length + 16)
        for (i in 0 until str.length) {
            val c = str[i]
            when (c) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    if (c.code < 0x20) {
                        val hex = Integer.toHexString(c.code)
                        sb.append("\\u")
                        repeat(4 - hex.length) {
                            sb.append('0')
                        }
                        sb.append(hex)
                    } else {
                        sb.append(c)
                    }
                }
            }
        }
        return sb.toString()
    }

    private fun closeQuietly(closeable: Closeable?) {
        try {
            closeable?.close()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /**
     * Client-type restriction (Task 6.6): the host may allow only certain
     * guest kinds. Classification anchors on the User-Agent when it is
     * unambiguous — AirSlice clients identify themselves explicitly and
     * browsers are recognizable — and falls back to the declared type from
     * the request body for unknown agents. The declared label alone is never
     * treated as proof: a plain HttpURLConnection claiming "android" without
     * the AirSlice UA marker is classified as a generic web client. This is
     * a convenience fence, not cryptographic attestation; the enforcement
     * point (host server) is what the task requires.
     */
    private suspend fun isClientTypeBlocked(declaredClient: String?, userAgent: String): Boolean {
        val lowerUa = userAgent.lowercase()
        val resolvedType = when {
            lowerUa.contains("airslice-android") -> "android"
            lowerUa.contains("airslice-desktop") -> "desktop"
            lowerUa.contains("mozilla") ||
                lowerUa.contains("chrome") ||
                lowerUa.contains("safari") ||
                lowerUa.contains("firefox") ||
                lowerUa.contains("edg") ||
                lowerUa.contains("opr/") -> "web"
            declaredClient == "android" || declaredClient == "web" || declaredClient == "desktop" -> declaredClient
            else -> "web"
        }
        val allowed = runCatching {
            settingsRepository.getAllowedClientTypes().first()
        }.getOrDefault(SettingsRepositoryImpl.DEFAULT_CLIENT_TYPES)
        return resolvedType !in allowed
    }

    private suspend fun sendClientTypeBlocked(
        outputStream: OutputStream,
        acceptEncoding: String?
    ) {
        sendJsonResponse(
            outputStream,
            "{\"success\":false,\"code\":\"CLIENT_TYPE_BLOCKED\",\"error\":\"This client type is not allowed by the host\"}",
            403, "Forbidden", acceptEncoding
        )
    }

    /** Remembered-device cookie reader for the resume endpoint. */
    private fun extractRememberedTokenFromCookie(cookieHeader: String?): String? {
        if (cookieHeader.isNullOrBlank()) return null
        for (cookie in cookieHeader.split(";")) {
            val parts = cookie.trim().split("=", limit = 2)
            if (parts.size == 2 && parts[0].trim() == REMEMBERED_COOKIE_NAME) {
                return parts[1].trim()
            }
        }
        return null
    }

    /** Cookie attributes for the long-lived remembered-device credential. */
    private fun rememberedCookieAttribute(token: String): String {
        // One year: the credential outlives browser restarts on purpose; the
        // host's revoke paths (block, forget, PIN regeneration) are the
        // security boundary, not the cookie lifetime.
        return "$REMEMBERED_COOKIE_NAME=$token; Path=/; SameSite=Lax; HttpOnly; Max-Age=31536000"
    }

    /**
     * One-tap sign-in gate: when the host requires connection approval, every
     * newly authenticated guest waits for an explicit host tap — unless the
     * device was trusted once, which permanently skips the prompt.
     */
    private suspend fun connectionApprovalRequiredFor(clientIp: String): Boolean {
        val required = runCatching {
            settingsRepository.getConnectionApprovalRequired().first()
        }.getOrDefault(false)
        if (!required) return false
        val normalizedIp = clientIp.trim().removePrefix("::ffff:")
        val trusted = runCatching {
            settingsRepository.getTrustedApprovalIps().first()
        }.getOrDefault(emptySet())
        return normalizedIp !in trusted
    }

    /**
     * Blacklist check for the engine's earliest gate: a blocked guest never
     * reaches the login page or the PIN brute-force limiter — every request
     * dies with a bare 403 until the host unblocks the address.
     */
    private suspend fun isClientBlocked(clientIp: String): Boolean {
        val normalizedIp = clientIp.trim().removePrefix("::ffff:")
        return runCatching {
            settingsRepository.getBlockedClientIps().first().contains(normalizedIp)
        }.getOrDefault(false)
    }

    /**
     * Sliding-window per-IP guard against pairing-code brute forcing: eight
     * wrong codes inside a minute lock the login endpoint for that address
     * until the window drains. Failures vanish automatically, so a genuine
     * guest mistyping a few times is never locked out for long.
     */
    private class LoginRateLimiter {
        private val failures = ConcurrentHashMap<String, MutableList<Long>>()

        fun recordFailure(ip: String) {
            val now = System.currentTimeMillis()
            val list = failures.getOrPut(ip) { mutableListOf() }
            synchronized(list) {
                list += now
                list.removeAll { it < now - WINDOW_MS }
            }
        }

        fun isBlocked(ip: String): Boolean {
            val now = System.currentTimeMillis()
            val list = failures[ip] ?: return false
            return synchronized(list) {
                list.removeAll { it < now - WINDOW_MS }
                list.size >= MAX_FAILURES
            }
        }

        fun clear(ip: String) {
            failures.remove(ip)
        }

        private companion object {
            const val WINDOW_MS = 60_000L
            const val MAX_FAILURES = 8
        }
    }

    private val loginRateLimiter = LoginRateLimiter()

    /**
     * Bridges Live Camera frames into the guest's MJPEG HTTP response.
     * Frames arrive on the camera analysis thread; a single lock keeps the
     * multipart stream coherent. A dropped connection flips [isOpen] so the
     * manager releases the camera claim.
     */
    private inner class GuestMjpegSink(private val out: OutputStream) : LiveCameraManager.GuestCameraSink {
        private val started = java.util.concurrent.atomic.AtomicBoolean(false)
        @Volatile
        private var open = true

        override val isOpen: Boolean
            get() = open

        fun start() {
            started.set(true)
        }

        override fun onJpeg(bytes: ByteArray) {
            if (!open || !started.get()) return
            try {
                synchronized(this) {
                    out.write("--airslicecam\r\nContent-Type: image/jpeg\r\nContent-Length: ${bytes.size}\r\n\r\n".toByteArray())
                    out.write(bytes)
                    out.write("\r\n\r\n".toByteArray())
                    out.flush()
                }
            } catch (_: Exception) {
                open = false
            }
        }
    }

    companion object {
        private const val MAX_REQUEST_HEADERS = 100
        private const val MAX_HEADER_LINE_BYTES = 8 * 1024

        /** /api/login bodies carry a pairing code — anything larger is hostile. */
        private const val MAX_LOGIN_BODY_BYTES = 8 * 1024L

        /** Long-lived remembered-device credential cookie (Task 5.3). The
         *  Android guest and the engine share this literal by contract. */
        const val REMEMBERED_COOKIE_NAME = "airslice_device"

        /**
         * Builds the /api/server-info body with JSONObject instead of a
         * hand-rolled template: the template a Live Camera build shipped
         * carried a stray quote after the uploadTrusted boolean, and every
         * client that parses the response failed — the desktop app showed
         * "Bad server response: Failed to read JSON" and the guest web UI,
         * which polls this endpoint, stayed blank. Constructing the object
         * field by field makes that class of quoting bug impossible.
         */
        fun serverInfoJson(
            connectionMode: String,
            deviceName: String,
            requirePin: Boolean,
            authenticated: Boolean,
            language: String,
            isRtl: Boolean,
            uploadAllowed: Boolean,
            uploadTrusted: Boolean,
            cameraAvailable: Boolean = false
        ): JSONObject = JSONObject()
            .put("connectionMode", connectionMode)
            .put("deviceName", deviceName)
            .put("requirePin", requirePin)
            .put("authenticated", authenticated)
            .put("language", language)
            .put("isRtl", isRtl)
            .put("uploadAllowed", uploadAllowed)
            .put("uploadTrusted", uploadTrusted)
            .put("cameraAvailable", cameraAvailable)
            .put("platform", "android")
    }
}
