package com.abasing.airslice.data.camera

/**
 * Bounded queue between the encoder and a client socket with live-camera
 * backpressure: never buffer a growing pile of stale frames.
 *
 * Policy: when the queue is full, the incoming frame is dropped unless it is
 * codec config; from that point all delta frames are dropped too and a sync
 * (keyframe) is requested from the encoder — the next keyframe clears the
 * state and resumes delivery. This keeps the viewer on the freshest frames
 * and caps added latency at roughly one keyframe interval, instead of letting
 * a slow client accumulate seconds of delay.
 */
class FrameSendQueue(private val capacity: Int = 8) {

    class Stats(
        var enqueued: Long = 0,
        var dropped: Long = 0,
        var dropEpisodes: Long = 0
    )

    private val queue = ArrayDeque<LiveCameraWire.H264Sample>()
    private var droppingUntilKeyframe = false
    val stats = Stats()

    /**
     * Offers one encoded sample. Returns false when the sample was dropped
     * under backpressure. Codec config is never dropped (a client without
     * SPS/PPS cannot decode anything that follows).
     */
    @Synchronized
    fun offer(sample: LiveCameraWire.H264Sample): Boolean {
        stats.enqueued++
        if (sample.kind == LiveCameraWire.H264_CONFIG) {
            queue.addLast(sample)
            trimOverflow()
            return true
        }
        if (droppingUntilKeyframe && sample.kind != LiveCameraWire.H264_KEYFRAME) {
            stats.dropped++
            return false
        }
        if (queue.size >= capacity) {
            if (sample.kind == LiveCameraWire.H264_KEYFRAME) {
                // A keyframe is exactly what we are waiting for; make room.
                dropOldestEvictable()
                queue.addLast(sample)
                droppingUntilKeyframe = false
                return true
            }
            droppingUntilKeyframe = true
            stats.dropEpisodes++
            stats.dropped++
            return false
        }
        queue.addLast(sample)
        return true
    }

    /** Takes the next sample to write, or null when empty. */
    @Synchronized
    fun poll(): LiveCameraWire.H264Sample? = queue.removeFirstOrNull()

    @Synchronized
    fun clear() {
        queue.clear()
        droppingUntilKeyframe = false
    }

    val size: Int
        get() = synchronized(this) { queue.size }

    /** True while frames are being held back waiting for the next keyframe. */
    @Synchronized
    fun isDropping(): Boolean = droppingUntilKeyframe

    private fun trimOverflow() {
        // Evict from the head (oldest). The newest entry — including a fresh
        // codec config after an encoder restart — always survives.
        while (queue.size > capacity) {
            queue.removeFirst()
            stats.dropped++
        }
    }

    /**
     * Makes room for an incoming keyframe. Priority: a stale delta goes
     * first, then a stale keyframe; the leading codec config is preserved
     * because a client without SPS/PPS cannot decode anything after it.
     */
    private fun dropOldestEvictable() {
        val deltaIndex = queue.indexOfFirst { it.kind == LiveCameraWire.H264_DELTA }
        if (deltaIndex >= 0) {
            queue.removeAt(deltaIndex)
            stats.dropped++
            return
        }
        val keyframeIndex = queue.indexOfFirst { it.kind == LiveCameraWire.H264_KEYFRAME }
        if (keyframeIndex >= 0 && queue.size > 1) {
            queue.removeAt(keyframeIndex)
            stats.dropped++
            return
        }
        if (queue.isNotEmpty()) {
            queue.removeFirst()
            stats.dropped++
        }
    }
}
