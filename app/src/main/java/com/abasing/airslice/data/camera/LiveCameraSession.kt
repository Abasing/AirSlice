package com.abasing.airslice.data.camera

import com.abasing.airslice.data.camera.LiveCameraWire.WireException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.EOFException
import java.io.IOException
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * One connected desktop client of the Live Camera stream.
 *
 * Threading model: a reader coroutine blocks on the socket (IO dispatcher)
 * parsing frames and dispatching JSON control messages to the [listener]; a
 * writer coroutine drains the bounded [sendQueue] plus a small control
 * channel, sending keepalive pings while idle. Encoded frames flow through
 * [sendQueue] which drops stale frames under backpressure instead of letting
 * a slow network accumulate latency.
 */
class LiveCameraSession(
    val scope: CoroutineScope,
    private val socket: Socket,
    private val listener: Listener
) {
    companion object {
        private const val TAG = "LiveCameraSession"
        private const val HANDSHAKE_TIMEOUT_MS = 8_000
        private const val CONTROL_QUEUE_CAPACITY = 32

        /** Control traffic is tiny JSON; larger frames are hostile or broken. */
        private const val MAX_CONTROL_FRAME_BYTES = 64 * 1024
    }

    interface Listener {
        /** First message validated; return the welcome payload or an error. */
        fun onHello(session: LiveCameraSession, hello: JSONObject): WelcomeResult
        fun onControlMessage(session: LiveCameraSession, message: JSONObject)
        fun onSessionClosed(session: LiveCameraSession)
    }

    class WelcomeResult(val json: JSONObject?, val error: String?) {
        companion object {
            fun ok(json: JSONObject) = WelcomeResult(json, null)
            fun reject(error: String) = WelcomeResult(null, error)
        }
    }

    val clientAddress: String =
        socket.inetAddress?.hostAddress?.removePrefix("::ffff:") ?: "unknown"

    /** Populated from the hello message. */
    @Volatile
    var clientName: String = "Desktop"
        private set

    /**
     * True once the hello grant was accepted by the manager. Only
     * authenticated sessions hold streaming slots; pre-auth connections are
     * capped separately so a silent squatter cannot occupy the pool a
     * legitimate desktop needs.
     */
    @Volatile
    var authenticated: Boolean = false

    val sendQueue = FrameSendQueue()

    private val controlChannel = Channel<ByteArray>(CONTROL_QUEUE_CAPACITY)
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val closed = AtomicBoolean(false)
    private val lastReceivedAt = AtomicLong(System.currentTimeMillis())
    private var readerJob: Job? = null
    private var writerJob: Job? = null
    private val output = BufferedOutputStream(socket.getOutputStream(), 64 * 1024)
    private val input = BufferedInputStream(socket.getInputStream(), 32 * 1024)

    /** Wall-clock ms of the last frame this client successfully read. */
    val lastActivityMs: Long get() = lastReceivedAt.get()

    val isOpen: Boolean get() = !closed.get()

    fun start() {
        readerJob = scope.launch(Dispatchers.IO) { runReader() }
        writerJob = scope.launch(Dispatchers.IO) { runWriter() }
    }

    /** Queues a JSON control message; dropped (with a log) if the client is gone. */
    fun sendControl(json: JSONObject) {
        if (!isOpen) return
        val bytes = LiveCameraWire.encodeJson(json.toString())
        val result = controlChannel.trySend(bytes)
        if (result.isFailure) {
            // Client is not draining; the reader timeout will close the session.
            wake.trySend(Unit)
        } else {
            wake.trySend(Unit)
        }
    }

    /** Queue an encoded sample through the backpressure policy. */
    fun enqueueSample(sample: LiveCameraWire.H264Sample) {
        if (!isOpen) return
        sendQueue.offer(sample)
        wake.trySend(Unit)
    }

    /** Immediately terminate the session and notify the listener once. */
    fun close() {
        if (!closed.compareAndSet(false, true)) return
        try {
            socket.close()
        } catch (_: Exception) {
            // Already closed.
        }
        controlChannel.close()
        readerJob?.cancel()
        writerJob?.cancel()
        listener.onSessionClosed(this)
    }

    private suspend fun runReader() {
        try {
            socket.soTimeout = HANDSHAKE_TIMEOUT_MS
            val reader = LiveCameraWire.FrameReader(input)
            // 1. Hello handshake
            val helloFrame = reader.read()
            if (!helloFrame.isJson) throw WireException("First frame must be JSON")
            val hello = JSONObject(String(helloFrame.payload, Charsets.UTF_8))
            if (hello.optString("type") != "hello") throw WireException("Expected hello")
            clientName = hello.optString("name").ifBlank { "Desktop" }.take(60)
            val welcome = listener.onHello(this, hello)
            if (welcome.error != null) {
                writeNow(JSONObject().apply {
                    put("type", "error")
                    put("error", welcome.error)
                    put("fatal", true)
                })
                close()
                return
            }
            sendControl(welcome.json!!)
            socket.soTimeout = LiveCameraWire.SESSION_TIMEOUT_MS.toInt()

            // 2. Steady state: frames until EOF/timeout.
            while (!closed.get() && scope.isActive) {
                val frame = try {
                    reader.read()
                } catch (e: SocketTimeoutException) {
                    // soTimeout is a read-slice timeout; only give up when the
                    // whole session has been silent past the deadline.
                    if (System.currentTimeMillis() - lastReceivedAt.get() > LiveCameraWire.SESSION_TIMEOUT_MS) {
                        throw e
                    }
                    continue
                }
                lastReceivedAt.set(System.currentTimeMillis())
                if (frame.isJson) {
                    if (frame.payload.size > MAX_CONTROL_FRAME_BYTES) {
                        // Bounds parser cost (deeply nested JSON) and makes
                        // hostile oversized payloads a clean rejection.
                        throw WireException("Control frame exceeds ${MAX_CONTROL_FRAME_BYTES} bytes")
                    }
                    val message = JSONObject(String(frame.payload, Charsets.UTF_8))
                    when (message.optString("type")) {
                        "ping" -> sendControl(JSONObject().put("type", "pong"))
                        "stop" -> {
                            close()
                            return
                        }
                        else -> listener.onControlMessage(this, message)
                    }
                }
                // H.264 frames client->server are not part of the protocol; ignore.
            }
        } catch (e: Exception) {
            when (e) {
                is EOFException, is IOException, is WireException -> Unit
                else -> android.util.Log.w(TAG, "Session reader ended: ${e.message}")
            }
        } finally {
            close()
        }
    }

    private suspend fun runWriter() {
        try {
            var lastPingAt = 0L
            while (!closed.get() && scope.isActive) {
                var wrote = false
                // Control messages have priority over video frames.
                while (true) {
                    val control = controlChannel.tryReceive().getOrNull() ?: break
                    output.write(control)
                    wrote = true
                }
                while (true) {
                    val sample = sendQueue.poll() ?: break
                    output.write(LiveCameraWire.encodeH264(sample))
                    wrote = true
                }
                if (wrote) output.flush()
                val now = System.currentTimeMillis()
                if (now - lastPingAt >= LiveCameraWire.PING_INTERVAL_MS) {
                    output.write(LiveCameraWire.encodeJson("{\"type\":\"ping\"}"))
                    output.flush()
                    lastPingAt = now
                }
                try {
                    withTimeoutOrNull(200) { wake.receive() }
                } catch (_: Exception) {
                    // Channel closed during shutdown.
                }
            }
        } catch (e: Exception) {
            when (e) {
                is IOException, is WireException -> Unit
                else -> android.util.Log.w(TAG, "Session writer ended: ${e.message}")
            }
        } finally {
            close()
        }
    }

    /** Writes one JSON frame synchronously (handshake errors only). */
    private fun writeNow(json: JSONObject) {
        withIO {
            output.write(LiveCameraWire.encodeJson(json.toString()))
            output.flush()
        }
    }

    private inline fun withIO(block: () -> Unit) {
        try {
            block()
        } catch (_: Exception) {
            // Handshake failure path; the reader's close() handles teardown.
        }
    }
}
