package com.abasing.airslice.data.camera

import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap

/**
 * Issues and validates the single-use tokens a paired desktop exchanges for a
 * camera TCP connection.
 *
 * Grants are minted only by the authenticated `/api/camera/grant` HTTP
 * endpoint, so reaching the camera requires a session that already passed the
 * normal PIN / approval pairing. Each grant:
 *   - is valid for [TTL_MS] after minting,
 *   - can be redeemed exactly once,
 *   - is capped in number of outstanding (unredeemed) tokens so a paired
 *     client cannot mint an unbounded set.
 *
 * Pure Kotlin with an injectable clock so the behavior is fully unit-tested.
 */
class LiveCameraGrantManager(
    private val now: () -> Long = System::currentTimeMillis
) {
    companion object {
        const val TTL_MS: Long = 15_000
        const val MAX_OUTSTANDING = 4
        private const val TOKEN_BYTES = 18
        private const val TOKEN_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
    }

    private class Grant(val token: String, val expiresAt: Long)

    private val grants = ConcurrentHashMap<String, Grant>()
    private val random = SecureRandom()

    /** Creates a new grant token, or null when too many are outstanding. */
    @Synchronized
    fun issue(): String? {
        pruneExpired()
        if (grants.size >= MAX_OUTSTANDING) {
            return null
        }
        val token = buildString {
            repeat(TOKEN_BYTES) {
                append(TOKEN_ALPHABET[random.nextInt(TOKEN_ALPHABET.length)])
            }
        }
        grants[token] = Grant(token, now() + TTL_MS)
        return token
    }

    /**
     * Redeems a token. Returns true exactly once per issued token while it is
     * still inside its validity window; false for unknown, expired or already
     * used tokens.
     */
    @Synchronized
    fun redeem(token: String?): Boolean {
        if (token.isNullOrBlank()) return false
        pruneExpired()
        val grant = grants.remove(token) ?: return false
        return now() <= grant.expiresAt
    }

    /** Drops every outstanding grant (used when streaming stops). */
    @Synchronized
    fun revokeAll() {
        grants.clear()
    }

    val outstandingCount: Int
        get() = grants.size

    private fun pruneExpired() {
        val current = now()
        grants.entries.removeIf { it.value.expiresAt < current }
    }
}
