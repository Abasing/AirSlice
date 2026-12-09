package com.abasing.airslice.data

import android.content.Context
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.security.MessageDigest
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Optional local application lock (Task 4.1) — a security boundary distinct
 * from the network pairing PIN. It gates app entry, so reaching the server
 * start control requires the passcode (or the owner's biometrics).
 *
 * Storage: the secret is never persisted as plaintext — only a random salt
 * plus SHA-256(salt + secret). Regular SharedPreferences hold the digest and
 * the salt; the plaintext lives only long enough to verify. Verification is
 * constant-time so nothing about the secret can be timed out of the hash.
 */
@Singleton
class AppLockManager @Inject constructor(
    @param:ApplicationContext private val context: Context
) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val mutex = Mutex()

    /** A passcode is configured; app entry must go through the lock. */
    fun hasLock(): Boolean {
        return prefs.getString(KEY_HASH, null)?.isNotEmpty() == true
    }

    /** Biometric unlock was enabled during setup (hardware permitting). */
    fun isBiometricEnabled(): Boolean = prefs.getBoolean(KEY_BIOMETRIC, false)

    fun setBiometricEnabled(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_BIOMETRIC, enabled) }
    }

    /** Stores a fresh salted digest for [secret]; any previous lock is replaced. */
    suspend fun setLock(secret: String) = mutex.withLock {
        val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
        prefs.edit {
            putString(KEY_SALT, salt.toHex())
            putString(KEY_HASH, digestOf(salt, secret))
        }
    }

    /** Removes the lock entirely (Settings > Security). */
    suspend fun clearLock() = mutex.withLock {
        prefs.edit {
            remove(KEY_SALT)
            remove(KEY_HASH)
            remove(KEY_BIOMETRIC)
        }
    }

    /** Constant-time passcode check. */
    fun verify(secret: String): Boolean {
        val saltHex = prefs.getString(KEY_SALT, null) ?: return false
        val stored = prefs.getString(KEY_HASH, null) ?: return false
        if (secret.isEmpty()) return false
        val salt = try {
            saltHex.fromHex()
        } catch (_: Exception) {
            return false
        }
        return MessageDigest.isEqual(
            stored.toByteArray(Charsets.UTF_8),
            digestOf(salt, secret).toByteArray(Charsets.UTF_8)
        )
    }

    private fun digestOf(salt: ByteArray, secret: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(salt)
        digest.update(secret.toByteArray(Charsets.UTF_8))
        return digest.digest().toHex()
    }

    private fun ByteArray.toHex(): String =
        joinToString("") { "%02x".format(it) }

    private fun String.fromHex(): ByteArray {
        require(length % 2 == 0)
        return ByteArray(length / 2) { i ->
            substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    private companion object {
        const val PREFS_NAME = "airslice_app_lock"
        const val KEY_SALT = "salt"
        const val KEY_HASH = "hash"
        const val KEY_BIOMETRIC = "biometric"
        const val SALT_BYTES = 16
    }
}
