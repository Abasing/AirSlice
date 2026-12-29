package com.abasing.airslice.data.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveCameraGrantManagerTest {

    private class MutableClock(var now: Long = 0L)

    private fun manager(clock: MutableClock) = LiveCameraGrantManager(now = { clock.now })

    @Test
    fun `grant redeems exactly once`() {
        val camera = manager(MutableClock())
        val token = camera.issue()
        assertNotNull(token)
        assertTrue(camera.redeem(token))
        assertFalse(camera.redeem(token))
    }

    @Test
    fun `grant expires after the ttl`() {
        val clock = MutableClock()
        val camera = manager(clock)
        val token = camera.issue()!!
        clock.now += LiveCameraGrantManager.TTL_MS + 1
        assertFalse(camera.redeem(token))
    }

    @Test
    fun `grant is valid at the ttl boundary`() {
        val clock = MutableClock()
        val camera = manager(clock)
        val token = camera.issue()!!
        clock.now += LiveCameraGrantManager.TTL_MS
        assertTrue(camera.redeem(token))
    }

    @Test
    fun `unknown and blank tokens are rejected`() {
        val camera = manager(MutableClock())
        camera.issue()
        assertFalse(camera.redeem("not-a-real-token"))
        assertFalse(camera.redeem(""))
        assertFalse(camera.redeem(null))
    }

    @Test
    fun `outstanding grants are capped`() {
        val camera = manager(MutableClock())
        repeat(LiveCameraGrantManager.MAX_OUTSTANDING) {
            assertNotNull(camera.issue())
        }
        assertNull(camera.issue())
        // Redeeming one frees a slot.
        val first = camera.outstandingCount
        assertTrue(first == LiveCameraGrantManager.MAX_OUTSTANDING)
    }

    @Test
    fun `redeeming frees the outstanding budget`() {
        val clock = MutableClock()
        val camera = manager(clock)
        val tokens = (1..LiveCameraGrantManager.MAX_OUTSTANDING).map { camera.issue()!! }
        assertNull(camera.issue())
        assertTrue(camera.redeem(tokens.first()))
        assertNotNull(camera.issue())
    }

    @Test
    fun `expired grants free outstanding slots`() {
        val clock = MutableClock()
        val camera = manager(clock)
        repeat(LiveCameraGrantManager.MAX_OUTSTANDING) { camera.issue() }
        clock.now += LiveCameraGrantManager.TTL_MS + 1
        assertNotNull(camera.issue())
    }

    @Test
    fun `revokeAll drops everything`() {
        val camera = manager(MutableClock())
        val token = camera.issue()!!
        camera.revokeAll()
        assertFalse(camera.redeem(token))
        assertEquals(0, camera.outstandingCount)
    }
}
