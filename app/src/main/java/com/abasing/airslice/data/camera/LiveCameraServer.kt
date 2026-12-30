package com.abasing.airslice.data.camera

import android.util.Log
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

/**
 * TCP listener for Live Camera clients.
 *
 * The socket exists only while the user has Live Camera started, and every
 * connection must present a valid single-use grant from the authenticated
 * HTTP API — there is no unauthenticated camera endpoint on the network.
 *
 * The listener port is picked by [start] and reported back so the HTTP info
 * endpoint and the discovery announcement can publish it.
 */
class LiveCameraServer(
    private val grantManager: LiveCameraGrantManager,
    private val listener: LiveCameraSession.Listener
) {
    companion object {
        private const val TAG = "LiveCameraServer"
        const val DEFAULT_PORT = 8090
        private const val PORT_SCAN_RANGE = 20

        /** Streaming slots: only grant-authenticated sessions occupy these. */
        private const val MAX_AUTHENTICATED_SESSIONS = 4

        /**
         * Hard bound on connections in any state (pre-auth ones die at the
         * handshake timeout). Generous enough that silent squatters from a
         * couple of LAN addresses cannot crowd out a legitimate desktop.
         */
        private const val MAX_OPEN_CONNECTIONS = 12

        /** Pre-auth squatters from one address get nowhere near the pool. */
        private const val MAX_CONNECTIONS_PER_ADDRESS = 2
    }

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.w(TAG, "Camera server task failed: ${throwable.message}")
    }
    private val scope =
        CoroutineScope(Dispatchers.IO + SupervisorJob() + exceptionHandler)
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private val sessions = mutableSetOf<LiveCameraSession>()

    var port: Int? = null
        private set

    val activeSessionCount: Int
        get() = synchronized(sessions) { sessions.count { it.isOpen && it.authenticated } }

    /** Binds the listener, scanning upward from [DEFAULT_PORT]. */
    fun start(): Int? {
        if (serverSocket != null) return port
        val socket = ServerSocket()
        try {
            socket.reuseAddress = true
            var bound: Int? = null
            for (candidate in DEFAULT_PORT until DEFAULT_PORT + PORT_SCAN_RANGE) {
                try {
                    socket.bind(InetSocketAddress(candidate))
                    bound = candidate
                    break
                } catch (_: Exception) {
                    // Port busy; try the next one.
                }
            }
            if (bound == null) {
                Log.w(TAG, "No free camera port in $DEFAULT_PORT..${DEFAULT_PORT + PORT_SCAN_RANGE}")
                socket.close()
                return null
            }
            serverSocket = socket
            port = bound
            acceptJob = scope.launch { acceptLoop(socket) }
            Log.i(TAG, "Live camera TCP server listening on $bound")
            return bound
        } catch (e: Exception) {
            Log.w(TAG, "Camera server bind failed: ${e.message}")
            try {
                socket.close()
            } catch (_: Exception) {
                // Already closed.
            }
            return null
        }
    }

    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        try {
            serverSocket?.close()
        } catch (_: Exception) {
            // Already closed.
        }
        serverSocket = null
        port = null
        // Close outside the sessions lock: close() re-enters the listener
        // chain, which takes this lock again and then the manager's — holding
        // it here would invert that order against onHello's preemption path.
        val toClose: List<LiveCameraSession>
        synchronized(sessions) {
            toClose = sessions.toList()
            sessions.clear()
        }
        toClose.forEach { it.close() }
    }

    private suspend fun acceptLoop(socket: ServerSocket) {
        while (!socket.isClosed) {
            val client = try {
                socket.accept()
            } catch (e: Exception) {
                if (!socket.isClosed) {
                    Log.w(TAG, "Accept failed: ${e.message}")
                    kotlinx.coroutines.delay(500)
                }
                continue
            }
            handleClient(client)
        }
    }

    private fun handleClient(socket: Socket) {
        try {
            socket.tcpNoDelay = true
            socket.receiveBufferSize = 512 * 1024
            socket.sendBufferSize = 512 * 1024
        } catch (_: Exception) {
            // Buffer sizing is best effort.
        }
        val address = socket.inetAddress?.hostAddress?.removePrefix("::ffff:") ?: "unknown"
        synchronized(sessions) {
            val open = sessions.filter { it.isOpen }
            val reject = when {
                // Overall memory/socket bound across every connection state.
                open.size >= MAX_OPEN_CONNECTIONS -> true
                // One address cannot stack connections, authenticated or not.
                open.count { it.clientAddress == address } >= MAX_CONNECTIONS_PER_ADDRESS -> true
                // Streaming slots are reserved for grant-authenticated clients,
                // so unauthenticated squatters can never exhaust them.
                open.count { it.authenticated } >= MAX_AUTHENTICATED_SESSIONS -> true
                else -> false
            }
            if (reject) {
                try {
                    socket.close()
                } catch (_: Exception) {
                    // Client gone already.
                }
                return
            }
            val session = LiveCameraSession(scope, socket, sessionListener)
            sessions.add(session)
            session.start()
        }
    }

    // Re-dispatch to the outer listener, tracking session lifetime here.
    private val sessionListener = object : LiveCameraSession.Listener {
        override fun onHello(session: LiveCameraSession, hello: org.json.JSONObject) =
            listener.onHello(session, hello)

        override fun onControlMessage(session: LiveCameraSession, message: org.json.JSONObject) {
            listener.onControlMessage(session, message)
        }

        override fun onSessionClosed(session: LiveCameraSession) {
            synchronized(sessions) {
                sessions.remove(session)
            }
            listener.onSessionClosed(session)
        }
    }
}
