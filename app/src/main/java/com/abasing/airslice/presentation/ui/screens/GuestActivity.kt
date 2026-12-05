package com.abasing.airslice.presentation.ui.screens

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.PlayerView
import com.abasing.airslice.BuildConfig
import com.abasing.airslice.R
import com.abasing.airslice.data.ActiveServerPort
import com.abasing.airslice.data.LanDiscoveryScanner
import com.abasing.airslice.presentation.ui.theme.AirSliceTheme
import com.abasing.airslice.presentation.ui.theme.AppColors
import com.abasing.airslice.presentation.ui.theme.Hairline
import com.abasing.airslice.presentation.ui.theme.IosBlue
import com.abasing.airslice.presentation.ui.theme.IosGreen
import com.abasing.airslice.presentation.ui.theme.IosRed
import com.abasing.airslice.presentation.ui.theme.Surface1
import com.abasing.airslice.presentation.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Guest Mode host screen: browse and stream media from another AirSlice device
 * (phone or desktop peer) over the local network, reusing the exact same HTTP
 * API the web browser guest uses. Deliberately self-contained — plain Activity
 * + a small blocking HTTP client, no Hilt graph of its own.
 */
class GuestActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AirSliceTheme {
                GuestScreen(onClose = { finish() })
            }
        }
    }
}

/** One parsed NDJSON item from the host's /api/files stream. */
private data class GuestEntry(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val formattedSize: String,
    val mimeType: String
)

/** A subtitle sidecar (or picked file) ready to be side-loaded into ExoPlayer. */
private data class GuestSubtitleTrack(
    val label: String,
    val url: String,
    val mimeType: String
)

private val guestVideoExtensions = setOf("mp4", "mkv", "webm", "avi", "mov", "m4v", "3gp", "ts", "hevc", "mpg", "mpeg")

private val guestSubtitleExtensions = setOf("srt", "vtt", "ass", "ssa")

private const val MAX_PICKED_SUBTITLE_BYTES = 8 * 1024 * 1024

private fun subtitleMimeType(extension: String): String = when (extension) {
    "srt" -> "application/x-subrip"
    "vtt" -> "text/vtt"
    else -> "text/x-ssa"
}

/**
 * Matches a sidecar subtitle to its video: exact same stem ("movie.srt") or
 * the stem followed by a short language/edition tag ("movie.en.srt",
 * "movie-en", "movie_forced"). Returns the tag ("" when exact) or null when
 * the file is not a sidecar of this video.
 */
private fun subtitleTagOf(videoName: String, subtitleName: String): String? {
    val videoStem = videoName.substringBeforeLast('.').lowercase()
    val subtitleStem = subtitleName.substringBeforeLast('.').lowercase()
    if (videoStem.isEmpty() || subtitleStem.isEmpty()) return null
    if (subtitleStem == videoStem) return ""

    for (separator in listOf('.', '-', '_')) {
        val prefix = videoStem + separator
        if (subtitleStem.startsWith(prefix)) {
            val tag = subtitleStem.substring(prefix.length)
            val isLanguageTag = tag.matches(Regex("[a-z]{2,3}"))
            val isEditionTag = tag in setOf("forced", "full", "sdh", "cc", "default", "english", "original")
            if (isLanguageTag || isEditionTag) return tag
        }
    }
    return null
}

/** Sidecar subtitle tracks for [video], found among its [siblings] on the host. */
private fun buildSidecarSubtitleTracks(
    video: GuestEntry,
    siblings: List<GuestEntry>,
    client: GuestHttpClient
): List<GuestSubtitleTrack> {
    val tracks = mutableListOf<GuestSubtitleTrack>()
    for (sibling in siblings) {
        if (sibling.isDirectory) continue
        val extension = sibling.name.substringAfterLast('.', "").lowercase()
        if (extension !in guestSubtitleExtensions) continue
        val tag = subtitleTagOf(video.name, sibling.name) ?: continue
        val label = if (tag.isEmpty()) {
            sibling.name
        } else {
            tag.replaceFirstChar { it.uppercase() }
        }
        tracks += GuestSubtitleTrack(
            label = label,
            url = client.buildViewUrl(sibling.path),
            mimeType = subtitleMimeType(extension)
        )
    }
    return tracks.distinctBy { it.url }
}

private fun isStreamableVideo(entry: GuestEntry): Boolean {
    if (entry.isDirectory) return false
    if (entry.mimeType.startsWith("video/")) return true
    return entry.name.substringAfterLast('.', "").lowercase() in guestVideoExtensions
}

/**
 * Minimal blocking HTTP client for a AirSlice host. Keeps the session cookie
 * returned by /api/login and attaches it to every later call; ExoPlayer reuses
 * the same cookie value for /api/stream requests.
 */
private class GuestHttpClient {

    companion object {
        private const val CONNECT_TIMEOUT_MS = 5_000
        private const val READ_TIMEOUT_MS = 15_000
    }

    private var host: String = ""

    /** Cookie pair ("airslice_session=...") captured from a successful /api/login. */
    var sessionCookie: String? = null
        private set

    fun setHost(rawHost: String) {
        // Tolerate a pasted full URL by stripping the scheme
        val trimmed = rawHost.trim().substringAfter("://")
        host = trimmed.trimEnd('/')
    }

    private fun baseUrl(): String = "http://$host"

    data class ServerInfo(val deviceName: String, val requirePin: Boolean)
    data class LoginResult(val success: Boolean, val error: String?)
    data class Listing(val folderName: String, val entries: List<GuestEntry>)

    fun fetchServerInfo(): ServerInfo {
        val connection = openConnection("/api/server-info")
        try {
            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                throw IOException("HTTP $code")
            }
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(body)
            return ServerInfo(
                deviceName = json.optString("deviceName").ifBlank { "AirSlice host" },
                requirePin = json.optBoolean("requirePin", false)
            )
        } finally {
            connection.disconnect()
        }
    }

    fun login(pin: String): LoginResult {
        val connection = openConnection("/api/login", method = "POST")
        return try {
            // Form-encoded, exactly like the desktop client: the Android host
            // parses form or JSON bodies, but the PC host only reads form
            // fields, so JSON logins to a PC host used to always bounce 401.
            connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            connection.doOutput = true
            val payload = "pin=" + URLEncoder.encode(pin, "UTF-8")
            connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }

            val code = connection.responseCode
            if (code == HttpURLConnection.HTTP_OK) {
                sessionCookie = extractSessionCookie(connection)
                LoginResult(success = true, error = null)
            } else {
                val body = readBodyQuietly(connection.errorStream)
                val error = try {
                    JSONObject(body).optString("error")
                } catch (_: Exception) {
                    ""
                }
                LoginResult(success = false, error = error.ifBlank { "HTTP $code" })
            }
        } finally {
            connection.disconnect()
        }
    }

    fun fetchFiles(path: String?): Listing {
        val query = if (path.isNullOrBlank()) {
            ""
        } else {
            "?path=" + URLEncoder.encode(path, "UTF-8")
        }
        val connection = openConnection("/api/files$query")
        try {
            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                throw IOException("HTTP $code")
            }

            val collected = mutableListOf<GuestEntry>()
            var folderName = ""

            // NDJSON stream: header line, one item per line, final {"done":true} line.
            // A line that fails to parse is not dropped: a middlebox on the path
            // can strip the newline separators while keeping every record intact,
            // so the records are split out of the glued line individually.
            connection.inputStream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                for (line in lines) {
                    if (line.isBlank()) continue
                    for (json in parseLineRecords(line)) {
                        when {
                            json.optBoolean("done", false) -> return Listing(folderName, collected)
                            json.optBoolean("header", false) -> folderName = json.optString("folderName")
                            else -> collected += GuestEntry(
                                name = json.optString("name"),
                                path = json.optString("path"),
                                isDirectory = json.optBoolean("isDirectory", false),
                                formattedSize = json.optString("formattedSize"),
                                mimeType = json.optString("mimeType")
                            )
                        }
                    }
                }
            }
            return Listing(folderName, collected)
        } finally {
            connection.disconnect()
        }
    }

    fun buildStreamUrl(path: String): String {
        return baseUrl() + "/api/stream?path=" + URLEncoder.encode(path, "UTF-8")
    }

    /** Inline content URL (subtitles ride the same boundary-checked endpoint the web guest uses). */
    fun buildViewUrl(path: String): String {
        return baseUrl() + "/api/view?path=" + URLEncoder.encode(path, "UTF-8")
    }

    private fun openConnection(pathWithQuery: String, method: String = "GET"): HttpURLConnection {
        val connection = URL(baseUrl() + pathWithQuery).openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = CONNECT_TIMEOUT_MS
        connection.readTimeout = READ_TIMEOUT_MS
        sessionCookie?.let { connection.setRequestProperty("Cookie", it) }
        return connection
    }

    private fun extractSessionCookie(connection: HttpURLConnection): String? {
        val headers = connection.headerFields ?: return null
        for ((key, values) in headers) {
            if (key == null || !key.equals("set-cookie", ignoreCase = true)) continue
            for (value in values) {
                if (value.startsWith(BuildConfig.COOKIE_NAME)) {
                    // Keep only the name=value pair; attributes are meaningless to this client
                    return value.substringBefore(";").trim()
                }
            }
        }
        return null
    }

    private fun readBodyQuietly(stream: java.io.InputStream?): String {
        return try {
            stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    /** Parses one NDJSON line into its records. A clean line yields exactly one
     *  object; a line whose separators were stripped in transit yields every
     *  record the scanner can recover from the glued text. */
    private fun parseLineRecords(line: String): List<JSONObject> {
        return try {
            listOf(JSONObject(line))
        } catch (_: Exception) {
            splitGluedRecords(line)
        }
    }

    /** Splits a transit-mangled line into its top-level JSON objects: a scanner
     *  that tracks brace depth while honoring string escapes, so records glued
     *  together by a body-rewriting middlebox stay individually parseable.
     *  Garbage between records (chunk-size glue, stray bytes) is skipped. */
    private fun splitGluedRecords(line: String): List<JSONObject> {
        val records = mutableListOf<JSONObject>()
        var depth = 0
        var start = -1
        var inString = false
        var escaped = false
        for (i in line.indices) {
            val c = line[i]
            if (inString) {
                when {
                    escaped -> escaped = false
                    c == '\\' -> escaped = true
                    c == '"' -> inString = false
                }
                continue
            }
            when (c) {
                '"' -> inString = true
                '{' -> {
                    if (depth == 0) start = i
                    depth++
                }
                '}' -> {
                    if (depth > 0) depth--
                    if (depth == 0 && start >= 0) {
                        try {
                            records.add(JSONObject(line.substring(start, i + 1)))
                        } catch (_: Exception) {
                            // Skip a fragment that never formed a full record
                        }
                        start = -1
                    }
                }
            }
        }
        return records
    }
}

@Composable
private fun GuestScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val client = remember { GuestHttpClient() }

    var host by remember { mutableStateOf("192.168.43.1:8080") }
    var pin by remember { mutableStateOf("") }
    var isConnecting by remember { mutableStateOf(false) }
    var connectError by remember { mutableStateOf<String?>(null) }
    var deviceName by remember { mutableStateOf<String?>(null) }

    // Private Connection popup: the manual host + PIN form lives here. While it
    // is open the pinned button behind it turns invisible, exactly as asked.
    var showPrivateConnect by remember { mutableStateOf(false) }

    // Automatic discovery of hosts broadcasting on this network
    val scanner = remember { LanDiscoveryScanner(context) }
    val discoveredHosts by scanner.peersFlow.collectAsState()
    var scanSettled by remember { mutableStateOf(false) }

    var entries by remember { mutableStateOf<List<GuestEntry>>(emptyList()) }
    var currentFolderName by remember { mutableStateOf("") }
    var isListing by remember { mutableStateOf(false) }
    var listingFailed by remember { mutableStateOf(false) }
    var pathStack by remember { mutableStateOf(listOf<String>()) }
    var playingEntry by remember { mutableStateOf<GuestEntry?>(null) }
    var listingRetryKey by remember { mutableStateOf(0) }

    val isConnected = deviceName != null
    val currentPath = pathStack.lastOrNull()

    val connectFailedText = stringResource(id = R.string.guest_connect_failed)
    val pinRequiredText = stringResource(id = R.string.guest_pin_required)
    val listingErrorText = stringResource(id = R.string.guest_listing_error)

    // Port this very phone is hosting on, published by the foreground service.
    // Non-null only while our own server is actually listening.
    val selfHostPort by ActiveServerPort.port.collectAsState()

    val stateIdleText = stringResource(id = R.string.guest_state_idle)
    val stateConnectingText = stringResource(id = R.string.guest_state_connecting)
    val stateConnectedText = stringResource(id = R.string.guest_state_connected)

    val connectionStateText = when {
        isConnecting -> stateConnectingText
        isConnected -> stateConnectedText
        else -> stateIdleText
    }

    // Discovery only runs while the connect page is visible: once a host is
    // connected the scanner is stopped, and it restarts if the page returns.
    DisposableEffect(isConnected) {
        if (!isConnected) {
            scanner.start()
        }
        onDispose {
            scanner.stop()
        }
    }

    // Flip the "keep searching" copy to the settled "no hosts found" copy after
    // a generous grace period, so slow APs are never called broken too early.
    LaunchedEffect(isConnected) {
        if (!isConnected) {
            scanSettled = false
            delay(15_000)
            scanSettled = true
        }
    }

    // System back walks out of the player first, then up the folder stack, then
    // closes the Private Connection popup
    BackHandler(enabled = playingEntry != null || pathStack.isNotEmpty() || showPrivateConnect) {
        when {
            playingEntry != null -> playingEntry = null
            showPrivateConnect -> showPrivateConnect = false
            pathStack.isNotEmpty() -> pathStack = pathStack.dropLast(1)
        }
    }

    /**
     * Connects to [targetHost] (defaults to the typed address). On any failure
     * that needs the manual form — missing PIN, wrong PIN, unreachable host —
     * the Private Connection popup opens prefilled with the address so the
     * user can correct it in one place.
     */
    fun connectToHost(targetHost: String = host, targetPin: String = pin) {
        if (isConnecting) return
        isConnecting = true
        connectError = null
        scope.launch {
            try {
                client.setHost(targetHost)
                val info = withContext(Dispatchers.IO) { client.fetchServerInfo() }

                if (info.requirePin && targetPin.isBlank()) {
                    host = targetHost
                    pin = ""
                    connectError = pinRequiredText
                    showPrivateConnect = true
                    return@launch
                }

                if (info.requirePin) {
                    val login = withContext(Dispatchers.IO) { client.login(targetPin) }
                    if (!login.success) {
                        host = targetHost
                        pin = targetPin
                        connectError = login.error ?: pinRequiredText
                        showPrivateConnect = true
                        return@launch
                    }
                }

                host = targetHost
                deviceName = info.deviceName
                pathStack = emptyList()
                entries = emptyList()
                connectError = null
                showPrivateConnect = false
            } catch (_: Exception) {
                host = targetHost
                connectError = connectFailedText
                showPrivateConnect = true
            } finally {
                isConnecting = false
            }
        }
    }

    // Re-fetch whenever the folder stack changes (also performs the initial listing after connect)
    LaunchedEffect(isConnected, currentPath, listingRetryKey) {
        if (!isConnected) return@LaunchedEffect
        isListing = true
        listingFailed = false
        try {
            val listing = withContext(Dispatchers.IO) { client.fetchFiles(currentPath) }
            entries = listing.entries
            currentFolderName = listing.folderName
        } catch (_: Exception) {
            listingFailed = true
        } finally {
            isListing = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Top bar: back, title, live connection state
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(id = R.string.back),
                    tint = AppColors.TextPrimary
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 4.dp)
            ) {
                Text(
                    text = if (deviceName != null) {
                        stringResource(id = R.string.guest_of_format, deviceName!!)
                    } else {
                        stringResource(id = R.string.guest_mode_title)
                    },
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = connectionStateText,
                    fontSize = 12.sp,
                    color = when {
                        isConnecting -> AppColors.IosRed
                        isConnected -> AppColors.IosGreen
                        else -> AppColors.TextSecondary
                    }
                )
            }
        }

        if (!isConnected) {
            Column(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp)
                        .padding(top = 4.dp)
                ) {
                    Text(
                        text = stringResource(id = R.string.guest_mode_hint),
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = AppColors.TextSecondary
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // Own host preview: while this phone is sharing, let the
                    // owner open their own server as a guest would — checking
                    // the allowed folder list and how the player looks.
                    selfHostPort?.let { port ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = AppColors.Surface1,
                            border = BorderStroke(0.5.dp, AppColors.Hairline),
                            onClick = { connectToHost(targetHost = "127.0.0.1:$port") },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = AppColors.IosGreen.copy(alpha = 0.15f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Smartphone,
                                        contentDescription = null,
                                        modifier = Modifier
                                            .padding(9.dp)
                                            .size(18.dp),
                                        tint = AppColors.IosGreen
                                    )
                                }

                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = stringResource(id = R.string.guest_self_host_title),
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = AppColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = stringResource(id = R.string.guest_self_host_subtitle),
                                        fontSize = 12.sp,
                                        color = AppColors.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = AppColors.IosGreen
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    // Discovered hosts: every AirSlice broadcaster announcing on
                    // this network, deduplicated and most-recent-first
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(id = R.string.guest_discovery_title),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            color = AppColors.TextSecondary
                        )
                        if (isConnecting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(13.dp),
                                strokeWidth = 2.dp,
                                color = AppColors.IosBlue
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    if (discoveredHosts.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = AppColors.Surface1,
                            border = BorderStroke(0.5.dp, AppColors.Hairline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = AppColors.TextSecondary
                                )
                                Text(
                                    text = stringResource(
                                        id = if (scanSettled) R.string.guest_discovery_none
                                        else R.string.guest_discovery_scanning
                                    ),
                                    fontSize = 12.5.sp,
                                    lineHeight = 17.sp,
                                    color = AppColors.TextSecondary
                                )
                            }
                        }
                    } else {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = AppColors.Surface1,
                            border = BorderStroke(0.5.dp, AppColors.Hairline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column {
                                discoveredHosts.forEachIndexed { index, peer ->
                                    DiscoveredHostRow(
                                        host = peer,
                                        onClick = { connectToHost(targetHost = "${peer.host}:${peer.port}") }
                                    )
                                    if (index < discoveredHosts.lastIndex) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp)
                                                .height(0.5.dp)
                                                .background(AppColors.HairlineStrong)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                }

                // Pinned bottom action: manual connection with address + PIN.
                // While the popup it opens is on screen, the button itself goes
                // invisible (alpha 0) but keeps its place, exactly as asked.
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = AppColors.IosBlue.copy(alpha = 0.12f),
                    border = BorderStroke(0.5.dp, AppColors.IosBlue.copy(alpha = 0.35f)),
                    onClick = {
                        connectError = null
                        showPrivateConnect = true
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                        .alpha(if (showPrivateConnect) 0f else 1f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = AppColors.IosBlue
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(id = R.string.guest_private_connect_title),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AppColors.IosBlue
                            )
                            Text(
                                text = stringResource(id = R.string.guest_private_connect_hint),
                                fontSize = 11.sp,
                                color = AppColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        } else {
            // Remote file browser
            Text(
                text = currentFolderName.ifBlank { stringResource(id = R.string.guest_parent_folder) },
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                color = AppColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
            )

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (pathStack.isNotEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = AppColors.Surface1,
                            border = BorderStroke(0.5.dp, AppColors.Hairline),
                            onClick = { pathStack = pathStack.dropLast(1) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.KeyboardArrowUp,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = AppColors.IosBlue
                                )
                                Text(
                                    text = stringResource(id = R.string.guest_parent_folder),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AppColors.TextPrimary
                                )
                            }
                        }
                    }
                }

                if (isListing) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 14.dp),
                            horizontalArrangement = Arrangement.Center
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = AppColors.IosBlue
                            )
                        }
                    }
                } else if (listingFailed) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = listingErrorText,
                                fontSize = 13.sp,
                                color = AppColors.IosRed
                            )
                            TextButton(onClick = { listingRetryKey++ }) {
                                Text(text = stringResource(id = R.string.guest_retry))
                            }
                        }
                    }
                } else if (entries.isEmpty()) {
                    item {
                        Text(
                            text = stringResource(id = R.string.guest_empty_folder),
                            fontSize = 13.sp,
                            color = AppColors.TextSecondary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 18.dp),
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    items(entries, key = { it.path }) { entry ->
                        GuestEntryRow(
                            entry = entry,
                            onClick = {
                                when {
                                    entry.isDirectory -> pathStack = pathStack + entry.path
                                    isStreamableVideo(entry) -> playingEntry = entry
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    // Private Connection popup: three things, centered on top of the page —
    // host address, pairing PIN, Connect. The pinned button behind is hidden.
    if (showPrivateConnect && !isConnected) {
        Dialog(
            onDismissRequest = { showPrivateConnect = false },
            properties = DialogProperties(usePlatformDefaultWidth = true)
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = AppColors.Surface1,
                border = BorderStroke(0.5.dp, AppColors.Hairline)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(id = R.string.guest_private_connect_title),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = AppColors.TextPrimary
                    )
                    Text(
                        text = stringResource(id = R.string.guest_private_connect_hint),
                        fontSize = 12.sp,
                        color = AppColors.TextSecondary
                    )
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        label = { Text(text = stringResource(id = R.string.guest_host_label)) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = pin,
                        // Full passphrases too: a PC host's share key ("neon-942"
                        // style) never fits a 4-character box
                        onValueChange = { pin = it.take(32) },
                        label = { Text(text = stringResource(id = R.string.guest_code_label)) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = stringResource(id = R.string.guest_pin_optional_hint),
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        color = AppColors.TextSecondary
                    )
                    if (!connectError.isNullOrBlank()) {
                        Text(
                            text = connectError!!,
                            fontSize = 13.sp,
                            color = AppColors.IosRed
                        )
                    }
                    Button(
                        onClick = { connectToHost() },
                        enabled = !isConnecting && host.isNotBlank(),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(vertical = 12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isConnecting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = AppColors.TextPrimary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text(
                            text = stringResource(id = R.string.guest_connect_button),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }

    // Full-screen video player overlay
    playingEntry?.let { entry ->
        VideoPlayerDialog(
            entryName = entry.name,
            streamUrl = client.buildStreamUrl(entry.path),
            cookie = client.sessionCookie ?: "",
            sidecarTracks = buildSidecarSubtitleTracks(entry, entries, client),
            onDismiss = { playingEntry = null }
        )
    }
}

/** One row in the discovered-hosts list. */
@Composable
private fun DiscoveredHostRow(
    host: LanDiscoveryScanner.DiscoveredHost,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = Color.Transparent,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = AppColors.IosBlue.copy(alpha = 0.15f)
            ) {
                Icon(
                    imageVector = Icons.Filled.Wifi,
                    contentDescription = null,
                    modifier = Modifier
                        .padding(9.dp)
                        .size(18.dp),
                    tint = AppColors.IosBlue
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = host.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${host.host}:${host.port}",
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    color = AppColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Icon(
                imageVector = Icons.Filled.PlayArrow,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = AppColors.IosGreen
            )
        }
    }
}

@Composable
private fun GuestEntryRow(
    entry: GuestEntry,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = AppColors.Surface1,
        border = BorderStroke(0.5.dp, AppColors.Hairline),
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = when {
                    entry.isDirectory -> Icons.Filled.Folder
                    isStreamableVideo(entry) -> Icons.Filled.PlayArrow
                    else -> Icons.Filled.ContentCopy
                },
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = when {
                    entry.isDirectory -> AppColors.IosBlue
                    isStreamableVideo(entry) -> AppColors.IosGreen
                    else -> AppColors.TextSecondary
                }
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = entry.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!entry.isDirectory) {
                    Text(
                        text = entry.formattedSize,
                        fontSize = 12.sp,
                        color = AppColors.TextSecondary
                    )
                }
            }

            if (isStreamableVideo(entry)) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = AppColors.IosGreen
                )
            }
        }
    }
}

/**
 * Full-screen ExoPlayer overlay. DefaultTrackSelector keeps decoding on device
 * hardware (the whole point of guest mode: HEVC streams play natively instead of
 * being transcoded by the host). Sidecar subtitles ride along as side-loaded
 * text tracks, and the CC button loads one from the device storage.
 */
@Composable
private fun VideoPlayerDialog(
    entryName: String,
    streamUrl: String,
    cookie: String,
    sidecarTracks: List<GuestSubtitleTrack>,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Manually picked subtitle, copied into cache so ExoPlayer can read it as a file
    var pickedSubtitleFile by remember { mutableStateOf<File?>(null) }

    val subtitlePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val file = withContext(Dispatchers.IO) { copySubtitleToCache(context, uri) }
            if (file != null) {
                pickedSubtitleFile?.delete()
                pickedSubtitleFile = file
            } else {
                Toast.makeText(
                    context,
                    context.getString(R.string.guest_subtitle_invalid),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    val exoPlayer = remember(cookie) {
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("AirSlice Guest")
            .setAllowCrossProtocolRedirects(true)
            .setDefaultRequestProperties(
                if (cookie.isBlank()) emptyMap() else mapOf("Cookie" to cookie)
            )
        // DefaultDataSource routes http(s) to the cookie-carrying factory and
        // file:// picks to a local file data source
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(context, httpFactory)))
            .setTrackSelector(DefaultTrackSelector(context))
            .build()
    }

    // Release the decoder exactly once per player instance, including cookie re-logins
    DisposableEffect(exoPlayer) {
        onDispose { exoPlayer.release() }
    }

    // (Re)load the media item whenever the subtitle set changes, resuming at the
    // current playback position so picking a track never restarts the video
    LaunchedEffect(exoPlayer, sidecarTracks, pickedSubtitleFile) {
        val resumePosition = if (exoPlayer.currentMediaItem != null) exoPlayer.currentPosition else 0L
        exoPlayer.setMediaItem(buildGuestMediaItem(streamUrl, sidecarTracks, pickedSubtitleFile), resumePosition)
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .setSelectUndeterminedTextLanguage(true)
            .build()
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(id = R.string.back),
                        tint = Color.White
                    )
                }
                Text(
                    text = entryName,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { subtitlePicker.launch("*/*") }) {
                    Icon(
                        imageVector = Icons.Filled.ClosedCaption,
                        contentDescription = stringResource(id = R.string.guest_subtitle_pick),
                        tint = Color.White
                    )
                }
            }

            AndroidView(
                factory = { playerViewContext ->
                    PlayerView(playerViewContext).apply { this.player = exoPlayer }
                },
                update = { view -> view.player = exoPlayer },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
}

/** Builds the playback MediaItem with every subtitle track side-loaded. */
private fun buildGuestMediaItem(
    streamUrl: String,
    sidecarTracks: List<GuestSubtitleTrack>,
    pickedSubtitleFile: File?
): MediaItem {
    val configurations = mutableListOf<MediaItem.SubtitleConfiguration>()

    sidecarTracks.forEachIndexed { index, track ->
        configurations += MediaItem.SubtitleConfiguration.Builder(Uri.parse(track.url))
            .setMimeType(track.mimeType)
            .setLabel(track.label)
            .setSelectionFlags(
                if (index == 0) C.SELECTION_FLAG_DEFAULT else 0
            )
            .build()
    }

    pickedSubtitleFile?.let { file ->
        configurations += MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(file))
            .setMimeType(subtitleMimeType(file.extension.lowercase()))
            .setLabel(file.name.substringBeforeLast('.'))
            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
            .build()
    }

    return MediaItem.Builder()
        .setUri(streamUrl)
        .setSubtitleConfigurations(configurations)
        .build()
}

/** Copies a picked subtitle document into cache, validating its extension. */
private fun copySubtitleToCache(context: Context, uri: Uri): File? {
    return try {
        val displayName = queryDisplayName(context, uri) ?: return null
        val extension = displayName.substringAfterLast('.', "").lowercase()
        if (extension !in guestSubtitleExtensions) return null

        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArrayOutputStream()
            val chunk = ByteArray(64 * 1024)
            var total = 0
            while (true) {
                val read = input.read(chunk)
                if (read <= 0) break
                total += read
                if (total > MAX_PICKED_SUBTITLE_BYTES) return null
                buffer.write(chunk, 0, read)
            }
            buffer.toByteArray()
        } ?: return null

        val file = File(context.cacheDir, "guest_subtitle_${System.currentTimeMillis()}.$extension")
        file.writeBytes(bytes)
        file
    } catch (_: Exception) {
        null
    }
}

private fun queryDisplayName(context: Context, uri: Uri): String? {
    return try {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
        }
    } catch (_: Exception) {
        null
    }
}
