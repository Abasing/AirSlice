package com.abasing.airslice.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Remembered-device credential policy (Task 5.3): digest-only storage,
 * constant-time validation, revocation, cap and persistence round-trip.
 */
class RememberedDevicesTest {

    @Test
    fun `issued token validates for the same ip`() {
        val store = RememberedDevices()
        store.remember("192.168.1.20", "token-a")
        assertTrue(store.validate("192.168.1.20", "token-a"))
    }

    @Test
    fun `token does not validate for a different ip`() {
        val store = RememberedDevices()
        store.remember("192.168.1.20", "token-a")
        assertFalse(store.validate("192.168.1.21", "token-a"))
    }

    @Test
    fun `wrong or blank token fails`() {
        val store = RememberedDevices()
        store.remember("192.168.1.20", "token-a")
        assertFalse(store.validate("192.168.1.20", "token-b"))
        assertFalse(store.validate("192.168.1.20", ""))
        assertFalse(store.validate("192.168.1.20", "  "))
    }

    @Test
    fun `ipv6 mapped prefix normalizes like the engine`() {
        val store = RememberedDevices()
        store.remember("::ffff:192.168.1.20", "token-a")
        assertTrue(store.validate("192.168.1.20", "token-a"))
        assertTrue(store.validate("::ffff:192.168.1.20", "token-a"))
    }

    @Test
    fun `revoke kills the credential`() {
        val store = RememberedDevices()
        store.remember("192.168.1.20", "token-a")
        store.revoke("192.168.1.20")
        assertFalse(store.validate("192.168.1.20", "token-a"))
        assertFalse(store.has("192.168.1.20"))
    }

    @Test
    fun `clear wipes every device`() {
        val store = RememberedDevices()
        store.remember("192.168.1.20", "token-a")
        store.remember("192.168.1.21", "token-b")
        store.clear()
        assertEquals(0, store.size())
        assertFalse(store.validate("192.168.1.20", "token-a"))
        assertFalse(store.validate("192.168.1.21", "token-b"))
    }

    @Test
    fun `re-pairing replaces the credential instead of stacking`() {
        val store = RememberedDevices()
        store.remember("192.168.1.20", "token-old")
        store.remember("192.168.1.20", "token-new")
        assertEquals(1, store.size())
        assertTrue(store.validate("192.168.1.20", "token-new"))
        assertFalse(store.validate("192.168.1.20", "token-old"))
    }

    @Test
    fun `store caps at eight devices, evicting the oldest`() {
        val store = RememberedDevices()
        for (i in 0 until 10) {
            store.remember("192.168.1.$i", "token-$i")
        }
        assertEquals(8, store.size())
        // The two earliest devices were evicted...
        assertFalse(store.validate("192.168.1.0", "token-0"))
        assertFalse(store.validate("192.168.1.1", "token-1"))
        // ...the rest still work.
        assertTrue(store.validate("192.168.1.2", "token-2"))
        assertTrue(store.validate("192.168.1.9", "token-9"))
    }

    @Test
    fun `persistence round-trip keeps digests only`() {
        val store = RememberedDevices()
        store.remember("192.168.1.20", "token-a")
        val persisted = store.dumpTo()
        // Digest form: one "ip hash" entry, and the plaintext must not appear.
        assertEquals(1, persisted.size)
        assertTrue(persisted.first().startsWith("192.168.1.20 "))
        assertFalse(persisted.first().contains("token-a"))

        val restored = RememberedDevices()
        restored.loadFrom(persisted)
        assertTrue(restored.validate("192.168.1.20", "token-a"))
    }

    @Test
    fun `malformed persistence entries are skipped`() {
        val store = RememberedDevices()
        store.loadFrom(setOf("noseparatorhere", "ip ", " 192.168.1.5 abcdef"))
        assertEquals(0, store.size())
        // A well-formed entry still restores.
        store.loadFrom(setOf("192.168.1.5 abcdef0123"))
        assertTrue(store.has("192.168.1.5"))
    }
}
