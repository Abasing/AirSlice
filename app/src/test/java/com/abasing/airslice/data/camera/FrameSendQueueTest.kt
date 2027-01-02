package com.abasing.airslice.data.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameSendQueueTest {

    private fun sample(kind: Int, payload: Byte = 1) =
        LiveCameraWire.H264Sample(kind, 0L, byteArrayOf(payload))

    @Test
    fun `frames flow in order when under capacity`() {
        val queue = FrameSendQueue(capacity = 4)
        queue.offer(sample(LiveCameraWire.H264_CONFIG))
        queue.offer(sample(LiveCameraWire.H264_KEYFRAME))
        queue.offer(sample(LiveCameraWire.H264_DELTA))
        assertEquals(LiveCameraWire.H264_CONFIG, queue.poll()!!.kind)
        assertEquals(LiveCameraWire.H264_KEYFRAME, queue.poll()!!.kind)
        assertEquals(LiveCameraWire.H264_DELTA, queue.poll()!!.kind)
        assertEquals(null, queue.poll())
    }

    @Test
    fun `overflow drops the incoming delta and waits for a keyframe`() {
        val queue = FrameSendQueue(capacity = 2)
        queue.offer(sample(LiveCameraWire.H264_CONFIG))
        queue.offer(sample(LiveCameraWire.H264_KEYFRAME))
        // Queue full: this delta is dropped...
        assertFalse(queue.offer(sample(LiveCameraWire.H264_DELTA)))
        assertTrue(queue.isDropping())
        // ...and so is every delta until the next keyframe.
        assertFalse(queue.offer(sample(LiveCameraWire.H264_DELTA)))
        assertEquals(2, queue.stats.dropped)
        // The keyframe resumes delivery, evicting the stale one it replaces.
        assertTrue(queue.offer(sample(LiveCameraWire.H264_KEYFRAME)))
        assertFalse(queue.isDropping())
        val kinds = generateSequence { queue.poll() }.map { it.kind }.toList()
        assertEquals(
            listOf(LiveCameraWire.H264_CONFIG, LiveCameraWire.H264_KEYFRAME),
            kinds
        )
    }

    @Test
    fun `config floods stay bounded and keep the newest configs`() {
        val queue = FrameSendQueue(capacity = 2)
        queue.offer(sample(LiveCameraWire.H264_CONFIG, 1))
        queue.offer(sample(LiveCameraWire.H264_CONFIG, 2))
        assertTrue(queue.offer(sample(LiveCameraWire.H264_CONFIG, 3)))
        val delivered = generateSequence { queue.poll() }.toList()
        // Capacity is a hard bound; the newest configs survive the trim.
        assertEquals(2, delivered.size)
        delivered.forEach { assertEquals(LiveCameraWire.H264_CONFIG, it.kind) }
        // FIFO: the newest config is delivered last.
        assertEquals(3, delivered.last().data[0].toInt())
    }

    @Test
    fun `full queue still admits a keyframe by evicting an old delta`() {
        val queue = FrameSendQueue(capacity = 2)
        queue.offer(sample(LiveCameraWire.H264_KEYFRAME))
        queue.offer(sample(LiveCameraWire.H264_DELTA))
        assertTrue(queue.offer(sample(LiveCameraWire.H264_KEYFRAME)))
        val kinds = generateSequence { queue.poll() }.map { it.kind }.toList()
        // The stale delta was evicted, the fresh keyframe kept.
        assertEquals(listOf(LiveCameraWire.H264_KEYFRAME, LiveCameraWire.H264_KEYFRAME), kinds)
    }

    @Test
    fun `clear resets drop state and stats stay cumulative`() {
        val queue = FrameSendQueue(capacity = 1)
        queue.offer(sample(LiveCameraWire.H264_DELTA))
        assertFalse(queue.offer(sample(LiveCameraWire.H264_DELTA)))
        queue.clear()
        assertFalse(queue.isDropping())
        assertEquals(1, queue.stats.dropped)
        assertTrue(queue.offer(sample(LiveCameraWire.H264_DELTA)))
    }

    @Test
    fun `drop episode is counted once per overflow streak`() {
        val queue = FrameSendQueue(capacity = 1)
        queue.offer(sample(LiveCameraWire.H264_DELTA))
        queue.offer(sample(LiveCameraWire.H264_DELTA))
        queue.offer(sample(LiveCameraWire.H264_DELTA))
        assertEquals(1, queue.stats.dropEpisodes)
        assertEquals(2, queue.stats.dropped)
    }
}
