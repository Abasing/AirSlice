@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.abasing.airslice.presentation.ui.screens

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SyncProblem
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.abasing.airslice.domain.model.ActivityLogEntry
import com.abasing.airslice.domain.model.ActivityLogKind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.IntOffset
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.abasing.airslice.R
import com.abasing.airslice.data.DeviceAuditEvent
import com.abasing.airslice.data.KnownDevice
import com.abasing.airslice.data.HotspotHelper
import com.abasing.airslice.data.WatchResumeStore
import com.abasing.airslice.domain.model.ClientActivityType
import com.abasing.airslice.domain.model.ConnectedClient
import com.abasing.airslice.domain.model.ConnectionMode
import com.abasing.airslice.domain.model.ServerStatus
import com.abasing.airslice.presentation.state.HomeUiState
import com.abasing.airslice.presentation.state.HomeViewModel
import com.abasing.airslice.presentation.ui.theme.AppColors
import com.abasing.airslice.presentation.ui.theme.Haptics
import com.abasing.airslice.presentation.ui.theme.MotionPreferences
import com.abasing.airslice.presentation.ui.theme.LocalAppPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

fun String.toAsciiDigits(): String = buildString(length) {
    for (ch in this@toAsciiDigits) {
        when (ch) {
            in '٠'..'٩' -> append(('0'.code + (ch.code - '٠'.code)).toChar())
            in '۰'..'۹' -> append(('0'.code + (ch.code - '۰'.code)).toChar())
            else -> append(ch)
        }
    }
}

/** 1:33:05 / 17:33 style clock used by the Continue chip and log rows. */
internal fun formatWatchDuration(millis: Long): String {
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
 * Scanner-safe tile behind the QR bitmap: always near-white so the dark QR
 * modules keep maximum contrast for the guest's camera in either theme.
 */
private val QrTileColor = Color(0xFFF4F4F6)

/** One silhouette for the whole floating dock — status, power and settings. */
private val DockTileShape = RoundedCornerShape(18.dp)
private val DockTileHeight = 56.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onOpenSettings: () -> Unit = {},
    onOpenLiveCamera: () -> Unit = {},
    viewModel: HomeViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val hostView = LocalView.current
    var showInspectorSheet by remember { mutableStateOf(false) }
    var showFoldersSheet by remember { mutableStateOf(false) }
    var showQrDialog by remember { mutableStateOf(false) }
    var showPortEditor by remember { mutableStateOf(false) }
    var folderAccessDevice by remember { mutableStateOf<ConnectedClient?>(null) }
    var auditDevice by remember { mutableStateOf<KnownDevice?>(null) }
    var renameDeviceIp by remember { mutableStateOf<String?>(null) }

    val notificationReqText = stringResource(id = R.string.notification_permission_required)
    val storageReqText = stringResource(id = R.string.storage_permission_required)
    val connectWifiOrHotspotText = stringResource(id = R.string.connect_wifi_or_hotspot_prompt)
    val copiedToastFormat = stringResource(id = R.string.copied_toast_format)
    val serverUrlLabel = stringResource(id = R.string.server_url_label)
    val pairingPinLabel = stringResource(id = R.string.pairing_pin_label)
    val shareSubjectText = stringResource(id = R.string.share_subject)
    val shareTextFormat = stringResource(id = R.string.share_text_format)
    val shareChooserTitle = stringResource(id = R.string.share_chooser_title)
    val pinRegeneratedFormat = stringResource(id = R.string.pin_regenerated_format)

    val isServerRunning = uiState.serverStatus == ServerStatus.RUNNING || uiState.serverStatus == ServerStatus.RECONNECTING
    val isNetworkAvailable = uiState.networkState.isConnected && (uiState.networkState.selectedIpAddress != null)
    val scope = rememberCoroutineScope()
    val hostnameCopiedText = stringResource(id = R.string.hostname_copied)
    val portCopiedText = stringResource(id = R.string.port_copied)

    fun restartServer() {
        viewModel.stopServer(context)
        scope.launch {
            delay(700)
            viewModel.startServer(context)
        }
    }

    // Back gesture while the server is active: background the app instead of
    // interrupting with a modal — the foreground-service notification stays as
    // the single place to stop the server from outside.
    val serverStillRunningText = stringResource(id = R.string.server_still_running_toast)
    BackHandler(enabled = isServerRunning) {
        context.findActivity()?.moveTaskToBack(true)
        Toast.makeText(context, serverStillRunningText, Toast.LENGTH_SHORT).show()
    }

    // Auto-refresh network interfaces & connection mode state whenever returning from System Settings
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshNetworkState()
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            viewModel.startServer(context)
        } else {
            Toast.makeText(context, notificationReqText, Toast.LENGTH_LONG).show()
        }
    }

    fun onToggleServer() {
        Haptics.confirm(hostView)
        if (isServerRunning) {
            viewModel.stopServer(context)
        } else {
            if (!uiState.hasStorageAccess) {
                Toast.makeText(context, storageReqText, Toast.LENGTH_LONG).show()
                viewModel.requestStorageAccess(context)
                return
            }

            if (!isNetworkAvailable) {
                Toast.makeText(context, connectWifiOrHotspotText, Toast.LENGTH_LONG).show()
                HotspotHelper.openHotspotSettings(context)
                return
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val hasPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED

                if (hasPermission) {
                    viewModel.startServer(context)
                } else {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            } else {
                viewModel.startServer(context)
            }
        }
    }

    @Suppress("UsePropertyAccessSyntax")
    fun copyToClipboard(text: String, label: String = serverUrlLabel) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = ClipData.newPlainText(label, text)
        clipboard?.setPrimaryClip(clip)

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(context, String.format(copiedToastFormat, label), Toast.LENGTH_SHORT).show()
        }
        Haptics.confirm(hostView)
    }

    fun shareUrl(url: String) {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, shareSubjectText)
            putExtra(Intent.EXTRA_TEXT, String.format(shareTextFormat, url))
        }
        context.startActivity(Intent.createChooser(shareIntent, shareChooserTitle))
    }

    // 1-Tap Connection Request Approval Dialog
    val pendingReq = uiState.pendingClientRequest
    if (pendingReq != null) {
        AlertDialog(
            onDismissRequest = { viewModel.denyConnectionRequest(pendingReq.requestId) },
            icon = {
                Icon(
                    imageVector = Icons.Filled.Computer,
                    contentDescription = stringResource(id = R.string.connection_request_title),
                    modifier = Modifier.size(32.dp),
                    tint = AppColors.IosBlue
                )
            },
            title = {
                Text(
                    text = stringResource(id = R.string.connection_request_title),
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp
                )
            },
            text = {
                Text(
                    text = stringResource(
                        id = R.string.connection_request_message,
                        pendingReq.userAgentSummary,
                        pendingReq.clientIp
                    ),
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = { viewModel.denyConnectionRequest(pendingReq.requestId) },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = stringResource(id = R.string.deny),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }

                    Button(
                        onClick = { viewModel.approveConnectionRequest(pendingReq.requestId) },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = stringResource(id = R.string.approve_one_tap),
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }
            },
            dismissButton = {
                // "Ignore from this device": approve once and permanently skip
                // the prompt for this guest, so familiar devices never nag again.
                TextButton(
                    onClick = {
                        viewModel.trustConnectionDevice(
                            pendingReq.requestId,
                            pendingReq.clientIp
                        )
                    }
                ) {
                    Text(
                        text = stringResource(id = R.string.trust_this_device),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AppColors.TextSecondary
                    )
                }
            }
        )
    }

    // Incoming guest file approval: the host must explicitly accept before any
    // byte of a guest upload reaches phone storage.
    val pendingUpload = uiState.pendingUploadRequest
    if (pendingUpload != null) {
        AlertDialog(
            onDismissRequest = { viewModel.denyUploadRequest(pendingUpload.requestId) },
            icon = {
                Icon(
                    imageVector = Icons.Filled.Computer,
                    contentDescription = stringResource(id = R.string.incoming_file_title),
                    modifier = Modifier.size(32.dp),
                    tint = AppColors.IosAmber
                )
            },
            title = {
                Text(
                    text = stringResource(id = R.string.incoming_file_title),
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp
                )
            },
            text = {
                Text(
                    text = stringResource(
                        id = R.string.incoming_file_message,
                        pendingUpload.fileName,
                        pendingUpload.clientIp
                    ),
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = { viewModel.denyUploadRequest(pendingUpload.requestId) },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = stringResource(id = R.string.deny),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }

                    Button(
                        onClick = { viewModel.approveUploadRequest(pendingUpload.requestId) },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = stringResource(id = R.string.accept_file),
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }
            },
            dismissButton = {}
        )
    }

    // Connection Inspector bottom sheet (the dock's network pill)
    if (showInspectorSheet) {
        InspectorSheet(
            uiState = uiState,
            onDismiss = { showInspectorSheet = false },
            onCopyHostname = { copyToClipboard(it, hostnameCopiedText) },
            onOpenHotspotSettings = {
                showInspectorSheet = false
                HotspotHelper.openHotspotSettings(context)
            }
        )
    }

    // Scoped shared folders manager (the "+ Manage" chip)
    if (showFoldersSheet) {
        ScopedFoldersSheet(
            uiState = uiState,
            onDismiss = { showFoldersSheet = false },
            onToggleFolder = { viewModel.toggleSharedFolder(it) },
            onShareEverything = { viewModel.clearSharedFolders() },
            listSubfolders = { path -> viewModel.listSubfolders(path) }
        )
    }

    // Session activity log sheet removed: Recent Activity now lives inline
    // below the Connected devices card.

    // Tap-to-enlarge QR sheet
    if (showQrDialog) {
        QrEnlargeSheet(
            uiState = uiState,
            onDismiss = { showQrDialog = false }
        )
    }

    // Per-device folder access sheet (the "Folders • X/Y" pill)
    renameDeviceIp?.let { ip ->
        val currentAlias = uiState.deviceAliases[ip] ?: ""
        NameDialog(
            currentName = currentAlias,
            fallbackName = "",
            onSave = { newName ->
                viewModel.renameDevice(ip, newName)
                renameDeviceIp = null
            },
            onDismiss = { renameDeviceIp = null }
        )
    }

    auditDevice?.let { device ->
        DeviceAuditSheet(
            device = device,
            events = viewModel.auditFor(device.ipAddress),
            onDismiss = { auditDevice = null }
        )
    }

    folderAccessDevice?.let { device ->
        DeviceFolderAccessSheet(
            device = device,
            uiState = uiState,
            onDismiss = { folderAccessDevice = null },
            onApply = { folders ->
                viewModel.setDeviceFolderAccess(device.ipAddress.trim().removePrefix("::ffff:"), folders)
                folderAccessDevice = null
            }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                // Android 15/16 enforce edge-to-edge for apps targeting SDK
                // 35+ — every 2025/2026 flagship. Without this padding the
                // header logo sat underneath the status bar and the camera
                // cutout; the themed background stays full-bleed.
                .statusBarsPadding()
                .padding(horizontal = 16.dp)
        ) {

            // Top bar: logo tile + name. The server state lives in the dock's
            // power button and status dot — the header stays quiet.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = AppColors.IosBlue.copy(alpha = 0.15f)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_broadcast),
                        contentDescription = null,
                        modifier = Modifier
                            .padding(7.dp)
                            .size(16.dp),
                        tint = AppColors.AccentText
                    )
                }
                Text(
                    text = stringResource(id = R.string.app_name),
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp,
                    color = AppColors.TextPrimary
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 108.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {

                // Storage Access Permission Warning Banner (if missing)
                if (!uiState.hasStorageAccess) {
                    StoragePermissionBanner(
                        onRequestAccess = { viewModel.requestStorageAccess(context) }
                    )
                }

                // Storage health: grant reported but scan still empty
                if (isServerRunning && !uiState.storageScanHealthy) {
                    StorageHealthBanner(onRestart = { restartServer() })
                }

                // Server-off hint and the running share card swap places
                // animated — starting the server grows the share card open
                // instead of popping content in.
                AnimatedVisibility(
                    visible = !isServerRunning,
                    enter = fadeIn(tween(200)) + expandVertically(
                        animationSpec = tween(260, easing = FastOutSlowInEasing)
                    ),
                    exit = fadeOut(tween(150)) + shrinkVertically(animationSpec = tween(220))
                ) {
                    ServerOffHint()
                }

                AnimatedVisibility(
                    visible = isServerRunning,
                    enter = fadeIn(tween(220)) + expandVertically(
                        animationSpec = tween(320, easing = FastOutSlowInEasing)
                    ),
                    exit = fadeOut(tween(160)) + shrinkVertically(animationSpec = tween(220))
                ) {
                    CompactShareCard(
                        uiState = uiState,
                        isServerRunning = isServerRunning,
                        displayUrl = uiState.qrTargetUrl?.substringBefore("?")
                            ?: uiState.networkState.serverUrl
                            ?: "",
                        onQrTap = { showQrDialog = true },
                        onCopyUrl = { copyToClipboard(it, serverUrlLabel) },
                        onShareUrl = { shareUrl(it) },
                        onCopyPin = { copyToClipboard(it, pairingPinLabel) },
                        onRegeneratePin = {
                            // No toast: the refreshed PIN chip itself is the feedback,
                            // and the old toast could carry a stale/wrong number.
                            viewModel.regeneratePin()
                        },
                        onSetPrivate = { viewModel.setPrivateStream(it) },
                        onSetPinRequired = { viewModel.setPinRequired(it) },
                        onCopyPort = { copyToClipboard(it, portCopiedText) },
                        onEditPort = { showPortEditor = true }
                    )
                }

                // Quick action: watch another device (guest mode entry)
                FadeIn(delayMillis = 60) {
                    WatchDeviceCard(
                        onOpen = {
                            context.startActivity(Intent(context, GuestActivity::class.java))
                        }
                    )
                }

                // Live Camera: this phone becomes the camera source for the
                // AirSlice desktop app.
                FadeIn(delayMillis = 85) {
                    LiveCameraCard(onOpen = onOpenLiveCamera)
                }

                // Synced Continue chip from the last guest playback
                FadeIn(delayMillis = 110, visible = uiState.lastWatched != null) {
                    uiState.lastWatched?.let { last ->
                        ContinueWatchingChip(
                            entry = last,
                            onResume = {
                                val intent = Intent(context, GuestActivity::class.java).apply {
                                    putExtra(GuestActivity.EXTRA_CONNECT_HOST, last.host)
                                    putExtra(GuestActivity.EXTRA_RESUME_PATH, last.path)
                                    putExtra(GuestActivity.EXTRA_RESUME_POSITION_MS, last.positionMillis)
                                }
                                context.startActivity(intent)
                            },
                            onClear = { viewModel.clearWatchEntry(last) }
                        )
                    }
                }

                // Scoped shared folders chips + manage
                FadeIn(delayMillis = 160) {
                    SharedFoldersSection(
                        uiState = uiState,
                        onManage = { showFoldersSheet = true }
                    )
                }

                // Connected devices with per-device folder access
                FadeIn(delayMillis = 210) {
                    ConnectedDevicesSection(
                        uiState = uiState,
                        onOpenDeviceFolders = { folderAccessDevice = it },
                        onToggleSendPermission = { viewModel.toggleDeviceSendPermission(it) },
                        onRevokeSession = { viewModel.revokeClientSession(it) },
                        onBlockClient = { viewModel.blockClient(it) },
                        onUnblockClient = { viewModel.unblockClient(it) },
                        onRenameDevice = { renameDeviceIp = it }
                    )
                }

                // Past devices: remembered guests that are not currently
                // connected, with their audit log and block actions.
                if (uiState.pastDevices.isNotEmpty()) {
                    FadeIn(delayMillis = 240) {
                        PastDevicesSection(
                            pastDevices = uiState.pastDevices,
                            onAudit = { auditDevice = it },
                            onBlock = { viewModel.blockClient(it) },
                            onForget = { viewModel.forgetDevice(it) }
                        )
                    }
                }

                // Recent activity feed with a Clear action (hidden when empty)
                FadeIn(delayMillis = 260) {
                    RecentActivitySection(
                        activityLog = uiState.activityLog,
                        onClear = { viewModel.clearActivityLog() }
                    )
                }
            }
        }

        // Floating dock: connection pill, the server power button in the
        // middle, settings on the right. Start/stop lives where a thumb rests.
        FloatingDock(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                // Clear the gesture bar / 3-button nav on enforced
                // edge-to-edge devices instead of floating behind it.
                .navigationBarsPadding()
                .padding(bottom = 18.dp),
            mode = uiState.networkState.connectionMode,
            isServerRunning = isServerRunning,
            isReconnecting = uiState.serverStatus == ServerStatus.RECONNECTING,
            onToggleServer = { onToggleServer() },
            onOpenInspector = { showInspectorSheet = true },
            onOpenSettings = onOpenSettings
        )
    }

    // Port editor dialog (default stays 8080)
    if (showPortEditor) {
        PortEditDialog(
            currentPort = uiState.activeServerPort ?: uiState.configuredServerPort,
            onConfirm = { port ->
                viewModel.setServerPort(port)
                showPortEditor = false
            },
            onDismiss = { showPortEditor = false }
        )
    }
}

/** Full-width guest-mode entry card from the prototype. */
@Composable
private fun WatchDeviceCard(onOpen: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = AppColors.Surface1,
        border = BorderStroke(0.5.dp, AppColors.Hairline),
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = AppColors.Surface2
            ) {
                Icon(
                    imageVector = Icons.Filled.Computer,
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
                    text = stringResource(id = R.string.guest_mode_title),
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(id = R.string.guest_mode_hint),
                    fontSize = 12.5.sp,
                    color = AppColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = AppColors.TextTertiary
            )
        }
    }
}

/** Live Camera entry: stream this phone's camera to the AirSlice desktop app. */
@Composable
private fun LiveCameraCard(onOpen: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = AppColors.Surface1,
        border = BorderStroke(0.5.dp, AppColors.Hairline),
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = AppColors.TintGreen
            ) {
                Icon(
                    imageVector = Icons.Filled.PhotoCamera,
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
                    text = stringResource(id = R.string.live_camera_card_title),
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(id = R.string.live_camera_card_summary),
                    fontSize = 12.5.sp,
                    color = AppColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = AppColors.TextTertiary
            )
        }
    }
}

/** "Continue • title (17:33) — Resume" chip synced with the guest player. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ContinueWatchingChip(
    entry: WatchResumeStore.Entry,
    onResume: () -> Unit,
    onClear: () -> Unit
) {
    // Swipe left OR right to clear the resume card for good — until then it
    // persists by design. The red swipe backdrop spells "discard", the chip
    // itself stays the calm tap-to-resume surface.
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.StartToEnd ||
                value == SwipeToDismissBoxValue.EndToStart
            ) {
                onClear()
                true
            } else {
                false
            }
        }
    )
    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = true,
        enableDismissFromEndToStart = true,
        backgroundContent = {
            // Fill the FULL box, not just the width: a wrapping-height backdrop
            // rendered as a short red strip peeking over the top of the card
            // while sliding. Same shape as the front surface so the red reads
            // as the card's own discard state.
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = AppColors.TintRed,
                modifier = Modifier.fillMaxSize()
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = null,
                        modifier = Modifier
                            .padding(start = 18.dp)
                            .size(16.dp),
                        tint = AppColors.IosRed
                    )
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = null,
                        modifier = Modifier
                            .padding(end = 18.dp)
                            .size(16.dp),
                        tint = AppColors.IosRed
                    )
                }
            }
        }
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = AppColors.Surface1,
            border = BorderStroke(0.5.dp, AppColors.Hairline),
            onClick = onResume,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = AppColors.IosBlue.copy(alpha = 0.15f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier
                            .padding(4.dp)
                            .size(14.dp),
                        tint = AppColors.AccentText
                    )
                }
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = stringResource(id = R.string.continue_label),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AppColors.AccentText,
                        maxLines = 1
                    )
                    Text(
                        text = "•",
                        fontSize = 12.5.sp,
                        color = AppColors.TextTertiary
                    )
                    Text(
                        text = entry.name.substringBeforeLast('.'),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = AppColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Text(
                        text = "(${formatWatchDuration(entry.positionMillis).toAsciiDigits()})",
                        fontSize = 12.5.sp,
                        fontFamily = FontFamily.Monospace,
                        color = AppColors.TextSecondary,
                        maxLines = 1
                    )
                }
                Text(
                    text = stringResource(id = R.string.resume),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.TextSecondary
                )
            }
        }
    }
}

/** Compact share card: QR, endpoint, actions, visibility, port + PIN. */
@Composable
private fun CompactShareCard(
    uiState: HomeUiState,
    isServerRunning: Boolean,
    displayUrl: String,
    onQrTap: () -> Unit,
    onCopyUrl: (String) -> Unit,
    onShareUrl: (String) -> Unit,
    onCopyPin: (String) -> Unit,
    onRegeneratePin: () -> Unit,
    onSetPrivate: (Boolean) -> Unit,
    onSetPinRequired: (Boolean) -> Unit,
    onCopyPort: (String) -> Unit,
    onEditPort: () -> Unit
) {
    val endpoint = displayUrl.substringAfter("://").ifBlank { displayUrl }
    val isReconnecting = uiState.serverStatus == ServerStatus.RECONNECTING

    // The live/offline dim used to snap between 0.7 and 1.0 in a single
    // frame; easing it reads as the card waking up with the server.
    val cardAlpha by animateFloatAsState(
        targetValue = if (isServerRunning) 1f else 0.7f,
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        label = "shareCardAlpha"
    )

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = AppColors.Surface1,
        border = BorderStroke(0.5.dp, AppColors.Hairline),
        modifier = Modifier
            .fillMaxWidth()
            .alpha(cardAlpha)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 116dp scanner-safe tile, tap to enlarge. The tile stays
                // light in BOTH themes so the dark QR modules keep their
                // contrast for the guest's camera — that is why it ignores
                // the dark palette.
                val qrLive = uiState.qrCodeImage != null
                val liveGlow by animateFloatAsState(
                    targetValue = if (qrLive) 1f else 0f,
                    animationSpec = tween(durationMillis = 460, easing = FastOutSlowInEasing),
                    label = "qrLiveGlow"
                )
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = QrTileColor,
                    onClick = onQrTap,
                    enabled = qrLive,
                    modifier = Modifier.size(116.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        // Null-safe on purpose: stopping the server clears
                        // qrCodeImage while this tile is STILL composing its
                        // exit frames — a bare !! here crashed the app on
                        // every stop. AnimatedContent captures the bitmap
                        // value itself, so its exit frames stay safe too.
                        val qrImage = uiState.qrCodeImage
                        // Soft blue halo that blooms behind the QR the moment
                        // the server comes alive, and recedes when it stops.
                        if (liveGlow > 0.01f) {
                            Box(
                                modifier = Modifier
                                    .size(112.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(
                                        Brush.radialGradient(
                                            colors = listOf(
                                                AppColors.IosBlue.copy(alpha = 0.30f * liveGlow),
                                                Color.Transparent
                                            ),
                                            radius = 220f
                                        )
                                    )
                            )
                        }
                        // The QR materializes with a springy scale+fade and
                        // dissolves back to the idle Wi-Fi glyph on stop —
                        // replacing the abrupt content swap.
                        AnimatedContent(
                            targetState = qrImage,
                            transitionSpec = {
                                if (targetState != null) {
                                    (
                                        fadeIn(tween(durationMillis = 240, delayMillis = 50)) +
                                            scaleIn(
                                                initialScale = 0.72f,
                                                animationSpec = spring(
                                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                                    stiffness = Spring.StiffnessMediumLow
                                                )
                                            )
                                        ).togetherWith(fadeOut(tween(durationMillis = 120)))
                                } else {
                                    (
                                        fadeIn(tween(durationMillis = 60, delayMillis = 90)) +
                                            scaleIn(
                                                initialScale = 0.9f,
                                                animationSpec = tween(durationMillis = 170, easing = FastOutSlowInEasing)
                                            )
                                        ).togetherWith(
                                            fadeOut(tween(durationMillis = 170)) +
                                                scaleOut(
                                                    targetScale = 0.84f,
                                                    animationSpec = tween(durationMillis = 170, easing = FastOutSlowInEasing)
                                                )
                                        )
                                }
                            },
                            label = "qrTileSwap"
                        ) { qr ->
                            if (qr != null) {
                                Image(
                                    bitmap = qr,
                                    contentDescription = stringResource(id = R.string.server_url_label),
                                    filterQuality = FilterQuality.High,
                                    modifier = Modifier
                                        .padding(10.dp)
                                        .fillMaxSize()
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.Wifi,
                                    contentDescription = null,
                                    modifier = Modifier.size(28.dp),
                                    tint = AppColors.TextPrimary
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color.Black.copy(alpha = 0.75f),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.OpenInFull,
                                contentDescription = null,
                                modifier = Modifier
                                    .padding(3.dp)
                                    .size(12.dp),
                                tint = Color.White
                            )
                        }
                    }
                }

                // Right: endpoint, copy/share, visibility segmented pill
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(id = R.string.local_browser_address),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = AppColors.TextSecondary
                        )
                        // Tap the address itself to copy it — no ripple, the
                        // clipboard toast from the copy handler is the feedback.
                        Text(
                            text = endpoint.ifBlank { "—" }.toAsciiDigits(),
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = FontFamily.Monospace,
                            color = AppColors.AccentText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .basicMarquee()
                                .pointerInput(Unit) {
                                    detectTapGestures {
                                        if (displayUrl.isNotBlank()) onCopyUrl(displayUrl)
                                    }
                                }
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = AppColors.Surface2,
                            border = BorderStroke(0.5.dp, AppColors.Hairline),
                            onClick = { onCopyUrl(displayUrl) },
                            enabled = displayUrl.isNotBlank(),
                            modifier = Modifier.weight(1f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ContentCopy,
                                    contentDescription = null,
                                    modifier = Modifier.size(13.dp),
                                    tint = AppColors.TextPrimary
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(id = R.string.copy),
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AppColors.TextPrimary
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = AppColors.Surface2,
                            border = BorderStroke(0.5.dp, AppColors.Hairline),
                            onClick = { onShareUrl(displayUrl) },
                            enabled = displayUrl.isNotBlank(),
                            modifier = Modifier.weight(1f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Share,
                                    contentDescription = null,
                                    modifier = Modifier.size(13.dp),
                                    tint = AppColors.TextPrimary
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(id = R.string.share),
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AppColors.TextPrimary
                                )
                            }
                        }
                    }

                    // Public vs Private — a two-position slider. Drag the
                    // thumb across or tap a half; deliberately ripple-free,
                    // selection follows the thumb instead of a white flash.
                    VisibilitySlider(
                        privateSelected = uiState.privateStream,
                        onSelect = onSetPrivate
                    )
                }
            }

            // Port | PIN | discovery — one grouped background (the same
            // grouped-rows pattern as the web guest UI). The PIN segment
            // carries its own lock toggle, so pinless pairing is one tap
            // away from home, and the value itself tap-copies / regenerates.
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = AppColors.Surface2,
                border = BorderStroke(0.5.dp, AppColors.Hairline)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Port segment: tap copies the port, the pencil opens
                    // the editor. The default stays 8080.
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .weight(1f)
                            .pointerInput(Unit) {
                                detectTapGestures {
                                    onCopyPort(
                                        (uiState.activeServerPort ?: uiState.configuredServerPort).toString()
                                    )
                                }
                            }
                            .padding(horizontal = 9.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = stringResource(id = R.string.port_tile),
                                fontSize = 10.5.sp,
                                color = AppColors.TextSecondary
                            )
                            Text(
                                text = (uiState.activeServerPort?.toString()
                                    ?: uiState.configuredServerPort.toString()).toAsciiDigits(),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = FontFamily.Monospace,
                                color = AppColors.AccentPurple
                            )
                        }
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = stringResource(id = R.string.port_edit_title),
                            modifier = Modifier
                                .pointerInput(Unit) { detectTapGestures { onEditPort() } }
                                .padding(4.dp)
                                .size(12.dp),
                            tint = AppColors.AccentPurple
                        )
                    }

                    SegmentDivider()

                    // PIN segment: the lock flips pinless ↔ PIN-gated, the
                    // value tap-copies, the refresh rolls a new PIN while the
                    // server is live.
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .weight(1f)
                            .pointerInput(Unit) {
                                detectTapGestures {
                                    if (isServerRunning && uiState.isPinRequired && uiState.pinCode.isNotEmpty()) {
                                        onCopyPin(uiState.pinCode)
                                    }
                                }
                            }
                            .padding(horizontal = 9.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = stringResource(id = R.string.pin_tile),
                                fontSize = 10.5.sp,
                                color = AppColors.TextSecondary
                            )
                            Text(
                                text = if (uiState.isPinRequired && uiState.pinCode.isNotEmpty()) {
                                    ("\u202D" + uiState.pinCode.toAsciiDigits() + "\u202C")
                                } else {
                                    stringResource(id = R.string.pin_state_off)
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = FontFamily.Monospace,
                                color = if (uiState.isPinRequired) AppColors.AccentText else AppColors.TextTertiary
                            )
                        }
                        Icon(
                            imageVector = if (uiState.isPinRequired) Icons.Filled.Lock else Icons.Filled.LockOpen,
                            contentDescription = stringResource(
                                id = if (uiState.isPinRequired) R.string.pin_toggle_on_desc
                                else R.string.pin_toggle_off_desc
                            ),
                            modifier = Modifier
                                .pointerInput(Unit) { detectTapGestures { onSetPinRequired(!uiState.isPinRequired) } }
                                .padding(4.dp)
                                .size(13.dp),
                            tint = if (uiState.isPinRequired) AppColors.IosGreen else AppColors.TextTertiary
                        )
                        if (isServerRunning && uiState.isPinRequired && uiState.pinCode.isNotEmpty()) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = stringResource(id = R.string.regenerate_pin),
                                modifier = Modifier
                                    .pointerInput(Unit) { detectTapGestures { onRegeneratePin() } }
                                    .padding(4.dp)
                                    .size(13.dp),
                                tint = AppColors.TextTertiary
                            )
                        }
                    }

                    SegmentDivider()

                    // Discovery segment: state-aware — an offline server must
                    // not claim to be discoverable, it is simply offline.
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 9.dp)
                    ) {
                        val visibilityState = when {
                            !isServerRunning && !isReconnecting -> Triple(
                                stringResource(id = R.string.offline_short),
                                AppColors.IosRed,
                                AppColors.TintRed
                            )
                            uiState.privateStream -> Triple(
                                stringResource(id = R.string.visibility_unlisted),
                                AppColors.IosAmber,
                                AppColors.TintAmber
                            )
                            else -> Triple(
                                stringResource(id = R.string.visibility_discoverable),
                                AppColors.IosGreen,
                                AppColors.TintGreen
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(visibilityState.second)
                        )
                        Text(
                            text = visibilityState.first,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = visibilityState.second,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * Public/Private selector: a two-position track with a sliding thumb.
 * Drag across the track to sweep between Public and Private, or tap a half.
 * Deliberately ripple-free — selection follows the thumb, so neither hover
 * nor tap paints any white flash over the labels.
 */
@Composable
private fun VisibilitySlider(
    privateSelected: Boolean,
    onSelect: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(34.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(AppColors.Surface3)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    onSelect(offset.x > size.width / 2f)
                }
            }
            .pointerInput(Unit) {
                var dragged = 0f
                detectHorizontalDragGestures(
                    onDragStart = { dragged = 0f },
                    onHorizontalDrag = { change, amount ->
                        dragged += amount
                        change.consume()
                    },
                    onDragEnd = {
                        when {
                            dragged > 40f -> onSelect(true)
                            dragged < -40f -> onSelect(false)
                        }
                    }
                )
            }
    ) {
        val thumbShift by animateFloatAsState(
            targetValue = if (privateSelected) 1f else 0f,
            animationSpec = spring(
                dampingRatio = 0.9f,
                stiffness = Spring.StiffnessMediumLow
            ),
            label = "visibilityThumb"
        )
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(0.5f)
                .graphicsLayer { translationX = thumbShift * size.width }
                .clip(RoundedCornerShape(11.dp))
                .background(AppColors.Surface1)
                .border(0.5.dp, AppColors.Hairline, RoundedCornerShape(11.dp))
        )
        Row(modifier = Modifier.fillMaxSize()) {
            VisibilityLabel(
                label = stringResource(id = R.string.visibility_public),
                selected = !privateSelected,
                modifier = Modifier.weight(1f)
            )
            VisibilityLabel(
                label = stringResource(id = R.string.visibility_private),
                selected = privateSelected,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/** Label inside a [VisibilitySlider] half; never interactive on its own. */
@Composable
private fun VisibilityLabel(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxHeight(), contentAlignment = Alignment.Center) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) AppColors.TextPrimary else AppColors.TextSecondary,
            maxLines = 1
        )
    }
}

/** Hairline separator between the grouped port / PIN / discovery segments. */
@Composable
private fun SegmentDivider() {
    Box(
        modifier = Modifier
            .width(0.5.dp)
            .fillMaxHeight()
            .background(AppColors.Hairline)
    )
}

/** Scoped shared folders chips + "+ Manage" pill. */
@Composable
private fun SharedFoldersSection(
    uiState: HomeUiState,
    onManage: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(id = R.string.shared_folders_title),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = AppColors.TextPrimary
            )
            Surface(
                shape = RoundedCornerShape(50),
                color = AppColors.IosBlue.copy(alpha = 0.15f),
                onClick = onManage
            ) {
                Text(
                    text = stringResource(id = R.string.manage_folders),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.AccentText,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        if (uiState.sharedFolders.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = AppColors.Surface1,
                border = BorderStroke(0.5.dp, AppColors.Hairline),
                onClick = onManage,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(id = R.string.no_folders_shared),
                        fontSize = 12.5.sp,
                        color = AppColors.TextSecondary
                    )
                    Text(
                        text = stringResource(id = R.string.add_folder),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AppColors.AccentText
                    )
                }
            }
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Rotating accent washes so the folder chips carry color in
                // both themes instead of uniform grey.
                val folderAccents = listOf(
                    Triple(AppColors.TintBlue, AppColors.IosBlue, Icons.Filled.Folder),
                    Triple(AppColors.TintGreen, AppColors.IosGreen, Icons.Filled.Folder),
                    Triple(AppColors.TintPurple, AppColors.AccentPurple, Icons.Filled.Folder),
                    Triple(AppColors.TintTeal, AppColors.AccentTeal, Icons.Filled.Folder),
                    Triple(AppColors.TintAmber, AppColors.IosAmber, Icons.Filled.Folder)
                )
                uiState.sharedFolders.sorted().forEachIndexed { index, folderPath ->
                    val accent = folderAccents[index % folderAccents.size]
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = accent.first,
                        onClick = onManage
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Icon(
                                imageVector = accent.third,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = accent.second
                            )
                            Text(
                                text = File(folderPath).name,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = accent.second,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Connected devices with per-device folder access pills, send toggles and block. */
@Composable
private fun ConnectedDevicesSection(
    uiState: HomeUiState,
    onOpenDeviceFolders: (ConnectedClient) -> Unit,
    onToggleSendPermission: (String) -> Unit,
    onRevokeSession: (String) -> Unit,
    onBlockClient: (String) -> Unit,
    onUnblockClient: (String) -> Unit,
    onRenameDevice: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(
                    id = R.string.connected_devices_title,
                    uiState.connectedClients.size.toString().toAsciiDigits()
                ),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = AppColors.TextPrimary
            )
            Text(
                text = stringResource(id = R.string.per_device_access),
                fontSize = 11.5.sp,
                color = AppColors.TextSecondary
            )
        }

        Surface(
            shape = RoundedCornerShape(20.dp),
            color = AppColors.Surface1,
            border = BorderStroke(0.5.dp, AppColors.Hairline),
            modifier = Modifier.fillMaxWidth()
        ) {
            if (uiState.connectedClients.isEmpty()) {
                Text(
                    text = stringResource(id = R.string.no_devices_connected),
                    fontSize = 13.sp,
                    color = AppColors.TextSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp)
                )
            } else {
                Column {
                    uiState.connectedClients.forEachIndexed { index, client ->
                        DeviceRow(
                            client = client,
                            uiState = uiState,
                            isBlocked = client.ipAddress.trim().removePrefix("::ffff:") in uiState.blockedClientIps,
                            onOpenFolders = { onOpenDeviceFolders(client) },
                            onToggleSend = {
                                onToggleSendPermission(client.ipAddress.trim().removePrefix("::ffff:"))
                            },
                            onRevoke = { onRevokeSession(client.sessionId) },
                            onBlock = { onBlockClient(client.ipAddress.trim().removePrefix("::ffff:")) },
                            onUnblock = { onUnblockClient(client.ipAddress.trim().removePrefix("::ffff:")) },
                            onRename = { onRenameDevice(client.ipAddress.trim().removePrefix("::ffff:")) }
                        )
                        if (index < uiState.connectedClients.lastIndex) {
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
    }
}

@Composable
private fun DeviceRow(
    client: ConnectedClient,
    uiState: HomeUiState,
    isBlocked: Boolean,
    onOpenFolders: () -> Unit,
    onToggleSend: () -> Unit,
    onRevoke: () -> Unit,
    onBlock: () -> Unit,
    onUnblock: () -> Unit,
    onRename: () -> Unit
) {
    val (activityType, targetFileName) = client.currentActivity

    val defaultVideoName = stringResource(id = R.string.default_video_name)
    val defaultFileName = stringResource(id = R.string.default_file_name)
    val defaultMediaName = stringResource(id = R.string.default_media_name)
    val defaultStorageName = stringResource(id = R.string.default_storage_name)

    val (activityText, activityColor) = when (activityType) {
        ClientActivityType.STREAMING_VIDEO -> Pair(
            stringResource(id = R.string.client_activity_streaming, targetFileName ?: defaultVideoName),
            AppColors.IosGreen
        )
        ClientActivityType.DOWNLOADING -> Pair(
            stringResource(id = R.string.client_activity_downloading, targetFileName ?: defaultFileName),
            AppColors.AccentText
        )
        ClientActivityType.UPLOADING -> Pair(
            stringResource(id = R.string.client_activity_uploading, targetFileName ?: defaultFileName),
            AppColors.IosAmber
        )
        ClientActivityType.VIEWING_MEDIA -> Pair(
            stringResource(id = R.string.client_activity_viewing, targetFileName ?: defaultMediaName),
            AppColors.AccentText
        )
        ClientActivityType.BROWSING -> Pair(
            stringResource(id = R.string.client_activity_browsing, targetFileName ?: defaultStorageName),
            AppColors.TextSecondary
        )
        ClientActivityType.IDLE -> Pair(
            stringResource(id = R.string.client_activity_idle),
            AppColors.IosGreen
        )
    }

    val maySendFiles = client.ipAddress.trim().removePrefix("::ffff:") in uiState.allowedSenderIps

    // Per-device folder summary: candidates = the host's current share scope
    val candidates: List<String> = if (uiState.sharedFolders.isNotEmpty()) {
        uiState.sharedFolders.sorted()
    } else {
        uiState.topLevelFolders
    }
    val allowedSet: Set<String> = uiState.deviceFolderMap[
        client.ipAddress.trim().removePrefix("::ffff:")
    ] ?: candidates.toSet()
    val allowedCount = allowedSet.count { it in candidates }
    val folderSummary = if (candidates.isEmpty()) {
        stringResource(id = R.string.folders_count_zero)
    } else {
        stringResource(
            id = R.string.folders_count_format,
            allowedCount.toString().toAsciiDigits(),
            candidates.size.toString().toAsciiDigits()
        )
    }

    // Compact deterministic card: header (icon + name + IP + Disconnect),
    // status strip (Online + Folders + Send pills), then the live activity.
    // Nothing here shares a weighted Row with the pills, so a long device
    // name can never squeeze the chip row into wrapping and blowing the
    // card height up (the 1.3.9 layout bug).
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Device icon chip: alternate blue/green/purple tints per row so
            // the device list carries color instead of uniform grey.
            val deviceAccents = listOf(
                Pair(AppColors.TintBlue, AppColors.IosBlue),
                Pair(AppColors.TintGreen, AppColors.IosGreen),
                Pair(AppColors.TintPurple, AppColors.AccentPurple)
            )
            val deviceAccent = deviceAccents[
                (client.deviceAndBrowser.length + client.ipAddress.length) % deviceAccents.size
            ]
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = deviceAccent.first
            ) {
                Icon(
                    imageVector = Icons.Filled.Computer,
                    contentDescription = null,
                    modifier = Modifier
                        .padding(9.dp)
                        .size(16.dp),
                    tint = deviceAccent.second
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                // Friendly stable alias (fruit) with a long-press rename; the
                // browser/OS summary stays as the technical detail line.
                val deviceAlias = uiState.deviceAliases[client.ipAddress.trim().removePrefix("::ffff:")]
                Text(
                    text = deviceAlias ?: client.deviceAndBrowser,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.combinedClickable(
                        onClick = {},
                        onLongClick = onRename
                    )
                )
                Text(
                    text = if (deviceAlias != null) {
                        "${client.deviceAndBrowser} • ${client.ipAddress.toAsciiDigits()}"
                    } else {
                        client.ipAddress.toAsciiDigits()
                    },
                    fontSize = 11.5.sp,
                    fontFamily = FontFamily.Monospace,
                    color = AppColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Block / Unblock — blacklisting revokes the live session AND
            // refuses the address at the server gate from now on.
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (isBlocked) AppColors.TintGreen else AppColors.TintRed,
                onClick = if (isBlocked) onUnblock else onBlock
            ) {
                Text(
                    text = stringResource(
                        id = if (isBlocked) R.string.unblock_action else R.string.block_action
                    ),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isBlocked) AppColors.IosGreen else AppColors.IosRed,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = AppColors.IosRed.copy(alpha = 0.14f),
                onClick = onRevoke
            ) {
                Text(
                    text = stringResource(id = R.string.disconnect),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.IosRed,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                PulsingStatusDot(color = AppColors.IosGreen, pulse = false)
                Text(
                    text = stringResource(id = R.string.online),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = AppColors.IosGreen
                )
            }

            Surface(
                shape = RoundedCornerShape(6.dp),
                color = AppColors.IosBlue.copy(alpha = 0.15f),
                onClick = onOpenFolders
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Folder,
                        contentDescription = null,
                        modifier = Modifier.size(12.dp),
                        tint = AppColors.AccentText
                    )
                    Text(
                        text = stringResource(id = R.string.folders_pill_format, folderSummary),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AppColors.AccentText,
                        maxLines = 1
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(6.dp),
                color = AppColors.Surface2,
                onClick = onToggleSend
            ) {
                Text(
                    text = stringResource(
                        id = if (maySendFiles) R.string.send_files_allowed else R.string.send_files_view_only
                    ),
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = AppColors.TextSecondary,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                )
            }
        }

        Text(
            text = activityText,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = activityColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Floating dock: connection pill, server power in the middle, settings. */
@Composable
private fun FloatingDock(
    modifier: Modifier = Modifier,
    mode: ConnectionMode,
    isServerRunning: Boolean,
    isReconnecting: Boolean,
    onToggleServer: () -> Unit,
    onOpenInspector: () -> Unit,
    onOpenSettings: () -> Unit
) {
    // Three SIBLING controls, one silhouette: equal width, equal height,
    // equal corner radius, equal spacing. No shared pill container — the row
    // reads as a symmetric control strip where every member belongs to the
    // same family instead of one crowded capsule.
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Network + server status — tap opens the inspector sheet.
        Surface(
            shape = DockTileShape,
            color = AppColors.Surface2,
            border = BorderStroke(0.5.dp, AppColors.HairlineStrong),
            onClick = onOpenInspector,
            modifier = Modifier
                .weight(1f)
                .height(DockTileHeight)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PulsingStatusDot(
                    color = when {
                        isReconnecting -> AppColors.IosAmber
                        isServerRunning -> AppColors.IosGreen
                        else -> AppColors.TextTertiary
                    },
                    pulse = isServerRunning
                )
                Text(
                    text = when (mode) {
                        ConnectionMode.HOTSPOT_DIRECT -> stringResource(id = R.string.hotspot_turbo_short)
                        ConnectionMode.USB_TETHERING -> stringResource(id = R.string.usb_tethering_short)
                        ConnectionMode.WIFI_ROUTER -> stringResource(id = R.string.wifi_router_short)
                        ConnectionMode.DISCONNECTED -> stringResource(id = R.string.offline_short)
                    },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowUp,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = AppColors.TextSecondary
                )
            }
        }

        // Start/Stop — the hero action. SAME silhouette as its siblings, but
        // filled with the power gradient so the server state is the loudest
        // thing on the dock. Presses bounce: the tile scales down on touch
        // and springs back on release.
        val startInteraction = remember { MutableInteractionSource() }
        val startPressed by startInteraction.collectIsPressedAsState()
        val startScale by animateFloatAsState(
            targetValue = if (startPressed) 0.94f else 1f,
            animationSpec = if (MotionPreferences.animationsEnabled) {
                spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            } else {
                snap()
            },
            label = "startTileScale"
        )
        val powerGradient = if (isServerRunning) {
            LocalAppPalette.current.powerOnGradient
        } else {
            LocalAppPalette.current.powerOffGradient
        }
        Surface(
            shape = DockTileShape,
            color = Color.Transparent,
            onClick = onToggleServer,
            interactionSource = startInteraction,
            modifier = Modifier
                .weight(1f)
                .height(DockTileHeight)
                .graphicsLayer { scaleX = startScale; scaleY = startScale }
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.linearGradient(powerGradient))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Icon(
                        imageVector = if (isServerRunning) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp),
                        tint = Color.White
                    )
                    Text(
                        text = stringResource(
                            id = if (isServerRunning) R.string.dock_stop else R.string.dock_start
                        ),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
        }

        // Settings — icon tile with the same silhouette as the other two.
        Surface(
            shape = DockTileShape,
            color = AppColors.Surface2,
            border = BorderStroke(0.5.dp, AppColors.HairlineStrong),
            onClick = onOpenSettings,
            modifier = Modifier
                .weight(1f)
                .height(DockTileHeight)
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Icon(
                    imageVector = Icons.Filled.Settings,
                    contentDescription = stringResource(id = R.string.settings_title),
                    modifier = Modifier.size(21.dp),
                    tint = AppColors.TextPrimary
                )
            }
        }
    }
}

/**
 * One-line hint while the server is off. The dock's Start pill — not a
 * whole hero card — is what starts the server.
 */
@Composable
private fun ServerOffHint() {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = AppColors.Surface1,
        border = BorderStroke(0.5.dp, AppColors.Hairline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Wifi,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = AppColors.TextTertiary
            )
            Text(
                text = stringResource(id = R.string.server_off_hint),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = AppColors.TextSecondary,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/**
 * Gentle staggered entrance for the home sections: each card fades in and
 * drifts up a few pixels a beat after the previous one — quiet motion, no
 * bouncing, the way system apps greet their content.
 */
@Composable
private fun FadeIn(
    delayMillis: Int = 0,
    visible: Boolean = true,
    content: @Composable () -> Unit
) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(delayMillis.toLong())
        shown = true
    }
    AnimatedVisibility(
        visible = shown && visible,
        enter = fadeIn(tween(280)) + slideInVertically(
            animationSpec = tween(280, easing = FastOutSlowInEasing),
            initialOffsetY = { it / 8 }
        ),
        exit = fadeOut(tween(120))
    ) {
        content()
    }
}

/** Inline port editor; the change applies live to a running server. */
@Composable
private fun PortEditDialog(
    currentPort: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember { mutableStateOf(currentPort.toString()) }
    val parsed = text.toIntOrNull()
    val valid = parsed != null && parsed in 1024..65535
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(id = R.string.port_edit_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(id = R.string.port_edit_hint),
                    fontSize = 12.5.sp,
                    color = AppColors.TextSecondary
                )
                androidx.compose.material3.OutlinedTextField(
                    value = text,
                    onValueChange = { value -> text = value.filter { it.isDigit() }.take(5) },
                    singleLine = true,
                    isError = !valid,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Number
                    )
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { parsed?.let(onConfirm) },
                enabled = valid
            ) {
                Text(text = stringResource(id = R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(id = R.string.cancel))
            }
        }
    )
}

/** Scoped shared folders manager sheet (the global host pool). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScopedFoldersSheet(
    uiState: HomeUiState,
    onDismiss: () -> Unit,
    onToggleFolder: (String) -> Unit,
    onShareEverything: () -> Unit,
    listSubfolders: suspend (String) -> List<String>
) {
    // Drill-down browsing with a real path STACK: tap a folder's chevron to
    // descend, the back row pops exactly ONE level (the old single nullable
    // var jumped straight back to the storage root, which read as "back goes
    // to the beginning"). Listings are cached per path so a level's rows stay
    // alive during the slide transition, and every push/pop plays a
    // directional slide — folders open smoothly instead of snapping in.
    val pathStack = remember { mutableStateListOf<String>() }
    val browsingPath: String? = pathStack.lastOrNull()
    val listings = remember { mutableStateMapOf<String, List<String>>() }
    LaunchedEffect(browsingPath) {
        val path = browsingPath ?: return@LaunchedEffect
        listings[path] = listSubfolders(path)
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(id = R.string.scoped_folders_title),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppColors.TextPrimary
                )
                Text(
                    text = stringResource(id = R.string.scoped_folders_subtitle),
                    fontSize = 12.5.sp,
                    color = AppColors.TextSecondary
                )
            }

            // Breadcrumb / back row while browsing inside a folder: pops one
            // level off the stack.
            if (browsingPath != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = AppColors.Surface2,
                    border = BorderStroke(0.5.dp, AppColors.Hairline),
                    onClick = { pathStack.removeAt(pathStack.lastIndex) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                            tint = AppColors.AccentText
                        )
                        Text(
                            text = stringResource(id = R.string.folder_up_one_level),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AppColors.AccentText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = File(browsingPath ?: "").name,
                            fontSize = 11.5.sp,
                            fontFamily = FontFamily.Monospace,
                            color = AppColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // One directional slide per level change — forward into a
            // subfolder, mirrored when climbing back up.
            AnimatedContent(
                targetState = browsingPath,
                transitionSpec = {
                    val forward = (targetState?.count { it == '/' } ?: 0) >
                        (initialState?.count { it == '/' } ?: 0)
                    val spec = tween<Float>(260, easing = FastOutSlowInEasing)
                    val offsetSpec = tween<IntOffset>(260, easing = FastOutSlowInEasing)
                    if (forward) {
                        (slideInHorizontally(offsetSpec) { it / 3 } + fadeIn(spec)) togetherWith
                            (slideOutHorizontally(offsetSpec) { -it / 3 } + fadeOut(tween(120)))
                    } else {
                        (slideInHorizontally(offsetSpec) { -it / 3 } + fadeIn(spec)) togetherWith
                            (slideOutHorizontally(offsetSpec) { it / 3 } + fadeOut(tween(120)))
                    }
                },
                label = "folderDrill"
            ) { level ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (level == null) {
                        if (uiState.topLevelFolders.isEmpty()) {
                            Text(
                                text = stringResource(id = R.string.shared_folders_none_found),
                                fontSize = 13.sp,
                                color = AppColors.TextSecondary,
                                modifier = Modifier.padding(vertical = 12.dp)
                            )
                        } else {
                            uiState.topLevelFolders.forEach { folderPath ->
                                FolderPickerRow(
                                    folderPath = folderPath,
                                    active = folderPath in uiState.sharedFolders,
                                    canDescend = true,
                                    onToggle = { onToggleFolder(folderPath) },
                                    onDescend = { pathStack.add(folderPath) }
                                )
                            }
                        }
                    } else {
                        val subs = listings[level]
                        if (subs == null) {
                            // Listing in flight — a quiet placeholder keeps the row height.
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(56.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "…",
                                    fontSize = 14.sp,
                                    color = AppColors.TextTertiary
                                )
                            }
                        } else if (subs.isEmpty()) {
                            Text(
                                text = stringResource(id = R.string.folder_no_subfolders),
                                fontSize = 13.sp,
                                color = AppColors.TextSecondary,
                                modifier = Modifier.padding(vertical = 12.dp)
                            )
                        } else {
                            subs.forEach { folderPath ->
                                FolderPickerRow(
                                    folderPath = folderPath,
                                    active = folderPath in uiState.sharedFolders,
                                    canDescend = true,
                                    onToggle = { onToggleFolder(folderPath) },
                                    onDescend = { pathStack.add(folderPath) }
                                )
                            }
                        }
                    }
                }
            }

            if (uiState.sharedFolders.isNotEmpty()) {
                TextButton(onClick = onShareEverything) {
                    Text(
                        text = stringResource(id = R.string.shared_folders_share_all),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AppColors.AccentText
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = AppColors.Surface2,
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = stringResource(id = R.string.close),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AppColors.TextPrimary
                    )
                }
            }
        }
    }
}

/** One folder row of the share picker: toggle switch + drill-down chevron. */
@Composable
private fun FolderPickerRow(
    folderPath: String,
    active: Boolean,
    canDescend: Boolean,
    onToggle: () -> Unit,
    onDescend: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = AppColors.Surface2,
        border = BorderStroke(0.5.dp, AppColors.Hairline),
        onClick = onToggle,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Filled.Folder,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = if (active) AppColors.AccentText else AppColors.TextTertiary
                )
                Text(
                    text = File(folderPath).name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            if (canDescend) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = AppColors.TintBlue,
                    onClick = onDescend
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = stringResource(id = R.string.folder_browse_subfolders),
                        modifier = Modifier
                            .padding(5.dp)
                            .size(14.dp),
                        tint = AppColors.AccentText
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            OledSwitch(checked = active, onCheckedChange = { onToggle() })
        }
    }
}

/** Per-connected-device folder access sheet from the redesign prototype. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DeviceFolderAccessSheet(
    device: ConnectedClient,
    uiState: HomeUiState,
    onDismiss: () -> Unit,
    onApply: (Set<String>) -> Unit
) {
    val deviceIp = device.ipAddress.trim().removePrefix("::ffff:")
    val candidates: List<String> = if (uiState.sharedFolders.isNotEmpty()) {
        uiState.sharedFolders.sorted()
    } else {
        uiState.topLevelFolders
    }
    var selection by remember(deviceIp, candidates) {
        mutableStateOf(
            (uiState.deviceFolderMap[deviceIp] ?: candidates.toSet()).filter { it in candidates }.toSet()
        )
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
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = stringResource(
                            id = R.string.device_folders_title_format,
                            device.deviceAndBrowser
                        ),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = AppColors.TextPrimary
                    )
                    Text(
                        text = stringResource(
                            id = R.string.device_folders_subtitle,
                            device.deviceAndBrowser,
                            deviceIp.toAsciiDigits()
                        ),
                        fontSize = 12.5.sp,
                        lineHeight = 16.sp,
                        color = AppColors.TextSecondary
                    )
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = AppColors.IosBlue.copy(alpha = 0.15f)
                ) {
                    Text(
                        text = stringResource(
                            id = R.string.folders_count_format,
                            selection.size.toString().toAsciiDigits(),
                            candidates.size.toString().toAsciiDigits()
                        ),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace,
                        color = AppColors.AccentText,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            if (candidates.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = AppColors.Surface2,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = stringResource(id = R.string.device_folders_empty),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AppColors.TextPrimary
                        )
                        Text(
                            text = stringResource(id = R.string.device_folders_empty_hint),
                            fontSize = 12.sp,
                            color = AppColors.TextSecondary
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    candidates.forEach { folderPath ->
                        val allowed = folderPath in selection
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = AppColors.Surface2,
                            border = BorderStroke(0.5.dp, AppColors.Hairline),
                            onClick = {
                                selection = if (allowed) selection - folderPath else selection + folderPath
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = File(folderPath).name,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = AppColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = stringResource(id = R.string.folder_item_subtitle),
                                        fontSize = 11.5.sp,
                                        color = AppColors.TextSecondary,
                                        maxLines = 1
                                    )
                                }
                                OledSwitch(
                                    checked = allowed,
                                    onCheckedChange = {
                                        selection = if (allowed) selection - folderPath else selection + folderPath
                                    }
                                )
                            }
                        }
                    }
                }
            }

            Button(
                onClick = { onApply(selection) },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AppColors.IosBlue),
                contentPadding = PaddingValues(vertical = 13.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
            ) {
                Text(
                    text = stringResource(id = R.string.apply),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
            }
        }
    }
}

/** Inline Recent Activity feed below the Connected devices card, with Clear. */
@Composable
private fun PastDevicesSection(
    pastDevices: List<KnownDevice>,
    onAudit: (KnownDevice) -> Unit,
    onBlock: (String) -> Unit,
    onForget: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(id = R.string.past_devices_title),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = AppColors.TextPrimary,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        Surface(
            shape = RoundedCornerShape(20.dp),
            color = AppColors.Surface1,
            border = BorderStroke(0.5.dp, AppColors.Hairline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                pastDevices.forEachIndexed { index, device ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = AppColors.Surface2
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Devices,
                                contentDescription = null,
                                modifier = Modifier
                                    .padding(9.dp)
                                    .size(16.dp),
                                tint = AppColors.TextSecondary
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = device.alias,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AppColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${device.deviceAndBrowser} • ${stringResource(id = R.string.past_device_seen_format, friendlyLastSeen(device.lastSeenMillis))}",
                                fontSize = 11.sp,
                                color = AppColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        TextButton(
                            onClick = { onAudit(device) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            colors = ButtonDefaults.textButtonColors(contentColor = AppColors.IosBlue)
                        ) {
                            Text(
                                text = stringResource(id = R.string.audit_log_action),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        TextButton(
                            onClick = { onBlock(device.ipAddress) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            colors = ButtonDefaults.textButtonColors(contentColor = AppColors.IosRed)
                        ) {
                            Text(
                                text = stringResource(id = R.string.block_action),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        TextButton(
                            onClick = { onForget(device.ipAddress) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            colors = ButtonDefaults.textButtonColors(contentColor = AppColors.TextTertiary)
                        ) {
                            Text(
                                text = stringResource(id = R.string.forget_action),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    if (index < pastDevices.lastIndex) {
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
}

/** Compact relative label for a past device's last contact. */
private fun friendlyLastSeen(millis: Long): String {
    if (millis <= 0L) return "-"
    val minutes = ((System.currentTimeMillis() - millis) / 60000L).coerceAtLeast(0L)
    return when {
        minutes < 1 -> "now"
        minutes < 60 -> "${minutes}m"
        minutes < 1440 -> "${minutes / 60}h"
        else -> "${minutes / 1440}d"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DeviceAuditSheet(
    device: KnownDevice,
    events: List<DeviceAuditEvent>,
    onDismiss: () -> Unit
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
                .padding(bottom = 30.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(id = R.string.audit_sheet_title),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppColors.TextPrimary
                )
                Text(
                    text = "${device.alias} • ${device.deviceAndBrowser}",
                    fontSize = 12.sp,
                    color = AppColors.TextSecondary
                )
            }

            if (events.isEmpty()) {
                Text(
                    text = stringResource(id = R.string.audit_empty),
                    fontSize = 13.sp,
                    color = AppColors.TextSecondary,
                    modifier = Modifier.padding(vertical = 18.dp)
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    events.forEach { event ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Kind dot, colored like the host's activity feed
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(auditKindColor(event.kind))
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text(
                                    text = event.detail,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = AppColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${auditKindLabel(event.kind)} • ${formatAuditTime(event.timestampMillis)}",
                                    fontSize = 11.sp,
                                    color = AppColors.TextSecondary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun auditKindColor(kind: String): Color = when (kind) {
    "CONNECTED" -> AppColors.IosGreen
    "DISCONNECTED" -> AppColors.TextTertiary
    "STREAMED" -> AppColors.IosGreen
    "DOWNLOADED" -> AppColors.AccentText
    "UPLOADED" -> AppColors.IosAmber
    "VIEWED" -> AppColors.AccentText
    else -> AppColors.TextSecondary
}

@Composable
private fun auditKindLabel(kind: String): String = when (kind) {
    "CONNECTED" -> stringResource(id = R.string.activity_connected)
    "DISCONNECTED" -> stringResource(id = R.string.activity_disconnected)
    "STREAMED" -> stringResource(id = R.string.audit_kind_streamed)
    "DOWNLOADED" -> stringResource(id = R.string.audit_kind_downloaded)
    "UPLOADED" -> stringResource(id = R.string.audit_kind_uploaded)
    "VIEWED" -> stringResource(id = R.string.audit_kind_viewed)
    else -> kind
}

private fun formatAuditTime(millis: Long): String {
    val cal = java.util.Calendar.getInstance()
    cal.timeInMillis = millis
    val now = java.util.Calendar.getInstance()
    val sameDay = cal.get(java.util.Calendar.YEAR) == now.get(java.util.Calendar.YEAR) &&
        cal.get(java.util.Calendar.DAY_OF_YEAR) == now.get(java.util.Calendar.DAY_OF_YEAR)
    return if (sameDay) {
        String.format(
            java.util.Locale.getDefault(),
            "%02d:%02d",
            cal.get(java.util.Calendar.HOUR_OF_DAY),
            cal.get(java.util.Calendar.MINUTE)
        )
    } else {
        String.format(
            java.util.Locale.getDefault(),
            "%1\$tm/%1\$te %1\$tk:%1\$tM",
            cal
        )
    }
}

@Composable
private fun RecentActivitySection(
    activityLog: List<ActivityLogEntry>,
    onClear: () -> Unit
) {
    if (activityLog.isEmpty()) return

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(id = R.string.recent_activity),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = AppColors.TextPrimary
            )
            // The Clear action only exists when there is something to clear.
            Surface(
                shape = RoundedCornerShape(50),
                color = AppColors.Surface1,
                border = BorderStroke(0.5.dp, AppColors.Hairline),
                onClick = onClear
            ) {
                Text(
                    text = stringResource(id = R.string.clear_activity),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.TextSecondary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(20.dp),
            color = AppColors.Surface1,
            border = BorderStroke(0.5.dp, AppColors.Hairline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                activityLog.take(MAX_VISIBLE_ACTIVITY_ROWS).forEachIndexed { index, entry ->
                    val (title, accent) = activityEntryLabel(entry)
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = AppColors.Surface1
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(accent)
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = title,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AppColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${entry.deviceAndBrowser} (${entry.clientIp.toAsciiDigits()})",
                                    fontSize = 11.5.sp,
                                    color = AppColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = formatRelativeTime(entry.timestampMillis),
                                fontSize = 11.5.sp,
                                fontFamily = FontFamily.Monospace,
                                color = AppColors.TextSecondary
                            )
                        }
                    }
                    if (index < minOf(activityLog.size, MAX_VISIBLE_ACTIVITY_ROWS) - 1) {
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
}

private const val MAX_VISIBLE_ACTIVITY_ROWS = 6

/** Localized title + accent color for one activity feed row. */
@Composable
private fun activityEntryLabel(entry: ActivityLogEntry): Pair<String, Color> {
    val name = entry.targetFileName ?: ""
    return when (entry.kind) {
        ActivityLogKind.CONNECTED ->
            Pair(stringResource(id = R.string.activity_connected), AppColors.IosGreen)
        ActivityLogKind.DISCONNECTED ->
            Pair(stringResource(id = R.string.activity_disconnected), AppColors.TextTertiary)
        ActivityLogKind.STREAMING_VIDEO ->
            Pair(
                stringResource(id = R.string.client_activity_streaming, name),
                AppColors.IosGreen
            )
        ActivityLogKind.DOWNLOADING ->
            Pair(
                stringResource(id = R.string.client_activity_downloading, name),
                AppColors.AccentText
            )
        ActivityLogKind.UPLOADING ->
            Pair(
                stringResource(id = R.string.client_activity_uploading, name),
                AppColors.IosAmber
            )
        ActivityLogKind.VIEWING_MEDIA ->
            Pair(
                stringResource(id = R.string.client_activity_viewing, name),
                AppColors.AccentText
            )
        ActivityLogKind.BROWSING ->
            Pair(
                stringResource(id = R.string.client_activity_browsing, name),
                AppColors.TextSecondary
            )
    }
}

private fun formatRelativeTime(timestampMillis: Long): String {
    val seconds = (System.currentTimeMillis() - timestampMillis) / 1000
    return when {
        seconds < 60 -> "now"
        seconds < 3600 -> "${seconds / 60}m"
        else -> "${seconds / 3600}h"
    }
}

/** Tap-to-enlarge QR sheet with endpoint + PIN. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QrEnlargeSheet(
    uiState: HomeUiState,
    onDismiss: () -> Unit
) {
    // The platform Dialog default (an abrupt fade) read as cheap. The sheet
    // now springs up from the share tile with a slight overshoot and plays
    // the mirror shrink+fade on the way out — including for outside taps and
    // the back gesture, which route through the same dismiss pipeline.
    val appearState = remember { MutableTransitionState(false).apply { targetState = true } }
    val scope = rememberCoroutineScope()

    fun dismissAnimated() {
        if (!appearState.targetState) return
        appearState.targetState = false
        scope.launch { delay(190); onDismiss() }
    }

    Dialog(onDismissRequest = { dismissAnimated() }) {
        AnimatedVisibility(
            visibleState = appearState,
            enter = scaleIn(
                initialScale = 0.82f,
                animationSpec = spring(
                    dampingRatio = 0.72f,
                    stiffness = Spring.StiffnessMediumLow
                )
            ) + fadeIn(tween(durationMillis = 200)),
            exit = scaleOut(
                targetScale = 0.86f,
                animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)
            ) + fadeOut(tween(durationMillis = 180))
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = AppColors.Surface1,
                border = BorderStroke(0.5.dp, AppColors.HairlineStrong)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = stringResource(id = R.string.qr_sheet_title),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = AppColors.TextPrimary
                    )

                    uiState.qrCodeImage?.let { qr ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = Color.White
                        ) {
                            Image(
                                bitmap = qr,
                                contentDescription = stringResource(id = R.string.server_url_label),
                                filterQuality = FilterQuality.High,
                                modifier = Modifier
                                    .padding(12.dp)
                                    .size(240.dp)
                            )
                        }
                    }

                    Text(
                        text = (uiState.qrTargetUrl?.substringBefore("?") ?: "").toAsciiDigits(),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace,
                        color = AppColors.AccentText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (uiState.isPinRequired && uiState.pinCode.isNotEmpty()) {
                        Text(
                            text = stringResource(id = R.string.pin_prefix, uiState.pinCode.toAsciiDigits()),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AppColors.TextPrimary
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = AppColors.Surface2,
                        onClick = { dismissAnimated() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(modifier = Modifier.padding(vertical = 11.dp), contentAlignment = Alignment.Center) {
                            Text(
                                text = stringResource(id = R.string.close),
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AppColors.TextPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}

/** iOS-style switch in the accent blue the prototype paints. */
@Composable
private fun OledSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        colors = SwitchDefaults.colors(
            checkedThumbColor = Color.White,
            checkedTrackColor = AppColors.IosBlue,
            checkedBorderColor = AppColors.IosBlue,
            uncheckedThumbColor = Color.White,
            uncheckedTrackColor = AppColors.Surface3,
            uncheckedBorderColor = AppColors.HairlineStrong
        )
    )
}

/**
 * Amber warning shown while the server runs and the storage root probe still
 * comes back empty: the All-Files-Access toggle is ON, but Android has not bound
 * the grant to this process session. Guests would see empty folders until the
 * server (or the whole app) restarts — this banner makes that failure state
 * visible on the host instead of leaving the guest side silent.
 */
@Composable
private fun StorageHealthBanner(onRestart: () -> Unit) {
    val title = stringResource(id = R.string.storage_scan_unhealthy_title)
    val body = stringResource(id = R.string.storage_scan_unhealthy_body)
    val action = stringResource(id = R.string.restart_server_action)

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = AppColors.Surface2,
        border = BorderStroke(1.dp, AppColors.IosAmber.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = null,
                    tint = AppColors.IosAmber,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = title,
                    color = AppColors.IosAmber,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = body,
                color = AppColors.TextSecondary,
                fontSize = 12.sp,
                lineHeight = 17.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
            TextButton(onClick = onRestart) {
                Text(text = action, color = AppColors.IosAmber, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun PulsingStatusDot(
    modifier: Modifier = Modifier,
    color: Color = AppColors.IosGreen,
    pulse: Boolean = true
) {
    val dotAlpha = if (pulse) {
        val infiniteTransition = rememberInfiniteTransition(label = "pulseDotTransition")
        val animated by infiniteTransition.animateFloat(
            initialValue = 0.3f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 800, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "dotAlpha"
        )
        animated
    } else {
        1f
    }

    Box(
        modifier = modifier
            .size(8.dp)
            .graphicsLayer { alpha = dotAlpha }
            .clip(CircleShape)
            .background(color)
    )
}

@Composable
private fun StoragePermissionBanner(
    onRequestAccess: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = AppColors.IosRed.copy(alpha = 0.14f),
        border = BorderStroke(0.5.dp, AppColors.IosRed.copy(alpha = 0.35f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = stringResource(id = R.string.storage_permission_banner_title),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(id = R.string.storage_permission_banner_description),
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = AppColors.TextSecondary
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = AppColors.TextPrimary,
                onClick = onRequestAccess
            ) {
                Text(
                    text = stringResource(id = R.string.grant_access),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppColors.canvas,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }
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

/** Connection inspector as an iOS-style bottom sheet (dock's network pill). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InspectorSheet(
    uiState: HomeUiState,
    onDismiss: () -> Unit,
    onCopyHostname: (String) -> Unit,
    onOpenHotspotSettings: () -> Unit
) {
    val mode = uiState.networkState.connectionMode
    val interfaceName = uiState.networkState.interfaceName ?: "N/A"
    val port = uiState.activeServerPort ?: uiState.configuredServerPort
    val ip = uiState.networkState.selectedIpAddress
    val offlineText = stringResource(id = R.string.offline)
    val endpoint = if (ip != null) "http://$ip:$port" else offlineText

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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = stringResource(id = R.string.network_server_status_title),
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.3).sp,
                        color = AppColors.TextPrimary
                    )
                    InspectorModeBadge(mode = mode)
                }
            }

            InspectorDiagnosticContent(
                mode = mode,
                interfaceName = interfaceName,
                endpoint = endpoint,
                hostname = uiState.deviceHostname,
                onCopyHostname = onCopyHostname,
                showTip = true
            )

            Button(
                onClick = onOpenHotspotSettings,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AppColors.IosBlue),
                contentPadding = PaddingValues(vertical = 14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(id = R.string.open_hotspot_settings),
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = Color.White
                )
            }
        }
    }
}

@Composable
private fun InspectorDiagnosticContent(
    mode: ConnectionMode,
    interfaceName: String,
    endpoint: String,
    hostname: String,
    onCopyHostname: (String) -> Unit,
    showTip: Boolean = true
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = AppColors.Surface2.copy(alpha = 0.7f),
        border = BorderStroke(0.5.dp, AppColors.Hairline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(id = R.string.active_interface_endpoint_label),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppColors.TextSecondary
                )
                Text(
                    text = "$interfaceName • $endpoint".toAsciiDigits(),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    color = AppColors.AccentText,
                    maxLines = 1,
                    modifier = Modifier.basicMarquee()
                )
            }

            // Hostname row: tap anywhere on it to copy the share name.
            if (hostname.isNotBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(AppColors.TintPurple)
                        .clickable { onCopyHostname(hostname) }
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(13.dp),
                        tint = AppColors.AccentPurple
                    )
                    Text(
                        text = stringResource(id = R.string.hostname_label),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = AppColors.TextSecondary
                    )
                    Text(
                        text = hostname,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = AppColors.AccentPurple,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.5.dp)
                    .background(AppColors.HairlineStrong)
            )

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(id = R.string.connection_topology_label),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppColors.TextSecondary
                )
                Text(
                    text = when (mode) {
                        ConnectionMode.HOTSPOT_DIRECT -> stringResource(id = R.string.topology_hotspot_title)
                        ConnectionMode.USB_TETHERING -> stringResource(id = R.string.topology_usb_title)
                        ConnectionMode.WIFI_ROUTER -> stringResource(id = R.string.topology_wifi_title)
                        ConnectionMode.DISCONNECTED -> stringResource(id = R.string.topology_offline_title)
                    },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (mode == ConnectionMode.HOTSPOT_DIRECT || mode == ConnectionMode.USB_TETHERING) AppColors.IosGreen else AppColors.TextPrimary,
                    maxLines = 1,
                    modifier = Modifier.basicMarquee()
                )
                Text(
                    text = when (mode) {
                        ConnectionMode.HOTSPOT_DIRECT -> stringResource(id = R.string.topology_hotspot_route)
                        ConnectionMode.USB_TETHERING -> stringResource(id = R.string.topology_usb_route)
                        ConnectionMode.WIFI_ROUTER -> stringResource(id = R.string.topology_wifi_route)
                        ConnectionMode.DISCONNECTED -> stringResource(id = R.string.topology_offline_route)
                    },
                    fontSize = 11.5.sp,
                    color = AppColors.TextSecondary,
                    maxLines = 1,
                    modifier = Modifier.basicMarquee()
                )
            }

            if (showTip && mode == ConnectionMode.WIFI_ROUTER) {
                GuidanceTip(mode = mode)
            }
        }
    }
}

@Composable
private fun GuidanceTip(
    mode: ConnectionMode,
    modifier: Modifier = Modifier
) {
    if (mode == ConnectionMode.WIFI_ROUTER) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(AppColors.Surface1)
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Text(
                text = stringResource(id = R.string.guidance_wifi_tip),
                fontSize = 11.sp,
                color = AppColors.TextSecondary,
                lineHeight = 15.sp
            )
        }
    }
}

@Composable
private fun InspectorModeBadge(mode: ConnectionMode) {
    val (label, containerColor, textColor) = when (mode) {
        ConnectionMode.HOTSPOT_DIRECT -> Triple(
            stringResource(id = R.string.hotspot_turbo_mode_active),
            AppColors.IosGreen.copy(alpha = 0.14f),
            AppColors.IosGreen
        )
        ConnectionMode.USB_TETHERING -> Triple(
            stringResource(id = R.string.usb_tethering_mode_active),
            AppColors.IosGreen.copy(alpha = 0.14f),
            AppColors.IosGreen
        )
        ConnectionMode.WIFI_ROUTER -> Triple(
            stringResource(id = R.string.wifi_router_mode),
            AppColors.Surface2,
            AppColors.TextPrimary
        )
        ConnectionMode.DISCONNECTED -> Triple(
            stringResource(id = R.string.server_disconnected),
            AppColors.IosRed.copy(alpha = 0.14f),
            AppColors.IosRed
        )
    }

    val badgeIcon = when (mode) {
        ConnectionMode.HOTSPOT_DIRECT -> Icons.Filled.Bolt
        ConnectionMode.USB_TETHERING -> Icons.Filled.Usb
        ConnectionMode.WIFI_ROUTER -> Icons.Filled.Wifi
        ConnectionMode.DISCONNECTED -> Icons.Filled.Warning
    }

    Surface(
        shape = RoundedCornerShape(50),
        color = containerColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = badgeIcon,
                contentDescription = null,
                modifier = Modifier.size(13.dp),
                tint = textColor
            )
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = textColor
            )
        }
    }
}
