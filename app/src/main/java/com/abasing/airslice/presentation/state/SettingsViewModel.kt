package com.abasing.airslice.presentation.state

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.abasing.airslice.domain.model.AppLanguage
import com.abasing.airslice.domain.model.AppTheme
import com.abasing.airslice.domain.repository.SettingsRepository
import com.abasing.airslice.data.AppLockManager
import com.abasing.airslice.data.FileManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

data class SettingsUiState(
    val appTheme: AppTheme = AppTheme.SYSTEM,
    val appLanguage: AppLanguage = AppLanguage.SYSTEM,
    val requirePinAuth: Boolean = true,
    val showHiddenFiles: Boolean = false,
    val serverPort: Int = 8080,
    val keepScreenOn: Boolean = false,
    /** Absolute paths of folders guests may see. Empty = share the whole storage. */
    val sharedFolders: Set<String> = emptySet(),
    /** Whether guests may send files to the phone at all (default OFF). */
    val acceptIncomingFiles: Boolean = false,
    /** Private Stream: host invisible to automatic LAN discovery (default OFF). */
    val privateStream: Boolean = false,
    /** One-tap sign-in: host approves each new guest after the PIN phase. */
    val connectionApprovalRequired: Boolean = false,
    /** Auto-off window in idle minutes with no guest connected (0 = off). */
    val autoOffIdleMinutes: Int = 0,
    /** Guest IPs on the blocklist, managed from the Connection group. */
    val blockedClientIps: Set<String> = emptySet(),
    /** The share name guests see in their discovery list (empty = model name). */
    val deviceName: String = "",
    /** Motion preference: turn the app's nonessential animations off. */
    val disableAnimations: Boolean = false,
    /** Haptics preference: turn interaction vibrations off. */
    val disableVibrations: Boolean = false,
    /** Server-enforced concurrent-guest cap (1..4). */
    val maxConcurrentGuests: Int = 2,
    val allowedClientTypes: Set<String> = setOf("android", "web", "desktop"),
    /** Top-level storage folders offered in the share picker. */
    val topLevelFolders: List<String> = emptyList(),
    /** Individually shared file paths (Task 4.3). */
    val sharedFiles: Set<String> = emptySet(),
    /** Local app lock configured (Task 4.1) — distinct from the pairing PIN. */
    val appLockEnabled: Boolean = false,
    /** Biometric unlock allowed for the local app lock. */
    val biometricUnlock: Boolean = false,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val fileManager: FileManager,
    private val appLockManager: AppLockManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        settingsRepository.getAppTheme().onEach { theme ->
            _uiState.value = _uiState.value.copy(appTheme = theme)
        }.launchIn(viewModelScope)

        settingsRepository.getAppLanguage().onEach { language ->
            _uiState.value = _uiState.value.copy(appLanguage = language)
        }.launchIn(viewModelScope)

        settingsRepository.getRequirePinAuth().onEach { pinAuth ->
            _uiState.value = _uiState.value.copy(requirePinAuth = pinAuth)
        }.launchIn(viewModelScope)

        settingsRepository.getShowHiddenFiles().onEach { showHidden ->
            _uiState.value = _uiState.value.copy(showHiddenFiles = showHidden)
        }.launchIn(viewModelScope)

        settingsRepository.getServerPort().onEach { port ->
            _uiState.value = _uiState.value.copy(serverPort = port)
        }.launchIn(viewModelScope)

        settingsRepository.getKeepScreenOn().onEach { keepOn ->
            _uiState.value = _uiState.value.copy(keepScreenOn = keepOn)
        }.launchIn(viewModelScope)

        settingsRepository.getSharedFolders().onEach { folders ->
            _uiState.value = _uiState.value.copy(sharedFolders = folders)
        }.launchIn(viewModelScope)

        settingsRepository.getAcceptIncomingFiles().onEach { accept ->
            _uiState.value = _uiState.value.copy(acceptIncomingFiles = accept)
        }.launchIn(viewModelScope)

        settingsRepository.getPrivateStream().onEach { privateStream ->
            _uiState.value = _uiState.value.copy(privateStream = privateStream)
        }.launchIn(viewModelScope)

        settingsRepository.getConnectionApprovalRequired().onEach { required ->
            _uiState.value = _uiState.value.copy(connectionApprovalRequired = required)
        }.launchIn(viewModelScope)

        settingsRepository.getAutoOffIdleMinutes().onEach { minutes ->
            _uiState.value = _uiState.value.copy(autoOffIdleMinutes = minutes)
        }.launchIn(viewModelScope)

        settingsRepository.getDeviceName().onEach { name ->
            _uiState.value = _uiState.value.copy(deviceName = name)
        }.launchIn(viewModelScope)

        settingsRepository.getBlockedClientIps().onEach { blocked ->
            _uiState.value = _uiState.value.copy(blockedClientIps = blocked)
        }.launchIn(viewModelScope)

        settingsRepository.getDisableAnimations().onEach { disable ->
            _uiState.value = _uiState.value.copy(disableAnimations = disable)
        }.launchIn(viewModelScope)

        settingsRepository.getDisableVibrations().onEach { disable ->
            _uiState.value = _uiState.value.copy(disableVibrations = disable)
        }.launchIn(viewModelScope)

        settingsRepository.getMaxConcurrentGuests().onEach { limit ->
            _uiState.value = _uiState.value.copy(maxConcurrentGuests = limit)
        }.launchIn(viewModelScope)

        settingsRepository.getAllowedClientTypes().onEach { types ->
            _uiState.value = _uiState.value.copy(allowedClientTypes = types)
        }.launchIn(viewModelScope)

        settingsRepository.getSharedFiles().onEach { files ->
            _uiState.value = _uiState.value.copy(sharedFiles = files)
        }.launchIn(viewModelScope)

        viewModelScope.launch(Dispatchers.IO) {
            val folders = fileManager.listTopLevelFolders().map { it.absolutePath }
            _uiState.value = _uiState.value.copy(topLevelFolders = folders)
        }

        refreshAppLockState()
    }

    /** AppLockManager is preference-backed, not a Flow — read on demand. */
    fun refreshAppLockState() {
        _uiState.value = _uiState.value.copy(
            appLockEnabled = appLockManager.hasLock(),
            biometricUnlock = appLockManager.isBiometricEnabled()
        )
    }

    /** Configure or replace the local app lock (Task 4.1). */
    fun setAppLock(secret: String, useBiometrics: Boolean, onDone: () -> Unit) {
        viewModelScope.launch {
            appLockManager.setLock(secret)
            appLockManager.setBiometricEnabled(useBiometrics)
            refreshAppLockState()
            withContext(Dispatchers.Main) { onDone() }
        }
    }

    /** Toggle biometric unlock for an existing app lock. */
    fun setBiometricUnlock(enabled: Boolean) {
        viewModelScope.launch {
            appLockManager.setBiometricEnabled(enabled)
            refreshAppLockState()
        }
    }

    /** Remove the local app lock. */
    fun clearAppLock() {
        viewModelScope.launch {
            appLockManager.clearLock()
            refreshAppLockState()
        }
    }

    /** First-run setup finished (or consciously skipped). */
    fun completeOnboarding() {
        viewModelScope.launch {
            settingsRepository.setOnboardingComplete(true)
        }
    }

    /** The lock backend for the onboarding/lock UI (verification runs there). */
    fun appLockManager(): AppLockManager = appLockManager

    /** First-share pick from onboarding (Task 4.2): guests only see what the
     *  host explicitly chose — never the whole phone by default. */
    fun applyInitialFolders(folders: Set<String>, onDone: () -> Unit) {
        viewModelScope.launch {
            settingsRepository.setSharedFolders(folders)
            withContext(Dispatchers.Main) { onDone() }
        }
    }

    fun setAppTheme(theme: AppTheme) {
        viewModelScope.launch {
            settingsRepository.setAppTheme(theme)
        }
    }

    /** Unblock a guest from the Connection group's blocked-devices row. */
    fun unblockClientIp(ip: String) {
        viewModelScope.launch {
            settingsRepository.unblockClientIp(ip)
        }
    }

    /** Toggle one allowed client type; the last enabled type cannot be
     *  switched off (a host reachable by no client is a trap). */
    fun toggleClientType(type: String) {
        val current = _uiState.value.allowedClientTypes
        val updated = if (type in current) {
            if (current.size <= 1) return
            current - type
        } else {
            current + type
        }
        viewModelScope.launch {
            settingsRepository.setAllowedClientTypes(updated)
        }
    }

    fun setAppLanguage(language: AppLanguage) {
        viewModelScope.launch {
            settingsRepository.setAppLanguage(language)
        }
    }

    fun setRequirePinAuth(requirePin: Boolean) {
        viewModelScope.launch {
            settingsRepository.setRequirePinAuth(requirePin)
        }
    }

    fun setAcceptIncomingFiles(accept: Boolean) {
        viewModelScope.launch {
            settingsRepository.setAcceptIncomingFiles(accept)
        }
    }

    fun setPrivateStream(privateStream: Boolean) {
        viewModelScope.launch {
            settingsRepository.setPrivateStream(privateStream)
        }
    }

    fun setConnectionApprovalRequired(required: Boolean) {
        viewModelScope.launch {
            settingsRepository.setConnectionApprovalRequired(required)
        }
    }

    fun setAutoOffIdleMinutes(minutes: Int) {
        viewModelScope.launch {
            settingsRepository.setAutoOffIdleMinutes(minutes)
        }
    }

    fun setShowHiddenFiles(showHidden: Boolean) {
        viewModelScope.launch {
            settingsRepository.setShowHiddenFiles(showHidden)
        }
    }

    fun setServerPort(port: Int) {
        viewModelScope.launch {
            settingsRepository.setServerPort(port)
        }
    }

    /** The share name guests see; empty = the phone's model name. */
    fun setDeviceName(name: String) {
        viewModelScope.launch {
            settingsRepository.setDeviceName(name)
        }
    }

    fun setKeepScreenOn(keepScreenOn: Boolean) {
        viewModelScope.launch {
            settingsRepository.setKeepScreenOn(keepScreenOn)
        }
    }

    fun setDisableAnimations(disable: Boolean) {
        viewModelScope.launch {
            settingsRepository.setDisableAnimations(disable)
        }
    }

    fun setDisableVibrations(disable: Boolean) {
        viewModelScope.launch {
            settingsRepository.setDisableVibrations(disable)
        }
    }

    fun setMaxConcurrentGuests(limit: Int) {
        viewModelScope.launch {
            settingsRepository.setMaxConcurrentGuests(limit)
        }
    }

    /** Adds or removes one folder from the guest-visible selection. */
    fun toggleSharedFolder(path: String) {
        viewModelScope.launch {
            val current = _uiState.value.sharedFolders
            settingsRepository.setSharedFolders(
                if (path in current) current - path else current + path
            )
        }
    }

    /** Back to "share everything": guests see the whole storage root again. */
    fun clearSharedFolders() {
        viewModelScope.launch {
            settingsRepository.setSharedFolders(emptySet())
        }
    }

    /** Adds or removes one individually shared file (Task 4.3). */
    fun toggleSharedFile(path: String) {
        viewModelScope.launch {
            val current = _uiState.value.sharedFiles
            settingsRepository.setSharedFiles(
                if (path in current) current - path else current + path
            )
        }
    }

    /** Removes every individual file from the share scope. */
    fun clearSharedFiles() {
        viewModelScope.launch {
            settingsRepository.setSharedFiles(emptySet())
        }
    }

    /** Folder contents for the share picker's file browser: folders first for
     *  drill-down, then files — the checkbox targets. */
    suspend fun listPickerEntries(path: String): List<File> = withContext(Dispatchers.IO) {
        fileManager.listFolderEntries(path)
    }
}
