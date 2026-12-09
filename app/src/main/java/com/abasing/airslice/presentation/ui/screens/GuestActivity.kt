@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalLayoutApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.media3.common.util.UnstableApi::class
)

package com.abasing.airslice.presentation.ui.screens

import android.Manifest
import android.app.Activity
import android.app.DownloadManager
import android.app.PictureInPictureParams
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.OpenableColumns
import android.util.Rational
import android.util.LruCache
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
// NextPlayer's playback engine (github.com/anilbeesetti/nextlib, GPL-3.0):
// bundled FFmpeg software decoders step in whenever the platform MediaCodec
// hardware decoder cannot handle a track — DTS/AC3/EAC3 audio, odd HEVC
// profiles, AV1 — plus FFmpeg-backed subtitle extraction (ASS/SSA via libass,
// PGS/VobSub/DVB bitmaps) and a runtime decoder switch.
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.DecoderManager
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.DecoderMode
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegSubtitleExtractorsFactory
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.NextRenderersFactory
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.withFfmpegSubtitles
import com.abasing.airslice.BuildConfig
import com.abasing.airslice.R
import com.abasing.airslice.data.ActiveServerPort
import com.abasing.airslice.data.LanDiscoveryScanner
import com.abasing.airslice.data.LocalServerEngine
import com.abasing.airslice.data.WatchResumeStore
import com.abasing.airslice.presentation.ui.theme.AirSliceTheme
import com.abasing.airslice.presentation.ui.theme.AppColors
import com.abasing.airslice.presentation.ui.theme.Hairline
import com.abasing.airslice.presentation.ui.theme.Haptics
import com.abasing.airslice.presentation.ui.theme.IosBlue
import com.abasing.airslice.presentation.ui.theme.IosGreen
import com.abasing.airslice.presentation.ui.theme.IosRed
import com.abasing.airslice.presentation.ui.theme.Surface1
import com.abasing.airslice.presentation.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/**
 * Player HUD chrome constants: the HUD floats over video, never over themed
 * surfaces, so its chips keep one fixed ink-on-white identity in both themes.
 */
private val PlayerChipWhite = Color.White
private val PlayerChipInk = Color(0xFF111215)

/**
 * Guest Mode host screen: browse and stream media from another AirSlice device
 * (phone or desktop peer) over the local network, reusing the exact same HTTP
 * API the web browser guest uses. The 2026 redesign gives it three stacked
 * experiences — peer discovery with an inline Private Connection card, a
 * searchable/filterable media browser with resume hairlines, and a NextPlayer-
 * style immersive player HUD — all on the true OLED canvas.
 */
class GuestActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_CONNECT_HOST = "extra_connect_host"
        const val EXTRA_RESUME_PATH = "extra_resume_path"
        const val EXTRA_RESUME_POSITION_MS = "extra_resume_position_ms"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Edge-to-edge on every API level: Android 15/16 (every 2025/2026
        // flagship — Galaxy S26 series, Pixel 11, Xiaomi 17/18, OnePlus 15 ...)
        // enforce full-bleed windows for apps targeting SDK 35+, and without
        // this call the guest UI drew under the status bar and gesture bar on
        // exactly those devices while looking different on older ones. The
        // root insets padding below keeps the content clear of the bars.
        enableEdgeToEdge()
        val connectHost = intent?.getStringExtra(EXTRA_CONNECT_HOST)
        val resumePath = intent?.getStringExtra(EXTRA_RESUME_PATH)
        val resumePosition = intent?.getLongExtra(EXTRA_RESUME_POSITION_MS, 0L) ?: 0L
        setContent {
            // Guest mode honors the same manual Light/Dark override the host
            // screens use — without this the connection page stayed dark even
            // when the user picked the light theme in Settings.
            val prefs = remember {
                getSharedPreferences("airslice_settings_prefs", Context.MODE_PRIVATE)
            }
            val savedTheme = remember { prefs.getString("key_app_theme", "SYSTEM") ?: "SYSTEM" }
            val isDarkTheme = when (savedTheme) {
                "LIGHT" -> false
                "DARK" -> true
                else -> (resources.configuration.uiMode and
                    android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                    android.content.res.Configuration.UI_MODE_NIGHT_YES
            }
            AirSliceTheme(darkTheme = isDarkTheme) {
                GuestScreen(
                    initialConnectHost = connectHost,
                    initialResumePath = resumePath,
                    initialResumePositionMs = resumePosition,
                    onClose = { finish() }
                )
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
    val mimeType: String,
    // Media metadata the host's NDJSON listing already carries (both Android
    // and Windows hosts send the same fields). Thumbnails and the photo/audio
    // filters read these instead of re-sniffing names; extension fallbacks
    // cover older hosts that leave the flags empty.
    val sizeBytes: Long = 0L,
    val isMediaImage: Boolean = false,
    val isMediaVideo: Boolean = false
)

/** A subtitle sidecar (or picked file) ready to be side-loaded into ExoPlayer. */
private data class GuestSubtitleTrack(
    val label: String,
    val url: String,
    val mimeType: String
)

private val guestVideoExtensions = setOf("mp4", "mkv", "webm", "avi", "mov", "m4v", "3gp", "ts", "hevc", "mpg", "mpeg")

private val guestSubtitleExtensions = setOf("srt", "vtt", "ass", "ssa")

/** Image types the /api/thumbnail endpoint can actually render. */
private val guestImageExtensions = setOf("jpg", "jpeg", "png", "webp", "heic", "heif", "bmp", "gif", "dng", "tiff", "tif")

/** Audio types the Media3 guest player streams through /api/stream. */
private val guestAudioExtensions = setOf("mp3", "flac", "aac", "m4a", "ogg", "oga", "opus", "wav", "wma")

private fun isPhotoEntry(entry: GuestEntry): Boolean {
    if (entry.isDirectory) return false
    if (entry.isMediaImage) return true
    if (entry.mimeType.startsWith("image/")) return true
    return entry.name.substringAfterLast('.', "").lowercase(Locale.ROOT) in guestImageExtensions
}

private fun isAudioEntry(entry: GuestEntry): Boolean {
    if (entry.isDirectory) return false
    if (entry.mimeType.startsWith("audio/")) return true
    return entry.name.substringAfterLast('.', "").lowercase(Locale.ROOT) in guestAudioExtensions
}

private const val MAX_PICKED_SUBTITLE_BYTES = 8 * 1024 * 1024

/** Aspect ratio cycle the Playback sheet walks through (NextPlayer-style). */
private val aspectResizeModes = listOf(
    AspectRatioFrameLayout.RESIZE_MODE_FIT,
    AspectRatioFrameLayout.RESIZE_MODE_FILL,
    AspectRatioFrameLayout.RESIZE_MODE_ZOOM
)

private fun speedLabel(speed: Float): String = when (speed) {
    1.25f -> "1.25×"
    1.5f -> "1.5×"
    else -> "1.0×"
}

/**
 * Parses a scanned QR payload: "http://ip:port?token=..." (host QR) or a bare
 * "ip:port". Returns (hostAddress, token-or-null); null when unrecognizable.
 */
internal fun parseScannedHostUrl(payload: String): Pair<String, String?>? {
    val trimmed = payload.trim()
    if (trimmed.isEmpty()) return null
    val withoutScheme = trimmed.substringAfter("://", trimmed)
    val hostPart = withoutScheme.substringBefore("?").trimEnd('/').trim()
    if (hostPart.isEmpty() || hostPart.contains('/')) return null
    val token = withoutScheme
        .substringAfter("?", "")
        .split('&')
        .firstOrNull { it.startsWith("token=") }
        ?.substringAfter("token=")
        ?.takeIf { it.isNotBlank() }
    return Pair(hostPart, token)
}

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

/** 1:33:05 / 17:33 style playback clock shared by the HUD and the browser rows. */
internal fun formatPlaybackClock(millis: Long): String {
    val totalSeconds = (millis / 1000).coerceAtLeast(0L)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}

/**
 * Minimal blocking HTTP client for a AirSlice host. Keeps the session cookie
 * returned by /api/login and attaches it to every later call; ExoPlayer reuses
 * the same cookie value for /api/stream requests.
 */
private class GuestHttpClient {

    companion object {
        // Generous timeouts: a crowded router (the reported environment) delays
        // large NDJSON listings and video probes; the old 5s/15s pair turned a
        // slow link into "connection lost" instead of a slower answer.
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 30_000

        /** Explicit client identification for the host's client-type gate;
         *  must match the marker the engine scans for. */
        private const val USER_AGENT = "AirSlice-Android/1.4"
    }

    private var host: String = ""

    /** Cookie pair ("airslice_session=...") captured from a successful /api/login. */
    var sessionCookie: String? = null
        private set

    /** Long-lived remembered-device credential captured at pairing time
     *  (Task 5.3). The host keeps only its digest; the guest persists the
     *  plaintext per host so the NEXT connection skips the pairing code. */
    var rememberToken: String? = null
        private set

    fun setHost(rawHost: String) {
        // Tolerate a pasted full URL by stripping the scheme
        val trimmed = rawHost.trim().substringAfter("://")
        host = trimmed.trimEnd('/')
    }

    fun currentHost(): String = host

    private fun baseUrl(): String = "http://$host"

    data class ServerInfo(
        val deviceName: String,
        val requirePin: Boolean,
        val approvalRequiredHint: Boolean = false,
        /** Host answered with the stable DEVICE_BLOCKED rejection (Task 6.4). */
        val blocked: Boolean = false
    )

    data class LoginResult(
        val success: Boolean,
        val error: String?,
        /** Host demanded a one-tap approval; poll [requestId] until decided. */
        val pendingApproval: Boolean = false,
        val requestId: String? = null
    )

    data class ApprovalPoll(val approved: Boolean, val denied: Boolean)

    data class Listing(val folderName: String, val entries: List<GuestEntry>)

    /**
     * QR auto-auth: the host QR encodes `http://ip:port?token=...`. One plain
     * GET against that URL makes the host register the session and hand back
     * the pairing cookie — no PIN entry for anything scanned from the host.
     */
    fun loginWithToken(token: String): Boolean {
        val connection = openConnection("/?token=" + URLEncoder.encode(token, "UTF-8"))
        return try {
            // The server answers with a Set-Cookie redirect; do NOT follow it.
            connection.instanceFollowRedirects = false
            val code = connection.responseCode
            val cookie = extractSessionCookie(connection)
            if (cookie != null) {
                sessionCookie = cookie
            }
            extractRememberedToken(connection)?.let { rememberToken = it }
            code in 200..399
        } finally {
            connection.disconnect()
        }
    }

    /**
     * Remembered-device resume (Task 5.3): presents the token issued at the
     * previous pairing so the host opens a session WITHOUT the pairing code.
     * Returns false for unknown/expired credentials — the caller falls back
     * to the normal PIN phase. Runs on the caller's IO dispatcher.
     */
    fun resumeSession(token: String): Boolean {
        val connection = openConnection("/auth/resume", method = "POST")
        return try {
            connection.setRequestProperty("Cookie", rememberCookieHeader(token))
            val code = connection.responseCode
            if (code == HttpURLConnection.HTTP_OK) {
                val cookie = extractSessionCookie(connection)
                if (cookie != null) sessionCookie = cookie
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        } finally {
            connection.disconnect()
        }
    }

    fun fetchServerInfo(): ServerInfo {
        val connection = openConnection("/api/server-info")
        try {
            val code = connection.responseCode
            if (code == HttpURLConnection.HTTP_FORBIDDEN) {
                // A blocklisted device sees 403 on everything, including this
                // probe. Read the body's stable code so the guest can show
                // "blocked by the host" instead of a generic network failure.
                val body = readBodyQuietly(connection.errorStream)
                val blockedCode = try {
                    JSONObject(body).optString("code")
                } catch (_: Exception) {
                    ""
                }
                if (blockedCode == "DEVICE_BLOCKED") {
                    return ServerInfo(deviceName = "", requirePin = false, blocked = true)
                }
                throw IOException("HTTP $code")
            }
            if (code != HttpURLConnection.HTTP_OK) {
                throw IOException("HTTP $code")
            }
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(body)
            return ServerInfo(
                deviceName = json.optString("deviceName").ifBlank { "AirSlice host" },
                requirePin = json.optBoolean("requirePin", false),
                approvalRequiredHint = json.optBoolean("approvalRequired", false)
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
            val payload = "pin=" + URLEncoder.encode(pin, "UTF-8") + "&client=android"
            connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }

            val code = connection.responseCode
            if (code == HttpURLConnection.HTTP_OK) {
                sessionCookie = extractSessionCookie(connection)
                rememberToken = extractRememberedToken(connection)
                LoginResult(success = true, error = null)
            } else {
                // 202 (approval pending) and 2xx bodies ride inputStream; 4xx
                // failures ride errorStream.
                val body = if (code >= 400) {
                    readBodyQuietly(connection.errorStream)
                } else {
                    readBodyQuietly(connection.inputStream)
                }
                val error = try {
                    JSONObject(body).optString("error")
                } catch (_: Exception) {
                    ""
                }
                val requestId = try {
                    JSONObject(body).optString("requestId").ifBlank { null }
                } catch (_: Exception) {
                    null
                }
                val pending = try {
                    JSONObject(body).optBoolean("pending", false)
                } catch (_: Exception) {
                    false
                }
                LoginResult(
                    success = false,
                    error = error.ifBlank { "HTTP $code" },
                    pendingApproval = pending || code == 202,
                    requestId = requestId
                )
            }
        } finally {
            connection.disconnect()
        }
    }

    /**
     * One-tap sign-in waiting room: polls the host until it approves or denies
     * the connection request. An APPROVED verdict also delivers the cookie.
     */
    fun pollApproval(requestId: String): ApprovalPoll {
        val connection = openConnection(
            "/auth/check-approval?requestId=" + URLEncoder.encode(requestId, "UTF-8")
        )
        return try {
            val code = connection.responseCode
            val body = if (code == HttpURLConnection.HTTP_OK) {
                readBodyQuietly(connection.inputStream)
            } else {
                readBodyQuietly(connection.errorStream)
            }
            val status = try {
                JSONObject(body).optString("status")
            } catch (_: Exception) {
                ""
            }
            when (status) {
                "APPROVED" -> {
                    extractSessionCookie(connection)?.let { sessionCookie = it }
                    extractRememberedToken(connection)?.let { rememberToken = it }
                    ApprovalPoll(approved = true, denied = false)
                }
                "DENIED" -> ApprovalPoll(approved = false, denied = true)
                else -> ApprovalPoll(approved = false, denied = false)
            }
        } catch (_: Exception) {
            ApprovalPoll(approved = false, denied = false)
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
                                mimeType = json.optString("mimeType"),
                                sizeBytes = json.optLong("sizeBytes", 0L),
                                isMediaImage = json.optBoolean("isMediaImage", false),
                                isMediaVideo = json.optBoolean("isMediaVideo", false)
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

    /** Direct file download URL — the guest app hands it to the system DownloadManager. */
    fun buildDownloadUrl(path: String): String {
        return baseUrl() + "/api/download?path=" + URLEncoder.encode(path, "UTF-8")
    }

    /** Single-entry (file OR folder) on-the-fly ZIP stream URL. */
    fun buildZipUrl(path: String): String {
        return baseUrl() + "/api/zip?path=" + URLEncoder.encode(path, "UTF-8")
    }

    /** Inline content URL (subtitles ride the same boundary-checked endpoint the web guest uses). */
    fun buildViewUrl(path: String): String {
        return baseUrl() + "/api/view?path=" + URLEncoder.encode(path, "UTF-8")
    }

    /**
     * Cached 256 px WebP preview for images and videos. Android hosts serve
     * this endpoint with the same session contract as every other API call;
     * PC hosts answer with a JSON error and the loader falls back to icons.
     */
    fun buildThumbnailUrl(path: String): String {
        return baseUrl() + "/api/thumbnail?path=" + URLEncoder.encode(path, "UTF-8")
    }

    private fun openConnection(pathWithQuery: String, method: String = "GET"): HttpURLConnection {
        val connection = URL(baseUrl() + pathWithQuery).openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = CONNECT_TIMEOUT_MS
        connection.readTimeout = READ_TIMEOUT_MS
        // Client-type identification (Task 6.6): AirSlice hosts classify this
        // app by its explicit UA marker, so a host restricting guest kinds
        // keeps letting the AirSlice app in.
        connection.setRequestProperty("User-Agent", USER_AGENT)
        sessionCookie?.let { connection.setRequestProperty("Cookie", it) }
        return connection
    }

    /**
     * Thumbnail connections use tighter timeouts than listings: a preview that
     * takes longer than this is worse than showing the fallback icon, and the
     * loader cancels abandoned tiles through coroutine cancellation anyway.
     */
    fun openConnectionForThumbnail(path: String, connectTimeoutMs: Int, readTimeoutMs: Int): HttpURLConnection {
        val connection = URL(baseUrl() + "/api/thumbnail?path=" + URLEncoder.encode(path, "UTF-8"))
            .openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = connectTimeoutMs
        connection.readTimeout = readTimeoutMs
        sessionCookie?.let { connection.setRequestProperty("Cookie", it) }
        return connection
    }

    /** Original-bytes image fetch for the full-screen photo viewer pages. */
    fun openConnectionForFullView(path: String): HttpURLConnection {
        return openConnection("/api/view?path=" + URLEncoder.encode(path, "UTF-8"))
    }

    /** Reads the host's long-lived remembered-device cookie from a pairing
     *  response; the session cookie is handled by [extractSessionCookie]. */
    private fun extractRememberedToken(connection: HttpURLConnection): String? {
        val headers = connection.headerFields ?: return null
        for ((key, values) in headers) {
            if (key == null || !key.equals("set-cookie", ignoreCase = true)) continue
            for (value in values) {
                if (value.startsWith(LocalServerEngine.REMEMBERED_COOKIE_NAME)) {
                    return value.substringBefore(";").trim()
                }
            }
        }
        return null
    }

    /** Cookie header line for the remembered-credential resume call. */
    private fun rememberCookieHeader(token: String): String =
        "${LocalServerEngine.REMEMBERED_COOKIE_NAME}=$token"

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

/**
 * Bounded thumbnail pipeline for the guest browser: fetches the host's cached
 * 256 px WebP previews through the same authenticated contract as every other
 * guest API call, decodes them downsampled, and keeps the session's bitmaps in
 * a size-capped LRU so scrolling a large photo folder neither re-downloads nor
 * grows without bound. One in-flight request per path — parallel tiles hitting
 * the same entry coalesce — and abandoned tiles cancel their download so a
 * fling through a folder does not queue hundreds of requests.
 */
private object GuestThumbnailLoader {

    // 256 px WebP previews decode to well under 1 MB; 48 entries cover
    // several screens of grid while capping memory at a few dozen MB.
    private const val CACHE_ENTRIES = 48
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 15_000
    private const val MAX_THUMBNAIL_BYTES = 4 * 1024 * 1024

    private val memoryCache = object : LruCache<String, Bitmap>(CACHE_ENTRIES) {
        override fun sizeOf(key: String, value: Bitmap): Int = 1
    }
    private val inFlight = ConcurrentHashMap<String, Job>()

    fun cached(path: String): Bitmap? = memoryCache.get(path)

    suspend fun load(
        client: GuestHttpClient,
        path: String,
    ): Bitmap? {
        memoryCache.get(path)?.let { return it }
        inFlight[path]?.let { it.join(); return memoryCache.get(path) }
        return withContext(Dispatchers.IO) {
            val job = coroutineContext[Job]
            if (job != null) inFlight[path] = job
            try {
                fetchAndDecode(client, path)?.also { memoryCache.put(path, it) }
            } finally {
                inFlight.remove(path)
            }
        }
    }

    private suspend fun fetchAndDecode(client: GuestHttpClient, path: String): Bitmap? {
        val connection = client.openConnectionForThumbnail(path, CONNECT_TIMEOUT_MS, READ_TIMEOUT_MS)
        return try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return null
            val bytes = connection.inputStream.use { input ->
                // Read with a hard cap: a hostile or broken host advertising a
                // huge body must not balloon guest memory through thumbnails.
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(32 * 1024)
                while (true) {
                    coroutineContext.ensureActive()
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    if (out.size() > MAX_THUMBNAIL_BYTES) return null
                }
                out.toByteArray()
            }
            decodeDownsampled(bytes)
        } catch (_: Exception) {
            null
        } finally {
            connection.disconnect()
        }
    }

    /** Two-pass decode: bounds first, then the largest inSampleSize that still
     *  fills the target tile without overallocating. */
    private fun decodeDownsampled(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val target = 512
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= target || bounds.outHeight / (sample * 2) >= target) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }
}

/** Loads [entry]'s thumbnail reactively; emits null (placeholder) while in flight
 *  and on failure so the tile keeps its icon fallback without flashing. */
@Composable
private fun rememberGuestThumbnail(client: GuestHttpClient, entry: GuestEntry): Bitmap? {
    var bitmap by remember(entry.path) { mutableStateOf<Bitmap?>(GuestThumbnailLoader.cached(entry.path)) }
    LaunchedEffect(entry.path) {
        if (bitmap == null) {
            val loaded = GuestThumbnailLoader.load(client, entry.path)
            if (loaded != null) bitmap = loaded
        }
    }
    return bitmap
}

/** Per-host remembered-device credentials (Task 5.3). The guest keeps the
 *  plaintext token it was issued; the host stores only the SHA-256 digest, so
 *  these preferences alone never grant anything. */
private const val GUEST_REMEMBERED_PREFS = "airslice_guest_remembered"

private fun rememberedTokenFor(context: Context, host: String): String? {
    return try {
        context.getSharedPreferences(GUEST_REMEMBERED_PREFS, Context.MODE_PRIVATE)
            .getString(host.trim(), null)
    } catch (_: Exception) {
        null
    }
}

private fun saveRememberedToken(context: Context, host: String, token: String?) {
    try {
        val prefs = context.getSharedPreferences(GUEST_REMEMBERED_PREFS, Context.MODE_PRIVATE)
        if (token.isNullOrBlank()) {
            prefs.edit { remove(host.trim()) }
        } else {
            prefs.edit { putString(host.trim(), token) }
        }
    } catch (_: Exception) {
    }
}

private fun clearRememberedToken(context: Context, host: String) {
    saveRememberedToken(context, host, null)
}

@Composable
private fun GuestScreen(
    initialConnectHost: String?,
    initialResumePath: String?,
    initialResumePositionMs: Long,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val client = remember { GuestHttpClient() }
    val resumeStore = remember { WatchResumeStore(context.applicationContext) }
    val resumeEntries by resumeStore.entries.collectAsState()

    var host by remember { mutableStateOf(initialConnectHost ?: "") }
    var pin by remember { mutableStateOf("") }
    var isConnecting by remember { mutableStateOf(false) }
    var connectError by remember { mutableStateOf<String?>(null) }
    var deviceName by remember { mutableStateOf<String?>(null) }

    // Automatic discovery of hosts broadcasting on this network
    val scanner = remember { LanDiscoveryScanner(context) }
    val discoveredHosts by scanner.peersFlow.collectAsState()
    var scanSettled by remember { mutableStateOf(false) }

    var entries by remember { mutableStateOf<List<GuestEntry>>(emptyList()) }
    var currentFolderName by remember { mutableStateOf("") }
    var isListing by remember { mutableStateOf(false) }
    var listingFailed by remember { mutableStateOf(false) }
    var pathStack by remember { mutableStateOf(listOf<String>()) }
    var listingRetryKey by remember { mutableIntStateOf(0) }

    // Browser redesign state: search, category filter, list/grid layout
    var searchVisible by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var browserFilter by remember { mutableStateOf(BrowserFilter.ALL) }
    var gridMode by remember { mutableStateOf(false) }

    // Player state: which entry plays and where it resumes from
    var playingEntry by remember { mutableStateOf<GuestEntry?>(null) }
    var resumePositionMs by remember { mutableLongStateOf(0L) }

    // Full-screen photo viewer: the entry tapped in the browser grid/list
    var photoViewerEntry by remember { mutableStateOf<GuestEntry?>(null) }

    // Long-press actions: which entry the Options sheet is open for
    var actionEntry by remember { mutableStateOf<GuestEntry?>(null) }

    // Connect flow states: hosts that need a code open the PIN pad sheet,
    // private connections open the compact hostname sheet, and a scanned QR
    // connects token-authenticated without any prompt at all.
    var pinPromptHost by remember { mutableStateOf<String?>(null) }
    var sheetPin by remember { mutableStateOf("") }
    var waitingApproval by remember { mutableStateOf(false) }
    var approvalDenied by remember { mutableStateOf(false) }
    var showPrivateSheet by remember { mutableStateOf(false) }
    var showQrScanner by remember { mutableStateOf(false) }

    val isConnected = deviceName != null
    val currentPath = pathStack.lastOrNull()

    val connectFailedText = stringResource(id = R.string.guest_connect_failed)
    val deviceBlockedText = stringResource(id = R.string.guest_device_blocked)
    val pinRequiredText = stringResource(id = R.string.guest_pin_required)
    val listingErrorText = stringResource(id = R.string.guest_listing_error)
    val approvalDeniedText = stringResource(id = R.string.guest_approval_denied)
    val invalidQrText = stringResource(id = R.string.guest_invalid_qr)

    val downloadStartedText = stringResource(id = R.string.guest_download_started)
    val downloadFailedText = stringResource(id = R.string.guest_download_failed)
    val linkCopiedText = stringResource(id = R.string.guest_link_copied)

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

    // System back walks out of the photo viewer, then the player, then up the folder stack
    BackHandler(enabled = playingEntry != null || photoViewerEntry != null || pathStack.isNotEmpty()) {
        when {
            photoViewerEntry != null -> photoViewerEntry = null
            playingEntry != null -> playingEntry = null
            pathStack.isNotEmpty() -> pathStack = pathStack.dropLast(1)
        }
    }

    /**
     * Hands the file/folder to the system DownloadManager: files stream via
     * /api/download, folders ride the on-the-fly /api/zip archive. The guest
     * session cookie is attached so the host's auth boundary accepts the
     * transfer, and progress/completion surface in the system notification.
     */
    fun startEntryDownload(entry: GuestEntry) {
        try {
            val url = if (entry.isDirectory) {
                client.buildZipUrl(entry.path)
            } else {
                client.buildDownloadUrl(entry.path)
            }
            val fileName = if (entry.isDirectory) entry.name.substringAfterLast('/') + ".zip" else entry.name
            val request = DownloadManager.Request(Uri.parse(url)).apply {
                client.sessionCookie?.takeIf { it.isNotBlank() }?.let {
                    addRequestHeader("Cookie", it)
                }
                setTitle(fileName)
                setDescription(entry.name)
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                setMimeType(if (entry.isDirectory) "application/zip" else "application/octet-stream")
                setAllowedOverMetered(true)
            }
            (context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager)?.enqueue(request)
            Toast.makeText(context, downloadStartedText, Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            Toast.makeText(context, downloadFailedText, Toast.LENGTH_SHORT).show()
        }
    }

    fun copyEntryLink(entry: GuestEntry) {
        val url = if (entry.isDirectory) client.buildZipUrl(entry.path) else client.buildDownloadUrl(entry.path)
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
        clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("AirSlice", url))
        Toast.makeText(context, linkCopiedText, Toast.LENGTH_SHORT).show()
    }

    /**
     * Connects to [targetHost]. Two-phase by design: the first probe reads the
     * host's server-info; a host that demands a code only opens the PIN pad
     * sheet, and a host that demands host approval parks the sheet in the
     * one-tap sign-in waiting room until the phone taps Approve or Deny.
     * QR connects carry the pairing token and skip every prompt.
     */
    fun connectToHost(
        targetHost: String = host,
        targetPin: String = pin,
        targetToken: String? = null,
        autoResumePath: String? = null,
        autoResumePositionMs: Long = 0L
    ) {
        if (isConnecting) return
        isConnecting = true
        connectError = null
        scope.launch {
            try {
                client.setHost(targetHost)

                // QR payload: token auto-auth first, no PIN phase at all
                if (targetToken != null) {
                    val ok = withContext(Dispatchers.IO) { client.loginWithToken(targetToken) }
                    if (!ok) {
                        host = targetHost
                        connectError = connectFailedText
                        return@launch
                    }
                }

                val info = withContext(Dispatchers.IO) { client.fetchServerInfo() }

                // A host that blocked this device says so directly instead of
                // the generic "Connection failed" — the guest gets the same
                // clear state the web guest receives.
                if (info.blocked) {
                    host = targetHost
                    connectError = deviceBlockedText
                    return@launch
                }

                // Loopback = this phone's own share; the host always trusts
                // itself, so the own-host preview never asks for the PIN.
                val loopHost = targetHost.substringBefore(":").trim()
                val isSelfHost = loopHost == "127.0.0.1" || loopHost == "::1"

                // Remembered-device resume (Task 5.3): a host this device
                // paired with before admits it again without the pairing code.
                // A rejected credential (PIN regenerated, device forgotten) is
                // dropped and the normal PIN phase runs instead.
                var resumedFromMemory = false
                if (info.requirePin && targetToken == null && !isSelfHost) {
                    val savedToken = rememberedTokenFor(context, targetHost)
                    if (savedToken != null) {
                        val resumed = withContext(Dispatchers.IO) { client.resumeSession(savedToken) }
                        if (resumed) {
                            // The validated token stays valid; the host does not
                            // rotate it on resume. (client.rememberToken may hold
                            // a credential captured from a DIFFERENT host earlier
                            // in this session — never store it here.)
                            saveRememberedToken(context, targetHost, savedToken)
                            resumedFromMemory = true
                        } else {
                            clearRememberedToken(context, targetHost)
                        }
                    }
                }

                if (!resumedFromMemory && info.requirePin && targetPin.isBlank() && !isSelfHost) {
                    // Phase 1: show the numbering pad for this host
                    host = targetHost
                    pin = ""
                    sheetPin = ""
                    approvalDenied = false
                    waitingApproval = false
                    pinPromptHost = targetHost
                    return@launch
                }

                if (!resumedFromMemory && info.requirePin && !isSelfHost) {
                    val login = withContext(Dispatchers.IO) { client.login(targetPin) }
                    when {
                        login.pendingApproval && login.requestId != null -> {
                            // Phase 2: waiting for the host's one-tap approval.
                            // Poll quietly; a sheet dismissal cancels the wait.
                            host = targetHost
                            pinPromptHost = targetHost
                            approvalDenied = false
                            waitingApproval = true
                            var approved = false
                            var polls = 0
                            while (polls < 150 && pinPromptHost != null) {
                                delay(2_000)
                                if (pinPromptHost == null) return@launch
                                val poll = withContext(Dispatchers.IO) {
                                    client.pollApproval(login.requestId)
                                }
                                if (poll.approved) {
                                    approved = true
                                    break
                                }
                                if (poll.denied) {
                                    waitingApproval = false
                                    approvalDenied = true
                                    return@launch
                                }
                                polls++
                            }
                            if (!approved || pinPromptHost == null) {
                                waitingApproval = false
                                if (pinPromptHost != null) {
                                    approvalDenied = false
                                    connectError = connectFailedText
                                }
                                return@launch
                            }
                        }
                        !login.success -> {
                            host = targetHost
                            pin = targetPin
                            sheetPin = targetPin
                            connectError = login.error ?: pinRequiredText
                            pinPromptHost = targetHost
                            waitingApproval = false
                            return@launch
                        }
                    }
                    // Fresh pairing succeeded: keep the host's remembered-
                    // device credential so the next connect skips the pad.
                    client.rememberToken?.let { saveRememberedToken(context, targetHost, it) }
                }

                host = targetHost
                deviceName = info.deviceName
                pathStack = emptyList()
                entries = emptyList()
                connectError = null
                pinPromptHost = null
                waitingApproval = false
                approvalDenied = false
                showPrivateSheet = false
                showQrScanner = false
                sheetPin = ""

                // Continue-chip deep link: open the saved video right away
                if (autoResumePath != null) {
                    resumePositionMs = autoResumePositionMs
                    playingEntry = GuestEntry(
                        name = autoResumePath.substringAfterLast('/'),
                        path = autoResumePath,
                        isDirectory = false,
                        formattedSize = "",
                        mimeType = "video/*"
                    )
                }
            } catch (_: Exception) {
                host = targetHost
                connectError = connectFailedText
            } finally {
                isConnecting = false
            }
        }
    }

    // Deep link from the Home "Continue" chip: connect and jump straight into
    // the saved video at its last position.
    LaunchedEffect(initialConnectHost, initialResumePath, initialResumePositionMs) {
        if (initialConnectHost != null && initialResumePath != null) {
            connectToHost(
                targetHost = initialConnectHost,
                targetPin = "",
                autoResumePath = initialResumePath,
                autoResumePositionMs = initialResumePositionMs
            )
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
            // Clear the system bars and the camera cutout on enforced
            // edge-to-edge devices; IME included so the inline search field
            // lifts itself above the keyboard instead of hiding behind it.
            .windowInsetsPadding(
                WindowInsets.systemBars
                    .union(WindowInsets.displayCutout)
                    .union(WindowInsets.ime)
            )
    ) {
        if (!isConnected) {
            DiscoverScreen(
                connectError = connectError,
                isConnecting = isConnecting,
                discoveredHosts = discoveredHosts,
                scanSettled = scanSettled,
                resumeEntries = resumeEntries,
                onConnectPeer = { peerHost ->
                    // No-PIN hosts connect straight away; PIN hosts only open
                    // the numbering pad sheet.
                    connectToHost(targetHost = peerHost, targetPin = pin)
                },
                onConnectSelf = {
                    ActiveServerPort.port.value?.let { port ->
                        connectToHost(targetHost = "127.0.0.1:$port", targetPin = "")
                    }
                },
                onOpenPrivateSheet = { showPrivateSheet = true },
                connectionStateText = connectionStateText,
                onClose = onClose
            )
        } else {
            BrowserScreen(
                client = client,
                deviceName = deviceName ?: "",
                hostAddress = host,
                connectionStateText = connectionStateText,
                isConnecting = isConnecting,
                currentFolderName = currentFolderName,
                entries = entries,
                isListing = isListing,
                listingFailed = listingFailed,
                pathStack = pathStack,
                onParent = { pathStack = pathStack.dropLast(1) },
                onOpenFolder = { pathStack = pathStack + it.path },
                onRetryListing = { listingRetryKey++ },
                resumeEntries = resumeEntries,
                searchVisible = searchVisible,
                onToggleSearch = {
                    searchVisible = !searchVisible
                    if (!searchVisible) searchQuery = ""
                },
                searchQuery = searchQuery,
                onSearchChange = { searchQuery = it },
                browserFilter = browserFilter,
                onFilterChange = { browserFilter = it },
                gridMode = gridMode,
                onToggleGrid = { gridMode = !gridMode },
                onLongPressEntry = { actionEntry = it },
                onPlayVideo = { entry ->
                    val saved = resumeStore.positionFor(client.currentHost(), entry.path)
                    resumePositionMs = saved?.positionMillis ?: 0L
                    playingEntry = entry
                },
                onOpenPhoto = { entry -> photoViewerEntry = entry },
                onClose = onClose
            )
        }
    }

    // PIN pad sheet: opens for any host that requires a code, with a numbering
    // pad for phone PINs and a text fallback for PC share keys.
    pinPromptHost?.let { promptHost ->
        PinEntrySheet(
            hostAddress = promptHost,
            pin = sheetPin,
            onPinChange = { sheetPin = it },
            isConnecting = isConnecting,
            waitingApproval = waitingApproval,
            denied = approvalDenied,
            errorText = if (approvalDenied) approvalDeniedText else connectError,
            onConfirm = {
                connectToHost(targetHost = promptHost, targetPin = sheetPin)
            },
            onDismiss = {
                // Closing the sheet cancels a running approval wait too — the
                // poll loop checks pinPromptHost between polls.
                pinPromptHost = null
                waitingApproval = false
                approvalDenied = false
                connectError = null
                sheetPin = ""
            }
        )
    }

    // Compact Private Connection sheet: hostname only (numpad keyboard), with
    // an optional QR scanner. When the host hands over to the PIN pad, the pad
    // takes over the screen instead of stacking a second sheet.
    if (showPrivateSheet && pinPromptHost == null) {
        PrivateConnectSheet(
            host = host,
            onHostChange = { host = it },
            isConnecting = isConnecting,
            connectError = connectError,
            pinPhase = false,
            onConnect = {
                connectToHost(targetHost = host, targetPin = "")
            },
            onScanQr = {
                showPrivateSheet = false
                showQrScanner = true
            },
            onDismiss = {
                showPrivateSheet = false
                connectError = null
            }
        )
    }

    // QR scanner: point at the host's QR code — the payload carries the
    // pairing token, so scanning never needs the PIN.
    if (showQrScanner) {
        QrScanSheet(
            onResult = { scannedUrl ->
                showQrScanner = false
                val parsed = parseScannedHostUrl(scannedUrl)
                if (parsed != null) {
                    connectToHost(
                        targetHost = parsed.first,
                        targetToken = parsed.second
                    )
                } else {
                    connectError = invalidQrText
                }
            },
            onDismiss = { showQrScanner = false }
        )
    }

    // Long-press Options sheet: play, download (file/ZIP) and copy link for
    // any folder, video or file the guest is browsing.
    actionEntry?.let { entry ->
        GuestEntryActionsSheet(
            entry = entry,
            onDismiss = { actionEntry = null },
            onPlay = {
                actionEntry = null
                val saved = resumeStore.positionFor(client.currentHost(), entry.path)
                resumePositionMs = saved?.positionMillis ?: 0L
                playingEntry = entry
            },
            onDownload = {
                actionEntry = null
                startEntryDownload(entry)
            },
            onCopyLink = {
                actionEntry = null
                copyEntryLink(entry)
            }
        )
    }

    // Immersive NextPlayer-style video overlay
    playingEntry?.let { entry ->
        VideoPlayerDialog(
            entry = entry,
            streamUrl = client.buildStreamUrl(entry.path),
            cookie = client.sessionCookie ?: "",
            hostAddress = client.currentHost(),
            sidecarTracks = buildSidecarSubtitleTracks(entry, entries, client),
            resumePositionMs = resumePositionMs,
            resumeStore = resumeStore,
            onDismiss = {
                playingEntry = null
                resumePositionMs = 0L
            }
        )
    }

    // Full-screen photo viewer with directional swipe/arrow navigation
    photoViewerEntry?.let { entry ->
        GuestPhotoViewerDialog(
            startEntry = entry,
            photos = entries.filter { isPhotoEntry(it) },
            client = client,
            onDismiss = { photoViewerEntry = null }
        )
    }
}

// ---------------------------------------------------------------------------
// SCREEN 2: DISCOVERY & PRIVATE CONNECTION (2026 redesign)
// ---------------------------------------------------------------------------

@Composable
private fun DiscoverScreen(
    connectError: String?,
    isConnecting: Boolean,
    discoveredHosts: List<LanDiscoveryScanner.DiscoveredHost>,
    scanSettled: Boolean,
    resumeEntries: Map<String, WatchResumeStore.Entry>,
    onConnectPeer: (String) -> Unit,
    onConnectSelf: () -> Unit,
    onOpenPrivateSheet: () -> Unit,
    connectionStateText: String,
    onClose: () -> Unit
) {
    val selfPort by ActiveServerPort.port.collectAsState()

    Column(modifier = Modifier.fillMaxSize()) {
        // Top header: back button, title, subtitle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = AppColors.Surface1,
                border = BorderStroke(0.5.dp, AppColors.Hairline),
                onClick = onClose
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(id = R.string.back),
                    modifier = Modifier
                        .padding(11.dp)
                        .size(20.dp),
                    tint = AppColors.TextPrimary
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(id = R.string.guest_mode_title),
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(id = R.string.guest_mode_hint),
                    fontSize = 12.5.sp,
                    lineHeight = 16.sp,
                    color = AppColors.TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Discovered peers on this network
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(id = R.string.guest_discovery_title),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AppColors.TextPrimary
                    )
                    if (discoveredHosts.isNotEmpty()) {
                        Text(
                            text = stringResource(
                                id = R.string.guest_discovery_available,
                                discoveredHosts.size.toString()
                            ),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = AppColors.IosGreen
                        )
                    } else if (isConnecting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(13.dp),
                            strokeWidth = 2.dp,
                            color = AppColors.IosBlue
                        )
                    }
                }

                if (discoveredHosts.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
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
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        discoveredHosts.forEach { peer ->
                            PeerCard(
                                name = peer.name,
                                address = "${peer.host}:${peer.port}",
                                isPhone = true,
                                hasResume = resumeEntries.keys.any { it.startsWith("${peer.host}:${peer.port}|") },
                                requiresPin = peer.requiresPin,
                                onClick = { onConnectPeer("${peer.host}:${peer.port}") }
                            )
                        }
                    }
                }

                // Own host preview: open this phone's own share like a guest
                selfPort?.let { port ->
                    PeerCard(
                        name = stringResource(id = R.string.guest_self_host_title),
                        address = stringResource(id = R.string.guest_self_host_address, port.toString()),
                        isPhone = true,
                        hasResume = false,
                        selfHost = true,
                        onClick = onConnectSelf
                    )
                }

                // Inline connect error stays visible even with the sheets closed
                if (!connectError.isNullOrBlank()) {
                    Text(
                        text = connectError,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = AppColors.IosRed,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }

            // Bottom of the scroll column: the Private Connection launcher
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Bottom
            ) {
                Spacer(modifier = Modifier.weight(1f))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = AppColors.Surface1,
                    border = BorderStroke(0.5.dp, AppColors.Hairline),
                    onClick = onOpenPrivateSheet,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = AppColors.Surface2
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = null,
                                modifier = Modifier
                                    .padding(7.dp)
                                    .size(15.dp),
                                tint = AppColors.AccentText
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(1.dp)
                        ) {
                            Text(
                                text = stringResource(id = R.string.guest_private_connect_title),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AppColors.TextPrimary
                            )
                            Text(
                                text = stringResource(id = R.string.guest_private_connect_short),
                                fontSize = 11.5.sp,
                                color = AppColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        // No QR icon here: the Watch-another-device card opens
                        // the sheet directly, and the QR entry lives inside the
                        // sheet at the right of the hostname field.
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = AppColors.TextTertiary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PeerCard(
    name: String,
    address: String,
    isPhone: Boolean,
    hasResume: Boolean,
    requiresPin: Boolean = false,
    selfHost: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = AppColors.Surface1,
        border = BorderStroke(0.5.dp, AppColors.Hairline),
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (isPhone) AppColors.IosBlue.copy(alpha = 0.15f) else AppColors.Surface2
            ) {
                Icon(
                    imageVector = if (isPhone) Icons.Filled.Smartphone else Icons.Filled.Computer,
                    contentDescription = null,
                    modifier = Modifier
                        .padding(10.dp)
                        .size(20.dp),
                    tint = if (isPhone) AppColors.AccentText else AppColors.TextPrimary
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = name,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AppColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (hasResume) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = AppColors.IosBlue.copy(alpha = 0.15f)
                        ) {
                            Text(
                                text = stringResource(id = R.string.resume),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AppColors.AccentText,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (selfHost) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = AppColors.IosGreen.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = stringResource(id = R.string.online),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AppColors.IosGreen,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Text(
                    text = address,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    color = AppColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            // Amber lock: this host demands a pairing code — tapping opens the
            // numbering pad. Unlocked hosts connect with a single tap.
            Icon(
                imageVector = if (requiresPin) Icons.Filled.Lock
                else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = if (requiresPin) {
                    stringResource(id = R.string.guest_pin_required_badge)
                } else null,
                modifier = Modifier.size(16.dp),
                tint = if (requiresPin) AppColors.IosAmber else AppColors.TextTertiary
            )
        }
    }
}
@Composable
private fun PinEntrySheet(
    hostAddress: String,
    pin: String,
    onPinChange: (String) -> Unit,
    isConnecting: Boolean,
    waitingApproval: Boolean,
    denied: Boolean,
    errorText: String?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    // PC hosts may use alphanumeric share keys ("neon-942"): the numbering pad
    // covers phone PINs, and a small toggle switches to a plain text field.
    var useTextKeyboard by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = AppColors.Surface1,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = AppColors.IosAmber.copy(alpha = 0.15f)
            ) {
                Icon(
                    imageVector = Icons.Filled.Lock,
                    contentDescription = null,
                    modifier = Modifier
                        .padding(11.dp)
                        .size(22.dp),
                    tint = AppColors.IosAmber
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = stringResource(id = R.string.guest_pin_sheet_title),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppColors.TextPrimary
                )
                Text(
                    text = hostAddress,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    color = AppColors.TextSecondary
                )
            }

            when {
                waitingApproval -> {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .padding(vertical = 14.dp)
                            .size(34.dp),
                        strokeWidth = 3.dp,
                        color = AppColors.IosBlue
                    )
                    Text(
                        text = stringResource(id = R.string.guest_waiting_approval),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = AppColors.TextSecondary,
                        textAlign = TextAlign.Center
                    )
                }
                else -> {
                    if (useTextKeyboard) {
                        GuestFilledTextField(
                            value = pin,
                            onValueChange = onPinChange,
                            placeholder = stringResource(id = R.string.guest_pin_placeholder),
                            monospace = true,
                            keyboardType = KeyboardType.Text
                        )
                    } else {
                        PinDots(pin = pin)
                    }

                    // Auto-submit (Task 5.2): a complete 4-digit numeric code
                    // connects on its own — no Connect button to hunt for.
                    // The submitted flag resets as soon as the code shrinks,
                    // so fixing a wrong code resubmits automatically, and the
                    // isConnecting guard makes rapid recompositions inert.
                    var autoSubmitted by remember { mutableStateOf(false) }
                    LaunchedEffect(pin, isConnecting) {
                        if (pin.length < 4) autoSubmitted = false
                        if (!useTextKeyboard && !isConnecting &&
                            pin.length == 4 && pin.all { it.isDigit() } && !autoSubmitted
                        ) {
                            autoSubmitted = true
                            onConfirm()
                        }
                    }
                    if (isConnecting) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = AppColors.IosBlue
                            )
                            Text(
                                text = stringResource(id = R.string.guest_connecting),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = AppColors.TextSecondary
                            )
                        }
                    }

                    if (!errorText.isNullOrBlank()) {
                        Text(
                            text = errorText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = AppColors.IosRed,
                            textAlign = TextAlign.Center
                        )
                    }

                    if (useTextKeyboard) {
                        Button(
                            onClick = onConfirm,
                            enabled = !isConnecting && pin.isNotBlank(),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AppColors.IosBlue,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                        ) {
                            if (isConnecting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(15.dp),
                                    strokeWidth = 2.dp,
                                    color = Color.White
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                            Text(
                                text = stringResource(id = R.string.guest_connect_button),
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    } else {
                        PinPad(
                            onDigit = { digit ->
                                if (pin.length < 8) onPinChange(pin + digit)
                            },
                            onBackspace = {
                                if (pin.isNotEmpty()) onPinChange(pin.dropLast(1))
                            },
                            onConfirm = onConfirm,
                            confirmEnabled = !isConnecting && pin.isNotBlank(),
                            confirming = isConnecting,
                            // The four-digit pairing flow self-submits; the
                            // manual button only earns its place for the rare
                            // longer numeric codes the pad can also type.
                            showConfirmButton = pin.length > 4
                        )
                    }

                    TextButton(onClick = { useTextKeyboard = !useTextKeyboard }) {
                        Text(
                            text = stringResource(
                                id = if (useTextKeyboard) R.string.guest_use_number_pad
                                else R.string.guest_use_text_keyboard
                            ),
                            fontSize = 12.sp,
                            color = AppColors.TextSecondary
                        )
                    }
                }
            }
        }
    }
}

/** 4-8 slot code display above the numbering pad. */
@Composable
private fun PinDots(pin: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(4) { index ->
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            index < pin.length -> AppColors.IosBlue
                            else -> AppColors.Surface2
                        }
                    )
            )
        }
        if (pin.length > 4) {
            Text(
                text = "+${pin.length - 4}",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = AppColors.AccentText,
                modifier = Modifier.padding(start = 4.dp)
            )
        }
    }
}

/** Compact numbering pad: digits 0-9, backspace and a connect action. */
@Composable
private fun PinPad(
    onDigit: (String) -> Unit,
    onBackspace: () -> Unit,
    onConfirm: () -> Unit,
    confirmEnabled: Boolean,
    confirming: Boolean,
    showConfirmButton: Boolean = true
) {
    val pinPadView = LocalView.current
    val rows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
        listOf("", "0", "del")
    )
    // Keys stretch with a weight so the pad fills the sheet edge-to-edge
    // symmetrically on every screen width. The old wrap-content rows left
    // the whole keypad hugging the left edge on wide screens (Galaxy S22
    // Ultra) because the full-width Connect button stretched the column
    // while the key rows stayed narrow — the pad read as "broken".
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                row.forEach { key ->
                    when (key) {
                        "" -> Spacer(modifier = Modifier.weight(1f).height(52.dp))
                        "del" -> Surface(
                            shape = RoundedCornerShape(15.dp),
                            color = AppColors.Surface2,
                            onClick = onBackspace,
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.fillMaxSize()
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Backspace,
                                    contentDescription = stringResource(id = R.string.delete),
                                    modifier = Modifier.size(20.dp),
                                    tint = AppColors.TextPrimary
                                )
                            }
                        }
                        else -> Surface(
                            shape = RoundedCornerShape(15.dp),
                            color = AppColors.Surface2,
                            onClick = {
                                Haptics.tap(pinPadView)
                                onDigit(key)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.fillMaxSize()
                            ) {
                                Text(
                                    text = key.toAsciiDigits(),
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AppColors.TextPrimary
                                )
                            }
                        }
                    }
                }
            }
        }
        if (showConfirmButton) {
            Button(
                onClick = onConfirm,
                enabled = confirmEnabled,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AppColors.IosBlue,
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
            ) {
                if (confirming) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(15.dp),
                        strokeWidth = 2.dp,
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(
                    text = stringResource(id = R.string.guest_connect_button),
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

/**
 * Compact Private Connection sheet: hostname only on phase 1 (numeric keypad
 * with quick . and : chips), plus the QR scanner entry. The PIN never lives
 * here — a host that demands one hands over to the PinEntrySheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PrivateConnectSheet(
    host: String,
    onHostChange: (String) -> Unit,
    isConnecting: Boolean,
    connectError: String?,
    pinPhase: Boolean,
    onConnect: () -> Unit,
    onScanQr: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = AppColors.Surface1,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = AppColors.Surface2
                ) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = null,
                        modifier = Modifier
                            .padding(9.dp)
                            .size(18.dp),
                        tint = AppColors.TextPrimary
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(id = R.string.guest_private_connect_title),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AppColors.TextPrimary
                    )
                    Text(
                        text = if (pinPhase) {
                            stringResource(id = R.string.guest_private_connect_pin_phase)
                        } else {
                            stringResource(id = R.string.guest_private_connect_short)
                        },
                        fontSize = 12.sp,
                        color = AppColors.TextSecondary
                    )
                }
            }

            if (!pinPhase) {
                // Host field: a read-only display of what the pad below typed,
                // with the QR scanner entry as the trailing button on the RIGHT
                // of the field (the traditional spot) instead of a separate
                // control under it.
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = AppColors.Surface1,
                    border = BorderStroke(1.dp, AppColors.IosBlue.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Language,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                            tint = AppColors.TextTertiary
                        )
                        Box(
                            modifier = Modifier.weight(1f).padding(vertical = 11.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (host.isBlank()) {
                                Text(
                                    text = stringResource(id = R.string.guest_host_hint),
                                    fontSize = 14.sp,
                                    color = AppColors.TextTertiary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            } else {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = host,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = FontFamily.Monospace,
                                        color = AppColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Box(
                                        modifier = Modifier
                                            .padding(start = 2.dp)
                                            .size(width = 2.dp, height = 17.dp)
                                            .background(AppColors.IosBlue)
                                    )
                                }
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(11.dp),
                            color = AppColors.TintBlue,
                            onClick = onScanQr
                        ) {
                            Icon(
                                imageVector = Icons.Filled.QrCodeScanner,
                                contentDescription = stringResource(id = R.string.guest_scan_qr),
                                modifier = Modifier
                                    .padding(9.dp)
                                    .size(18.dp),
                                tint = AppColors.IosBlue
                            )
                        }
                    }
                }

                if (!connectError.isNullOrBlank()) {
                    Text(
                        text = connectError,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = AppColors.IosRed
                    )
                }

                Button(
                    onClick = onConnect,
                    enabled = !isConnecting && host.isNotBlank(),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AppColors.IosBlue,
                        contentColor = Color.White
                    ),
                    contentPadding = PaddingValues(vertical = 13.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    if (isConnecting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(15.dp),
                            strokeWidth = 2.dp,
                            color = Color.White
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(
                        text = stringResource(id = R.string.guest_connect_button),
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                // Our own pad: digits plus the . and : keys the system numeric
                // keyboard hides, so no awkward symbol chips are needed.
                HostPad(
                    onKey = { symbol -> onHostChange((host + symbol).take(64)) },
                    onBackspace = { onHostChange(host.dropLast(1)) }
                )
            } else {
                Text(
                    text = stringResource(id = R.string.guest_pin_sheet_opened),
                    fontSize = 12.5.sp,
                    color = AppColors.TextSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(onClick = onDismiss) {
                    Text(text = stringResource(id = R.string.cancel))
                }
            }
        }
    }
}

/**
 * AirSlice's own host pad: digits 1-9, 0, plus the "." and ":" keys the system
 * numeric keypad hides — no separate symbol chips, the address types naturally
 * like on a phone dialer. Backspace sits under the block.
 */
@Composable
private fun HostPad(
    onKey: (Char) -> Unit,
    onBackspace: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val rows = listOf(
            listOf('1', '2', '3'),
            listOf('4', '5', '6'),
            listOf('7', '8', '9'),
            listOf('.', '0', ':')
        )
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                row.forEach { key ->
                    val isSymbol = key == '.' || key == ':'
                    Surface(
                        shape = RoundedCornerShape(13.dp),
                        color = AppColors.Surface2,
                        border = BorderStroke(0.5.dp, AppColors.Hairline),
                        onClick = { onKey(key) },
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = key.toString(),
                                fontSize = if (isSymbol) 21.sp else 18.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = if (isSymbol) FontFamily.Monospace else FontFamily.Default,
                                color = if (isSymbol) AppColors.IosBlue else AppColors.TextPrimary
                            )
                        }
                    }
                }
            }
        }
        Surface(
            shape = RoundedCornerShape(13.dp),
            color = AppColors.Surface2.copy(alpha = 0.6f),
            onClick = onBackspace,
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Backspace,
                    contentDescription = stringResource(id = R.string.backspace),
                    modifier = Modifier.size(20.dp),
                    tint = AppColors.TextSecondary
                )
            }
        }
    }
}

/**
 * In-app QR scanner (CameraX + zxing): camera frames stream through a
 * zxing luminance analyzer, and the first decoded payload wins. Scanning
 * never requires a PIN — the host's QR carries the pairing token itself.
 */
private class QrFrameAnalyzer(
    private val onFound: (String) -> Unit
) : androidx.camera.core.ImageAnalysis.Analyzer {

    private val reader = com.google.zxing.MultiFormatReader()

    override fun analyze(imageProxy: androidx.camera.core.ImageProxy) {
        try {
            val plane = imageProxy.planes[0]
            val bytes = ByteArray(plane.buffer.remaining())
            plane.buffer.get(bytes)
            val source = com.google.zxing.PlanarYUVLuminanceSource(
                bytes,
                imageProxy.width,
                imageProxy.height,
                0, 0,
                imageProxy.width,
                imageProxy.height,
                false
            )
            val result = try {
                reader.decodeWithState(
                    com.google.zxing.BinaryBitmap(
                        com.google.zxing.common.HybridBinarizer(source)
                    )
                )
            } catch (_: Exception) {
                null
            } finally {
                reader.reset()
            }
            result?.text?.let(onFound)
        } catch (_: Exception) {
            // Undecodable frame: the next one arrives immediately
        } finally {
            imageProxy.close()
        }
    }
}

@Composable
private fun QrScanSheet(
    onResult: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted -> hasCameraPermission = granted }

    LaunchedEffect(hasCameraPermission) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    // Stable camera wiring: one preview surface, one analyzer, one executor.
    val previewView = remember { androidx.camera.view.PreviewView(context) }
    val decodedFirst = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    val analyzerExecutor = remember { java.util.concurrent.Executors.newSingleThreadExecutor() }

    // Torch continuity: binding the camera makes Android switch the flashlight
    // off (the torch IS the camera's flash unit). Learn whether it was on via
    // the torch callback — its first delivery reports the current state — and
    // switch it back on when the scanner is done, leaving things as they were.
    val torchManager = remember {
        context.getSystemService(android.content.Context.CAMERA_SERVICE)
            as? android.hardware.camera2.CameraManager
    }
    val torchCameraId = remember(torchManager) {
        val manager = torchManager ?: return@remember null
        try {
            manager.cameraIdList.firstOrNull { id ->
                manager.getCameraCharacteristics(id)
                    .get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        } catch (_: Exception) {
            null
        }
    }
    var torchWasOn by remember { mutableStateOf(false) }

    if (hasCameraPermission) {
        DisposableEffect(lifecycleOwner) {
            // Only the FIRST delivery counts: it mirrors the state before the
            // scanner takes the camera, so a later off (our own bind) cannot
            // overwrite it.
            val learnedTorchState = java.util.concurrent.atomic.AtomicBoolean(false)
            val torchCallback = object : android.hardware.camera2.CameraManager.TorchCallback() {
                override fun onTorchModeChanged(id: String, enabled: Boolean) {
                    if (id == torchCameraId && learnedTorchState.compareAndSet(false, true)) {
                        torchWasOn = enabled
                    }
                }
            }
            try {
                torchManager?.registerTorchCallback(
                    torchCallback,
                    android.os.Handler(android.os.Looper.getMainLooper())
                )
            } catch (_: Exception) {
            }
            val providerFuture = androidx.camera.lifecycle.ProcessCameraProvider
                .getInstance(context.applicationContext)
            providerFuture.addListener({
                try {
                    val cameraProvider = providerFuture.get()
                    val preview = androidx.camera.core.Preview.Builder().build().apply {
                        setSurfaceProvider(previewView.surfaceProvider)
                    }
                    val analysis = androidx.camera.core.ImageAnalysis.Builder()
                        .setBackpressureStrategy(
                            androidx.camera.core.ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
                        )
                        .build()
                        .apply {
                            setAnalyzer(
                                analyzerExecutor,
                                QrFrameAnalyzer { payload ->
                                    if (decodedFirst.compareAndSet(false, true)) {
                                        android.os.Handler(android.os.Looper.getMainLooper()).post {
                                            onResult(payload)
                                        }
                                    }
                                }
                            )
                        }
                    cameraProvider.unbindAll()
                    cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        androidx.camera.core.CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis
                    )
                } catch (_: Exception) {
                    // Camera busy or unavailable: the sheet still renders
                }
            }, ContextCompat.getMainExecutor(context))

            onDispose {
                try {
                    torchManager?.unregisterTorchCallback(torchCallback)
                } catch (_: Exception) {
                }
                try {
                    providerFuture.get().unbindAll()
                } catch (_: Exception) {
                }
                analyzerExecutor.shutdown()
                // Leave the flashlight as the user had it: our camera session
                // switched it off, so bring it back after the camera is free.
                if (torchWasOn && torchCameraId != null) {
                    try {
                        torchManager?.setTorchMode(torchCameraId, true)
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = AppColors.Surface1,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(id = R.string.guest_scan_qr),
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = AppColors.TextPrimary
            )
            Text(
                text = stringResource(id = R.string.guest_scan_qr_hint),
                fontSize = 12.sp,
                color = AppColors.TextSecondary,
                textAlign = TextAlign.Center
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(320.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.Black)
            ) {
                if (hasCameraPermission) {
                    AndroidView(
                        factory = { previewView },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = stringResource(id = R.string.guest_camera_permission),
                            fontSize = 13.sp,
                            color = Color.White,
                            textAlign = TextAlign.Center
                        )
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = AppColors.IosBlue,
                            onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }
                        ) {
                            Text(
                                text = stringResource(id = R.string.guest_grant_camera),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }

            TextButton(onClick = onDismiss) {
                Text(text = stringResource(id = R.string.cancel))
            }
        }
    }
}

/** Filled borderless input (elevated bg, 14dp radius) from the prototype. */
@Composable
private fun GuestFilledTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    monospace: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text
) {
    androidx.compose.material3.OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = {
            Text(
                text = placeholder,
                fontSize = 13.sp,
                color = AppColors.TextTertiary,
                fontFamily = if (monospace) FontFamily.Monospace else null
            )
        },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = keyboardType),
        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
            focusedBorderColor = AppColors.IosBlue,
            unfocusedBorderColor = Color.Transparent,
            focusedContainerColor = AppColors.Surface2,
            unfocusedContainerColor = AppColors.Surface2,
            cursorColor = AppColors.IosBlue,
            focusedTextColor = AppColors.TextPrimary,
            unfocusedTextColor = AppColors.TextPrimary
        ),
        textStyle = androidx.compose.ui.text.TextStyle(
            fontSize = 13.5.sp,
            fontFamily = if (monospace) FontFamily.Monospace else null,
            fontWeight = FontWeight.SemiBold,
            color = AppColors.TextPrimary
        ),
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
    )
}

// ---------------------------------------------------------------------------
// SCREEN 3: REMOTE MEDIA BROWSER (2026 redesign)
// ---------------------------------------------------------------------------

private enum class BrowserFilter { ALL, VIDEOS, PHOTOS, AUDIO, FOLDERS, SUBTITLES }

@Composable
private fun BrowserScreen(
    client: GuestHttpClient,
    deviceName: String,
    hostAddress: String,
    connectionStateText: String,
    isConnecting: Boolean,
    currentFolderName: String,
    entries: List<GuestEntry>,
    isListing: Boolean,
    listingFailed: Boolean,
    pathStack: List<String>,
    onParent: () -> Unit,
    onOpenFolder: (GuestEntry) -> Unit,
    onRetryListing: () -> Unit,
    resumeEntries: Map<String, WatchResumeStore.Entry>,
    searchVisible: Boolean,
    onToggleSearch: () -> Unit,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    browserFilter: BrowserFilter,
    onFilterChange: (BrowserFilter) -> Unit,
    gridMode: Boolean,
    onToggleGrid: () -> Unit,
    onLongPressEntry: (GuestEntry) -> Unit,
    onPlayVideo: (GuestEntry) -> Unit,
    onOpenPhoto: (GuestEntry) -> Unit,
    onClose: () -> Unit
) {
    val listingErrorText = stringResource(id = R.string.guest_listing_error)
    val noMatchText = stringResource(id = R.string.guest_no_search_match)

    val query = searchQuery.trim().lowercase()

    val folders = entries.filter {
        it.isDirectory && (!searchVisible || query.isEmpty() || it.name.lowercase().contains(query))
    }
    val videos = entries.filter {
        !it.isDirectory && isStreamableVideo(it) &&
            (!searchVisible || query.isEmpty() || it.name.lowercase().contains(query))
    }
    val photos = entries.filter {
        !it.isDirectory && isPhotoEntry(it) &&
            (!searchVisible || query.isEmpty() || it.name.lowercase().contains(query))
    }
    val audio = entries.filter {
        !it.isDirectory && isAudioEntry(it) &&
            (!searchVisible || query.isEmpty() || it.name.lowercase().contains(query))
    }
    val subtitles = entries.filter {
        !it.isDirectory && !isStreamableVideo(it) &&
            it.name.substringAfterLast('.', "").lowercase() in guestSubtitleExtensions &&
            (!searchVisible || query.isEmpty() || it.name.lowercase().contains(query))
    }

    val visibleEntries: List<GuestEntry> = when (browserFilter) {
        BrowserFilter.FOLDERS -> folders
        BrowserFilter.VIDEOS -> videos
        BrowserFilter.PHOTOS -> photos
        BrowserFilter.AUDIO -> audio
        BrowserFilter.SUBTITLES -> subtitles
        BrowserFilter.ALL -> folders + videos + photos + audio + subtitles
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Host header: back, status dot + name + address, search, layout
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = AppColors.Surface1,
                border = BorderStroke(0.5.dp, AppColors.Hairline),
                onClick = onClose
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(id = R.string.back),
                    modifier = Modifier
                        .padding(10.dp)
                        .size(18.dp),
                    tint = AppColors.TextPrimary
                )
            }

            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            if (isConnecting) AppColors.IosAmber else AppColors.IosGreen
                        )
                )
                Column {
                    Text(
                        text = deviceName,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = AppColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(
                            id = R.string.guest_host_address_format,
                            hostAddress,
                            connectionStateText
                        ),
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace,
                        color = AppColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Surface(
                shape = CircleShape,
                color = AppColors.Surface1,
                border = BorderStroke(0.5.dp, AppColors.Hairline),
                onClick = onToggleSearch
            ) {
                Icon(
                    imageVector = if (searchVisible) Icons.Filled.Close else Icons.Filled.Search,
                    contentDescription = stringResource(id = R.string.guest_search_files),
                    modifier = Modifier
                        .padding(10.dp)
                        .size(16.dp),
                    tint = AppColors.TextPrimary
                )
            }

            Surface(
                shape = CircleShape,
                color = AppColors.Surface1,
                border = BorderStroke(0.5.dp, AppColors.Hairline),
                onClick = onToggleGrid
            ) {
                Icon(
                    imageVector = Icons.Filled.ViewModule,
                    contentDescription = stringResource(id = R.string.guest_toggle_layout),
                    modifier = Modifier
                        .padding(10.dp)
                        .size(16.dp),
                    tint = AppColors.TextPrimary
                )
            }
        }

        // Expandable search bar
        if (searchVisible) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = AppColors.Surface1,
                border = BorderStroke(0.5.dp, AppColors.Hairline),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 10.dp)
            ) {
                androidx.compose.material3.OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchChange,
                    placeholder = {
                        Text(
                            text = stringResource(id = R.string.guest_search_placeholder),
                            fontSize = 13.5.sp,
                            color = AppColors.TextTertiary
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color.Transparent,
                        unfocusedBorderColor = Color.Transparent,
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        cursorColor = AppColors.IosBlue,
                        focusedTextColor = AppColors.TextPrimary,
                        unfocusedTextColor = AppColors.TextPrimary
                    ),
                    trailingIcon = {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = AppColors.TextSecondary
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                )
            }
        }

        // Category filter chips (All / Videos / Photos / Audio / Folders / Subtitles).
        // Horizontally scrollable: six chips overflow narrow screens otherwise.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            BrowserFilterChip(
                label = stringResource(id = R.string.guest_filter_all),
                selected = browserFilter == BrowserFilter.ALL,
                onClick = { onFilterChange(BrowserFilter.ALL) }
            )
            BrowserFilterChip(
                label = stringResource(id = R.string.guest_filter_videos),
                selected = browserFilter == BrowserFilter.VIDEOS,
                onClick = { onFilterChange(BrowserFilter.VIDEOS) }
            )
            BrowserFilterChip(
                label = stringResource(id = R.string.guest_filter_photos),
                selected = browserFilter == BrowserFilter.PHOTOS,
                onClick = { onFilterChange(BrowserFilter.PHOTOS) }
            )
            BrowserFilterChip(
                label = stringResource(id = R.string.guest_filter_audio),
                selected = browserFilter == BrowserFilter.AUDIO,
                onClick = { onFilterChange(BrowserFilter.AUDIO) }
            )
            BrowserFilterChip(
                label = stringResource(id = R.string.guest_filter_folders),
                selected = browserFilter == BrowserFilter.FOLDERS,
                onClick = { onFilterChange(BrowserFilter.FOLDERS) }
            )
            BrowserFilterChip(
                label = stringResource(id = R.string.guest_filter_subtitles),
                selected = browserFilter == BrowserFilter.SUBTITLES,
                onClick = { onFilterChange(BrowserFilter.SUBTITLES) }
            )
        }

        // Breadcrumb + parent folder
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (pathStack.isEmpty()) "/ ${currentFolderName.ifBlank { "" }}" else "/ ${currentFolderName.ifBlank { "" }}",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = AppColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (pathStack.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color.Transparent,
                    onClick = onParent
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.KeyboardArrowUp,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = AppColors.AccentText
                        )
                        Text(
                            text = stringResource(id = R.string.guest_parent_folder),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = AppColors.AccentText
                        )
                    }
                }
            }
        }

        if (isListing) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    strokeWidth = 2.dp,
                    color = AppColors.IosBlue
                )
            }
        } else if (listingFailed) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(text = listingErrorText, fontSize = 13.sp, color = AppColors.IosRed)
                TextButton(onClick = onRetryListing) {
                    Text(text = stringResource(id = R.string.guest_retry))
                }
            }
        } else if (visibleEntries.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = if (query.isNotEmpty()) noMatchText
                    else stringResource(id = R.string.guest_empty_folder),
                    fontSize = 13.sp,
                    color = AppColors.TextSecondary
                )
            }
        } else if (gridMode && (browserFilter == BrowserFilter.ALL || browserFilter == BrowserFilter.VIDEOS || browserFilter == BrowserFilter.PHOTOS)) {
            // Grid layout: video/photo/folder tiles
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(visibleEntries, key = { it.path }) { entry ->
                    GuestGridTile(
                        client = client,
                        entry = entry,
                        resumePercent = resumeEntries[hostAddress.removePrefix("http://") + "|" + entry.path]?.percent ?: 0,
                        onClick = {
                            when {
                                entry.isDirectory -> onOpenFolder(entry)
                                isStreamableVideo(entry) -> onPlayVideo(entry)
                                isPhotoEntry(entry) -> onOpenPhoto(entry)
                            }
                        },
                        onLongClick = { onLongPressEntry(entry) }
                    )
                }
            }
        } else {
            // List layout
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(visibleEntries, key = { it.path }) { entry ->
                    val resume = resumeEntries[hostAddress.removePrefix("http://") + "|" + entry.path]
                    when {
                        entry.isDirectory -> FolderRow(
                            entry = entry,
                            itemCount = if (browserFilter == BrowserFilter.ALL) null else null,
                            onClick = { onOpenFolder(entry) },
                            onLongClick = { onLongPressEntry(entry) }
                        )
                        isStreamableVideo(entry) -> VideoRow(
                            entry = entry,
                            percent = resume?.percent ?: 0,
                            watchedLabel = resume?.let {
                                stringResource(
                                    id = R.string.guest_watched_format,
                                    formatPlaybackClock(it.positionMillis)
                                )
                            },
                            onClick = { onPlayVideo(entry) },
                            onLongClick = { onLongPressEntry(entry) }
                        )
                        isPhotoEntry(entry) -> PhotoRow(
                            client = client,
                            entry = entry,
                            onClick = { onOpenPhoto(entry) },
                            onLongClick = { onLongPressEntry(entry) }
                        )
                        isAudioEntry(entry) -> AudioRow(
                            entry = entry,
                            onClick = { onPlayVideo(entry) },
                            onLongClick = { onLongPressEntry(entry) }
                        )
                        else -> SubtitleFileRow(
                            entry = entry,
                            onLongClick = { onLongPressEntry(entry) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BrowserFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (selected) AppColors.IosBlue else AppColors.Surface1,
        border = if (selected) null else BorderStroke(0.5.dp, AppColors.Hairline),
        onClick = onClick
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) Color.White else AppColors.TextSecondary,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun FolderRow(
    entry: GuestEntry,
    itemCount: Int?,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = AppColors.Surface1,
        border = BorderStroke(0.5.dp, AppColors.Hairline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = AppColors.IosBlue.copy(alpha = 0.15f)
            ) {
                Icon(
                    imageVector = Icons.Filled.Folder,
                    contentDescription = null,
                    modifier = Modifier
                        .padding(9.dp)
                        .size(18.dp),
                    tint = AppColors.AccentText
                )
            }
            Text(
                text = entry.name,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = AppColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = AppColors.TextTertiary
            )
        }
    }
}

/** Video row with the 2px resume hairline from the prototype. */
@Composable
private fun VideoRow(
    entry: GuestEntry,
    percent: Int,
    watchedLabel: String?,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Box(modifier = Modifier.fillMaxWidth()) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = AppColors.Surface1,
            border = BorderStroke(0.5.dp, AppColors.Hairline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = AppColors.Surface2
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier
                            .padding(9.dp)
                            .size(18.dp),
                        tint = AppColors.TextPrimary
                    )
                }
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = entry.formattedSize,
                            fontSize = 12.sp,
                            color = AppColors.TextSecondary
                        )
                        if (watchedLabel != null && percent in 1..99) {
                            Text(
                                text = "•",
                                fontSize = 12.sp,
                                color = AppColors.TextTertiary
                            )
                            Text(
                                text = watchedLabel,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AppColors.AccentText
                            )
                        }
                    }
                }
                Text(
                    text = if (percent in 1..99) "$percent%" else stringResource(id = R.string.guest_play),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.TextSecondary
                )
            }
        }

        // 2px progress hairline pinned to the card's bottom edge
        if (percent in 1..99) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .align(Alignment.BottomStart)
                    .background(AppColors.Hairline)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(percent / 100f)
                    .height(2.dp)
                    .align(Alignment.BottomStart)
                    .background(AppColors.IosBlue)
            )
        }
    }
}

@Composable
private fun SubtitleFileRow(
    entry: GuestEntry,
    onLongClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = AppColors.Surface1,
        border = BorderStroke(0.5.dp, AppColors.Hairline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .combinedClickable(onClick = {}, onLongClick = onLongClick)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = AppColors.Surface2
            ) {
                Icon(
                    imageVector = Icons.Filled.ClosedCaption,
                    contentDescription = null,
                    modifier = Modifier
                        .padding(9.dp)
                        .size(18.dp),
                    tint = AppColors.TextPrimary
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = entry.name,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = entry.formattedSize,
                    fontSize = 11.5.sp,
                    color = AppColors.TextSecondary
                )
            }
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = AppColors.Surface2
            ) {
                Text(
                    text = entry.name.substringAfterLast('.', "").uppercase(),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.TextSecondary,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }
    }
}

@Composable
private fun GuestGridTile(
    client: GuestHttpClient,
    entry: GuestEntry,
    resumePercent: Int,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    // Real host thumbnail for photos and videos; the placeholder icon stays
    // put until a bitmap actually decodes, so nothing flashes icon → thumb →
    // icon while a request is in flight or when a PC host has no thumbnails.
    val showThumbnail = isPhotoEntry(entry) || isStreamableVideo(entry)
    val thumbnail = if (showThumbnail) rememberGuestThumbnail(client, entry) else null

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = AppColors.Surface1,
        border = BorderStroke(0.5.dp, AppColors.Hairline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = AppColors.Surface2,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.6f)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (thumbnail != null) {
                        Image(
                            bitmap = thumbnail.asImageBitmap(),
                            contentDescription = entry.name,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Icon(
                            imageVector = when {
                                entry.isDirectory -> Icons.Filled.Folder
                                isAudioEntry(entry) -> Icons.Filled.VolumeUp
                                isPhotoEntry(entry) -> Icons.Filled.Image
                                else -> Icons.Filled.PlayArrow
                            },
                            contentDescription = null,
                            modifier = Modifier.size(26.dp),
                            tint = if (entry.isDirectory) AppColors.AccentText else AppColors.TextPrimary
                        )
                    }
                    // Play glyph over video thumbnails; photos stay clean
                    if (thumbnail != null && isStreamableVideo(entry)) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(34.dp),
                            tint = Color.White.copy(alpha = 0.9f)
                        )
                    }
                }
            }
            Text(
                text = entry.name,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = AppColors.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (!entry.isDirectory && resumePercent in 1..99) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(AppColors.Hairline)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(resumePercent / 100f)
                            .fillMaxHeight()
                            .background(AppColors.IosBlue)
                    )
                }
            }
        }
    }
}

/** List row for photos: real thumbnail when available, image glyph otherwise. */
@Composable
private fun PhotoRow(
    client: GuestHttpClient,
    entry: GuestEntry,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val thumbnail = rememberGuestThumbnail(client, entry)
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = AppColors.Surface1,
        border = BorderStroke(0.5.dp, AppColors.Hairline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = AppColors.Surface2,
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (thumbnail != null) {
                        Image(
                            bitmap = thumbnail.asImageBitmap(),
                            contentDescription = entry.name,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Image,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = AppColors.TextPrimary
                        )
                    }
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = entry.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = entry.formattedSize,
                    fontSize = 12.sp,
                    color = AppColors.TextSecondary
                )
            }
        }
    }
}

/** List row for audio entries; tapping plays through the same streaming player as videos. */
@Composable
private fun AudioRow(
    entry: GuestEntry,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = AppColors.Surface1,
        border = BorderStroke(0.5.dp, AppColors.Hairline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = AppColors.Surface2
            ) {
                Icon(
                    imageVector = Icons.Filled.VolumeUp,
                    contentDescription = null,
                    modifier = Modifier
                        .padding(9.dp)
                        .size(18.dp),
                    tint = AppColors.AccentText
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = entry.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = entry.formattedSize,
                    fontSize = 12.sp,
                    color = AppColors.TextSecondary
                )
            }
            Text(
                text = stringResource(id = R.string.guest_play),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = AppColors.TextSecondary
            )
        }
    }
}

/**
 * Full-screen photo viewer: HorizontalPager gives directional swipe between
 * the folder's photos, neighbors are preloaded so paging never flashes black,
 * and the counter reflects the page as it moves — mirroring the web guest's
 * viewer behavior on touch-first terms.
 */
@Composable
private fun GuestPhotoViewerDialog(
    startEntry: GuestEntry,
    photos: List<GuestEntry>,
    client: GuestHttpClient,
    onDismiss: () -> Unit
) {
    if (photos.isEmpty()) {
        onDismiss()
        return
    }
    val startIndex = photos.indexOfFirst { it.path == startEntry.path }.coerceAtLeast(0)
    val pagerState = rememberPagerState(initialPage = startIndex) { photos.size }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            dialogWindow?.let { window ->
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    hide(WindowInsetsCompat.Type.systemBars())
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { onDismiss() })
                }
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                key = { photos[it].path },
                beyondViewportPageCount = 1
            ) { page ->
                val entry = photos[page]
                val bitmap = rememberGuestThumbnail(client, entry)
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = entry.name,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit
                        )
                    } else {
                        // Full-view fetch: the 256 px preview is too soft for a
                        // full-screen reader, so pull the original through the
                        // same boundary-checked /api/view endpoint.
                        FullScreenPhoto(entry = entry, client = client)
                    }
                }
            }
            Text(
                text = stringResource(
                    id = R.string.guest_photo_count_format,
                    pagerState.currentPage + 1,
                    photos.size
                ),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White.copy(alpha = 0.85f),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 36.dp)
            )
        }
    }
}

/** Streams the original image bytes for the full-screen viewer page. */
@Composable
private fun FullScreenPhoto(entry: GuestEntry, client: GuestHttpClient) {
    var bitmap by remember(entry.path) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(entry.path) {
        withContext(Dispatchers.IO) {
            try {
                val connection = client.openConnectionForFullView(entry.path)
                connection.connectTimeout = 10_000
                connection.readTimeout = 30_000
                if (connection.responseCode == HttpURLConnection.HTTP_OK) {
                    val bytes = connection.inputStream.use { it.readBytes() }
                    val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    withContext(Dispatchers.Main) { bitmap = decoded }
                } else {
                    connection.disconnect()
                }
            } catch (_: Exception) {
                // Page keeps its placeholder; the user can swipe on or retry by returning
            }
        }
    }
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap!!.asImageBitmap(),
                contentDescription = entry.name,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit
            )
        } else {
            CircularProgressIndicator(
                modifier = Modifier.size(26.dp),
                strokeWidth = 2.dp,
                color = Color.White.copy(alpha = 0.7f)
            )
        }
    }
}

// ---------------------------------------------------------------------------
// GUEST ENTRY OPTIONS (long-press actions)
// ---------------------------------------------------------------------------

/**
 * Long-press Options sheet for anything the guest is browsing: videos gain a
 * Play shortcut, folders download as an on-the-fly ZIP archive, and every
 * entry can be saved to the device's Downloads folder or shared out as a link.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GuestEntryActionsSheet(
    entry: GuestEntry,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onDownload: () -> Unit,
    onCopyLink: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = AppColors.Surface1,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(id = R.string.guest_options_title),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppColors.TextPrimary
                )
                Text(
                    text = entry.name,
                    fontSize = 12.5.sp,
                    color = AppColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (isStreamableVideo(entry)) {
                GuestActionRow(
                    icon = Icons.Filled.PlayArrow,
                    label = stringResource(id = R.string.guest_play),
                    onClick = onPlay
                )
            }

            GuestActionRow(
                icon = if (entry.isDirectory) Icons.Filled.FolderZip else Icons.Filled.Download,
                label = stringResource(
                    id = if (entry.isDirectory) R.string.guest_download_zip else R.string.guest_download
                ),
                onClick = onDownload
            )

            GuestActionRow(
                icon = Icons.Filled.Link,
                label = stringResource(id = R.string.guest_copy_link),
                onClick = onCopyLink
            )
        }
    }
}

/** Single tappable action row inside the guest Options sheet. */
@Composable
private fun GuestActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = AppColors.Surface2,
        border = BorderStroke(0.5.dp, AppColors.Hairline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = AppColors.IosBlue.copy(alpha = 0.15f)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier
                        .padding(8.dp)
                        .size(16.dp),
                    tint = AppColors.AccentText
                )
            }
            Text(
                text = label,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = AppColors.TextPrimary,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

// ---------------------------------------------------------------------------
// SCREEN 4: IMMERSIVE VIDEO PLAYER (NextPlayer-style HUD on pure #000000)
// ---------------------------------------------------------------------------

/**
 * Full-screen ExoPlayer overlay with the 2026 HUD: single tap toggles floating
 * top/center/bottom chrome, horizontal drag scrubs with a live indicator,
 * double tap seeks ±10s, and a Playback sheet exposes speed, audio track,
 * subtitles and aspect ratio. DefaultTrackSelector keeps decoding on device
 * hardware (HEVC streams play natively instead of being transcoded).
 */
@Composable
private fun VideoPlayerDialog(
    entry: GuestEntry,
    streamUrl: String,
    cookie: String,
    hostAddress: String,
    sidecarTracks: List<GuestSubtitleTrack>,
    resumePositionMs: Long,
    resumeStore: WatchResumeStore,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var hudVisible by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(true) }
    var positionMs by remember { mutableLongStateOf(resumePositionMs) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var isBuffering by remember { mutableStateOf(true) }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubPositionMs by remember { mutableLongStateOf(0L) }

    // True only when the loaded media actually has a seekable timeline. Raw
    // TS captures (and a few odd containers) expose an unseekable SeekMap —
    // ExoPlayer turns every scrub on them into a restart from byte zero,
    // which is exactly the "seeking restarts the video" report. Gating the
    // scrubber and gestures on this flag keeps playback intact instead.
    var canScrub by remember { mutableStateOf(false) }

    // Seek gesture indicator: "+42s • 18:15"
    var seekFeedbackDeltaMs by remember { mutableLongStateOf(0L) }

    // NextPlayer-style vertical gestures: left half = brightness, right half
    // = volume, with a transient percentage pill while dragging.
    var gestureSide by remember { mutableIntStateOf(0) } // 0 none, 1 brightness, 2 volume
    var gestureBrightness by remember { mutableFloatStateOf(0.5f) }
    var gestureVolume by remember { mutableFloatStateOf(0f) }
    var gestureVisible by remember { mutableStateOf(false) }

    // Playback sheet state
    var showPlaybackSheet by remember { mutableStateOf(false) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var subtitlesOff by remember { mutableStateOf(sidecarTracks.isEmpty()) }
    var aspectModeIndex by remember { mutableIntStateOf(0) }
    var audioGroupIndex by remember { mutableIntStateOf(-1) }
    // Embedded subtitle track choice: -1 = auto, >= 0 = a text track group.
    var embeddedTextIndex by remember { mutableIntStateOf(-1) }
    // NextPlayer decoder switch: AUTO / HARDWARE / SYSTEM / SOFTWARE / FFMPEG.
    var videoDecoderMode by remember { mutableStateOf(DecoderMode.AUTO) }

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
                subtitlesOff = false
            } else {
                Toast.makeText(
                    context,
                    context.getString(R.string.guest_subtitle_invalid),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    // Runtime decoder selection (NextPlayer's DecoderManager): the HUD and
    // settings sheet can flip the video decoder between hardware MediaCodec,
    // software MediaCodec and the bundled FFmpeg renderer without rebuilding
    // the player.
    val decoderManager = remember { DecoderManager() }

    val exoPlayer = remember(cookie) {
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("AirSlice Guest")
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(30_000)
            .setDefaultRequestProperties(
                if (cookie.isBlank()) emptyMap() else mapOf("Cookie" to cookie)
            )
        // DefaultDataSource routes http(s) to the cookie-carrying factory and
        // file:// picks to a local file data source. The same factory feeds the
        // media source and the FFmpeg subtitle sidecar path so both share
        // headers/redirect handling.
        val dataSources = DefaultDataSource.Factory(context, httpFactory)
        val mediaSourceFactory = DefaultMediaSourceFactory(
            context,
            FfmpegSubtitleExtractorsFactory()
        )
            .setDataSourceFactory(dataSources)
            .withFfmpegSubtitles(dataSources)
        val loadControl = DefaultLoadControl.Builder()
            // Deep buffer: a crowded Wi-Fi router links stalls far apart, so the
            // player should ride through them instead of re-buffering every time.
            .setBufferDurationsMs(
                /* minBufferMs = */ 60_000,
                /* maxBufferMs = */ 120_000,
                /* bufferForPlaybackMs = */ 2_500,
                /* bufferForPlaybackAfterRebufferMs = */ 15_000
            )
            .setBackBuffer(30_000, true)
            .build()
        ExoPlayer.Builder(context)
            // NextPlayer engine: platform renderers first, bundled FFmpeg
            // software decoders as fallback, and the shared DecoderManager for
            // runtime HW/SW/FFmpeg switching. setDecoderManager must come
            // first — setExtensionRendererMode returns the base
            // DefaultRenderersFactory type and breaks the chain.
            .setRenderersFactory(
                NextRenderersFactory(context)
                    .setDecoderManager(decoderManager)
                    .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            )
            .setMediaSourceFactory(mediaSourceFactory)
            .setTrackSelector(DefaultTrackSelector(context))
            .setLoadControl(loadControl)
            .build()
            .apply {
                decoderManager.attach(this)
                addListener(object : androidx.media3.common.Player.Listener {
                    override fun onIsPlayingChanged(playing: Boolean) {
                        isPlaying = playing
                    }

                    override fun onPlaybackStateChanged(state: Int) {
                        isBuffering = state == androidx.media3.common.Player.STATE_BUFFERING
                        if (state == androidx.media3.common.Player.STATE_READY) {
                            durationMs = duration.coerceAtLeast(0L)
                            canScrub = run {
                                try {
                                    currentTimeline.windowCount > 0 &&
                                        currentTimeline.getWindow(
                                            currentMediaItemIndex,
                                            androidx.media3.common.Timeline.Window()
                                        ).isSeekable
                                } catch (_: Exception) {
                                    false
                                }
                            }
                        }
                    }
                })
            }
    }

    // Release the decoder exactly once per player instance, including cookie re-logins
    DisposableEffect(exoPlayer) {
        onDispose {
            decoderManager.detach()
            exoPlayer.release()
        }
    }

    // (Re)load the media item whenever the subtitle set changes, resuming at the
    // current playback position so picking a track never restarts the video
    LaunchedEffect(exoPlayer, sidecarTracks, pickedSubtitleFile) {
        val resumeAt = if (exoPlayer.currentMediaItem != null) exoPlayer.currentPosition else resumePositionMs
        exoPlayer.setMediaItem(
            buildGuestMediaItem(streamUrl, sidecarTracks, pickedSubtitleFile),
            resumeAt
        )
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, subtitlesOff && pickedSubtitleFile == null)
            .setSelectUndeterminedTextLanguage(true)
            .build()
        exoPlayer.setPlaybackSpeed(playbackSpeed)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    // Persist the position on every close: powers the browser hairlines and the
    // Home "Continue" chip. Watched-to-the-end entries drop out of the store.
    DisposableEffect(Unit) {
        onDispose {
            val position = exoPlayer.currentPosition
            val duration = exoPlayer.duration
            if (duration > 0 && position > 3000 && position < duration * 0.97) {
                resumeStore.savePosition(
                    host = hostAddress,
                    path = entry.path,
                    name = entry.name,
                    positionMillis = position,
                    durationMillis = duration
                )
            } else if (duration > 0 && position >= duration * 0.97) {
                resumeStore.clearPosition(host = hostAddress, path = entry.path)
            }
        }
    }

    // Live position ticker (only while the HUD can show it)
    LaunchedEffect(exoPlayer) {
        while (true) {
            delay(500)
            if (!scrubbing) {
                positionMs = exoPlayer.currentPosition
                if (durationMs <= 0) durationMs = exoPlayer.duration.coerceAtLeast(0L)
            }
        }
    }

            // Auto-hide the HUD a few seconds after play resumes
    LaunchedEffect(hudVisible, isPlaying) {
        if (hudVisible && isPlaying && !showPlaybackSheet) {
            delay(3500)
            hudVisible = false
        }
    }

    // Double-tap feedback pill fades out by itself
    LaunchedEffect(seekFeedbackDeltaMs, scrubbing) {
        if (seekFeedbackDeltaMs != 0L && !scrubbing) {
            delay(600)
            seekFeedbackDeltaMs = 0L
        }
    }

    // Aspect ratio + speed + subtitle toggle follow the sheet selections live
    LaunchedEffect(playbackSpeed) {
        exoPlayer.setPlaybackSpeed(playbackSpeed)
    }

    LaunchedEffect(subtitlesOff) {
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, subtitlesOff)
            .build()
    }

    // Audio track selection: chips pick the exact embedded audio stream the
    // host file carries. Index -1 = host default.
    val audioGroups = exoPlayer.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
    LaunchedEffect(audioGroupIndex, audioGroups.size) {
        if (audioGroups.isEmpty() || audioGroupIndex < 0) return@LaunchedEffect
        val group = audioGroups[audioGroupIndex % audioGroups.size]
        val builder = exoPlayer.trackSelectionParameters.buildUpon()
        builder.setOverrideForType(
            TrackSelectionOverride(group.mediaTrackGroup, (0 until group.length).toList())
        )
        exoPlayer.trackSelectionParameters = builder.build()
    }
    val audioTrackLabel = if (audioGroups.isEmpty() || audioGroupIndex < 0) {
        stringResource(id = R.string.subtitle_auto)
    } else {
        audioGroups[audioGroupIndex % audioGroups.size].let { group ->
            group.getTrackFormat(0).label?.takeIf { it.isNotBlank() }
                ?: group.getTrackFormat(0).language?.takeIf { it.isNotBlank() }
                ?: stringResource(id = R.string.guest_audio_track_n, audioGroupIndex + 1)
        }
    }
    val audioTrackLabels = audioGroups.mapIndexed { index, group ->
        val format = group.getTrackFormat(0)
        listOfNotNull(
            format.label?.takeIf { it.isNotBlank() },
            format.language?.takeIf { it.isNotBlank() }
        ).joinToString(" • ").ifBlank {
            stringResource(id = R.string.guest_audio_track_n, index + 1)
        }
    }

    // Embedded subtitle tracks (MKV text streams, ASS/SSA/PGS/VobSub/DVB are
    // decoded through the FFmpeg text renderer). -1 = auto, >= 0 = exact track.
    val textGroups = exoPlayer.currentTracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
    LaunchedEffect(embeddedTextIndex, textGroups.size) {
        if (textGroups.isEmpty() || embeddedTextIndex < 0) return@LaunchedEffect
        val group = textGroups[embeddedTextIndex % textGroups.size]
        val builder = exoPlayer.trackSelectionParameters.buildUpon()
        builder.setOverrideForType(
            TrackSelectionOverride(group.mediaTrackGroup, (0 until group.length).toList())
        )
        exoPlayer.trackSelectionParameters = builder.build()
    }
    val embeddedTextLabels = textGroups.mapIndexed { index, group ->
        val format = group.getTrackFormat(0)
        listOfNotNull(
            format.label?.takeIf { it.isNotBlank() },
            format.language?.takeIf { it.isNotBlank() }
        ).joinToString(" • ").ifBlank {
            stringResource(id = R.string.guest_audio_track_n, index + 1)
        }
    }

    // Runtime decoder switch follows the sheet selection.
    LaunchedEffect(videoDecoderMode) {
        decoderManager.selectVideoDecoder(videoDecoderMode)
        decoderManager.selectAudioDecoder(DecoderMode.AUTO)
    }

    BackHandler(enabled = true) {
        onDismiss()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            // Full-bleed player window: without this the dialog decor fits
            // the system bars and the video letterboxes under them on
            // Android 15/16's enforced edge-to-edge.
            decorFitsSystemWindows = false
        )
    ) {
        val activity = context.findActivity()
        var isInPip by remember { mutableStateOf(false) }

        // Immersive playback: the dialog owns its own window, so the system
        // bars are hidden on THAT window while the player is open (swipe
        // reveals them transiently) and the punch-hole cutout is allowed for
        // true full-bleed video — NextPlayer behavior. Restored on dispose so
        // closing the player never leaves the browse screen with hidden bars.
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        DisposableEffect(dialogWindow) {
            val controller = dialogWindow?.let {
                WindowCompat.getInsetsController(it, it.decorView)
            }
            controller?.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            try {
                controller?.hide(WindowInsetsCompat.Type.systemBars())
            } catch (_: Exception) {
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                try {
                    val win = dialogWindow
                    if (win != null) {
                        win.attributes = win.attributes.apply {
                            layoutInDisplayCutoutMode =
                                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                        }
                    }
                } catch (_: Exception) {
                }
            }
            onDispose {
                try {
                    controller?.show(WindowInsetsCompat.Type.systemBars())
                } catch (_: Exception) {
                }
            }
        }

        // Auto-rotate: a video wants landscape (NextPlayer behavior). Closing
        // the player hands orientation control straight back to the system.
        DisposableEffect(Unit) {
            val previousOrientation = activity?.requestedOrientation
            try {
                activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } catch (_: Exception) {
            }
            onDispose {
                try {
                    activity?.requestedOrientation = previousOrientation
                        ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                } catch (_: Exception) {
                }
            }
        }

        // PiP state: polled cheaply while the player is open, so the HUD
        // stays hidden inside the picture and returns when it closes
        LaunchedEffect(activity) {
            while (true) {
                delay(300)
                isInPip = try {
                    activity?.isInPictureInPictureMode ?: false
                } catch (_: Exception) {
                    false
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = {
                            if (!isInPip) hudVisible = !hudVisible
                        },
                        onDoubleTap = { offset ->
                            if (!isInPip) {
                                val target = if (offset.x < size.width / 2f) -10_000L else +15_000L
                                if (!canScrub && target > 0L) {
                                    // Unseekable stream: a forward jump would reset
                                    // playback to byte zero — refuse it instead.
                                    seekFeedbackDeltaMs = 0L
                                } else {
                                    val total = exoPlayer.duration
                                    val newPosition = if (total > 0L) {
                                        (exoPlayer.currentPosition + target).coerceIn(0L, total)
                                    } else {
                                        (exoPlayer.currentPosition + target).coerceAtLeast(0L)
                                    }
                                    exoPlayer.seekTo(newPosition)
                                    positionMs = newPosition
                                    seekFeedbackDeltaMs = target
                                }
                            }
                        }
                    )
                }
                .pointerInput(Unit) {
                    // Horizontal drag seek (NextPlayer-style): scrub through the
                    // timeline with a live delta indicator, commit on release
                    var accumulatedMs = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { _ ->
                            accumulatedMs = 0f
                            if (canScrub) scrubbing = true
                        },
                        onDragEnd = {
                            if (canScrub) {
                                val total = exoPlayer.duration
                                val raw = exoPlayer.currentPosition + seekFeedbackDeltaMs
                                val target = if (total > 0L) {
                                    raw.coerceIn(0L, total)
                                } else {
                                    raw.coerceAtLeast(0L)
                                }
                                exoPlayer.seekTo(target)
                                positionMs = target
                            }
                            seekFeedbackDeltaMs = 0L
                            scrubbing = false
                        },
                        onDragCancel = {
                            seekFeedbackDeltaMs = 0L
                            scrubbing = false
                        }
                    ) { _, dragAmount ->
                        // Without a seekable timeline the drag only builds the
                        // indicator visually — committing it would restart.
                        if (canScrub) {
                            val total = exoPlayer.duration.coerceAtLeast(1L)
                            val deltaMs = (dragAmount / size.width) * total * 0.9f
                            accumulatedMs += deltaMs
                            seekFeedbackDeltaMs = accumulatedMs.toLong()
                        }
                    }
                }
                .pointerInput(Unit) {
                    // Vertical drags (NextPlayer-style): the left half of the
                    // screen drives screen brightness, the right half media
                    // volume — the classic one-handed player gestures.
                    val audioManager = context.getSystemService(Context.AUDIO_SERVICE)
                        as? AudioManager
                    detectVerticalDragGestures(
                        onDragStart = { offset ->
                            gestureSide = if (offset.x < size.width / 2f) 1 else 2
                            if (gestureSide == 1) {
                                val attrs = activity?.window?.attributes
                                gestureBrightness = attrs?.screenBrightness
                                    ?.takeIf { it >= 0f } ?: 0.5f
                            } else {
                                val max = audioManager
                                    ?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15
                                val current = audioManager
                                    ?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
                                gestureVolume = current.toFloat() / max
                            }
                            gestureVisible = true
                        },
                        onDragEnd = {
                            gestureVisible = false
                            gestureSide = 0
                        },
                        onDragCancel = {
                            gestureVisible = false
                            gestureSide = 0
                        }
                    ) { change, dragAmount ->
                        change.consume()
                        val delta = -dragAmount / size.height
                        when (gestureSide) {
                            1 -> {
                                gestureBrightness = (gestureBrightness + delta).coerceIn(0.01f, 1f)
                                try {
                                    activity?.window?.let { window ->
                                        window.attributes = window.attributes.apply {
                                            screenBrightness = gestureBrightness
                                        }
                                    }
                                } catch (_: Exception) {
                                }
                            }
                            2 -> {
                                val max = audioManager
                                    ?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15
                                val target = ((gestureVolume + delta) * max)
                                    .roundToInt().coerceIn(0, max)
                                try {
                                    audioManager?.setStreamVolume(
                                        AudioManager.STREAM_MUSIC, target, 0
                                    )
                                } catch (_: Exception) {
                                }
                                gestureVolume = target.toFloat() / max
                            }
                        }
                    }
                }
        ) {
            // Video surface: no default controller, our HUD paints the chrome.
            // Subtitles render through PlayerView's built-in SubtitleView.
            AndroidView(
                factory = { playerViewContext ->
                    PlayerView(playerViewContext).apply {
                        this.player = exoPlayer
                        useController = false
                    }
                },
                update = { view ->
                    view.player = exoPlayer
                    view.resizeMode = aspectResizeModes.getOrElse(aspectModeIndex) {
                        AspectRatioFrameLayout.RESIZE_MODE_FIT
                    }
                },
                modifier = Modifier.fillMaxSize()
            )

            if (isInPip) {
                // Pure video in picture-in-picture: no HUD chrome
                return@Box
            }

            if (isBuffering) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(44.dp),
                    strokeWidth = 3.dp,
                    color = Color.White
                )
            }

            // Brightness / volume gesture pill
            if (gestureVisible && !isInPip) {
                val gesturePercent =
                    ((if (gestureSide == 1) gestureBrightness else gestureVolume) * 100)
                        .roundToInt()
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.Black.copy(alpha = 0.65f),
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (gestureSide == 1) Icons.Filled.Brightness6
                            else Icons.Filled.VolumeUp,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = Color.White
                        )
                        Text(
                            text = "$gesturePercent%",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = FontFamily.Monospace,
                            color = Color.White
                        )
                    }
                }
            }

            // Scrims keep the HUD legible over bright frames — they fade
            // with the HUD instead of snapping in and out.
            AnimatedVisibility(
                visible = hudVisible,
                enter = fadeIn(tween(200)),
                exit = fadeOut(tween(200)),
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                        .background(
                            Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.75f), Color.Transparent))
                        )
                )
            }
            AnimatedVisibility(
                visible = hudVisible,
                enter = fadeIn(tween(200)),
                exit = fadeOut(tween(200)),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .background(
                            Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f)))
                        )
                )
            }

            // Seek gesture indicator
            if (seekFeedbackDeltaMs != 0L && !scrubbing) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.Black.copy(alpha = 0.6f),
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    Text(
                        text = formatSeekFeedback(seekFeedbackDeltaMs),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            } else if (scrubbing && seekFeedbackDeltaMs != 0L) {
                val target = (positionMs + seekFeedbackDeltaMs).coerceIn(0L, durationMs)
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.Black.copy(alpha = 0.6f),
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    Text(
                        text = formatScrubFeedback(seekFeedbackDeltaMs, target),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }

            // Center playback controls: they scale up softly and stay put —
            // no bounce, no flash, just a confident entrance.
            AnimatedVisibility(
                visible = hudVisible,
                enter = scaleIn(
                    initialScale = 0.85f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMedium
                    )
                ) + fadeIn(tween(180)),
                exit = scaleOut(targetScale = 0.9f, animationSpec = tween(150)) + fadeOut(tween(150)),
                modifier = Modifier.align(Alignment.Center)
            ) {
                Row(
                    modifier = Modifier,
                    horizontalArrangement = Arrangement.spacedBy(30.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SeekStepButton(label = "-10s") {
                        if (canScrub) {
                            val target = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                            exoPlayer.seekTo(target)
                            positionMs = target
                        }
                    }
                    // White chip + fixed ink glyph: the player HUD sits on top
                    // of video, not on themed chrome, so this color is the
                    // same in light and dark mode by design.
                    Surface(
                        shape = CircleShape,
                        color = PlayerChipWhite,
                        onClick = { if (isPlaying) exoPlayer.pause() else exoPlayer.play() },
                        modifier = Modifier.size(64.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(30.dp),
                                tint = PlayerChipInk
                            )
                        }
                    }

                    SeekStepButton(label = "+15s") {
                        if (canScrub) {
                            val total = exoPlayer.duration
                            val target = if (total > 0L) {
                                (exoPlayer.currentPosition + 15_000L).coerceAtMost(total)
                            } else {
                                exoPlayer.currentPosition + 15_000L
                            }
                            exoPlayer.seekTo(target)
                            positionMs = target
                        }
                    }
                }
            }

            // Top HUD: back, title + spec, CC, PiP — slides down from the
            // top edge together with the scrim.
            AnimatedVisibility(
                visible = hudVisible,
                enter = slideInVertically(
                    animationSpec = tween(220, easing = FastOutSlowInEasing),
                    initialOffsetY = { full -> -full / 2 }
                ) + fadeIn(tween(200)),
                exit = slideOutVertically(
                    animationSpec = tween(200, easing = FastOutSlowInEasing),
                    targetOffsetY = { full -> -full / 2 }
                ) + fadeOut(tween(180)),
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        // Clear the punch-hole cutout: in sensor-landscape the
                        // camera sits on a side edge and the back button landed
                        // underneath it on Pixel 11 / Galaxy S26 devices.
                        .windowInsetsPadding(WindowInsets.displayCutout)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HudCircleButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(id = R.string.back),
                            modifier = Modifier.size(20.dp),
                            tint = Color.White
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        Text(
                            text = entry.name.substringBeforeLast('.'),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(
                                id = R.string.guest_player_spec,
                                entry.formattedSize.ifBlank { stringResource(id = R.string.guest_direct_stream) }
                            ),
                            fontSize = 11.sp,
                            color = Color.White.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    HudPillButton(
                        label = "CC",
                        highlighted = !subtitlesOff,
                        onClick = { subtitlesOff = !subtitlesOff }
                    )
                    HudCircleButton(
                        onClick = {
                            try {
                                val videoSize = exoPlayer.videoSize
                                val ratio = if (videoSize.width > 0 && videoSize.height > 0) {
                                    Rational(videoSize.width, videoSize.height)
                                } else {
                                    Rational(16, 9)
                                }
                                activity?.enterPictureInPictureMode(
                                    PictureInPictureParams.Builder().setAspectRatio(ratio).build()
                                )
                            } catch (_: Exception) {
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.guest_pip_unavailable),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PictureInPictureAlt,
                            contentDescription = stringResource(id = R.string.guest_pip),
                            modifier = Modifier.size(17.dp),
                            tint = Color.White
                        )
                    }
                }
            }

            // Bottom HUD: scrubber + times + speed pill + Playback sheet
            // trigger — slides up from the bottom edge together with the
            // scrim.
            AnimatedVisibility(
                visible = hudVisible,
                enter = slideInVertically(
                    animationSpec = tween(240, easing = FastOutSlowInEasing),
                    initialOffsetY = { full -> full / 2 }
                ) + fadeIn(tween(200)),
                exit = slideOutVertically(
                    animationSpec = tween(200, easing = FastOutSlowInEasing),
                    targetOffsetY = { full -> full / 2 }
                ) + fadeOut(tween(180)),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.displayCutout)
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val sliderPosition = when {
                        scrubbing && seekFeedbackDeltaMs != 0L ->
                            (positionMs + seekFeedbackDeltaMs).coerceIn(0L, durationMs.coerceAtLeast(1L)).toFloat()
                        scrubbing -> scrubPositionMs.toFloat()
                        else -> positionMs.coerceIn(0L, durationMs.coerceAtLeast(1L)).toFloat()
                    }
                    androidx.compose.material3.Slider(
                        value = sliderPosition,
                        onValueChange = { value ->
                            scrubbing = true
                            scrubPositionMs = value.toLong()
                        },
                        onValueChangeFinished = {
                            // Only commit when the stream truly exposes a
                            // seekable timeline; otherwise the slider can
                            // collapse to a 0..1 range (unknown duration) and
                            // "seeking" would restart from the very beginning.
                            val total = exoPlayer.duration
                            if (canScrub && total > 0L) {
                                val target = scrubPositionMs.coerceIn(0L, total)
                                exoPlayer.seekTo(target)
                                positionMs = target
                            }
                            scrubbing = false
                        },
                        valueRange = 0f..durationMs.coerceAtLeast(1L).toFloat(),
                        enabled = canScrub && durationMs > 1000L,
                        colors = androidx.compose.material3.SliderDefaults.colors(
                            activeTrackColor = Color.White,
                            inactiveTrackColor = Color.White.copy(alpha = 0.24f),
                            thumbColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (!canScrub) {
                        Text(
                            text = stringResource(id = R.string.guest_seek_unavailable),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White.copy(alpha = 0.72f),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = formatPlaybackClock(if (scrubbing) scrubPositionMs else positionMs),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                fontFamily = FontFamily.Monospace,
                                color = Color.White
                            )
                            Text(
                                text = "/",
                                fontSize = 12.sp,
                                color = Color.White.copy(alpha = 0.45f)
                            )
                            Text(
                                text = formatPlaybackClock(durationMs),
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                color = Color.White.copy(alpha = 0.75f)
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = Color.White.copy(alpha = 0.15f)
                            ) {
                                Text(
                                    text = speedLabel(playbackSpeed),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = Color.White.copy(alpha = 0.15f),
                                onClick = { showPlaybackSheet = true }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Settings,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                        tint = Color.White
                                    )
                                    Text(
                                        text = stringResource(id = R.string.guest_playback_settings),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Live subtitle caption zone is handled by PlayerView's SubtitleView
        }

        // Playback settings sheet
        if (showPlaybackSheet) {
            PlaybackSettingsSheet(
                currentSpeed = playbackSpeed,
                onSpeedChange = { playbackSpeed = it },
                subtitlesOff = subtitlesOff,
                onSubtitlesToggle = { subtitlesOff = !subtitlesOff },
                audioTrackLabel = audioTrackLabel,
                audioTrackLabels = audioTrackLabels,
                selectedAudioIndex = audioGroupIndex,
                onSelectAudio = { audioGroupIndex = it },
                embeddedTextLabels = embeddedTextLabels,
                selectedTextIndex = embeddedTextIndex,
                onSelectText = { embeddedTextIndex = it },
                sidecarLabels = sidecarTracks.map { it.label },
                pickedLabel = pickedSubtitleFile?.name,
                onPickSubtitle = { subtitlePicker.launch("*/*") },
                aspectIndex = aspectModeIndex,
                aspectLabels = listOf(
                    stringResource(id = R.string.guest_aspect_fit),
                    stringResource(id = R.string.guest_aspect_stretch),
                    stringResource(id = R.string.guest_aspect_zoom)
                ),
                onAspectChange = { index ->
                    aspectModeIndex = index
                },
                decoderMode = videoDecoderMode,
                onDecoderModeChange = { videoDecoderMode = it },
                onDismiss = { showPlaybackSheet = false }
            )
        }
    }
}

private fun formatSeekFeedback(deltaMs: Long): String {
    val sign = if (deltaMs >= 0) "+" else "-"
    return "$sign${kotlin.math.abs(deltaMs) / 1000}s"
}

private fun formatScrubFeedback(deltaMs: Long, targetMs: Long): String {
    val sign = if (deltaMs >= 0) "+" else "-"
    return "$sign${kotlin.math.abs(deltaMs) / 1000}s • ${formatPlaybackClock(targetMs)}"
}

@Composable
private fun HudCircleButton(
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = Color.White.copy(alpha = 0.14f),
        onClick = onClick
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(40.dp)
        ) {
            content()
        }
    }
}

@Composable
private fun HudPillButton(
    label: String,
    highlighted: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = Color.White.copy(alpha = if (highlighted) 0.24f else 0.14f),
        onClick = onClick
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .padding(horizontal = 10.dp)
                .height(36.dp)
        ) {
            Text(
                text = label,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        }
    }
}

@Composable
private fun SeekStepButton(
    label: String,
    onClick: () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = Color.White.copy(alpha = 0.14f),
        onClick = onClick,
        modifier = Modifier.size(46.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace,
                color = Color.White
            )
        }
    }
}

/**
 * Playback sheet: speed, audio track picker, subtitle tracks (embedded +
 * sidecars), aspect ratio and the NextPlayer decoder switch.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlaybackSettingsSheet(
    currentSpeed: Float,
    onSpeedChange: (Float) -> Unit,
    subtitlesOff: Boolean,
    onSubtitlesToggle: () -> Unit,
    audioTrackLabel: String,
    audioTrackLabels: List<String>,
    selectedAudioIndex: Int,
    onSelectAudio: (Int) -> Unit,
    embeddedTextLabels: List<String>,
    selectedTextIndex: Int,
    onSelectText: (Int) -> Unit,
    sidecarLabels: List<String>,
    pickedLabel: String?,
    onPickSubtitle: () -> Unit,
    aspectIndex: Int,
    aspectLabels: List<String>,
    onAspectChange: (Int) -> Unit,
    decoderMode: DecoderMode,
    onDecoderModeChange: (DecoderMode) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = AppColors.Surface1,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(id = R.string.guest_playback_settings),
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = AppColors.TextPrimary
            )

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = AppColors.Surface2,
                border = BorderStroke(0.5.dp, AppColors.Hairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    // Playback speed (finer set, NextPlayer-style)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(id = R.string.guest_playback_speed),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = AppColors.TextPrimary
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { speed ->
                                val selected = kotlin.math.abs(currentSpeed - speed) < 0.01f
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (selected) AppColors.Surface1 else Color.Transparent,
                                    onClick = { onSpeedChange(speed) }
                                ) {
                                    Text(
                                        text = speedLabel(speed),
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (selected) AppColors.TextPrimary else AppColors.TextSecondary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }

                    SheetDivider()

                    // Audio track picker: every embedded audio stream as its
                    // own chip (NextPlayer's track list), Auto first.
                    if (audioTrackLabels.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(id = R.string.guest_audio_track),
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = AppColors.TextPrimary
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                TrackChip(
                                    label = stringResource(id = R.string.subtitle_auto),
                                    selected = selectedAudioIndex < 0,
                                    onClick = { onSelectAudio(-1) }
                                )
                                audioTrackLabels.forEachIndexed { index, label ->
                                    TrackChip(
                                        label = label,
                                        selected = selectedAudioIndex == index,
                                        onClick = { onSelectAudio(index) }
                                    )
                                }
                            }
                        }
                        SheetDivider()
                    }

                    // Subtitle picker: Off / Auto / every embedded text track
                    // (ASS/SSA/PGS/VobSub/DVB render through the FFmpeg path).
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(id = R.string.guest_subtitle_row),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = AppColors.TextPrimary
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            TrackChip(
                                label = stringResource(id = R.string.subtitle_off),
                                selected = subtitlesOff,
                                onClick = onSubtitlesToggle
                            )
                            if (!subtitlesOff && embeddedTextLabels.isNotEmpty()) {
                                TrackChip(
                                    label = stringResource(id = R.string.subtitle_auto),
                                    selected = selectedTextIndex < 0,
                                    onClick = { onSelectText(-1) }
                                )
                                embeddedTextLabels.forEachIndexed { index, label ->
                                    TrackChip(
                                        label = label,
                                        selected = selectedTextIndex == index,
                                        onClick = { onSelectText(index) }
                                    )
                                }
                            }
                        }
                    }

                    SheetDivider()

                    // Aspect ratio (cycles Fit / Stretch / Zoom)
                    SheetActionRow(
                        label = stringResource(id = R.string.guest_aspect_row),
                        value = aspectLabels.getOrElse(aspectIndex) { aspectLabels.first() },
                        onClick = { onAspectChange((aspectIndex + 1) % aspectLabels.size) }
                    )

                    SheetDivider()

                    // Decoder switch: hardware MediaCodec, software MediaCodec
                    // or the bundled FFmpeg renderer — applies instantly.
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(id = R.string.guest_decoder_row),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = AppColors.TextPrimary
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                DecoderMode.AUTO to stringResource(id = R.string.decoder_auto),
                                DecoderMode.HARDWARE to stringResource(id = R.string.decoder_hardware),
                                DecoderMode.SOFTWARE to stringResource(id = R.string.decoder_software),
                                DecoderMode.FFMPEG to stringResource(id = R.string.decoder_ffmpeg)
                            ).forEach { (mode, label) ->
                                TrackChip(
                                    label = label,
                                    selected = decoderMode == mode,
                                    onClick = { onDecoderModeChange(mode) }
                                )
                            }
                        }
                    }
                }
            }

            // Sidecar subtitle picker + device file loader
            if (sidecarLabels.isNotEmpty() || pickedLabel != null) {
                Text(
                    text = stringResource(id = R.string.guest_subtitle_sides),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = AppColors.TextSecondary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    pickedLabel?.let { label ->
                        TrackChip(
                            label = label,
                            selected = !subtitlesOff,
                            onClick = onSubtitlesToggle
                        )
                    }
                    sidecarLabels.forEach { label ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = AppColors.Surface1,
                            border = BorderStroke(0.5.dp, AppColors.Hairline)
                        ) {
                            Text(
                                text = label,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = AppColors.TextPrimary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = AppColors.Surface2,
                onClick = onPickSubtitle,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(id = R.string.guest_subtitle_pick),
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.AccentText,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                )
            }
        }
    }
}

@Composable
private fun SheetDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(0.5.dp)
            .background(AppColors.Hairline)
    )
}

/** Selectable track chip inside the playback sheet (audio / subtitle / decoder). */
@Composable
private fun TrackChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(9.dp),
        color = if (selected) AppColors.TintBlue else AppColors.Surface1,
        border = BorderStroke(0.5.dp, if (selected) AppColors.IosBlue else AppColors.Hairline),
        onClick = onClick
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) AppColors.IosBlue else AppColors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun SheetActionRow(
    label: String,
    value: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium,
            color = if (enabled) AppColors.TextPrimary else AppColors.TextTertiary
        )
        Text(
            text = value,
            fontSize = 12.5.sp,
            color = AppColors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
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

private fun Context.findActivity(): Activity? {
    var currentContext = this
    while (currentContext is ContextWrapper) {
        if (currentContext is Activity) return currentContext
        currentContext = currentContext.baseContext
    }
    return null
}
