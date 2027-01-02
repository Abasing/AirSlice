package com.abasing.airslice.data

import java.security.MessageDigest
import java.util.Collections
import java.util.LinkedHashMap

/**
 * Remembered-device credentials (Task 5.3): a previously approved guest may
 * reconnect without re-entering the pairing code.
 *
 * Design notes:
 *  - The host issues one random token per device at pairing time and stores
 *    ONLY its SHA-256 digest, keyed by the device's normalized IP. Plaintext
 *    tokens never touch persistence; a leaked preferences file cannot be
 *    replayed as a credential.
 *  - The token rides a separate long-lived cookie (web) or a per-host
 *    preference (Android guest) and is validated through a constant-time
 *    comparison, so a LAN attacker measuring latency learns nothing.
 *  - Revocation: blocking a device, the host's Forget action and an explicit
 *    pairing-code regeneration all wipe the matching entry (or the whole
 *    store). A plain server restart intentionally keeps remembered devices —
 *    reconnecting after a host reboot is exactly the flow this feature serves.
 *
 * Pure JVM (no Android imports) so the credential policy is unit-testable.
 */
class RememberedDevices {

    private val hashes: MutableMap<String, String> =
        Collections.synchronizedMap(LinkedHashMap())

    /** Newest credentials win; the cap bounds preference growth. */
    fun remember(clientIp: String, token: String): String {
        val ip = normalizeIp(clientIp)
        val digest = hashOf(token) ?: return token
        synchronized(hashes) {
            hashes.remove(ip)
            hashes[ip] = digest
            while (hashes.size > MAX_REMEMBERED) {
                val eldest = hashes.keys.firstOrNull() ?: break
                hashes.remove(eldest)
            }
        }
        return token
    }

    fun validate(clientIp: String, token: String): Boolean {
        if (token.isBlank()) return false
        val digest = synchronized(hashes) { hashes[normalizeIp(clientIp)] } ?: return false
        val candidate = hashOf(token) ?: return false
        // Constant-time compare: never leak digest prefixes through timing.
        return MessageDigest.isEqual(
            digest.toByteArray(Charsets.UTF_8),
            candidate.toByteArray(Charsets.UTF_8)
        )
    }

    fun has(clientIp: String): Boolean {
        return synchronized(hashes) { hashes.containsKey(normalizeIp(clientIp)) }
    }

    fun revoke(clientIp: String) {
        synchronized(hashes) { hashes.remove(normalizeIp(clientIp)) }
    }

    fun clear() {
        synchronized(hashes) { hashes.clear() }
    }

    fun size(): Int = synchronized(hashes) { hashes.size }

    /** Persisted form: one "ip hash" entry per remembered device. */
    fun dumpTo(): Set<String> = synchronized(hashes) {
        hashes.entries.map { "${it.key} ${it.value}" }.toSet()
    }

    /** Restore from the persisted "ip hash" entries; malformed lines are skipped. */
    fun loadFrom(entries: Set<String>) {
        synchronized(hashes) {
            hashes.clear()
            for (entry in entries) {
                val separator = entry.indexOf(' ')
                if (separator <= 0 || separator == entry.length - 1) continue
                val ip = entry.substring(0, separator).trim()
                val digest = entry.substring(separator + 1).trim()
                if (ip.isNotEmpty() && digest.isNotEmpty()) hashes[ip] = digest
            }
        }
    }

    private fun normalizeIp(ip: String): String = ip.trim().removePrefix("::ffff:")

    private fun hashOf(token: String): String? {
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(token.toByteArray(Charsets.UTF_8))
            digest.joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {
            null
        }
    }

    private companion object {
        const val MAX_REMEMBERED = 8
    }
}
