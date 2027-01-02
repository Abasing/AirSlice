package com.abasing.airslice.presentation.ui.screens

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.HowToReg
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.abasing.airslice.BuildConfig
import com.abasing.airslice.R
import com.abasing.airslice.domain.model.AppLanguage
import com.abasing.airslice.domain.model.AppTheme
import com.abasing.airslice.presentation.state.SettingsViewModel
import com.abasing.airslice.presentation.ui.theme.AppColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onNavigateBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val uriHandler = LocalUriHandler.current

    // System back must close Settings exactly like the top-left arrow: an
    // in-app pop that plays the mirrored slide-out-to-the-right transition.
    // Without this handler the gesture could fall through to the system's
    // predictive-back zoom — the "screen shrinks into itself" effect.
    BackHandler { onNavigateBack() }

    var showLanguageDialog by remember { mutableStateOf(false) }
    var showPortDialog by remember { mutableStateOf(false) }
    var showNameDialog by remember { mutableStateOf(false) }
    var expandedSharedFolders by remember { mutableStateOf(false) }
    // Individual-file browser (Task 4.3): the folder whose files are shown.
    var filePickerFolder by remember { mutableStateOf<String?>(null) }
    // Local app lock passcode setup dialog (Task 4.1).
    var showAppLockSetup by remember { mutableStateOf(false) }
    // Blocklist manager row expansion inside the Connection group card.
    var expandedBlocked by remember { mutableStateOf(false) }

    if (showNameDialog) {
        NameDialog(
            currentName = uiState.deviceName,
            fallbackName = Build.MODEL ?: "",
            onSave = { newName ->
                viewModel.setDeviceName(newName)
                showNameDialog = false
            },
            onDismiss = { showNameDialog = false }
        )
    }

    if (showLanguageDialog) {
        LanguageSelectionDialog(
            currentLanguage = uiState.appLanguage,
            onSelectLanguage = { selectedLanguage ->
                viewModel.setAppLanguage(selectedLanguage)
                showLanguageDialog = false
            },
            onDismiss = { showLanguageDialog = false }
        )
    }

    if (showPortDialog) {
        PortSelectionDialog(
            currentPort = uiState.serverPort,
            onSetPort = { newPort ->
                viewModel.setServerPort(newPort)
                showPortDialog = false
            },
            onDismiss = { showPortDialog = false }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(id = R.string.settings_title),
                        fontWeight = FontWeight.Bold,
                        fontSize = 22.sp
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {

            // Section 1: Connection & Access — the PIN gate, one-tap approval,
            // incoming files, discovery (Private Stream), the port and the
            // blocklist share ONE grouped container: a single rounded surface
            // with hairline row dividers, exactly the treatment the guest web
            // UI uses for its "Dates" grouping.
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(id = R.string.section_sharing),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 4.dp)
                )

                // Shared Folders — restrict what guests can see. Its own card
                // because it carries the expandable folder picker.
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = AppColors.Surface1),
                    border = BorderStroke(0.5.dp, AppColors.Hairline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        ListItem(
                            headlineContent = {
                                Text(
                                    text = stringResource(id = R.string.shared_folders_title),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp
                                )
                            },
                            supportingContent = {
                                val scopeText = if (uiState.sharedFolders.isEmpty()) {
                                    stringResource(id = R.string.shared_folders_summary_all)
                                } else {
                                    stringResource(
                                        id = R.string.shared_folders_summary_count,
                                        uiState.sharedFolders.size
                                    )
                                }
                                Text(
                                    text = if (uiState.sharedFiles.isEmpty()) scopeText
                                    else scopeText + " • " + stringResource(
                                        id = R.string.shared_files_count_format,
                                        uiState.sharedFiles.size
                                    ),
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            leadingContent = {
                                SettingsRowIcon {
                                    Icon(
                                        imageVector = Icons.Filled.Folder,
                                        contentDescription = "Shared Folders",
                                        modifier = Modifier.size(20.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            },
                            trailingContent = {
                                Text(
                                    text = stringResource(
                                        id = if (expandedSharedFolders) R.string.shared_folders_hide
                                        else R.string.shared_folders_pick
                                    ),
                                    color = MaterialTheme.colorScheme.primary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            },
                            modifier = Modifier.clickable { expandedSharedFolders = !expandedSharedFolders }
                        )

                        if (expandedSharedFolders) {
                            Column(
                                modifier = Modifier.padding(bottom = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(0.dp)
                            ) {
                                if (uiState.topLevelFolders.isEmpty()) {
                                    Text(
                                        text = stringResource(id = R.string.shared_folders_none_found),
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                    )
                                }
                                uiState.topLevelFolders.forEach { folderPath ->
                                    val folderName = folderPath.substringAfterLast('/')
                                    val checked = folderPath in uiState.sharedFolders
                                    // Row tap = browse the folder's individual
                                    // files; the checkbox shares the whole folder.
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { filePickerFolder = folderPath }
                                            .padding(horizontal = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = folderName,
                                                fontSize = 14.sp,
                                                fontWeight = if (checked) FontWeight.Bold else FontWeight.Normal,
                                                color = if (checked) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = stringResource(id = R.string.shared_files_browse),
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                        Checkbox(
                                            checked = checked,
                                            onCheckedChange = { viewModel.toggleSharedFolder(folderPath) }
                                        )
                                    }
                                }
                                if (uiState.sharedFolders.isNotEmpty()) {
                                    TextButton(
                                        onClick = { viewModel.clearSharedFolders() },
                                        modifier = Modifier.padding(horizontal = 8.dp)
                                    ) {
                                        Text(text = stringResource(id = R.string.shared_folders_share_all))
                                    }
                                }
                            }
                        }
                    }
                }

                // Local app lock passcode setup (Task 4.1).
                if (showAppLockSetup) {
                    AppLockSetupDialog(
                        onSave = { secret, biometrics ->
                            viewModel.setAppLock(secret, biometrics) { showAppLockSetup = false }
                        },
                        onDismiss = { showAppLockSetup = false }
                    )
                }

                // Individual-file browser (Task 4.3): pick specific photos,
                // videos or documents without opening their whole folder.
                filePickerFolder?.let { root ->
                    SharedFilePickerSheet(
                        rootFolder = root,
                        sharedFiles = uiState.sharedFiles,
                        listEntries = { path -> viewModel.listPickerEntries(path) },
                        onToggleFile = { viewModel.toggleSharedFile(it) },
                        onClearFiles = { viewModel.clearSharedFiles() },
                        onDismiss = { filePickerFolder = null }
                    )
                }

                // The grouped access panel: every guest-gate control on one
                // shared background.
                SettingsGroupCard {
                    // Local app lock (Task 4.1): protects THIS app, distinct
                    // from the pairing PIN below which protects the network.
                    SettingsSwitchRow(
                        icon = {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_lock),
                                contentDescription = "App lock",
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        title = stringResource(id = R.string.app_lock_title),
                        subtitle = if (uiState.appLockEnabled) {
                            stringResource(id = R.string.app_lock_enabled_desc)
                        } else {
                            stringResource(id = R.string.app_lock_disabled_desc)
                        },
                        checked = uiState.appLockEnabled,
                        onCheckedChange = { enabled ->
                            if (enabled) showAppLockSetup = true else viewModel.clearAppLock()
                        }
                    )

                    if (uiState.appLockEnabled) {
                        SettingsGroupDivider()
                        SettingsSwitchRow(
                            icon = {
                                Icon(
                                    imageVector = Icons.Filled.Fingerprint,
                                    contentDescription = "Biometric unlock",
                                    modifier = Modifier.size(20.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            },
                            title = stringResource(id = R.string.app_lock_biometric_title),
                            subtitle = stringResource(id = R.string.app_lock_biometric_desc),
                            checked = uiState.biometricUnlock,
                            onCheckedChange = { viewModel.setBiometricUnlock(it) }
                        )
                    }

                    SettingsGroupDivider()

                    SettingsSwitchRow(
                        icon = {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_lock),
                                contentDescription = "Security",
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        title = stringResource(id = R.string.require_pin_title),
                        subtitle = stringResource(id = R.string.require_pin_desc),
                        checked = uiState.requirePinAuth,
                        onCheckedChange = { viewModel.setRequirePinAuth(it) }
                    )

                    SettingsGroupDivider()

                    // One-tap sign-in: the host explicitly approves every new
                    // guest after the PIN phase; trusted devices skip it.
                    SettingsSwitchRow(
                        icon = {
                            Icon(
                                imageVector = Icons.Filled.HowToReg,
                                contentDescription = "Approval",
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        title = stringResource(id = R.string.connection_approval_title),
                        subtitle = stringResource(id = R.string.connection_approval_desc),
                        checked = uiState.connectionApprovalRequired,
                        onCheckedChange = { viewModel.setConnectionApprovalRequired(it) }
                    )

                    SettingsGroupDivider()

                    SettingsSwitchRow(
                        icon = {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_upload),
                                contentDescription = "Incoming Files",
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        title = stringResource(id = R.string.accept_incoming_title),
                        subtitle = stringResource(id = R.string.accept_incoming_desc),
                        checked = uiState.acceptIncomingFiles,
                        onCheckedChange = { viewModel.setAcceptIncomingFiles(it) }
                    )

                    SettingsGroupDivider()

                    // Private Stream — opt out of automatic LAN discovery
                    // (UDP + mDNS stay silent); manual address + PIN still work.
                    SettingsSwitchRow(
                        icon = {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_lock),
                                contentDescription = "Private Stream",
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        title = stringResource(id = R.string.private_stream_title),
                        subtitle = stringResource(id = R.string.private_stream_desc),
                        checked = uiState.privateStream,
                        onCheckedChange = { viewModel.setPrivateStream(it) }
                    )

                    SettingsGroupDivider()

                    // Server port — value row with the live port number.
                    val portAscii = uiState.serverPort.toString().toAsciiDigits()
                    SettingsRow(
                        icon = {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_numbers),
                                contentDescription = "Port",
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        title = stringResource(id = R.string.server_port_title),
                        subtitle = stringResource(id = R.string.server_port_desc_format, portAscii),
                        onClick = { showPortDialog = true }
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = null,
                            modifier = Modifier
                                .size(16.dp)
                                .rotate(180f),
                            tint = AppColors.TextTertiary
                        )
                    }

                    SettingsGroupDivider()

                    // Blocklist manager: expand to see (and unblock) every
                    // blacklisted guest address.
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { expandedBlocked = !expandedBlocked }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            SettingsRowIcon {
                                Icon(
                                    imageVector = Icons.Filled.Block,
                                    contentDescription = "Blocked devices",
                                    modifier = Modifier.size(20.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(id = R.string.blocked_devices_title),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.5.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (uiState.blockedClientIps.isEmpty()) {
                                        stringResource(id = R.string.blocked_devices_summary_zero)
                                    } else {
                                        stringResource(
                                            id = R.string.blocked_devices_summary_format,
                                            uiState.blockedClientIps.size.toString().toAsciiDigits()
                                        )
                                    },
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(16.dp)
                                    .rotate(if (expandedBlocked) 90f else 180f),
                                tint = AppColors.TextTertiary
                            )
                        }

                        androidx.compose.animation.AnimatedVisibility(
                            visible = expandedBlocked,
                            enter = androidx.compose.animation.expandVertically(
                                animationSpec = tween(220, easing = FastOutSlowInEasing)
                            ) + androidx.compose.animation.fadeIn(tween(180)),
                            exit = androidx.compose.animation.shrinkVertically(
                                animationSpec = tween(200, easing = FastOutSlowInEasing)
                            ) + androidx.compose.animation.fadeOut(tween(140))
                        ) {
                            Column(modifier = Modifier.padding(bottom = 10.dp)) {
                                if (uiState.blockedClientIps.isEmpty()) {
                                    Text(
                                        text = stringResource(id = R.string.blocked_devices_none),
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                    )
                                } else {
                                    uiState.blockedClientIps.sorted().forEach { ip ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = ip.toAsciiDigits(),
                                                fontSize = 13.sp,
                                                fontFamily = FontFamily.Monospace,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.weight(1f)
                                            )
                                            TextButton(onClick = { viewModel.unblockClientIp(ip) }) {
                                                Text(
                                                    text = stringResource(id = R.string.unblock_action),
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Section 2: Server & File Preferences
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(id = R.string.section_server_files),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 4.dp)
                )

                SettingsGroupCard {
                    // Device name: editing re-announces to the network live.
                    SettingsRow(
                        icon = {
                            Icon(
                                imageVector = Icons.Filled.Badge,
                                contentDescription = "Device name",
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        title = stringResource(id = R.string.device_name_title),
                        subtitle = uiState.deviceName.ifBlank { Build.MODEL ?: "" },
                        onClick = { showNameDialog = true }
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = null,
                            modifier = Modifier
                                .size(16.dp)
                                .rotate(180f),
                            tint = AppColors.TextTertiary
                        )
                    }

                    SettingsGroupDivider()

                    SettingsSwitchRow(
                        icon = {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_stay_current_portrait),
                                contentDescription = "Keep Screen On",
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        title = stringResource(id = R.string.keep_screen_on_title),
                        subtitle = stringResource(id = R.string.keep_screen_on_desc),
                        checked = uiState.keepScreenOn,
                        onCheckedChange = { viewModel.setKeepScreenOn(it) }
                    )

                    SettingsGroupDivider()

                    SettingsSwitchRow(
                        icon = {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_visibility),
                                contentDescription = "Hidden Files",
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        title = stringResource(id = R.string.show_hidden_title),
                        subtitle = stringResource(id = R.string.show_hidden_desc),
                        checked = uiState.showHiddenFiles,
                        onCheckedChange = { viewModel.setShowHiddenFiles(it) }
                    )

                    SettingsGroupDivider()

                    SettingsSwitchRow(
                        icon = {
                            Icon(
                                imageVector = Icons.Filled.Animation,
                                contentDescription = "Disable Animations",
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        title = stringResource(id = R.string.disable_animations_title),
                        subtitle = stringResource(id = R.string.disable_animations_desc),
                        checked = uiState.disableAnimations,
                        onCheckedChange = { viewModel.setDisableAnimations(it) }
                    )

                    SettingsGroupDivider()

                    SettingsSwitchRow(
                        icon = {
                            Icon(
                                imageVector = Icons.Filled.Vibration,
                                contentDescription = "Disable Vibrations",
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        title = stringResource(id = R.string.disable_vibrations_title),
                        subtitle = stringResource(id = R.string.disable_vibrations_desc),
                        checked = uiState.disableVibrations,
                        onCheckedChange = { viewModel.setDisableVibrations(it) }
                    )
                }
            }

            // Section 3: Appearance & Language — theme and auto-off ride the
            // SAME grouped card (one shared background, hairline divider),
            // and both use inline segmented controls instead of dialogs.
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(id = R.string.section_appearance),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 4.dp)
                )

                SettingsGroupCard {
                    // Theme: System / Light / Dark chips, no dialog hop.
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SettingsRowIcon {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_palette),
                                    contentDescription = "Theme Icon",
                                    modifier = Modifier.size(20.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(id = R.string.theme_setting_title),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.5.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(id = uiState.appTheme.titleRes),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            SlidingChipRow(
                                labels = AppTheme.entries.map { stringResource(id = it.titleRes) },
                                selectedIndex = AppTheme.entries.indexOfFirst { it == uiState.appTheme },
                                onSelectIndex = { index -> viewModel.setAppTheme(AppTheme.entries[index]) }
                            )
                        }
                    }

                    SettingsGroupDivider()

                    // Auto-off: same inline chip selector, now sharing the
                    // theme's grouped background.
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SettingsRowIcon {
                                Icon(
                                    imageVector = Icons.Filled.Timer,
                                    contentDescription = "Auto off",
                                    modifier = Modifier.size(20.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(id = R.string.auto_off_title),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.5.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (uiState.autoOffIdleMinutes <= 0) {
                                        stringResource(id = R.string.auto_off_state_never)
                                    } else {
                                        stringResource(
                                            id = R.string.auto_off_state_format,
                                            formatAutoOffMinutes(uiState.autoOffIdleMinutes)
                                        )
                                    },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    lineHeight = 16.sp
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            SlidingChipRow(
                                labels = listOf(0, 5, 10, 30, 60).map { formatAutoOffMinutes(it) },
                                selectedIndex = listOf(0, 5, 10, 30, 60).indexOf(uiState.autoOffIdleMinutes)
                                    .let { if (it < 0) 0 else it },
                                onSelectIndex = { index -> viewModel.setAutoOffIdleMinutes(listOf(0, 5, 10, 30, 60)[index]) }
                            )
                        }
                    }

                    SettingsGroupDivider()

                    // Concurrent-guest cap, enforced by the server at pair and
                    // approval time (1..4, default 2 — protects battery/heat).
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SettingsRowIcon {
                            Icon(
                                imageVector = Icons.Filled.Smartphone,
                                contentDescription = "Guest limit",
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(id = R.string.max_guests_title),
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.5.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(
                                    id = R.string.max_guests_state_format,
                                    uiState.maxConcurrentGuests
                                ),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                lineHeight = 16.sp
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        SlidingChipRow(
                            labels = listOf(1, 2, 3, 4).map { it.toString() },
                            selectedIndex = listOf(1, 2, 3, 4).indexOf(uiState.maxConcurrentGuests)
                                .let { if (it < 0) 1 else it },
                            onSelectIndex = { index -> viewModel.setMaxConcurrentGuests(listOf(1, 2, 3, 4)[index]) }
                        )
                    }
                }

                // Allowed client types (Task 6.6): which guest kinds may pair.
                SettingsGroupCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(11.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            SettingsRowIcon {
                                Icon(
                                    imageVector = Icons.Filled.Devices,
                                    contentDescription = "Allowed clients",
                                    modifier = Modifier.size(20.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(id = R.string.allowed_clients_title),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.5.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(id = R.string.allowed_clients_summary),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    lineHeight = 16.sp
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            AllowedClientChips(
                                allowed = uiState.allowedClientTypes,
                                onToggle = { viewModel.toggleClientType(it) }
                            )
                        }
                    }
                }

                // Language keeps its selection dialog behind a value row.
                SettingsGroupCard {
                    SettingsRow(
                        icon = {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_language),
                                contentDescription = "Language Icon",
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        title = stringResource(id = R.string.language_setting_title),
                        subtitle = stringResource(id = uiState.appLanguage.titleRes),
                        onClick = { showLanguageDialog = true }
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = null,
                            modifier = Modifier
                                .size(16.dp)
                                .rotate(180f),
                            tint = AppColors.TextTertiary
                        )
                    }
                }
            }

            // Section 4: About Section
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(id = R.string.section_about),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 4.dp)
                )

                SettingsGroupCard {
                    SettingsRow(
                        icon = {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_public),
                                contentDescription = "GitHub",
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        title = stringResource(id = R.string.github_title),
                        subtitle = stringResource(id = R.string.github_url_display),
                        onClick = {
                            try {
                                uriHandler.openUri("https://github.com/Abasing/AirSlice")
                            } catch (_: Exception) {
                                // Fallback
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = null,
                            modifier = Modifier
                                .size(16.dp)
                                .rotate(180f),
                            tint = AppColors.TextTertiary
                        )
                    }
                }
            }

            // Professional App Version & Info Footer
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 24.dp, bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_app_logo),
                    contentDescription = "App Logo",
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                )

                Text(
                    text = stringResource(id = R.string.app_name),
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )

                val cleanVersion = BuildConfig.VERSION_NAME.removeSuffix("-debug")
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(
                        text = "v${cleanVersion.toAsciiDigits()}",
                        style = MaterialTheme.typography.bodySmall.copy(
                            localeList = androidx.compose.ui.text.intl.LocaleList("en"),
                            fontFeatureSettings = "tnum"
                        ),
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))

                Text(
                    text = stringResource(id = R.string.app_features),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.outline,
                    textAlign = TextAlign.Center
                )
            }

        }
    }
}

/** 40dp tinted circle behind every settings row icon — the iOS settings look. */
@Composable
private fun SettingsRowIcon(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

/**
 * One grouped card for several settings rows: a single rounded surface with
 * one border, so sibling rows read as a family — the web guest UI's "Dates"
 * grouping, brought to the app's settings.
 */
@Composable
private fun SettingsGroupCard(content: @Composable ColumnScope.() -> Unit) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = AppColors.Surface1),
        border = BorderStroke(0.5.dp, AppColors.Hairline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(content = content)
    }
}

/** Hairline divider between rows of a [SettingsGroupCard], inset past the icon. */
@Composable
private fun SettingsGroupDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 62.dp)
            .height(0.5.dp)
            .background(AppColors.HairlineStrong)
    )
}

/** A settings row: leading icon, title + subtitle, optional trailing slot. */
@Composable
private fun SettingsRow(
    icon: @Composable () -> Unit,
    title: String,
    subtitle: String,
    onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = {}
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SettingsRowIcon(icon)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontWeight = FontWeight.Bold,
                fontSize = 15.5.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        trailing()
    }
}

/** Switch row of a [SettingsGroupCard] — a [SettingsRow] whose trailing is a Switch. */
@Composable
private fun SettingsSwitchRow(
    icon: @Composable () -> Unit,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    SettingsRow(
        icon = icon,
        title = title,
        subtitle = subtitle
    ) {
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}
@Composable
private fun LanguageSelectionDialog(
    currentLanguage: AppLanguage,
    onSelectLanguage: (AppLanguage) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(id = R.string.language_dialog_title),
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectableGroup()
            ) {
                AppLanguage.entries.forEach { lang ->
                    val isSelected = lang == currentLanguage
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = isSelected,
                                onClick = { onSelectLanguage(lang) },
                                role = Role.RadioButton
                            )
                            .padding(vertical = 12.dp, horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        RadioButton(
                            selected = isSelected,
                            onClick = null
                        )
                        Text(
                            text = stringResource(id = lang.titleRes),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(id = R.string.cancel))
            }
        }
    )
}

/** "Off" for 0, otherwise "5 min" / "10 min" / "30 min". */
@Composable
private fun formatAutoOffMinutes(minutes: Int): String {
    return if (minutes <= 0) {
        stringResource(id = R.string.auto_off_disabled)
    } else {
        stringResource(id = R.string.auto_off_minutes_format, minutes.toString())
    }
}

/**
 * Chip selector with sliding built in: the chips keep their inline look, but
 * a horizontal drag sweeps the selection across them live (the highlighted
 * chip follows the finger), so switching values is a slide, not a hunt for
 * the right tap target. Tapping a chip still selects it directly.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SharedFilePickerSheet(
    rootFolder: String,
    sharedFiles: Set<String>,
    listEntries: suspend (String) -> List<File>,
    onToggleFile: (String) -> Unit,
    onClearFiles: () -> Unit,
    onDismiss: () -> Unit
) {
    var currentPath by remember { mutableStateOf(rootFolder) }
    var entries by remember { mutableStateOf<List<File>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(currentPath) {
        loading = true
        entries = listEntries(currentPath)
        loading = false
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(id = R.string.shared_files_title),
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )
                    Text(
                        text = currentPath.substringAfterLast('/'),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (sharedFiles.isNotEmpty()) {
                    TextButton(onClick = onClearFiles) {
                        Text(text = stringResource(id = R.string.shared_files_clear), fontSize = 12.sp)
                    }
                }
            }

            if (currentPath != rootFolder) {
                TextButton(
                    onClick = {
                        currentPath = File(currentPath).parent ?: rootFolder
                    },
                    modifier = Modifier.padding(horizontal = 8.dp)
                ) {
                    Text(text = stringResource(id = R.string.folder_up_one_level), fontSize = 13.sp)
                }
            }

            if (loading) {
                Text(
                    text = stringResource(id = R.string.shared_files_loading),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
            } else {
                val visible = entries.filter { it.isDirectory || it.isFile }
                if (visible.isEmpty()) {
                    Text(
                        text = stringResource(id = R.string.folder_no_subfolders),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }
                visible.forEach { entry ->
                    if (entry.isDirectory) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { currentPath = entry.absolutePath }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Folder,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = entry.name,
                                fontSize = 14.sp,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "\u203A",
                                fontSize = 16.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        val checked = entry.absolutePath in sharedFiles
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleFile(entry.absolutePath) }
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { onToggleFile(entry.absolutePath) }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.name,
                                    fontSize = 14.sp,
                                    fontWeight = if (checked) FontWeight.Bold else FontWeight.Normal,
                                    color = if (checked) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = android.text.format.Formatter.formatShortFileSize(
                                        LocalContext.current, entry.length()
                                    ),
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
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
private fun AppLockSetupDialog(
    onSave: (secret: String, useBiometrics: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var secret by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var useBiometrics by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val context = LocalContext.current
    val biometricAvailable = remember {
        androidx.biometric.BiometricManager.from(context)
            .canAuthenticate(androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK) ==
            androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(id = R.string.app_lock_setup_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(id = R.string.onboarding_lock_body),
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = secret,
                    onValueChange = {
                        if (it.length <= 12) {
                            secret = it
                            error = ""
                        }
                    },
                    label = { Text(stringResource(id = R.string.onboarding_lock_hint)) },
                    singleLine = true,
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = confirm,
                    onValueChange = {
                        if (it.length <= 12) {
                            confirm = it
                            error = ""
                        }
                    },
                    label = { Text(stringResource(id = R.string.onboarding_lock_confirm_hint)) },
                    singleLine = true,
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (biometricAvailable) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Fingerprint,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.size(8.dp))
                        Text(
                            text = stringResource(id = R.string.onboarding_lock_biometric),
                            fontSize = 13.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(checked = useBiometrics, onCheckedChange = { useBiometrics = it })
                    }
                }
                if (error.isNotEmpty()) {
                    Text(text = error, fontSize = 12.5.sp, color = AppColors.IosRed)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    when {
                        secret.isEmpty() -> error = context.getString(R.string.onboarding_lock_empty)
                        secret != confirm -> error = context.getString(R.string.onboarding_lock_mismatch)
                        else -> onSave(secret, useBiometrics && biometricAvailable)
                    }
                }
            ) {
                Text(text = stringResource(id = R.string.app_lock_setup_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(id = R.string.cancel))
            }
        }
    )
}

@Composable
private fun AllowedClientChips(
    allowed: Set<String>,
    onToggle: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val types = listOf(
        "android" to R.string.client_type_android,
        "web" to R.string.client_type_web,
        "desktop" to R.string.client_type_desktop
    )
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        types.forEach { (type, labelRes) ->
            val selected = type in allowed
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (selected) MaterialTheme.colorScheme.primary
                else AppColors.Surface2,
                onClick = { onToggle(type) },
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = stringResource(id = labelRes),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    color = if (selected) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp)
                )
            }
        }
    }
}

@Composable
private fun SlidingChipRow(
    labels: List<String>,
    selectedIndex: Int,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val currentIndex by rememberUpdatedState(selectedIndex)
    val lastIndex = labels.lastIndex
    Row(
        modifier = modifier
            .fillMaxWidth()
            .pointerInput(labels) {
                var dragging = false
                detectHorizontalDragGestures(
                    onDragStart = { dragging = true },
                    onDragEnd = { dragging = false },
                    onDragCancel = { dragging = false }
                ) { change, _ ->
                    if (!dragging) return@detectHorizontalDragGestures
                    change.consume()
                    val seg = size.width.toFloat() / labels.size
                    val index = (change.position.x / seg).toInt().coerceIn(0, lastIndex)
                    if (index != currentIndex) onSelectIndex(index)
                }
            },
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        labels.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (selected) MaterialTheme.colorScheme.primary
                else AppColors.Surface2,
                onClick = { onSelectIndex(index) },
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = label,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    color = if (selected) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp)
                )
            }
        }
    }
}

@Composable
private fun PortSelectionDialog(
    currentPort: Int,
    onSetPort: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    var textValue by remember { mutableStateOf(currentPort.toString()) }
    var isError by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(id = R.string.port_dialog_title),
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = textValue,
                    onValueChange = {
                        textValue = it.filter { char -> char.isDigit() }
                        val portNum = textValue.toIntOrNull()
                        isError = (portNum == null) || (portNum !in 1024..65535)
                    },
                    label = { Text(stringResource(id = R.string.port_dialog_hint)) },
                    isError = isError,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (isError) {
                    Text(
                        text = stringResource(id = R.string.port_invalid_error),
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 12.sp
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val portNum = textValue.toIntOrNull()
                    if (portNum != null && portNum in 1024..65535) {
                        onSetPort(portNum)
                    } else {
                        isError = true
                    }
                },
                enabled = !isError && textValue.isNotEmpty()
            ) {
                Text(stringResource(id = R.string.apply))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(id = R.string.cancel))
            }
        }
    )
}

@Composable
internal fun NameDialog(
    currentName: String,
    fallbackName: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var textValue by remember { mutableStateOf(currentName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(id = R.string.device_name_dialog_title),
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = textValue,
                    onValueChange = { textValue = it },
                    label = { Text(stringResource(id = R.string.device_name_hint)) },
                    placeholder = { Text(fallbackName) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = stringResource(id = R.string.device_name_fallback_note, fallbackName),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSave(textValue) }) {
                Text(stringResource(id = R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(id = R.string.cancel))
            }
        }
    )
}
