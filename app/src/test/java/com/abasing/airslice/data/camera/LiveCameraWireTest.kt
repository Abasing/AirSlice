package com.abasing.airslice.data.camera

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException

class LiveCameraWireTest {

    private fun jsonFrame(text: String) = LiveCameraWire.encodeJson(text)

    @Test
    fun `json frame roundtrips through the reader`() {
        val payload = """{"type":"hello","token":"abc"}"""
        val stream = ByteArrayInputStream(jsonFrame(payload))
        val reader = LiveCameraWire.FrameReader(stream)
        val frame = reader.read()
        assertTrue(frame.isJson)
        assertEquals(payload, String(frame.payload, Charsets.UTF_8))
        // Nothing after the frame.
        assertThrows(EOFException::class.java) { reader.read() }
    }

    @Test
    fun `h264 frame roundtrips kind and pts`() {
        val nals = byteArrayOf(0, 0, 0, 1, 9, -1 /* slice header */)
        val encoded = LiveCameraWire.encodeH264(LiveCameraWire.H264Sample(LiveCameraWire.H264_KEYFRAME, 123_456L, nals))
        val reader = LiveCameraWire.FrameReader(ByteArrayInputStream(encoded))
        val frame = reader.read()
        assertTrue(frame.isH264)
        val sample = LiveCameraWire.decodeH264Payload(frame.payload)
        assertEquals(LiveCameraWire.H264_KEYFRAME, sample.kind)
        assertEquals(123_456L, sample.ptsUs)
        assertArrayEquals(nals, sample.data)
    }

    @Test
    fun `pts crosses the signed 64-bit range`() {
        val pts = 1L shl 40 // well past 32-bit range
        val encoded = LiveCameraWire.encodeH264(LiveCameraWire.H264Sample(LiveCameraWire.H264_DELTA, pts, byteArrayOf(1)))
        val sample = LiveCameraWire.decodeH264Payload(LiveCameraWire.FrameReader(ByteArrayInputStream(encoded)).read().payload)
        assertEquals(pts, sample.ptsUs)
    }

    @Test
    fun `unknown frame type is rejected`() {
        val bogus = byteArrayOf(0x07, 0, 0, 0, 0)
        val reader = LiveCameraWire.FrameReader(ByteArrayInputStream(bogus))
        assertThrows(LiveCameraWire.WireException::class.java) { reader.read() }
    }

    @Test
    fun `oversized length is rejected instead of allocating`() {
        // type JSON + length 0x00FFFFFFF (beyond MAX_FRAME_BYTES)
        val bogus = byteArrayOf(0x01, 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0x0F)
        val reader = LiveCameraWire.FrameReader(ByteArrayInputStream(bogus))
        assertThrows(LiveCameraWire.WireException::class.java) { reader.read() }
    }

    @Test
    fun `truncated frame reports EOF not garbage`() {
        val full = jsonFrame("""{"type":"ping"}""")
        val truncated = full.copyOf(full.size - 3)
        val reader = LiveCameraWire.FrameReader(ByteArrayInputStream(truncated))
        assertThrows(EOFException::class.java) { reader.read() }
    }

    @Test
    fun `short h264 payload is rejected`() {
        assertThrows(LiveCameraWire.WireException::class.java) {
            LiveCameraWire.decodeH264Payload(ByteArray(4))
        }
    }

    @Test
    fun `unknown h264 kind is rejected`() {
        val payload = ByteArray(16)
        payload[0] = 9
        assertThrows(LiveCameraWire.WireException::class.java) {
            LiveCameraWire.decodeH264Payload(payload)
        }
    }

    @Test
    fun `accumulator splits concatenated frames`() {
        val stream = ByteArrayOutputStream()
        stream.write(jsonFrame("""{"type":"ping"}"""))
        stream.write(LiveCameraWire.encodeH264(LiveCameraWire.H264Sample(LiveCameraWire.H264_DELTA, 5, byteArrayOf(3, 1, 4))))
        stream.write(jsonFrame("""{"type":"pong"}"""))
        val accumulator = LiveCameraWire.FrameAccumulator()
        accumulator.feed(stream.toByteArray())
        val frames = accumulator.frames()
        assertEquals(3, frames.size)
        assertTrue(frames[0].isJson)
        assertTrue(frames[1].isH264)
        assertTrue(frames[2].isJson)
        // Fully consumed, nothing partial left.
        assertTrue(accumulator.frames().isEmpty())
    }

    @Test
    fun `accumulator keeps a partial frame across feeds`() {
        val first = jsonFrame("""{"type":"ping"}""")
        val second = jsonFrame("""{"type":"pong"}""")
        val accumulator = LiveCameraWire.FrameAccumulator()
        accumulator.feed(first)
        accumulator.feed(second.copyOfRange(0, 3)) // partial header+payload
        val frames = accumulator.frames()
        assertEquals(1, frames.size)
        assertTrue(String(frames[0].payload).contains("ping"))
        accumulator.feed(second.copyOfRange(3, second.size))
        val rest = accumulator.frames()
        assertEquals(1, rest.size)
        assertTrue(String(rest[0].payload).contains("pong"))
    }
}
