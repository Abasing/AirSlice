package com.abasing.airslice.domain.repository

import android.content.Context
import com.abasing.airslice.domain.model.ServerStatus
import kotlinx.coroutines.flow.StateFlow

interface ServerRepository {
    val serverStatus: StateFlow<ServerStatus>
    val activePort: StateFlow<Int?>
    val serverStartTimeMillis: Long
    val currentPin: String
    val sessionToken: String

    fun startServer(context: Context)
    fun stopServer(context: Context)

    /** Generates a fresh 4-digit pairing PIN (rotates the session token too,
     *  so older browser sessions must re-pair). No-op while the server is off. */
    fun regeneratePairingSession()
}
