package com.abasing.airslice.data

import com.abasing.airslice.BuildConfig
import com.abasing.airslice.domain.repository.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import java.security.MessageDigest
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import java.util.Collections
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

@Singleton
class SecurityManager @Inject constructor(
    private val settingsRepository: SettingsRepository
) {

    @Volatile
    var currentPin: String = ""
        private set

    @Volatile
    var sessionToken: String = ""
        private set

    @Volatile
    var requirePinAuth: Boolean = true
        private set

    private val activeSessions: MutableSet<String> =
        Collections.synchronizedSet(HashSet())

    /** Remembered-device credential store (Task 5.3): digests only. */
    private val rememberedDevices = RememberedDevices()

    private val persistenceScope = CoroutineScope(Dispatchers.IO + SupervisorJob() + CoroutineExceptionHandler { _, _ -> })

    init {
        settingsRepository.getRequirePinAuth().onEach { enabled ->
            requirePinAuth = enabled
        }.launchIn(CoroutineScope(Dispatchers.IO + SupervisorJob() + CoroutineExceptionHandler { _, _ -> }))
        // Load the persisted digests once; later mutations write through.
        CoroutineScope(Dispatchers.IO + SupervisorJob() + CoroutineExceptionHandler { _, _ -> }).launch {
            runCatching {
                rememberedDevices.loadFrom(settingsRepository.getRememberedDeviceHashes().first())
            }
        }
    }

    @Synchronized
    fun generateNewPairingSession(): Pair<String, String> {
        // 1. Generate 4-digit random PIN strictly in ASCII digits (0-9)
        currentPin = String.format(Locale.US, "%04d", Random.nextInt(10000))

        // 2. Generate secure session token
        sessionToken = UUID.randomUUID().toString().replace("-", "").take(16)

        // 3. Reset active sessions
        activeSessions.clear()
        activeSessions.add(sessionToken)

        return Pair(currentPin, sessionToken)
    }

    /**
     * Rotates only the session token while keeping the pairing PIN unchanged.
     *
     * A host URL change (Wi-Fi <-> Hotspot <-> USB handover) must invalidate old
     * cookie sessions, but regenerating the PIN too would force every guest to
     * re-pair with a different code mid-session. The PIN stays stable for the
     * whole server run; guests re-enter the same PIN and receive a fresh token.
     */
    @Synchronized
    fun rotateSessionToken() {
        sessionToken = UUID.randomUUID().toString().replace("-", "").take(16)
        activeSessions.clear()
        activeSessions.add(sessionToken)
    }

    fun validatePin(inputPin: String): Boolean {
        if (!requirePinAuth) return true
        if (currentPin.isEmpty()) return false
        // Constant-time comparison: a LAN attacker measuring response latency
        // must not be able to peel the PIN off digit by digit.
        return MessageDigest.isEqual(
            currentPin.toByteArray(Charsets.UTF_8),
            inputPin.trim().toByteArray(Charsets.UTF_8)
        )
    }

    fun validateToken(inputToken: String): Boolean {
        if (!requirePinAuth) return true
        if (sessionToken.isEmpty()) return false
        return MessageDigest.isEqual(
            sessionToken.toByteArray(Charsets.UTF_8),
            inputToken.trim().toByteArray(Charsets.UTF_8)
        )
    }

    fun isCookieAuthenticated(cookieHeader: String?): Boolean {
        if (!requirePinAuth) return true
        if (cookieHeader.isNullOrBlank() || sessionToken.isEmpty()) return false
        val tokenFromCookie = extractSessionTokenFromCookie(cookieHeader)
        return tokenFromCookie != null && activeSessions.contains(tokenFromCookie)
    }

    fun extractSessionTokenFromCookie(cookieHeader: String): String? {
        val cookies = cookieHeader.split(";")
        for (cookie in cookies) {
            val parts = cookie.trim().split("=")
            if (parts.size == 2 && parts[0].trim() == COOKIE_NAME) {
                return parts[1].trim()
            }
        }
        return null
    }

    @Synchronized
    fun clearSessions() {
        currentPin = ""
        sessionToken = ""
        activeSessions.clear()
    }

    /**
     * Issue a remembered-device credential for a guest that just completed
     * pairing: a fresh random token is returned (to ride a long-lived cookie
     * or a guest-side preference) and only its SHA-256 digest is retained.
     */
    @Synchronized
    fun issueRememberedDevice(clientIp: String): String {
        val token = UUID.randomUUID().toString().replace("-", "")
        rememberedDevices.remember(clientIp, token)
        persistRemembered()
        return token
    }

    /** Constant-time remembered-credential check for the resume endpoint. */
    fun validateRememberedDevice(clientIp: String, token: String): Boolean {
        return rememberedDevices.validate(clientIp, token)
    }

    fun hasRememberedDevice(clientIp: String): Boolean {
        return rememberedDevices.has(clientIp)
    }

    /** Blocking or forgetting a device kills its reconnect credential. */
    @Synchronized
    fun revokeRememberedDevice(clientIp: String) {
        rememberedDevices.revoke(clientIp)
        persistRemembered()
    }

    /** Pairing-code regeneration invalidates every remembered device. */
    @Synchronized
    fun clearRememberedDevices() {
        rememberedDevices.clear()
        persistRemembered()
    }

    fun rememberedDeviceCount(): Int = rememberedDevices.size()

    private fun persistRemembered() {
        val snapshot = rememberedDevices.dumpTo()
        persistenceScope.launch {
            runCatching { settingsRepository.setRememberedDeviceHashes(snapshot) }
        }
    }

    companion object {
        val COOKIE_NAME = BuildConfig.COOKIE_NAME
    }
}
