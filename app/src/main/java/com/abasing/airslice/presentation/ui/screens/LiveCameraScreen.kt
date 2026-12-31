package com.abasing.airslice.presentation.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.abasing.airslice.R
import com.abasing.airslice.data.camera.LiveCameraManager
import com.abasing.airslice.data.camera.LiveCameraProfiles
import com.abasing.airslice.presentation.state.LiveCameraUiState
import com.abasing.airslice.presentation.state.LiveCameraViewModel
import com.abasing.airslice.presentation.ui.theme.AppColors
import kotlinx.coroutines.delay

/**
 * Live Camera host screen: shows the phone's own camera preview while the
 * stream is armed, the connected desktop, live statistics, and the controls
 * (switch camera, mirror, resolution, quality). The camera itself is owned by
 * [com.abasing.airslice.service.LiveCameraService]; this screen only attaches
 * a preview surface to it.
 */
@Composable
fun LiveCameraScreen(
    onNavigateBack: () -> Unit,
    viewModel: LiveCameraViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val view = LocalView.current
    var copyConfirmed by remember { mutableStateOf(false) }

    BackHandler { onNavigateBack() }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshPermissionState()
        if (granted) {
            viewModel.start(context)
        }
    }

    // The screen stays awake while a stream is armed so the user can keep an
    // eye on what the PC sees.
    DisposableEffect(uiState.phase) {
        view.keepScreenOn = uiState.phase == LiveCameraManager.Phase.STREAMING ||
            uiState.phase == LiveCameraManager.Phase.WAITING_FOR_CLIENT
        onDispose { view.keepScreenOn = false }
    }

    // Lock the phone controls to the current rotation while the screen is
    // open: mid-stream rotation of the phone UI is disruptive, and the
    // desktop view follows the device's physical tilt through the manager's
    // orientation listener regardless of this lock. Restored on exit.
    DisposableEffect(Unit) {
        val activity = context as? android.app.Activity
        val previous = activity?.requestedOrientation
        activity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LOCKED
        onDispose {
            activity?.requestedOrientation =
                previous ?: android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    LaunchedEffect(copyConfirmed) {
        if (copyConfirmed) {
            delay(1600)
            copyConfirmed = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onNavigateBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(id = R.string.live_camera_back),
                        tint = AppColors.TextPrimary
                    )
                }
                Text(
                    text = stringResource(id = R.string.live_camera_title),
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
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                StatusBanner(uiState)

                PreviewCard(
                    uiState = uiState,
                    onGrantPermission = {
                        if (ContextCompat.checkSelfPermission(
                                context, android.Manifest.permission.CAMERA
                            ) == PackageManager.PERMISSION_GRANTED
                        ) {
                            viewModel.start(context)
                        } else {
                            permissionLauncher.launch(android.Manifest.permission.CAMERA)
                        }
                    },
                    onStart = { viewModel.start(context) },
                    onStop = { viewModel.stop(context) },
                    attachPreview = { previewView -> viewModel.attachPreviewView(previewView) },
                    detachPreview = { viewModel.detachPreviewView() }
                )

                if (uiState.phase == LiveCameraManager.Phase.STREAMING ||
                    uiState.phase == LiveCameraManager.Phase.WAITING_FOR_CLIENT
                ) {
                    StreamControls(
                        uiState = uiState,
                        onSwitchCamera = { viewModel.switchCamera() },
                        onToggleMirror = { viewModel.toggleMirror() },
                        onTorch = { viewModel.setTorch(!uiState.torchOn) },
                        onProfile = { viewModel.setProfile(it) },
                        onQuality = { viewModel.setQuality(it) }
                    )
                }

                ConnectionInfoCard(
                    uiState = uiState,
                    copied = copyConfirmed,
                    onCopy = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
                            as ClipboardManager
                        clipboard.setPrimaryClip(
                            ClipData.newPlainText(
                                "AirSlice Live Camera",
                                viewModel.connectionInfoText()
                            )
                        )
                        copyConfirmed = true
                    }
                )
            }
        }
    }
}

@Composable
private fun StatusBanner(uiState: LiveCameraUiState) {
    if (uiState.error != null) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = AppColors.TintRed,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(AppColors.IosRed)
                )
                Text(
                    text = uiState.error,
                    fontSize = 13.sp,
                    color = AppColors.TextPrimary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        return
    }
    if (uiState.phase == LiveCameraManager.Phase.WAITING_FOR_CLIENT && !uiState.serverRunning) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = AppColors.TintAmber,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = stringResource(id = R.string.live_camera_hint_server),
                fontSize = 13.sp,
                color = AppColors.TextPrimary,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
            )
        }
    }
}

@Composable
private fun PreviewCard(
    uiState: LiveCameraUiState,
    onGrantPermission: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    attachPreview: (PreviewView) -> Unit,
    detachPreview: () -> Unit
) {
    val running = uiState.phase == LiveCameraManager.Phase.STREAMING ||
        uiState.phase == LiveCameraManager.Phase.WAITING_FOR_CLIENT

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = AppColors.Surface1,
        border = BorderStroke(0.5.dp, AppColors.HairlineStrong),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(3f / 4f)
                    .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                    .background(Color.Black)
            ) {
                if (running && uiState.hasCameraPermission && uiState.localPreviewAvailable) {
                    CameraPreview(
                        mirror = uiState.mirrorPreview &&
                            uiState.cameraId == LiveCameraManager.CAMERA_FRONT,
                        attachPreview = attachPreview,
                        detachPreview = detachPreview
                    )
                } else {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PhotoCamera,
                            contentDescription = null,
                            tint = AppColors.TextTertiary,
                            modifier = Modifier.size(40.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = when {
                                !uiState.hasCameraPermission ->
                                    stringResource(id = R.string.live_camera_permission_needed)
                                running && !uiState.localPreviewAvailable ->
                                    stringResource(id = R.string.live_camera_preview_unavailable)
                                else -> stringResource(id = R.string.live_camera_card_summary)
                            },
                            fontSize = 13.sp,
                            color = AppColors.TextSecondary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 32.dp)
                        )
                    }
                }

                if (uiState.phase == LiveCameraManager.Phase.STREAMING) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(12.dp)
                    ) {
                        Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.55f)) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(AppColors.IosRed)
                                )
                                Text(
                                    text = "LIVE",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    letterSpacing = 0.8.sp
                                )
                            }
                        }
                    }
                }
            }

            Column(modifier = Modifier.padding(16.dp)) {
                if (running) {
                    StatusLine(uiState)
                    if (uiState.phase == LiveCameraManager.Phase.STREAMING) {
                        Spacer(Modifier.height(6.dp))
                        StatsLine(uiState)
                    }
                    Spacer(Modifier.height(12.dp))
                    PrimaryAction(
                        text = stringResource(id = R.string.live_camera_stop),
                        containerColor = AppColors.IosRed,
                        contentColor = Color.White,
                        onClick = onStop
                    )
                } else if (uiState.hasCameraPermission) {
                    PrimaryAction(
                        text = stringResource(id = R.string.live_camera_start),
                        containerColor = AppColors.IosBlue,
                        contentColor = Color.White,
                        onClick = onStart
                    )
                } else {
                    PrimaryAction(
                        text = stringResource(id = R.string.live_camera_start),
                        containerColor = AppColors.IosBlue,
                        contentColor = Color.White,
                        onClick = onGrantPermission
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusLine(uiState: LiveCameraUiState) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(
                    when (uiState.phase) {
                        LiveCameraManager.Phase.STREAMING -> AppColors.IosGreen
                        else -> AppColors.IosAmber
                    }
                )
        )
        Text(
            text = when (uiState.phase) {
                LiveCameraManager.Phase.STREAMING ->
                    uiState.clientName?.let {
                        stringResource(id = R.string.live_camera_streaming_to, it)
                    } ?: stringResource(id = R.string.live_camera_streaming_default)
                else -> stringResource(id = R.string.live_camera_waiting)
            },
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = AppColors.TextPrimary
        )
    }
}

@Composable
private fun StatsLine(uiState: LiveCameraUiState) {
    val resolution = if (uiState.streamWidth > 0) {
        "${uiState.streamWidth}×${uiState.streamHeight} @ ${uiState.streamFps}"
    } else {
        "—"
    }
    val stats = stringResource(
        id = R.string.live_camera_stats_format,
        resolution,
        uiState.encodedFps,
        uiState.bitrateMbps
    )
    Text(
        text = if (uiState.droppedFrames > 0) {
            "$stats · " + stringResource(
                id = R.string.live_camera_dropped_frames, uiState.droppedFrames
            )
        } else {
            stats
        },
        fontSize = 12.5.sp,
        color = AppColors.TextSecondary
    )
}

@Composable
private fun PrimaryAction(
    text: String,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        modifier = Modifier
            .fillMaxWidth()
            .height(46.dp)
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = text,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = contentColor
            )
        }
    }
}

@Composable
private fun CameraPreview(
    mirror: Boolean,
    attachPreview: (PreviewView) -> Unit,
    detachPreview: () -> Unit
) {
    val context = LocalContext.current
    val previewView = remember { PreviewView(context) }
    DisposableEffect(previewView) {
        attachPreview(previewView)
        onDispose { detachPreview() }
    }
    AndroidView(
        factory = { previewView },
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { scaleX = if (mirror) -1f else 1f }
    )
}

@Composable
private fun StreamControls(
    uiState: LiveCameraUiState,
    onSwitchCamera: () -> Unit,
    onToggleMirror: () -> Unit,
    onTorch: () -> Unit,
    onProfile: (String) -> Unit,
    onQuality: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ControlTile(
                icon = { Icon(Icons.Filled.Cameraswitch, null, tint = AppColors.TextPrimary) },
                label = stringResource(id = R.string.live_camera_switch_camera),
                enabled = uiState.availableCameras.size > 1,
                onClick = onSwitchCamera,
                modifier = Modifier.weight(1f)
            )
            ControlTile(
                icon = { Icon(Icons.Filled.Flip, null, tint = AppColors.TextPrimary) },
                label = stringResource(id = R.string.live_camera_mirror) +
                    if (uiState.mirrorPreview) " ✓" else "",
                enabled = true,
                onClick = onToggleMirror,
                modifier = Modifier.weight(1f)
            )
            ControlTile(
                icon = {
                    Icon(
                        if (uiState.torchOn) Icons.Filled.FlashOn else Icons.Filled.FlashOff,
                        null,
                        tint = AppColors.TextPrimary
                    )
                },
                label = stringResource(id = R.string.live_camera_torch) +
                    if (uiState.torchOn) " ✓" else "",
                enabled = uiState.torchAvailable,
                onClick = onTorch,
                modifier = Modifier.weight(1f)
            )
        }

        if (uiState.supportedProfiles.size > 1) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel(stringResource(id = R.string.live_camera_profile))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    uiState.supportedProfiles.forEach { profile ->
                        SelectChip(
                            text = profile.label,
                            selected = profile.id == uiState.profileId,
                            onClick = { onProfile(profile.id) }
                        )
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel(stringResource(id = R.string.live_camera_quality))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LiveCameraProfiles.QUALITY_PRESETS.forEach { preset ->
                    SelectChip(
                        text = preset.label,
                        selected = preset.id == uiState.qualityId,
                        onClick = { onQuality(preset.id) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun ControlTile(
    icon: @Composable () -> Unit,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = AppColors.Surface2,
        border = BorderStroke(0.5.dp, AppColors.Hairline),
        modifier = modifier
            .height(44.dp)
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            icon()
            Text(
                text = label,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = if (enabled) AppColors.TextPrimary else AppColors.TextTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SelectChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (selected) AppColors.IosBlue else AppColors.Surface2,
        border = BorderStroke(
            0.5.dp,
            if (selected) AppColors.IosBlue else AppColors.Hairline
        ),
        modifier = modifier
            .height(34.dp)
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp)) {
            Text(
                text = text,
                fontSize = 12.5.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) Color.White else AppColors.TextSecondary
            )
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        color = AppColors.TextTertiary,
        letterSpacing = 0.4.sp
    )
}

@Composable
private fun ConnectionInfoCard(
    uiState: LiveCameraUiState,
    copied: Boolean,
    onCopy: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = AppColors.Surface1,
        border = BorderStroke(0.5.dp, AppColors.HairlineStrong),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = stringResource(
                    id = R.string.live_camera_connection_hint,
                    uiState.deviceName.ifBlank { "your phone" }
                ),
                fontSize = 13.sp,
                color = AppColors.TextSecondary
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = AppColors.Surface2,
                    border = BorderStroke(0.5.dp, AppColors.Hairline),
                    modifier = Modifier
                        .height(40.dp)
                        .clickable(onClick = onCopy)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (copied) Icons.Filled.Check else Icons.Filled.ContentCopy,
                            contentDescription = null,
                            tint = if (copied) AppColors.IosGreen else AppColors.TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (copied) {
                                stringResource(id = R.string.live_camera_info_copied)
                            } else {
                                stringResource(id = R.string.live_camera_copy_info)
                            },
                            fontSize = 13.sp,
                            color = if (copied) AppColors.IosGreen else AppColors.TextPrimary
                        )
                    }
                }
                if (uiState.port != null) {
                    Text(
                        text = ":${uiState.port}",
                        fontSize = 12.sp,
                        color = AppColors.TextTertiary
                    )
                }
            }
        }
    }
}
