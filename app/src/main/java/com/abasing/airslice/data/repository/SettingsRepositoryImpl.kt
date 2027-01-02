package com.abasing.airslice.data.repository

import android.content.Context
import androidx.core.content.edit
import com.abasing.airslice.domain.model.AppLanguage
import com.abasing.airslice.domain.model.AppTheme
import com.abasing.airslice.domain.repository.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SettingsRepositoryImpl @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : SettingsRepository {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _appTheme = MutableStateFlow(readAppTheme())
    private val _appLanguage = MutableStateFlow(readAppLanguage())
    private val _requirePinAuth = MutableStateFlow(prefs.getBoolean(KEY_REQUIRE_PIN, true))
    private val _showHiddenFiles = MutableStateFlow(prefs.getBoolean(KEY_SHOW_HIDDEN, false))
    private val _serverPort = MutableStateFlow(prefs.getInt(KEY_SERVER_PORT, 8080))
    private val _keepScreenOn = MutableStateFlow(prefs.getBoolean(KEY_KEEP_SCREEN_ON, false))
    private val _sharedFolders = MutableStateFlow(
        prefs.getStringSet(KEY_SHARED_FOLDERS, null)?.toSet() ?: emptySet()
    )
    private val _sharedFiles = MutableStateFlow(
        prefs.getStringSet(KEY_SHARED_FILES, null)?.toSet() ?: emptySet()
    )
    private val _onboardingComplete = MutableStateFlow(
        prefs.getBoolean(KEY_ONBOARDING_COMPLETE, false)
    )
    private val _acceptIncomingFiles = MutableStateFlow(
        prefs.getBoolean(KEY_ACCEPT_INCOMING_FILES, false)
    )
    private val _allowedSenderIps = MutableStateFlow(
        prefs.getStringSet(KEY_ALLOWED_SENDER_IPS, null)?.toSet() ?: emptySet()
    )
    private val _privateStream = MutableStateFlow(prefs.getBoolean(KEY_PRIVATE_STREAM, false))
    private val _disableAnimations = MutableStateFlow(prefs.getBoolean(KEY_DISABLE_ANIMATIONS, false))
    private val _disableVibrations = MutableStateFlow(prefs.getBoolean(KEY_DISABLE_VIBRATIONS, false))
    private val _maxConcurrentGuests = MutableStateFlow(prefs.getInt(KEY_MAX_CONCURRENT_GUESTS, 2))
    private val _connectionApprovalRequired = MutableStateFlow(
        prefs.getBoolean(KEY_CONNECTION_APPROVAL, false)
    )
    private val _trustedApprovalIps = MutableStateFlow(
        prefs.getStringSet(KEY_TRUSTED_APPROVAL_IPS, null)?.toSet() ?: emptySet()
    )
    private val _blockedClientIps = MutableStateFlow(
        prefs.getStringSet(KEY_BLOCKED_CLIENT_IPS, null)?.toSet() ?: emptySet()
    )
    private val _rememberedDeviceHashes = MutableStateFlow(
        prefs.getStringSet(KEY_REMEMBERED_DEVICES, null)?.toSet() ?: emptySet()
    )
    private val _allowedClientTypes = MutableStateFlow(
        prefs.getStringSet(KEY_ALLOWED_CLIENT_TYPES, null)?.toSet() ?: DEFAULT_CLIENT_TYPES
    )
    private val _autoOffIdleMinutes = MutableStateFlow(prefs.getInt(KEY_AUTO_OFF_IDLE_MINUTES, 0))
    private val _deviceName = MutableStateFlow(prefs.getString(KEY_DEVICE_NAME, "").orEmpty())

    override fun getAppTheme(): Flow<AppTheme> = _appTheme.asStateFlow()

    override suspend fun setAppTheme(theme: AppTheme) {
        prefs.edit { putString(KEY_THEME, theme.name) }
        _appTheme.value = theme
    }

    override fun getAppLanguage(): Flow<AppLanguage> = _appLanguage.asStateFlow()

    override suspend fun setAppLanguage(language: AppLanguage) {
        prefs.edit { putString(KEY_LANGUAGE, language.name) }
        _appLanguage.value = language
    }

    override fun getRequirePinAuth(): Flow<Boolean> = _requirePinAuth.asStateFlow()

    override suspend fun setRequirePinAuth(requirePin: Boolean) {
        prefs.edit { putBoolean(KEY_REQUIRE_PIN, requirePin) }
        _requirePinAuth.value = requirePin
    }

    override fun getShowHiddenFiles(): Flow<Boolean> = _showHiddenFiles.asStateFlow()

    override suspend fun setShowHiddenFiles(showHidden: Boolean) {
        prefs.edit { putBoolean(KEY_SHOW_HIDDEN, showHidden) }
        _showHiddenFiles.value = showHidden
    }

    override fun getServerPort(): Flow<Int> = _serverPort.asStateFlow()

    override suspend fun setServerPort(port: Int) {
        prefs.edit { putInt(KEY_SERVER_PORT, port) }
        _serverPort.value = port
    }

    override fun getKeepScreenOn(): Flow<Boolean> = _keepScreenOn.asStateFlow()

    override suspend fun setKeepScreenOn(keepScreenOn: Boolean) {
        prefs.edit { putBoolean(KEY_KEEP_SCREEN_ON, keepScreenOn) }
        _keepScreenOn.value = keepScreenOn
    }

    override fun getDisableAnimations(): Flow<Boolean> = _disableAnimations.asStateFlow()

    override suspend fun setDisableAnimations(disable: Boolean) {
        prefs.edit { putBoolean(KEY_DISABLE_ANIMATIONS, disable) }
        _disableAnimations.value = disable
    }

    override fun getDisableVibrations(): Flow<Boolean> = _disableVibrations.asStateFlow()

    override suspend fun setDisableVibrations(disable: Boolean) {
        prefs.edit { putBoolean(KEY_DISABLE_VIBRATIONS, disable) }
        _disableVibrations.value = disable
    }

    override fun getMaxConcurrentGuests(): Flow<Int> = _maxConcurrentGuests.asStateFlow()

    override suspend fun setMaxConcurrentGuests(limit: Int) {
        val clamped = limit.coerceIn(1, 4)
        prefs.edit { putInt(KEY_MAX_CONCURRENT_GUESTS, clamped) }
        _maxConcurrentGuests.value = clamped
    }

    override fun getSharedFolders(): Flow<Set<String>> = _sharedFolders.asStateFlow()

    override suspend fun setSharedFolders(folders: Set<String>) {
        prefs.edit { putStringSet(KEY_SHARED_FOLDERS, folders) }
        _sharedFolders.value = folders
    }

    override fun getOnboardingComplete(): Flow<Boolean> = _onboardingComplete.asStateFlow()

    override suspend fun setOnboardingComplete(complete: Boolean) {
        prefs.edit { putBoolean(KEY_ONBOARDING_COMPLETE, complete) }
        _onboardingComplete.value = complete
    }

    override fun getSharedFiles(): Flow<Set<String>> = _sharedFiles.asStateFlow()

    override suspend fun setSharedFiles(files: Set<String>) {
        prefs.edit { putStringSet(KEY_SHARED_FILES, files) }
        _sharedFiles.value = files
    }

    override fun getAcceptIncomingFiles(): Flow<Boolean> = _acceptIncomingFiles.asStateFlow()

    override suspend fun setAcceptIncomingFiles(accept: Boolean) {
        prefs.edit { putBoolean(KEY_ACCEPT_INCOMING_FILES, accept) }
        _acceptIncomingFiles.value = accept
    }

    override fun getAllowedSenderIps(): Flow<Set<String>> = _allowedSenderIps.asStateFlow()

    override suspend fun setAllowedSenderIps(ips: Set<String>) {
        prefs.edit { putStringSet(KEY_ALLOWED_SENDER_IPS, ips) }
        _allowedSenderIps.value = ips
    }

    override fun getPrivateStream(): Flow<Boolean> = _privateStream.asStateFlow()

    override fun getConnectionApprovalRequired(): Flow<Boolean> = _connectionApprovalRequired.asStateFlow()

    override suspend fun setConnectionApprovalRequired(required: Boolean) {
        prefs.edit { putBoolean(KEY_CONNECTION_APPROVAL, required) }
        _connectionApprovalRequired.value = required
    }

    override fun getTrustedApprovalIps(): Flow<Set<String>> = _trustedApprovalIps.asStateFlow()

    override suspend fun setTrustedApprovalIps(ips: Set<String>) {
        prefs.edit { putStringSet(KEY_TRUSTED_APPROVAL_IPS, ips) }
        _trustedApprovalIps.value = ips
    }

    override fun getBlockedClientIps(): Flow<Set<String>> = _blockedClientIps.asStateFlow()

    override suspend fun blockClientIp(ip: String) {
        val normalized = ip.trim().removePrefix("::ffff:")
        if (normalized.isEmpty()) return
        prefs.edit { putStringSet(KEY_BLOCKED_CLIENT_IPS, _blockedClientIps.value + normalized) }
        _blockedClientIps.value = _blockedClientIps.value + normalized
    }

    override suspend fun unblockClientIp(ip: String) {
        val normalized = ip.trim().removePrefix("::ffff:")
        prefs.edit { putStringSet(KEY_BLOCKED_CLIENT_IPS, _blockedClientIps.value - normalized) }
        _blockedClientIps.value = _blockedClientIps.value - normalized
    }

    override fun getRememberedDeviceHashes(): Flow<Set<String>> = _rememberedDeviceHashes.asStateFlow()

    override suspend fun setRememberedDeviceHashes(entries: Set<String>) {
        prefs.edit { putStringSet(KEY_REMEMBERED_DEVICES, entries) }
        _rememberedDeviceHashes.value = entries
    }

    override fun getAllowedClientTypes(): Flow<Set<String>> = _allowedClientTypes.asStateFlow()

    override suspend fun setAllowedClientTypes(types: Set<String>) {
        // A host must never lock itself out of every client type: an empty or
        // unknown selection falls back to the permissive default.
        val sanitized = types.filter { it in DEFAULT_CLIENT_TYPES }.toSet()
            .ifEmpty { DEFAULT_CLIENT_TYPES }
        prefs.edit { putStringSet(KEY_ALLOWED_CLIENT_TYPES, sanitized) }
        _allowedClientTypes.value = sanitized
    }

    override fun getAutoOffIdleMinutes(): Flow<Int> = _autoOffIdleMinutes.asStateFlow()

    override suspend fun setAutoOffIdleMinutes(minutes: Int) {
        prefs.edit { putInt(KEY_AUTO_OFF_IDLE_MINUTES, minutes) }
        _autoOffIdleMinutes.value = minutes
    }

    override fun getDeviceName(): Flow<String> = _deviceName.asStateFlow()

    override suspend fun setDeviceName(name: String) {
        val trimmed = name.trim().take(40)
        prefs.edit { putString(KEY_DEVICE_NAME, trimmed) }
        _deviceName.value = trimmed
    }

    override suspend fun setPrivateStream(privateStream: Boolean) {
        prefs.edit { putBoolean(KEY_PRIVATE_STREAM, privateStream) }
        _privateStream.value = privateStream
    }

    private fun readAppTheme(): AppTheme {
        val savedName = prefs.getString(KEY_THEME, AppTheme.SYSTEM.name)
        return try {
            AppTheme.valueOf(savedName ?: AppTheme.SYSTEM.name)
        } catch (_: Exception) {
            AppTheme.SYSTEM
        }
    }

    private fun readAppLanguage(): AppLanguage {
        val savedName = prefs.getString(KEY_LANGUAGE, AppLanguage.SYSTEM.name)
        return try {
            AppLanguage.valueOf(savedName ?: AppLanguage.SYSTEM.name)
        } catch (_: Exception) {
            AppLanguage.SYSTEM
        }
    }

    companion object {
        private const val PREFS_NAME = "airslice_settings_prefs"
        private const val KEY_THEME = "key_app_theme"
        private const val KEY_LANGUAGE = "key_app_language"
        private const val KEY_REQUIRE_PIN = "key_require_pin"
        private const val KEY_SHOW_HIDDEN = "key_show_hidden"
        private const val KEY_SERVER_PORT = "key_server_port"
        private const val KEY_KEEP_SCREEN_ON = "key_keep_screen_on"
        private const val KEY_SHARED_FOLDERS = "key_shared_folders"
        private const val KEY_SHARED_FILES = "key_shared_files"
        private const val KEY_ONBOARDING_COMPLETE = "key_onboarding_complete"
        private const val KEY_ACCEPT_INCOMING_FILES = "key_accept_incoming_files"
        private const val KEY_ALLOWED_SENDER_IPS = "key_allowed_sender_ips"
        private const val KEY_PRIVATE_STREAM = "key_private_stream"
        private const val KEY_CONNECTION_APPROVAL = "key_connection_approval"
        private const val KEY_TRUSTED_APPROVAL_IPS = "key_trusted_approval_ips"
        private const val KEY_BLOCKED_CLIENT_IPS = "key_blocked_client_ips"
        private const val KEY_AUTO_OFF_IDLE_MINUTES = "key_auto_off_idle_minutes"
        private const val KEY_DEVICE_NAME = "key_device_name"
        private const val KEY_DISABLE_ANIMATIONS = "key_disable_animations"
        private const val KEY_DISABLE_VIBRATIONS = "key_disable_vibrations"
        private const val KEY_MAX_CONCURRENT_GUESTS = "key_max_concurrent_guests"
        private const val KEY_REMEMBERED_DEVICES = "key_remembered_devices"
        private const val KEY_ALLOWED_CLIENT_TYPES = "key_allowed_client_types"

        val DEFAULT_CLIENT_TYPES = setOf("android", "web", "desktop")
    }
}
