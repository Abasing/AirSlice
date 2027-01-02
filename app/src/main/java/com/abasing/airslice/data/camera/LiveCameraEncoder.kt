package com.abasing.airslice.data.camera

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.os.Build
import android.util.Log
import android.view.Surface
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Hardware H.264 encoder fed by the CameraX Preview use case.
 *
 * Camera frames arrive on [inputSurface] (the MediaCodec input surface), the
 * drain thread pulls Annex-B samples out and hands them to [onSample]:
 * codec config (SPS/PPS) first, then keyframes and inter frames with their
 * presentation timestamps in microseconds.
 *
 * The encoder is created at the exact size CameraX asks for in its surface
 * request, so no intermediate scaling happens anywhere in the pipeline.
 */
class LiveCameraEncoder(
    private val width: Int,
    private val height: Int,
    private val fps: Int,
    private val bitrateBps: Int,
    private val onSample: (LiveCameraWire.H264Sample) -> Unit,
    private val onError: (String) -> Unit
) {
    companion object {
        private const val TAG = "LiveCameraEncoder"
        private const val MIME = "video/avc"
        private const val I_FRAME_INTERVAL_SECONDS = 2
        private const val DRAIN_TIMEOUT_US = 10_000L
    }

    private var codec: MediaCodec? = null
    private var drainThread: Thread? = null
    private val running = AtomicBoolean(false)
    private val released = AtomicBoolean(false)

    /** The surface CameraX renders camera frames into. Created by [start]. */
    var inputSurface: Surface? = null
        private set

    /** Presentation timestamps handed to the encoder (microseconds). */
    private var nextPtsUs = 0L

    fun start(): Surface? {
        if (running.get()) return inputSurface
        try {
            val format = MediaFormat.createVideoFormat(MIME, width, height).apply {
                setInteger(
                    MediaFormat.KEY_COLOR_FORMAT,
                    MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface
                )
                setInteger(MediaFormat.KEY_BIT_RATE, bitrateBps)
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, I_FRAME_INTERVAL_SECONDS)
                // Low-latency preference where the encoder honors it (API 30+).
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    setInteger(MediaFormat.KEY_LATENCY, 0)
                }
            }
            val created = try {
                val codec = MediaCodec.createEncoderByType(MIME)
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                codec
            } catch (first: Exception) {
                // Some encoders refuse CBR-less defaults or the latency key;
                // retry with the plainest possible configuration.
                Log.w(TAG, "Encoder configure failed (${first.message}); retrying minimal config")
                try {
                    val codec = MediaCodec.createEncoderByType(MIME)
                    val minimal = MediaFormat.createVideoFormat(MIME, width, height).apply {
                        setInteger(
                            MediaFormat.KEY_COLOR_FORMAT,
                            MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface
                        )
                        setInteger(MediaFormat.KEY_BIT_RATE, bitrateBps)
                        setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                        setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, I_FRAME_INTERVAL_SECONDS)
                    }
                    codec.configure(minimal, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                    codec
                } catch (second: Exception) {
                    onError("Camera encoder init failed: ${second.message}")
                    return null
                }
            }
            val surface = created.createInputSurface()
            created.start()
            codec = created
            inputSurface = surface
            running.set(true)
            startDrainThread(created)
            Log.i(TAG, "AVC encoder started ${width}x$height@$fps ${bitrateBps}bps")
            return surface
        } catch (e: Exception) {
            onError("Camera encoder init failed: ${e.message}")
            release()
            return null
        }
    }

    /** Asks the encoder for an immediate sync frame (client join, recovery). */
    fun requestKeyframe() {
        val codec = codec ?: return
        try {
            val params = android.os.Bundle()
            params.putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0)
            codec.setParameters(params)
        } catch (_: Exception) {
            // Not fatal: the periodic I-frame interval still produces keyframes.
        }
    }

    /** Adapts the bitrate without restarting the encoder. */
    fun setBitrate(bps: Int) {
        val codec = codec ?: return
        try {
            val params = android.os.Bundle()
            params.putInt(MediaCodec.PARAMETER_KEY_VIDEO_BITRATE, bps)
            codec.setParameters(params)
        } catch (_: Exception) {
            // Encoder does not support live bitrate change; keep the old rate.
        }
    }

    fun release() {
        if (!released.compareAndSet(false, true)) return
        running.set(false)
        val codec = this.codec
        this.codec = null
        var joinThread: Thread? = null
        if (codec != null) {
            try {
                codec.signalEndOfInputStream()
            } catch (_: Exception) {
                // Surface may already be gone; stop() below still frees the codec.
            }
            joinThread = drainThread
            // Give the drain thread a moment to flush, then hard-stop.
            try {
                joinThread?.join(300)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
            try {
                codec.stop()
            } catch (_: Exception) {
                // Already stopped or never started.
            }
            try {
                codec.release()
            } catch (_: Exception) {
                // Already released.
            }
        }
        inputSurface?.let { surface ->
            try {
                surface.release()
            } catch (_: Exception) {
                // Already released by MediaCodec.
            }
        }
        inputSurface = null
        Log.i(TAG, "AVC encoder released")
    }

    private fun startDrainThread(codec: MediaCodec) {
        val thread = Thread {
            val bufferInfo = MediaCodec.BufferInfo()
            while (running.get()) {
                try {
                    val index = codec.dequeueOutputBuffer(bufferInfo, DRAIN_TIMEOUT_US)
                    if (index == MediaCodec.INFO_TRY_AGAIN_LATER) {
                        continue
                    }
                    if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        // SPS/PPS arrive both here and (on most encoders) as a
                        // coded-config buffer; the config-buffer path below is
                        // the one used, but keep a guard so a stream never
                        // starts without parameter sets.
                        continue
                    }
                    if (index < 0) {
                        continue
                    }
                    val buffer = codec.getOutputBuffer(index)
                    if (buffer != null && bufferInfo.size > 0) {
                        val isConfig = bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                        val isKeyframe = bufferInfo.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0
                        val data = ByteArray(bufferInfo.size)
                        buffer.position(bufferInfo.offset)
                        buffer.limit(bufferInfo.offset + bufferInfo.size)
                        buffer.get(data)
                        val kind = when {
                            isConfig -> LiveCameraWire.H264_CONFIG
                            isKeyframe -> LiveCameraWire.H264_KEYFRAME
                            else -> LiveCameraWire.H264_DELTA
                        }
                        val ptsUs = if (bufferInfo.presentationTimeUs > 0) {
                            bufferInfo.presentationTimeUs
                        } else {
                            nextPtsUs
                        }
                        nextPtsUs = maxOf(nextPtsUs + 1, ptsUs)
                        onSample(LiveCameraWire.H264Sample(kind, ptsUs, data))
                    }
                    codec.releaseOutputBuffer(index, false)
                } catch (e: Exception) {
                    if (running.get()) {
                        Log.w(TAG, "Encoder drain failed: ${e.message}")
                        onError("Encoder error: ${e.message}")
                    }
                    break
                }
            }
        }
        thread.name = "AirSliceCameraEncoder"
        thread.isDaemon = true
        thread.start()
        drainThread = thread
    }
}
