package com.abasing.airslice.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Server-side concurrency cap: the limit gates NEW devices only, counts
 * guests by recent activity (silence past the window frees the slot), and
 * clamps to the supported 1..4 range.
 */
class ConnectedSessionManagerTest {

    private val noOpSink = object : DeviceAuditSink {
        override fun touchDevice(clientIp: String, userAgentSummary: String, aliasSeedUserAgent: String) = Unit
        override fun recordEvent(clientIp: String, kind: String, detail: String) = Unit
    }
    private val manager = ConnectedSessionManager(noOpSink)

    private fun register(ip: String) {
        manager.registerSession("token-$ip", ip, "Chrome • Windows")
    }

    @Test
    fun `default limit of two admits two new devices then rejects the third`() {
        register("10.0.0.2")
        register("10.0.0.3")
        // The gate is the server's refusal point: with two active guests and
        // the default cap of two, a NEW device is refused before any session
        // is registered (the engine checks canAcceptNewGuest first).
        assertFalse(manager.canAcceptNewGuest("10.0.0.9"))
        // The refusal must have left the roster untouched — the third device
        // never reaches registerSession in production.
        assertEquals(2, manager.connectedClients.value.size)
        // The two registered guests keep their own slots usable.
        assertTrue(manager.canAcceptNewGuest("10.0.0.2"))
        assertTrue(manager.canAcceptNewGuest("10.0.0.3"))
    }

    @Test
    fun `an already registered device never blocks itself`() {
        register("10.0.0.2")
        register("10.0.0.3")
        // The limit is full, but existing guests refresh their sessions
        // constantly — the gate must keep admitting them.
        assertTrue(manager.canAcceptNewGuest("10.0.0.2"))
        assertTrue(manager.canAcceptNewGuest("10.0.0.3"))
    }

    @Test
    fun `raising the limit admits another device`() {
        manager.setMaxConcurrentGuests(4)
        repeat(3) { register("10.0.0.${it + 2}") }
        assertTrue(manager.canAcceptNewGuest("10.0.0.42"))
    }

    @Test
    fun `limit clamps outside the supported range`() {
        manager.setMaxConcurrentGuests(99)
        // No direct getter by design; behavior check: 4 slots — 4 admissions, 5th refused.
        repeat(4) { register("10.0.1.${it + 2}") }
        assertFalse(manager.canAcceptNewGuest("10.0.1.99"))

        manager.setMaxConcurrentGuests(0)
        // Clamped to 1: one existing device fills the cap, a new one is refused.
        assertFalse(manager.canAcceptNewGuest("10.0.1.99"))
        assertTrue(manager.canAcceptNewGuest("10.0.1.2"))
    }

    @Test
    fun `revoking a device frees its slot immediately`() {
        register("10.0.2.2")
        register("10.0.2.3")
        assertFalse(manager.canAcceptNewGuest("10.0.2.99"))
        manager.revokeSessionForIp("10.0.2.3")
        assertTrue(manager.canAcceptNewGuest("10.0.2.99"))
    }
}
