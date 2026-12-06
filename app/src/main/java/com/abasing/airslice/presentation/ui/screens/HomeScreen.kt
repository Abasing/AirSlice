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
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.abasing.airslice.domain.model.ActivityLogEntry
import com.abasing.airslice.domain.model.ActivityLogKind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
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
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.abasing.airslice.R
import com.abasing.airslice.data.HotspotHelper
import com.abasing.airslice.data.WatchResumeStore
import com.abasing.airslice.domain.model.ClientActivityType
import com.abasing.airslice.domain.model.ConnectedClient
import com.abasing.airslice.domain.model.ConnectionMode
import com.abasing.airslice.domain.model.ServerStatus
import com.abasing.airslice.presentation.state.HomeUiState
import com.abasing.airslice.presentation.state.HomeViewModel
import com.abasing.airslice.presentation.ui.theme.AppColors
import com.abasing.airslice.presentation.ui.theme.Hairline
import com.abasing.airslice.presentation.ui.theme.HairlineStrong
import com.abasing.airslice.presentation.ui.theme.IosAmber
import com.abasing.airslice.presentation.ui.theme.IosBlue
import com.abasing.airslice.presentation.ui.theme.IosGreen
import com.abasing.airslice.presentation.ui.theme.IosRed
import com.abasing.airslice.presentation.ui.theme.LocalAppPalette
import com.abasing.airslice.presentation.ui.theme.Surface1
import com.abasing.airslice.presentation.ui.theme.Surface2
import com.abasing.airslice.presentation.ui.theme.Surface3
import com.abasing.airslice.presentation.ui.theme.TextSecondary
import com.abasing.airslice.presentation.ui.theme.TextTertiary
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onOpenSettings: () -> Unit = {},
    viewModel: HomeViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    var showInspectorSheet by remember { mutableStateOf(false) }
    var showFoldersSheet by remember { mutableStateOf(false) }
    var showQrDialog by remember { mutableStateOf(false) }
    var showPortEditor by remember { mutableStateOf(false) }
    var folderAccessDevice by remember { mutableStateOf<ConnectedClient?>(null) }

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
            onShareEverything = { viewModel.clearSharedFolders() }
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

            // Top app bar: logo tile + name. The server power control lives in
            // the bottom dock now, so the header stays clean.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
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

                Text(
                    text = when {
                        uiState.serverStatus == ServerStatus.RECONNECTING ->
                            stringResource(id = R.string.reconnecting_status)
                        isServerRunning ->
                            stringResource(id = R.string.live_status_format, uiState.formattedUptime.toAsciiDigits())
                        else ->
                            stringResource(id = R.string.server_status_stopped)
                    },
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = AppColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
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

                // Hero server power card: the single most important control,
                // full-width with a large power button and the copyable
                // endpoint/hostname/port chips. Replaces the tiny 48dp dock
                // button as the way to start and stop sharing.
                HeroServerCard(
                    uiState = uiState,
                    isServerRunning = isServerRunning,
                    isReconnecting = uiState.serverStatus == ServerStatus.RECONNECTING,
                    onToggleServer = { onToggleServer() },
                    onCopyEndpoint = { copyToClipboard(it, serverUrlLabel) },
                    onCopyHostname = { copyToClipboard(it, hostnameCopiedText) },
                    onCopyPort = { copyToClipboard(it, portCopiedText) },
                    onEditPort = { showPortEditor = true }
                )

                // Quick action: watch another device (guest mode entry)
                WatchDeviceCard(
                    onOpen = {
                        context.startActivity(Intent(context, GuestActivity::class.java))
                    }
                )

                // Synced Continue chip from the last guest playback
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
                        }
                    )
                }

                // Compact share card: QR, endpoint, actions, visibility, metadata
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
                    onCopyHostname = { copyToClipboard(it, hostnameCopiedText) },
                    onCopyPort = { copyToClipboard(it, portCopiedText) },
                    onEditPort = { showPortEditor = true }
                )

                // Scoped shared folders chips + manage
                SharedFoldersSection(
                    uiState = uiState,
                    onManage = { showFoldersSheet = true }
                )

                // Connected devices with per-device folder access
                ConnectedDevicesSection(
                    uiState = uiState,
                    onOpenDeviceFolders = { folderAccessDevice = it },
                    onToggleSendPermission = { viewModel.toggleDeviceSendPermission(it) },
                    onRevokeSession = { viewModel.revokeClientSession(it) }
                )

                // Recent activity feed with a Clear action (hidden when empty)
                RecentActivitySection(
                    activityLog = uiState.activityLog,
                    onClear = { viewModel.clearActivityLog() }
                )
            }
        }

        // Floating glass utility dock: interface pill (opens network/server
        // status) + settings. The server power control moved to the hero card
        // at the top — start/stop is the important action and gets the big
        // surface, this dock stays for the smaller utilities.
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
            onOpenInspector = { showInspectorSheet = true },
            onOpenSettings = onOpenSettings
        )
    }

    // Port editor dialog (default stays 8080)
    if (showPortEditor) {
        PortEditDialog(
            currentPort = uiState.networkState.selectedPort,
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

/** "Continue • title (17:33) — Resume" chip synced with the guest player. */
@Composable
private fun ContinueWatchingChip(
    entry: WatchResumeStore.Entry,
    onResume: () -> Unit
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

/** Compact share card replacing the oversized QR block of the old hub. */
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
    onCopyHostname: (String) -> Unit,
    onCopyPort: (String) -> Unit,
    onEditPort: () -> Unit
) {
    val endpoint = displayUrl.substringAfter("://").ifBlank { displayUrl }
    val isReconnecting = uiState.serverStatus == ServerStatus.RECONNECTING

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = AppColors.Surface1,
        border = BorderStroke(0.5.dp, AppColors.Hairline),
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (isServerRunning) 1f else 0.7f)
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
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = QrTileColor,
                    onClick = onQrTap,
                    enabled = uiState.qrCodeImage != null,
                    modifier = Modifier.size(116.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (uiState.qrCodeImage != null) {
                            Image(
                                bitmap = uiState.qrCodeImage!!,
                                contentDescription = stringResource(id = R.string.server_url_label),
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
                        Text(
                            text = endpoint.ifBlank { "—" }.toAsciiDigits(),
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = FontFamily.Monospace,
                            color = AppColors.AccentText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.basicMarquee()
                        )
                        // Device hostname: tap to copy (per-device sharing hint)
                        if (uiState.deviceHostname.isNotBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.clickable {
                                    onCopyHostname(uiState.deviceHostname)
                                }
                            ) {
                                Text(
                                    text = stringResource(id = R.string.hostname_label),
                                    fontSize = 11.5.sp,
                                    color = AppColors.TextTertiary
                                )
                                Text(
                                    text = uiState.deviceHostname,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AppColors.AccentPurple
                                )
                                Icon(
                                    imageVector = Icons.Filled.ContentCopy,
                                    contentDescription = stringResource(id = R.string.hostname_copied),
                                    modifier = Modifier.size(10.dp),
                                    tint = AppColors.TextTertiary
                                )
                            }
                        }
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

                    // Public vs Private (unlisted) segmented pill
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = AppColors.Surface2,
                        border = BorderStroke(0.5.dp, AppColors.Hairline)
                    ) {
                        Row(modifier = Modifier.padding(2.dp)) {
                            VisibilitySegmentButton(
                                label = stringResource(id = R.string.visibility_public),
                                selected = !uiState.privateStream,
                                onClick = { onSetPrivate(false) },
                                modifier = Modifier.weight(1f)
                            )
                            VisibilitySegmentButton(
                                label = stringResource(id = R.string.visibility_private),
                                selected = uiState.privateStream,
                                onClick = { onSetPrivate(true) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // Metadata strip: Port (tap = copy, pencil = edit) | PIN | state
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(0.dp)),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Port tile: tap copies the port, the pencil opens the editor.
                // The default stays 8080.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.clickable {
                        onCopyPort(
                            (uiState.activeServerPort ?: uiState.networkState.selectedPort).toString()
                        )
                    }
                ) {
                    Text(
                        text = stringResource(id = R.string.port_tile),
                        fontSize = 12.sp,
                        color = AppColors.TextSecondary
                    )
                    Text(
                        text = (uiState.activeServerPort?.toString()
                            ?: uiState.networkState.selectedPort.toString()).toAsciiDigits(),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace,
                        color = AppColors.AccentPurple
                    )
                    Surface(
                        shape = CircleShape,
                        color = AppColors.TintPurple,
                        onClick = onEditPort
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = stringResource(id = R.string.port_edit_title),
                            modifier = Modifier
                                .padding(4.dp)
                                .size(11.dp),
                            tint = AppColors.AccentPurple
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = AppColors.Surface2,
                    onClick = {
                        if (isServerRunning && uiState.isPinRequired && uiState.pinCode.isNotEmpty()) {
                            onRegeneratePin()
                        } else {
                            onCopyPin(uiState.pinCode)
                        }
                    },
                    enabled = isServerRunning && uiState.isPinRequired && uiState.pinCode.isNotEmpty()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = stringResource(id = R.string.pin_tile),
                            fontSize = 12.sp,
                            color = AppColors.TextSecondary
                        )
                        Text(
                            text = ("\u202D" + uiState.pinCode.toAsciiDigits() + "\u202C"),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = FontFamily.Monospace,
                            color = AppColors.AccentText
                        )
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = stringResource(id = R.string.regenerate_pin),
                            modifier = Modifier.size(12.dp),
                            tint = AppColors.TextTertiary
                        )
                    }
                }

                // State-aware visibility note: an offline server must not
                // claim to be discoverable — it is simply offline.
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
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = visibilityState.third
                ) {
                    Text(
                        text = visibilityState.first,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = visibilityState.second,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun VisibilitySegmentButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) AppColors.Surface1 else Color.Transparent)
            .clickable { onClick() }
            .padding(vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) AppColors.TextPrimary else AppColors.TextSecondary,
            maxLines = 1
        )
    }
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

/** Connected devices with per-device folder access pills and upload toggles. */
@Composable
private fun ConnectedDevicesSection(
    uiState: HomeUiState,
    onOpenDeviceFolders: (ConnectedClient) -> Unit,
    onToggleSendPermission: (String) -> Unit,
    onRevokeSession: (String) -> Unit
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
                            onOpenFolders = { onOpenDeviceFolders(client) },
                            onToggleSend = {
                                onToggleSendPermission(client.ipAddress.trim().removePrefix("::ffff:"))
                            },
                            onRevoke = { onRevokeSession(client.sessionId) }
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
    onOpenFolders: () -> Unit,
    onToggleSend: () -> Unit,
    onRevoke: () -> Unit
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
                Text(
                    text = client.deviceAndBrowser,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = client.ipAddress.toAsciiDigits(),
                    fontSize = 11.5.sp,
                    fontFamily = FontFamily.Monospace,
                    color = AppColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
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

/** Floating frosted dock: server power, transport pill and settings. */
@Composable
private fun FloatingDock(
    modifier: Modifier = Modifier,
    mode: ConnectionMode,
    isServerRunning: Boolean,
    isReconnecting: Boolean,
    onOpenInspector: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = RoundedCornerShape(50),
            color = Surface2.copy(alpha = 0.88f),
            border = BorderStroke(0.5.dp, AppColors.HairlineStrong),
            shadowElevation = 16.dp,
            onClick = onOpenInspector,
            modifier = Modifier
                .weight(1f)
                .height(46.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PulsingStatusDot(
                    color = when {
                        isReconnecting -> AppColors.IosAmber
                        isServerRunning -> AppColors.IosGreen
                        mode == ConnectionMode.DISCONNECTED -> AppColors.TextTertiary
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
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowUp,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = AppColors.TextSecondary
                )
            }
        }

        Surface(
            shape = CircleShape,
            color = Surface2.copy(alpha = 0.88f),
            border = BorderStroke(0.5.dp, AppColors.HairlineStrong),
            shadowElevation = 16.dp,
            onClick = onOpenSettings,
            modifier = Modifier.size(46.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Filled.Settings,
                    contentDescription = stringResource(id = R.string.settings_title),
                    modifier = Modifier.size(18.dp),
                    tint = AppColors.TextPrimary
                )
            }
        }
    }
}

/**
 * The hero control of the home screen: a large power button with the live
 * server state, plus the endpoint/hostname/port chips — each tap copies it.
 * Start/stop used to be a 48dp dock button at the bottom left while the less
 * important network status got the big card; this is the swap the other way.
 */
@Composable
private fun HeroServerCard(
    uiState: HomeUiState,
    isServerRunning: Boolean,
    isReconnecting: Boolean,
    onToggleServer: () -> Unit,
    onCopyEndpoint: (String) -> Unit,
    onCopyHostname: (String) -> Unit,
    onCopyPort: (String) -> Unit,
    onEditPort: () -> Unit
) {
    val palette = LocalAppPalette.current
    val endpoint = uiState.networkState.selectedIpAddress
        ?.let { "$it:${uiState.activeServerPort ?: uiState.networkState.selectedPort}" }
        .orEmpty()
    val port = uiState.activeServerPort ?: uiState.networkState.selectedPort

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = AppColors.Surface1,
        border = BorderStroke(0.5.dp, AppColors.Hairline)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(
                        id = when {
                            isReconnecting -> R.string.hero_reconnecting_title
                            isServerRunning -> R.string.hero_running_title
                            else -> R.string.hero_off_title
                        }
                    ),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = AppColors.TextPrimary
                )
                Text(
                    text = stringResource(
                        id = if (isServerRunning || isReconnecting) R.string.hero_running_desc
                        else R.string.hero_off_desc
                    ),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = AppColors.TextSecondary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(top = 6.dp)
                ) {
                    if (endpoint.isNotBlank() && isServerRunning) {
                        HeroCopyChip(
                            label = endpoint,
                            tint = palette.tintBlue,
                            contentColor = AppColors.IosBlue,
                            onClick = { onCopyEndpoint(endpoint) }
                        )
                    }
                    if (uiState.deviceHostname.isNotBlank()) {
                        HeroCopyChip(
                            label = uiState.deviceHostname,
                            tint = palette.tintPurple,
                            contentColor = AppColors.AccentPurple,
                            onClick = { onCopyHostname(uiState.deviceHostname) }
                        )
                    }
                    HeroCopyChip(
                        label = ":${port.toString().toAsciiDigits()}",
                        tint = palette.tintTeal,
                        contentColor = AppColors.AccentTeal,
                        onClick = { onCopyPort(port.toString()) },
                        trailing = {
                            Icon(
                                imageVector = Icons.Filled.Edit,
                                contentDescription = stringResource(id = R.string.port_edit_title),
                                modifier = Modifier.size(11.dp),
                                tint = AppColors.AccentTeal
                            )
                        },
                        onTrailingClick = onEditPort
                    )
                }
            }

            // The big power button — gradient fill so the most important
            // control reads as such in both themes.
            val buttonBrush = when {
                isReconnecting -> Brush.linearGradient(listOf(AppColors.IosAmber, AppColors.IosAmber.copy(alpha = 0.75f)))
                isServerRunning -> Brush.linearGradient(palette.powerOnGradient)
                else -> Brush.linearGradient(palette.powerOffGradient)
            }
            Surface(
                shape = CircleShape,
                color = Color.Transparent,
                onClick = onToggleServer,
                modifier = Modifier.size(78.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(buttonBrush)
                ) {
                    Icon(
                        imageVector = Icons.Filled.PowerSettingsNew,
                        contentDescription = stringResource(
                            id = if (isServerRunning) R.string.stop_server else R.string.start_server
                        ),
                        modifier = Modifier.size(32.dp),
                        tint = Color.White
                    )
                }
            }
        }
    }
}

/** Small tinted "tap · copy" chip used by the hero card. */
@Composable
private fun HeroCopyChip(
    label: String,
    tint: Color,
    contentColor: Color,
    onClick: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
    onTrailingClick: (() -> Unit)? = null
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = tint,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = label,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                color = contentColor
            )
            Text(
                text = stringResource(id = R.string.tap_to_copy),
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                color = contentColor.copy(alpha = 0.65f)
            )
            if (trailing != null && onTrailingClick != null) {
                Surface(
                    shape = CircleShape,
                    color = Color.Transparent,
                    onClick = onTrailingClick
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(16.dp)) {
                        trailing()
                    }
                }
            }
        }
    }
}

/** Inline port editor shown from the hero card; default stays 8080. */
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
    onShareEverything: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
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

            if (uiState.topLevelFolders.isEmpty()) {
                Text(
                    text = stringResource(id = R.string.shared_folders_none_found),
                    fontSize = 13.sp,
                    color = AppColors.TextSecondary,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            } else {
                uiState.topLevelFolders.forEach { folderPath ->
                    val active = folderPath in uiState.sharedFolders
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = AppColors.Surface2,
                        border = BorderStroke(0.5.dp, AppColors.Hairline),
                        onClick = { onToggleFolder(folderPath) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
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
                            OledSwitch(checked = active, onCheckedChange = { onToggleFolder(folderPath) })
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
    Dialog(onDismissRequest = onDismiss) {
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
                    onClick = onDismiss,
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
    val port = uiState.activeServerPort ?: uiState.networkState.selectedPort
    val ip = uiState.networkState.selectedIpAddress
    val offlineText = stringResource(id = R.string.offline)
    val endpoint = if (ip != null) "http://$ip:$port" else offlineText

    ModalBottomSheet(
        onDismissRequest = onDismiss,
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
