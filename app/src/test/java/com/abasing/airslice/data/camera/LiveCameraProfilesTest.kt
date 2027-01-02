package com.abasing.airslice.data.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveCameraProfilesTest {

    private class FakeEncoder(
        private val sizes: Set<String>,
        private val exists: Boolean = true
    ) : EncoderCapabilities {
        override fun supports(width: Int, height: Int, fps: Int): Boolean =
            "$width@$fps" in sizes
        override fun encoderExists(): Boolean = exists
    }

    @Test
    fun `only hardware-supported profiles are advertised`() {
        val supported = supportedProfiles(
            FakeEncoder(setOf("1280@30", "1920@30", "1920@60"))
        )
        assertEquals(listOf("720p30", "1080p30", "1080p60"), supported.map { it.id })
    }

    @Test
    fun `a device with no support falls back to the smallest candidate`() {
        val supported = supportedProfiles(FakeEncoder(emptySet()))
        assertEquals(listOf("720p30"), supported.map { it.id })
    }

    @Test
    fun `no encoder means no profiles`() {
        val supported = supportedProfiles(FakeEncoder(setOf("1280@30"), exists = false))
        assertTrue(supported.isEmpty())
    }

    @Test
    fun `camera size gate filters large profiles`() {
        val cameraGate = object : CameraSizeCapabilities {
            override fun supports(width: Int, height: Int) = width <= 1920
        }
        val supported = supportedProfiles(
            FakeEncoder(setOf("1280@30", "1920@30", "1920@60", "3840@30")),
            cameraGate
        )
        assertEquals(listOf("720p30", "1080p30", "1080p60"), supported.map { it.id })
    }

    @Test
    fun `bitrate grows with resolution and fps and stays bounded`() {
        val p720 = LiveCameraProfiles.byId("720p30")!!
        val p1080 = LiveCameraProfiles.byId("1080p30")!!
        val p4k = LiveCameraProfiles.byId("2160p30")!!
        assertTrue(LiveCameraProfiles.baseBitrateBps(p720) < LiveCameraProfiles.baseBitrateBps(p1080))
        assertTrue(LiveCameraProfiles.baseBitrateBps(p1080) < LiveCameraProfiles.baseBitrateBps(p4k))
        // The 60 fps variant carries more bits than 30 fps at the same size.
        val p108060 = LiveCameraProfiles.byId("1080p60")!!
        assertTrue(LiveCameraProfiles.baseBitrateBps(p1080) < LiveCameraProfiles.baseBitrateBps(p108060))
        // Upper bound keeps absurd bitrates off Wi-Fi.
        assertTrue(LiveCameraProfiles.baseBitrateBps(p4k) <= 40_000_000)
    }

    @Test
    fun `quality presets scale the bitrate monotonically`() {
        val profile = LiveCameraProfiles.profileByIdOrDefault("1080p30")
        val balanced = LiveCameraProfiles.qualityById("balanced")
        val high = LiveCameraProfiles.qualityById("high")
        val max = LiveCameraProfiles.qualityById("max")
        val b = LiveCameraProfiles.bitrateFor(profile, balanced)
        val h = LiveCameraProfiles.bitrateFor(profile, high)
        val m = LiveCameraProfiles.bitrateFor(profile, max)
        assertTrue(b < h && h < m)
        assertTrue(m <= 60_000_000)
    }

    @Test
    fun `unknown ids fall back to defaults`() {
        assertEquals(LiveCameraProfiles.DEFAULT_PROFILE_ID, LiveCameraProfiles.profileByIdOrDefault("nope").id)
        assertEquals(
            "balanced",
            LiveCameraProfiles.qualityById("nope").id
        )
    }
}
