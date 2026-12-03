@file:OptIn(ExperimentalMaterial3Api::class)

package com.anasdev.airslice.presentation.ui.screens

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.anasdev.airslice.R
import com.anasdev.airslice.data.ClipboardReadResult
import com.anasdev.airslice.data.ClipboardSessionStore
import com.anasdev.airslice.data.HotspotHelper
import com.anasdev.airslice.domain.model.ClipboardItem
import com.anasdev.airslice.domain.model.ClipboardMode
import com.anasdev.airslice.domain.model.ClientActivityType
import com.anasdev.airslice.domain.model.ConnectedClient
import com.anasdev.airslice.domain.model.ConnectionMode
import com.anasdev.airslice.domain.model.ServerStatus
import com.anasdev.airslice.presentation.state.HomeUiState
import com.anasdev.airslice.presentation.state.HomeViewModel
import com.anasdev.airslice.presentation.ui.theme.Hairline
import com.anasdev.airslice.presentation.ui.theme.HairlineStrong
import com.anasdev.airslice.presentation.ui.theme.IosAmber
import com.anasdev.airslice.presentation.ui.theme.IosBlue
import com.anasdev.airslice.presentation.ui.theme.IosGreen
import com.anasdev.airslice.presentation.ui.theme.IosRed
import com.anasdev.airslice.presentation.ui.theme.Surface1
import com.anasdev.airslice.presentation.ui.theme.Surface2
import com.anasdev.airslice.presentation.ui.theme.Surface3
import com.anasdev.airslice.presentation.ui.theme.TextSecondary
import com.anasdev.airslice.presentation.ui.theme.TextTertiary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

fun String.toAsciiDigits(): String = buildString(length) {
    for (ch in this@toAsciiDigits) {
        when (ch) {
            in '٠'..'٩' -> append(('0'.code + (ch.code - '٠'.code)).toChar())
            in '۰'..'۹' -> append(('0'.code + (ch.code - '۰'.code)).toChar())
            else -> append(ch)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onOpenSettings: () -> Unit = {},
    viewModel: HomeViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    var showInspectorSheet by remember { mutableStateOf(false) }
    var showExitConfirmDialog by remember { mutableStateOf(false) }

    val notificationReqText = stringResource(id = R.string.notification_permission_required)
    val storageReqText = stringResource(id = R.string.storage_permission_required)
    val connectWifiOrHotspotText = stringResource(id = R.string.connect_wifi_or_hotspot_prompt)
    val copiedToastFormat = stringResource(id = R.string.copied_toast_format)
    val serverUrlLabel = stringResource(id = R.string.server_url_label)
    val pairingPinLabel = stringResource(id = R.string.pairing_pin_label)
    val shareSubjectText = stringResource(id = R.string.share_subject)
    val shareTextFormat = stringResource(id = R.string.share_text_format)
    val shareChooserTitle = stringResource(id = R.string.share_chooser_title)
    val clipboardSentText = stringResource(id = R.string.clipboard_sent_to_web)
    val clipboardSkippedSensitiveText = stringResource(id = R.string.clipboard_skipped_sensitive)
    val clipboardEmptyText = stringResource(id = R.string.clipboard_empty)
    val clipboardTooLargeText = stringResource(id = R.string.clipboard_too_large)
    val clipboardSharingDisabledText = stringResource(id = R.string.clipboard_sharing_disabled)
    val clipboardAlreadySyncedText = stringResource(id = R.string.clipboard_already_synced)
    val clipboardServerStoppedText = stringResource(id = R.string.clipboard_share_server_stopped)
    val clipboardCopiedText = stringResource(id = R.string.clipboard_copied_toast)

    val isServerRunning = uiState.serverStatus == ServerStatus.RUNNING || uiState.serverStatus == ServerStatus.RECONNECTING
    val isNetworkAvailable = uiState.networkState.isConnected && (uiState.networkState.selectedIpAddress != null)
    val scope = rememberCoroutineScope()

    fun restartServer() {
        viewModel.stopServer(context)
        scope.launch {
            delay(700)
            viewModel.startServer(context)
        }
    }

    BackHandler(enabled = isServerRunning) {
        showExitConfirmDialog = true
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
                    imageVector = Icons.Filled.Lock,
                    contentDescription = stringResource(id = R.string.connection_request_title),
                    modifier = Modifier.size(32.dp),
                    tint = IosBlue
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
            dismissButton = {}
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
                    imageVector = Icons.Filled.Upload,
                    contentDescription = stringResource(id = R.string.incoming_file_title),
                    modifier = Modifier.size(32.dp),
                    tint = IosAmber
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

    // Exit Confirmation Dialog on Back Gesture while Server is Active
    if (showExitConfirmDialog) {
        ServerExitConfirmDialog(
            isLandscape = isLandscape,
            onKeepInBackground = {
                showExitConfirmDialog = false
                context.findActivity()?.moveTaskToBack(true)
            },
            onStopAndExit = {
                showExitConfirmDialog = false
                viewModel.stopServer(context)
                context.findActivity()?.finish()
            },
            onDismiss = { showExitConfirmDialog = false }
        )
    }

    LaunchedEffect(Unit) {
        viewModel.clipboardActionResult.collect { result ->
            val message = when (result) {
                is ClipboardReadResult.Success -> clipboardSentText
                is ClipboardReadResult.SkippedSensitive -> clipboardSkippedSensitiveText
                is ClipboardReadResult.Empty -> clipboardEmptyText
                is ClipboardReadResult.PayloadTooLarge -> clipboardTooLargeText
                is ClipboardReadResult.ModeOff -> clipboardSharingDisabledText
                is ClipboardReadResult.EchoIgnored -> clipboardAlreadySyncedText
                is ClipboardReadResult.Error -> {
                    if (result.message == "SERVER_STOPPED") {
                        clipboardServerStoppedText
                    } else {
                        result.message
                    }
                }
            }
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    // Pending Shared Text Dialog from Android Share Sheet
    val pendingSharedText = uiState.pendingSharedText
    if (pendingSharedText != null) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissPendingSharedText() },
            title = {
                Text(
                    text = stringResource(id = R.string.clipboard_section_title),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = if (isServerRunning) {
                        stringResource(id = R.string.clipboard_share_enable_prompt)
                    } else {
                        stringResource(id = R.string.clipboard_share_server_stopped)
                    }
                )
            },
            confirmButton = {
                if (isServerRunning) {
                    Button(onClick = { viewModel.confirmEnableTwoWayAndSendSharedText() }) {
                        Text(text = stringResource(id = R.string.clipboard_enable_and_send))
                    }
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { viewModel.dismissPendingSharedText() }) {
                    Text(text = stringResource(id = R.string.cancel))
                }
            }
        )
    }

    // Connection Inspector bottom sheet
    if (showInspectorSheet) {
        InspectorSheet(
            uiState = uiState,
            isLandscape = isLandscape,
            onDismiss = { showInspectorSheet = false },
            onOpenHotspotSettings = {
                showInspectorSheet = false
                HotspotHelper.openHotspotSettings(context)
            }
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            FloatingDock(
                mode = uiState.networkState.connectionMode,
                onOpenInspector = { showInspectorSheet = true },
                onOpenSettings = onOpenSettings
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 20.dp)
        ) {

            // Minimalist large-title header with live status pill
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(id = R.string.app_name),
                    fontWeight = FontWeight.Bold,
                    fontSize = 32.sp,
                    letterSpacing = (-0.5).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                HeaderStatusPill(
                    uiState = uiState,
                    isServerRunning = isServerRunning,
                    onClick = { showInspectorSheet = true }
                )
            }

            // Storage Access Permission Warning Banner (if missing)
            if (!uiState.hasStorageAccess) {
                StoragePermissionBanner(
                    onRequestAccess = { viewModel.requestStorageAccess(context) },
                    modifier = Modifier.padding(bottom = 12.dp)
                )
            }

            // Guest Mode entry: browse and stream from another device on this network
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = {
                        context.startActivity(Intent(context, GuestActivity::class.java))
                    },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Computer,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(id = R.string.guest_mode_title),
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                }
                Text(
                    text = stringResource(id = R.string.guest_mode_hint),
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    color = TextSecondary,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            AnimatedContent(
                targetState = isServerRunning,
                transitionSpec = {
                    (fadeIn(tween(400)) + slideInVertically(tween(400)) { height -> height / 3 })
                        .togetherWith(fadeOut(tween(300)) + slideOutVertically(tween(300)) { height -> -height / 3 })
                },
                label = "broadcastStateTransition",
                modifier = Modifier.fillMaxSize()
            ) { running ->
                if (!running) {
                    // STANDBY: Continuity platter + pill-shaped broadcast button
                    StandbyView(
                        isNetworkAvailable = isNetworkAvailable,
                        connectionMode = uiState.networkState.connectionMode,
                        isLandscape = isLandscape,
                        onStartBroadcast = { onToggleServer() }
                    )
                } else {
                    // LIVE: hero stream card, receivers, shared clipboard
                    if (isLandscape) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                if (!uiState.storageScanHealthy) {
                                    StorageHealthBanner(onRestart = { restartServer() })
                                }

                                StreamHeroCard(
                                    uiState = uiState,
                                    onEndStream = { onToggleServer() },
                                    onCopyUrl = { copyToClipboard(it, serverUrlLabel) },
                                    onShareUrl = { shareUrl(it) },
                                    onCopyPin = { copyToClipboard(it, pairingPinLabel) }
                                )
                            }

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                ConnectedReceiversSection(
                                    clients = uiState.connectedClients,
                                    allowedSenderIps = uiState.allowedSenderIps,
                                    onToggleSendPermission = { viewModel.toggleDeviceSendPermission(it) },
                                    onRevokeSession = { viewModel.revokeClientSession(it) }
                                )

                                SharedClipboardSection(
                                    uiState = uiState,
                                    onModeChange = { viewModel.setClipboardMode(it) },
                                    onPushPhoneClipboard = { viewModel.pushPhoneClipboard() },
                                    onSendCustomText = { viewModel.addCustomClipboardText(it) },
                                    onCopyItem = {
                                        viewModel.copyItemToSystemClipboard(it)
                                        Toast.makeText(context, clipboardCopiedText, Toast.LENGTH_SHORT).show()
                                    },
                                    onDeleteItem = { viewModel.removeClipboardItem(it) },
                                    onClearAll = { viewModel.clearClipboardHistory() }
                                )
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            if (!uiState.storageScanHealthy) {
                                StorageHealthBanner(onRestart = { restartServer() })
                            }

                            StreamHeroCard(
                                uiState = uiState,
                                onEndStream = { onToggleServer() },
                                onCopyUrl = { copyToClipboard(it, serverUrlLabel) },
                                onShareUrl = { shareUrl(it) },
                                onCopyPin = { copyToClipboard(it, pairingPinLabel) }
                            )

                            ConnectedReceiversSection(
                                clients = uiState.connectedClients,
                                allowedSenderIps = uiState.allowedSenderIps,
                                onToggleSendPermission = { viewModel.toggleDeviceSendPermission(it) },
                                onRevokeSession = { viewModel.revokeClientSession(it) }
                            )

                            SharedClipboardSection(
                                uiState = uiState,
                                onModeChange = { viewModel.setClipboardMode(it) },
                                onPushPhoneClipboard = { viewModel.pushPhoneClipboard() },
                                onSendCustomText = { viewModel.addCustomClipboardText(it) },
                                onCopyItem = {
                                    viewModel.copyItemToSystemClipboard(it)
                                    Toast.makeText(context, clipboardCopiedText, Toast.LENGTH_SHORT).show()
                                },
                                onDeleteItem = { viewModel.removeClipboardItem(it) },
                                onClearAll = { viewModel.clearClipboardHistory() }
                            )
                        }
                    }
                }
            }
        }
    }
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
        color = Surface2,
        border = androidx.compose.foundation.BorderStroke(1.dp, IosAmber.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = null,
                    tint = IosAmber,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = title,
                    color = IosAmber,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = body,
                color = TextSecondary,
                fontSize = 12.sp,
                lineHeight = 17.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
            TextButton(onClick = onRestart) {
                Text(text = action, color = IosAmber, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Compact live status pill in the header: Standby, Reconnecting, or Live with uptime. */
@Composable
private fun HeaderStatusPill(
    uiState: HomeUiState,
    isServerRunning: Boolean,
    onClick: () -> Unit
) {
    val isReconnecting = uiState.serverStatus == ServerStatus.RECONNECTING

    val label = when {
        isReconnecting -> stringResource(id = R.string.reconnecting_status)
        isServerRunning -> stringResource(id = R.string.live_status_format, uiState.formattedUptime.toAsciiDigits())
        else -> stringResource(id = R.string.standby)
    }
    val dotColor = when {
        isReconnecting -> IosAmber
        isServerRunning -> IosGreen
        else -> TextTertiary
    }

    Surface(
        shape = RoundedCornerShape(50),
        color = Surface1,
        border = androidx.compose.foundation.BorderStroke(0.5.dp, HairlineStrong),
        onClick = onClick,
        modifier = Modifier.widthIn(max = 180.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            PulsingStatusDot(color = dotColor, pulse = isServerRunning)
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (isServerRunning) Color.White else TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Frosted platter with radar rings — the AirDrop-style standby centerpiece. */
@Composable
private fun StandbyView(
    isNetworkAvailable: Boolean,
    connectionMode: ConnectionMode,
    isLandscape: Boolean,
    onStartBroadcast: () -> Unit
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (isLandscape) 14.dp else 26.dp)
        ) {
            BroadcastPlatter(connectionMode = connectionMode)

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(horizontal = 16.dp)
            ) {
                Text(
                    text = if (!isNetworkAvailable)
                        stringResource(id = R.string.no_network_connection)
                    else
                        stringResource(id = R.string.ready_to_broadcast),
                    fontSize = if (isLandscape) 19.sp else 22.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.3).sp,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = if (!isNetworkAvailable)
                        stringResource(id = R.string.connect_network_subtitle)
                    else
                        stringResource(id = R.string.broadcast_subtitle),
                    fontSize = if (isLandscape) 12.sp else 14.sp,
                    lineHeight = if (isLandscape) 16.sp else 20.sp,
                    color = TextSecondary,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            StartBroadcastButton(
                enabled = isNetworkAvailable,
                compact = isLandscape,
                onClick = onStartBroadcast
            )
        }
    }
}

@Composable
private fun BroadcastPlatter(connectionMode: ConnectionMode) {
    Box(
        modifier = Modifier.size(232.dp),
        contentAlignment = Alignment.Center
    ) {
        // Apple Continuity radar rings
        RadarRing(delayMillis = 0)
        RadarRing(delayMillis = 1800)

        // Static middle ring
        Box(
            modifier = Modifier
                .size(140.dp)
                .clip(CircleShape)
                .border(0.5.dp, HairlineStrong, CircleShape)
        )

        // Center frosted squircle platter
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .size(128.dp)
                .clip(RoundedCornerShape(36.dp))
                .background(
                    Brush.verticalGradient(listOf(Surface2, Color(0xFF161618)))
                )
                .border(0.5.dp, HairlineStrong, RoundedCornerShape(36.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_broadcast),
                contentDescription = null,
                modifier = Modifier.size(44.dp),
                tint = Color.White
            )
            Text(
                text = when (connectionMode) {
                    ConnectionMode.HOTSPOT_DIRECT -> stringResource(id = R.string.hotspot_turbo_short)
                    ConnectionMode.USB_TETHERING -> stringResource(id = R.string.usb_tethering_short)
                    ConnectionMode.WIFI_ROUTER -> stringResource(id = R.string.wifi_router_short)
                    ConnectionMode.DISCONNECTED -> stringResource(id = R.string.offline_short)
                },
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun RadarRing(delayMillis: Int) {
    val transition = rememberInfiniteTransition(label = "radarRing")
    val scale by transition.animateFloat(
        initialValue = 0.86f,
        targetValue = 1.4f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, delayMillis = delayMillis, easing = LinearEasing)
        ),
        label = "radarScale"
    )
    val ringAlpha by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, delayMillis = delayMillis, easing = LinearEasing)
        ),
        label = "radarAlpha"
    )

    Box(
        modifier = Modifier
            .size(224.dp)
            .scale(scale)
            .clip(CircleShape)
            .border(1.dp, Color.White.copy(alpha = ringAlpha * 0.3f), CircleShape)
    )
}

/** Crisp pill-shaped primary action — deliberately NOT a power circle. */
@Composable
private fun StartBroadcastButton(
    enabled: Boolean,
    compact: Boolean,
    onClick: () -> Unit
) {
    val background = if (enabled) Color.White else Surface3
    val contentColor = if (enabled) Color.Black else TextSecondary

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(background)
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 28.dp, vertical = if (compact) 12.dp else 15.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_play),
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = contentColor
            )
            Text(
                text = stringResource(id = R.string.start_broadcast),
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.2).sp,
                color = contentColor
            )
        }
    }
}

/** Live hero card: status row, QR squircle, endpoint and pill actions, telemetry. */
@Composable
private fun StreamHeroCard(
    uiState: HomeUiState,
    onEndStream: () -> Unit,
    onCopyUrl: (String) -> Unit,
    onShareUrl: (String) -> Unit,
    onCopyPin: (String) -> Unit
) {
    val isReconnecting = uiState.serverStatus == ServerStatus.RECONNECTING
    val port = uiState.activeServerPort ?: uiState.networkState.selectedPort

    // The QR carries the pairing token; the visible endpoint stays clean.
    // Prefer the QR target: it is built from the port the server actually
    // bound to, while the generic network observation can still carry a
    // phantom alternate port between observations.
    val displayUrl = remember(uiState.qrTargetUrl, uiState.networkState.serverUrl) {
        uiState.qrTargetUrl?.substringBefore("?")
            ?: uiState.networkState.serverUrl
            ?: ""
    }

    Surface(
        shape = RoundedCornerShape(26.dp),
        color = Surface1,
        border = androidx.compose.foundation.BorderStroke(0.5.dp, Hairline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Top bar: live status + End Stream
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PulsingStatusDot(color = if (isReconnecting) IosAmber else IosGreen, pulse = true)
                    Text(
                        text = if (isReconnecting)
                            stringResource(id = R.string.reconnecting_status)
                        else
                            stringResource(id = R.string.live_status_format, uiState.formattedUptime.toAsciiDigits()),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                }

                Surface(
                    shape = RoundedCornerShape(50),
                    color = IosRed.copy(alpha = 0.15f),
                    onClick = onEndStream
                ) {
                    Text(
                        text = stringResource(id = R.string.end_stream),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = IosRed,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
            }

            // QR + endpoint panel
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color(0xFF121214),
                border = androidx.compose.foundation.BorderStroke(0.5.dp, Hairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (uiState.qrCodeImage != null) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = Color.White,
                            shadowElevation = 6.dp
                        ) {
                            Image(
                                bitmap = uiState.qrCodeImage!!,
                                contentDescription = stringResource(id = R.string.server_url_label),
                                modifier = Modifier
                                    .padding(10.dp)
                                    .size(172.dp)
                            )
                        }
                    }

                    Text(
                        text = displayUrl.toAsciiDigits(),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = FontFamily.Monospace,
                        color = IosBlue,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.basicMarquee()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = Surface2,
                            onClick = { onCopyUrl(displayUrl) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 11.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_content_copy),
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp),
                                    tint = Color.White.copy(alpha = 0.85f)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(id = R.string.copy),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = Color.White
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(50),
                            color = Surface2,
                            onClick = { onShareUrl(displayUrl) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 11.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_public),
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp),
                                    tint = Color.White.copy(alpha = 0.85f)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(id = R.string.share),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }

            // Telemetry bento strip: Port / PIN or Route / Receivers
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TelemetryTile(
                    label = stringResource(id = R.string.port_tile),
                    value = port.toString().toAsciiDigits(),
                    modifier = Modifier.weight(1f)
                )

                if (uiState.isPinRequired && uiState.pinCode.isNotEmpty()) {
                    TelemetryTile(
                        label = stringResource(id = R.string.pin_tile),
                        value = ("\u202D" + uiState.pinCode.toAsciiDigits() + "\u202C"),
                        valueColor = IosBlue,
                        onClick = { onCopyPin(uiState.pinCode) },
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    TelemetryTile(
                        label = stringResource(id = R.string.connection_topology_label),
                        value = when (uiState.networkState.connectionMode) {
                            ConnectionMode.HOTSPOT_DIRECT -> stringResource(id = R.string.topology_hotspot_title)
                            ConnectionMode.USB_TETHERING -> stringResource(id = R.string.topology_usb_title)
                            ConnectionMode.WIFI_ROUTER -> stringResource(id = R.string.topology_wifi_title)
                            ConnectionMode.DISCONNECTED -> stringResource(id = R.string.topology_offline_title)
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                TelemetryTile(
                    label = stringResource(id = R.string.receivers_tile),
                    value = uiState.connectedClients.size.toString().toAsciiDigits(),
                    valueColor = if (uiState.connectedClients.isEmpty()) TextSecondary else IosGreen,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun TelemetryTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = Color.White,
    onClick: (() -> Unit)? = null
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFF121214),
        border = androidx.compose.foundation.BorderStroke(0.5.dp, Hairline),
        onClick = onClick ?: {},
        enabled = onClick != null,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = label,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** iOS inset-grouped list of connected browser receivers. */
@Composable
private fun ConnectedReceiversSection(
    clients: List<ConnectedClient>,
    allowedSenderIps: Set<String>,
    onToggleSendPermission: (String) -> Unit,
    onRevokeSession: (String) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(id = R.string.connected_devices_title, clients.size.toString().toAsciiDigits()),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                color = TextSecondary
            )
        }

        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Surface1,
            border = androidx.compose.foundation.BorderStroke(0.5.dp, Hairline),
            modifier = Modifier.fillMaxWidth()
        ) {
            if (clients.isEmpty()) {
                Text(
                    text = stringResource(id = R.string.no_active_sessions),
                    fontSize = 13.sp,
                    color = TextSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 18.dp)
                )
            } else {
                Column {
                    clients.forEachIndexed { index, client ->
                        ReceiverRow(
                            client = client,
                            maySendFiles = client.ipAddress.trim().removePrefix("::ffff:") in allowedSenderIps,
                            onToggleSend = { onToggleSendPermission(client.ipAddress.trim().removePrefix("::ffff:")) },
                            onRevoke = { onRevokeSession(client.sessionId) }
                        )
                        if (index < clients.lastIndex) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp)
                                    .height(0.5.dp)
                                    .background(HairlineStrong)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReceiverRow(
    client: ConnectedClient,
    maySendFiles: Boolean,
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
            IosGreen
        )
        ClientActivityType.DOWNLOADING -> Pair(
            stringResource(id = R.string.client_activity_downloading, targetFileName ?: defaultFileName),
            IosBlue
        )
        ClientActivityType.UPLOADING -> Pair(
            stringResource(id = R.string.client_activity_uploading, targetFileName ?: defaultFileName),
            IosAmber
        )
        ClientActivityType.VIEWING_MEDIA -> Pair(
            stringResource(id = R.string.client_activity_viewing, targetFileName ?: defaultMediaName),
            IosBlue
        )
        ClientActivityType.BROWSING -> Pair(
            stringResource(id = R.string.client_activity_browsing, targetFileName ?: defaultStorageName),
            TextSecondary
        )
        ClientActivityType.IDLE -> Pair(
            stringResource(id = R.string.client_activity_idle),
            IosGreen
        )
    }

    // Material icon standing in for the emoji that used to prefix each activity label
    val activityIcon = when (activityType) {
        ClientActivityType.STREAMING_VIDEO -> Icons.Filled.PlayArrow
        ClientActivityType.DOWNLOADING -> Icons.Filled.Download
        ClientActivityType.UPLOADING -> Icons.Filled.Upload
        ClientActivityType.VIEWING_MEDIA -> Icons.Filled.Visibility
        ClientActivityType.BROWSING -> Icons.Filled.Folder
        ClientActivityType.IDLE -> null
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = IosBlue.copy(alpha = 0.15f),
            border = androidx.compose.foundation.BorderStroke(0.5.dp, IosBlue.copy(alpha = 0.25f))
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_computer),
                contentDescription = null,
                modifier = Modifier
                    .padding(9.dp)
                    .size(20.dp),
                tint = IosBlue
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
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = client.ipAddress.toAsciiDigits(),
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                activityIcon?.let { icon ->
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(13.dp),
                        tint = activityColor
                    )
                }
                Text(
                    text = activityText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = activityColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Per-device send permission: who may push files to this phone
        Surface(
            shape = RoundedCornerShape(50),
            color = if (maySendFiles) IosGreen.copy(alpha = 0.15f) else Color.White.copy(alpha = 0.08f),
            onClick = onToggleSend
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = if (maySendFiles) Icons.Filled.Check else Icons.Filled.Block,
                    contentDescription = null,
                    modifier = Modifier.size(13.dp),
                    tint = if (maySendFiles) IosGreen else TextSecondary
                )
                Text(
                    text = stringResource(
                        id = if (maySendFiles) R.string.may_send_files else R.string.cannot_send_files
                    ),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (maySendFiles) IosGreen else TextSecondary
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(50),
            color = IosRed.copy(alpha = 0.15f),
            onClick = onRevoke
        ) {
            Text(
                text = stringResource(id = R.string.disconnect),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = IosRed,
                modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp)
            )
        }
    }
}

/** Shared clipboard with an iOS segmented mode control. */
@Composable
private fun SharedClipboardSection(
    uiState: HomeUiState,
    onModeChange: (ClipboardMode) -> Unit,
    onPushPhoneClipboard: () -> Unit,
    onSendCustomText: (String) -> Unit,
    onCopyItem: (String) -> Unit,
    onDeleteItem: (Long) -> Unit,
    onClearAll: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(id = R.string.clipboard_section_title),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                color = TextSecondary
            )

            if (uiState.clipboardMode != ClipboardMode.OFF && uiState.clipboardItems.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = IosRed.copy(alpha = 0.15f),
                    onClick = onClearAll
                ) {
                    Text(
                        text = stringResource(id = R.string.clipboard_clear_action),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = IosRed,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }
        }

        // Mode segmented control (Off / Receive / Two-Way)
        val modes = listOf(
            ClipboardMode.OFF to stringResource(id = R.string.clipboard_mode_off),
            ClipboardMode.RECEIVE_ONLY to stringResource(id = R.string.clipboard_mode_receive),
            ClipboardMode.TWO_WAY to stringResource(id = R.string.clipboard_mode_twoway)
        )

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = Surface1,
            border = androidx.compose.foundation.BorderStroke(0.5.dp, Hairline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                modes.forEach { (mode, label) ->
                    val selected = uiState.clipboardMode == mode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) Surface3 else Color.Transparent)
                            .clickable { onModeChange(mode) }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            fontSize = 12.5.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (selected) Color.White else TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        val descText = when (uiState.clipboardMode) {
            ClipboardMode.OFF -> stringResource(id = R.string.clipboard_desc_off)
            ClipboardMode.RECEIVE_ONLY -> stringResource(id = R.string.clipboard_desc_receive)
            ClipboardMode.TWO_WAY -> stringResource(id = R.string.clipboard_desc_twoway)
        }
        Text(
            text = descText,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            color = TextSecondary,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        if (uiState.clipboardMode != ClipboardMode.OFF) {
            if (uiState.clipboardMode == ClipboardMode.TWO_WAY) {
                // Push current phone clipboard
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Surface2,
                    onClick = onPushPhoneClipboard,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_content_copy),
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                            tint = Color.White.copy(alpha = 0.85f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(id = R.string.clipboard_send_phone_action),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                    }
                }

                // Quick text sharing input row
                var customText by remember { mutableStateOf("") }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = customText,
                        onValueChange = { customText = it },
                        placeholder = {
                            Text(
                                text = stringResource(id = R.string.clipboard_custom_input_hint),
                                fontSize = 12.sp
                            )
                        },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp)
                    )

                    Button(
                        onClick = {
                            if (customText.isNotBlank()) {
                                onSendCustomText(customText)
                                customText = ""
                            }
                        },
                        enabled = customText.isNotBlank(),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = stringResource(id = R.string.clipboard_send_text_button),
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }

            // Session items (newest first)
            if (uiState.clipboardItems.isEmpty()) {
                Text(
                    text = stringResource(id = R.string.clipboard_empty_history),
                    fontSize = 12.sp,
                    color = TextSecondary.copy(alpha = 0.7f),
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                )
            } else {
                uiState.clipboardItems.asReversed().forEach { item ->
                    ClipboardItemRow(
                        item = item,
                        onCopy = { onCopyItem(item.text) },
                        onDelete = { onDeleteItem(item.id) }
                    )
                }
            }

            // RAM-only privacy note
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, end = 4.dp, top = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_lock),
                    contentDescription = null,
                    modifier = Modifier.size(13.dp),
                    tint = TextSecondary.copy(alpha = 0.7f)
                )
                Text(
                    text = stringResource(id = R.string.clipboard_privacy_note),
                    fontSize = 11.sp,
                    color = TextSecondary.copy(alpha = 0.7f)
                )
            }
        }
    }
}

@Composable
private fun ClipboardItemRow(
    item: ClipboardItem,
    onCopy: () -> Unit,
    onDelete: () -> Unit
) {
    val isPhone = item.source == ClipboardSessionStore.SOURCE_PHONE
    val sourceLabel = if (isPhone) stringResource(id = R.string.clipboard_source_phone) else stringResource(id = R.string.clipboard_source_web)
    val formattedTime = remember(item.timestamp) {
        java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date(item.timestamp))
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Surface1,
        border = androidx.compose.foundation.BorderStroke(0.5.dp, Hairline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (isPhone) IosBlue.copy(alpha = 0.18f) else IosGreen.copy(alpha = 0.18f)
                    ) {
                        Text(
                            text = sourceLabel,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isPhone) IosBlue else IosGreen,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }

                    Text(
                        text = formattedTime.toAsciiDigits(),
                        fontSize = 11.sp,
                        color = TextSecondary
                    )
                }

                Text(
                    text = item.text,
                    fontSize = 13.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    fontFamily = FontFamily.Monospace,
                    color = Color.White
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onCopy,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_content_copy),
                        contentDescription = stringResource(id = R.string.clipboard_copy_action),
                        modifier = Modifier.size(16.dp),
                        tint = IosBlue
                    )
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = stringResource(id = R.string.clipboard_clear_action),
                        modifier = Modifier.size(16.dp),
                        tint = IosRed.copy(alpha = 0.85f)
                    )
                }
            }
        }
    }
}

/** Floating frosted dock: transport pill, inspector and settings. */
@Composable
private fun FloatingDock(
    mode: ConnectionMode,
    onOpenInspector: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(50),
            color = Surface2.copy(alpha = 0.88f),
            border = androidx.compose.foundation.BorderStroke(0.5.dp, HairlineStrong),
            shadowElevation = 18.dp
        ) {
            Row(
                modifier = Modifier.padding(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Transport selector pill
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.White.copy(alpha = 0.09f),
                    onClick = onOpenInspector
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_broadcast),
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                            tint = if (mode == ConnectionMode.DISCONNECTED) TextSecondary else IosGreen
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
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowUp,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = Color.White.copy(alpha = 0.6f)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(2.dp))

                IconButton(onClick = onOpenInspector, modifier = Modifier.size(42.dp)) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_server_notification),
                        contentDescription = stringResource(id = R.string.network_server_status_title),
                        modifier = Modifier.size(19.dp),
                        tint = Color.White.copy(alpha = 0.9f)
                    )
                }

                IconButton(onClick = onOpenSettings, modifier = Modifier.size(42.dp)) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = stringResource(id = R.string.settings_title),
                        modifier = Modifier.size(19.dp),
                        tint = Color.White.copy(alpha = 0.9f)
                    )
                }
            }
        }
    }
}

/** Connection inspector as an iOS-style bottom sheet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InspectorSheet(
    uiState: HomeUiState,
    isLandscape: Boolean,
    onDismiss: () -> Unit,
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
        containerColor = Surface1,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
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
                        letterSpacing = (-0.3).sp
                    )
                    InspectorModeBadge(mode = mode)
                }
            }

            InspectorDiagnosticContent(
                mode = mode,
                interfaceName = interfaceName,
                endpoint = endpoint,
                showTip = true
            )

            Button(
                onClick = onOpenHotspotSettings,
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(vertical = 14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(id = R.string.open_hotspot_settings),
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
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
    showTip: Boolean = true
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Surface2.copy(alpha = 0.7f),
        border = androidx.compose.foundation.BorderStroke(0.5.dp, Hairline),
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
                    color = TextSecondary
                )
                Text(
                    text = "$interfaceName • $endpoint".toAsciiDigits(),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    color = IosBlue,
                    maxLines = 1,
                    modifier = Modifier.basicMarquee()
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.5.dp)
                    .background(HairlineStrong)
            )

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(id = R.string.connection_topology_label),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextSecondary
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
                    color = if (mode == ConnectionMode.HOTSPOT_DIRECT || mode == ConnectionMode.USB_TETHERING) IosGreen else Color.White,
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
                    color = TextSecondary,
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
                .background(Surface1)
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Text(
                text = stringResource(id = R.string.guidance_wifi_tip),
                fontSize = 11.sp,
                color = TextSecondary,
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
            IosGreen.copy(alpha = 0.14f),
            IosGreen
        )
        ConnectionMode.USB_TETHERING -> Triple(
            stringResource(id = R.string.usb_tethering_mode_active),
            IosGreen.copy(alpha = 0.14f),
            IosGreen
        )
        ConnectionMode.WIFI_ROUTER -> Triple(
            stringResource(id = R.string.wifi_router_mode),
            Surface2,
            Color.White
        )
        ConnectionMode.DISCONNECTED -> Triple(
            stringResource(id = R.string.server_disconnected),
            IosRed.copy(alpha = 0.14f),
            IosRed
        )
    }

    // Mode-matching icon replaces the emoji that used to be embedded in the label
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

@Composable
private fun PulsingStatusDot(
    modifier: Modifier = Modifier,
    color: Color = IosGreen,
    pulse: Boolean = true
) {
    val dotAlpha = if (pulse) {
        val infiniteTransition = rememberInfiniteTransition(label = "pulseDotTransition")
        val animated by infiniteTransition.animateFloat(
            initialValue = 0.3f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 800, easing = androidx.compose.animation.core.FastOutSlowInEasing),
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
        color = IosRed.copy(alpha = 0.14f),
        border = androidx.compose.foundation.BorderStroke(0.5.dp, IosRed.copy(alpha = 0.35f)),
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
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(id = R.string.storage_permission_banner_description),
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = Color.White.copy(alpha = 0.8f)
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color.White,
                onClick = onRequestAccess
            ) {
                Text(
                    text = stringResource(id = R.string.grant_access),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.Black,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun ServerExitConfirmDialog(
    isLandscape: Boolean,
    onKeepInBackground: () -> Unit,
    onStopAndExit: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .widthIn(max = if (isLandscape) 840.dp else 420.dp)
            .fillMaxWidth(if (isLandscape) 0.88f else 0.90f),
        shape = RoundedCornerShape(28.dp),
        containerColor = Surface2,
        title = {
            Text(
                text = stringResource(id = R.string.exit_dialog_title),
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp
            )
        },
        text = {
            Text(
                text = stringResource(id = R.string.exit_dialog_message),
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = TextSecondary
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
                    onClick = onDismiss,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(text = stringResource(id = R.string.cancel), fontSize = 13.sp)
                }

                OutlinedButton(
                    onClick = onKeepInBackground,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = stringResource(id = R.string.run_in_background),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Button(
                    onClick = onStopAndExit,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = IosRed,
                        contentColor = Color.White
                    )
                ) {
                    Text(
                        text = stringResource(id = R.string.stop_and_exit),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        },
        dismissButton = {}
    )
}

private fun Context.findActivity(): Activity? {
    var currentContext = this
    while (currentContext is ContextWrapper) {
        if (currentContext is Activity) return currentContext
        currentContext = currentContext.baseContext
    }
    return null
}
