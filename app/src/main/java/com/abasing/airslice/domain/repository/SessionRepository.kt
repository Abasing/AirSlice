package com.abasing.airslice.domain.repository

import com.abasing.airslice.domain.model.ActivityLogEntry
import com.abasing.airslice.domain.model.ConnectedClient
import com.abasing.airslice.domain.model.PendingClientRequest
import kotlinx.coroutines.flow.StateFlow

interface SessionRepository {
    val pendingRequest: StateFlow<PendingClientRequest?>
    val connectedClients: StateFlow<List<ConnectedClient>>

    /** Recent activity feed (newest first) plus a host-side Clear action. */
    val activityLog: StateFlow<List<ActivityLogEntry>>
    fun clearActivityLog()

    fun approveConnectionRequest(requestId: String)
    fun denyConnectionRequest(requestId: String)
    fun revokeClientSession(sessionId: String)

    /** Kick a guest by address (the Block action drops the live session). */
    fun revokeClientIp(clientIp: String)
}
