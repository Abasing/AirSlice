package com.abasing.airslice.data.camera

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * Wire framing for the Live Camera stream (contract shared with the Windows
 * desktop client, desktop/src/camera.rs).
 *
 * Every message travels as one frame:
 *
 *   [type: u8][length: u32 LE][payload: length bytes]
 *
 * Frame types:
 *   0x01  JSON control message (UTF-8, one object with a "type" field)
 *   0x02  H.264 data. Payload = [kind: u8][pts_us: u64 LE][Annex-B NAL bytes]
 *         kind 0 = codec config (SPS/PPS), 1 = keyframe, 2 = inter frame
 *
 * The camera listener is a plain TCP socket bound while the user has Live
 * Camera started; every connection must present a single-use grant token
 * obtained through the authenticated HTTP API, so no unauthenticated camera
 * endpoint is ever reachable.
 */
object LiveCameraWire {
    const val FRAME_JSON: Int = 0x01
    const val FRAME_H264: Int = 0x02

    /** H.264 payload kinds. */
    const val H264_CONFIG: Int = 0
    const val H264_KEYFRAME: Int = 1
    const val H264_DELTA: Int = 2

    /** Header size on the wire: 1 type byte + 4 length bytes. */
    const val HEADER_BYTES = 5

    /**
     * Largest frame accepted. A 4K keyframe at the bitrates we use stays well
     * under 2 MB; 4 MB leaves headroom while still bounding memory when a
     * corrupt stream produces a garbage length.
     */
    const val MAX_FRAME_BYTES = 4 * 1024 * 1024

    /** Silence limit on a session before it is considered dead. */
    const val SESSION_TIMEOUT_MS = 10_000L

    /** Keepalive interval both sides send ping frames at. */
    const val PING_INTERVAL_MS = 2_000L

    class WireException(message: String) : IOException(message)

    data class Frame(val type: Int, val payload: ByteArray) {
        val isJson: Boolean get() = type == FRAME_JSON
        val isH264: Boolean get() = type == FRAME_H264
    }

    /** H.264 frame with its sample kind and capture timestamp in microseconds. */
    class H264Sample(
        val kind: Int,
        val ptsUs: Long,
        val data: ByteArray
    )

    fun encodeJson(json: String): ByteArray = encodeFrame(FRAME_JSON, json.toByteArray(Charsets.UTF_8))

    fun encodeH264(sample: H264Sample): ByteArray {
        val payload = ByteArray(1 + 8 + sample.data.size)
        payload[0] = sample.kind.toByte()
        writeU64LE(payload, 1, sample.ptsUs)
        System.arraycopy(sample.data, 0, payload, 9, sample.data.size)
        return encodeFrame(FRAME_H264, payload)
    }

    fun encodeFrame(type: Int, payload: ByteArray): ByteArray {
        if (type != FRAME_JSON && type != FRAME_H264) {
            throw WireException("Unknown frame type $type")
        }
        if (payload.size > MAX_FRAME_BYTES) {
            throw WireException("Frame too large: ${payload.size}")
        }
        val out = ByteArray(HEADER_BYTES + payload.size)
        out[0] = type.toByte()
        writeU32LE(out, 1, payload.size)
        System.arraycopy(payload, 0, out, HEADER_BYTES, payload.size)
        return out
    }

    /** Parses the H.264 payload laid out by [encodeH264]. */
    fun decodeH264Payload(payload: ByteArray): H264Sample {
        if (payload.size < 9) {
            throw WireException("H.264 frame too short: ${payload.size}")
        }
        val kind = payload[0].toInt() and 0xFF
        if (kind != H264_CONFIG && kind != H264_KEYFRAME && kind != H264_DELTA) {
            throw WireException("Unknown H.264 kind $kind")
        }
        val pts = readU64LE(payload, 1)
        val data = payload.copyOfRange(9, payload.size)
        return H264Sample(kind, pts, data)
    }

    /**
     * Incremental frame reader. Reads exactly one frame per [read] call using
     * the blocking stream; throws [WireException] on malformed input and
     * [EOFException] on a clean end of stream.
     */
    class FrameReader(private val input: InputStream) {
        private val header = ByteArray(HEADER_BYTES)

        fun read(): Frame {
            readFully(header, HEADER_BYTES)
            val type = header[0].toInt() and 0xFF
            if (type != FRAME_JSON && type != FRAME_H264) {
                throw WireException("Unknown frame type $type")
            }
            val length = readU32LE(header, 1).toInt()
            if (length < 0 || length > MAX_FRAME_BYTES) {
                throw WireException("Frame length out of bounds: $length")
            }
            val payload = if (length == 0) ByteArray(0) else ByteArray(length)
            readFully(payload, length)
            return Frame(type, payload)
        }

        private fun readFully(buffer: ByteArray, count: Int) {
            var read = 0
            while (read < count) {
                val n = input.read(buffer, read, count - read)
                if (n < 0) {
                    throw EOFException("Stream ended mid-frame")
                }
                read += n
            }
        }
    }

    /** Accumulates bytes and yields complete frames as they arrive (test helper). */
    class FrameAccumulator {
        private val buffer = ByteArrayOutputStream()

        fun feed(bytes: ByteArray) {
            buffer.write(bytes)
        }

        fun frames(): List<Frame> {
            val out = mutableListOf<Frame>()
            val data = buffer.toByteArray()
            var offset = 0
            while (offset + HEADER_BYTES <= data.size) {
                val type = data[offset].toInt() and 0xFF
                if (type != FRAME_JSON && type != FRAME_H264) {
                    throw WireException("Unknown frame type $type")
                }
                val length = readU32LE(data, offset + 1).toInt()
                if (length < 0 || length > MAX_FRAME_BYTES) {
                    throw WireException("Frame length out of bounds: $length")
                }
                if (offset + HEADER_BYTES + length > data.size) break
                val payload = data.copyOfRange(offset + HEADER_BYTES, offset + HEADER_BYTES + length)
                out.add(Frame(type, payload))
                offset += HEADER_BYTES + length
            }
            buffer.reset()
            buffer.write(data.copyOfRange(offset, data.size))
            return out
        }
    }

    internal fun writeU32LE(target: ByteArray, offset: Int, value: Int) {
        target[offset] = (value and 0xFF).toByte()
        target[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        target[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        target[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }

    internal fun readU32LE(source: ByteArray, offset: Int): Long {
        return ((source[offset].toLong() and 0xFF)) or
            ((source[offset + 1].toLong() and 0xFF) shl 8) or
            ((source[offset + 2].toLong() and 0xFF) shl 16) or
            ((source[offset + 3].toLong() and 0xFF) shl 24)
    }

    internal fun writeU64LE(target: ByteArray, offset: Int, value: Long) {
        for (i in 0 until 8) {
            target[offset + i] = ((value ushr (8 * i)) and 0xFF).toByte()
        }
    }

    internal fun readU64LE(source: ByteArray, offset: Int): Long {
        var result = 0L
        for (i in 7 downTo 0) {
            result = (result shl 8) or (source[offset + i].toLong() and 0xFF)
        }
        return result
    }
}
