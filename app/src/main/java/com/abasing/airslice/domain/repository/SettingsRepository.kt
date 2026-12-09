package com.abasing.airslice.domain.repository

import com.abasing.airslice.domain.model.AppLanguage
import com.abasing.airslice.domain.model.AppTheme
import kotlinx.coroutines.flow.Flow

interface SettingsRepository {
    fun getAppTheme(): Flow<AppTheme>
    suspend fun setAppTheme(theme: AppTheme)

    fun getAppLanguage(): Flow<AppLanguage>
    suspend fun setAppLanguage(language: AppLanguage)

    fun getRequirePinAuth(): Flow<Boolean>
    suspend fun setRequirePinAuth(requirePin: Boolean)

    fun getShowHiddenFiles(): Flow<Boolean>
    suspend fun setShowHiddenFiles(showHidden: Boolean)

    fun getServerPort(): Flow<Int>
    suspend fun setServerPort(port: Int)

    fun getKeepScreenOn(): Flow<Boolean>
    suspend fun setKeepScreenOn(keepScreenOn: Boolean)

    /** Absolute paths of the folders guests may see. Empty set = share everything. */
    fun getSharedFolders(): Flow<Set<String>>
    suspend fun setSharedFolders(folders: Set<String>)

    /** Absolute paths of individually shared files (Task 4.3) — a photo or
     *  document can be exposed without opening its whole folder. */
    fun getSharedFiles(): Flow<Set<String>>
    suspend fun setSharedFiles(files: Set<String>)

    /** First-run setup (Task 4): false until the welcome/lock/folder-pick
     *  flow has been finished or consciously skipped. */
    fun getOnboardingComplete(): Flow<Boolean>
    suspend fun setOnboardingComplete(complete: Boolean)

    /** Whether guests may send files to the phone at all (default: no). */
    fun getAcceptIncomingFiles(): Flow<Boolean>
    suspend fun setAcceptIncomingFiles(accept: Boolean)

    /** Guest IPs the host explicitly allowed to send files, bypassing approval. */
    fun getAllowedSenderIps(): Flow<Set<String>>
    suspend fun setAllowedSenderIps(ips: Set<String>)

    /** Private Stream: when ON the phone stops announcing itself on the LAN, so
     *  it never shows up in other devices' automatic discovery list. Manual
     *  address + PIN connections keep working. */
    fun getPrivateStream(): Flow<Boolean>
    suspend fun setPrivateStream(privateStream: Boolean)

    /** One-tap sign-in: after a guest passes the PIN phase, the host must still
     *  approve the connection with a single tap (or a notification from the
     *  background). Trusted devices skip the prompt. */
    fun getConnectionApprovalRequired(): Flow<Boolean>
    suspend fun setConnectionApprovalRequired(required: Boolean)

    /** Guest IPs the host trusted once — they never see the approval prompt again. */
    fun getTrustedApprovalIps(): Flow<Set<String>>
    suspend fun setTrustedApprovalIps(ips: Set<String>)

    /** Guest IPs on the permanent blocklist — they get a bare 403 on every
     *  request, before the login page, the PIN gate or any asset is served. */
    fun getBlockedClientIps(): Flow<Set<String>>
    suspend fun blockClientIp(ip: String)
    suspend fun unblockClientIp(ip: String)

    /** Auto-off: stop the server after this many idle minutes with no connected
     *  guest. 0 = never auto-stop. */
    fun getAutoOffIdleMinutes(): Flow<Int>
    suspend fun setAutoOffIdleMinutes(minutes: Int)

    /** The share name guests see in their discovery list. Empty = fall back to
     *  the phone model name. */
    fun getDeviceName(): Flow<String>
    suspend fun setDeviceName(name: String)

    /** Motion and haptics preferences (both default OFF = motion and haptics on). */
    fun getDisableAnimations(): Flow<Boolean>
    suspend fun setDisableAnimations(disable: Boolean)

    fun getDisableVibrations(): Flow<Boolean>
    suspend fun setDisableVibrations(disable: Boolean)

    /** Server-enforced concurrent-guest cap. 1..4, default 2. */
    fun getMaxConcurrentGuests(): Flow<Int>
    suspend fun setMaxConcurrentGuests(limit: Int)

    /** Remembered-device credentials as "ip sha256" entries — guests that
     *  paired once reconnect without re-entering the pairing code. Only
     *  digests are persisted; the plaintext token lives in the guest only. */
    fun getRememberedDeviceHashes(): Flow<Set<String>>
    suspend fun setRememberedDeviceHashes(entries: Set<String>)

    /** Client types allowed to pair (subset of "android", "web", "desktop").
     *  Enforced by the host server on login, resume and approval requests. */
    fun getAllowedClientTypes(): Flow<Set<String>>
    suspend fun setAllowedClientTypes(types: Set<String>)
}
