package com.abasing.airslice.domain.repository

import com.abasing.airslice.domain.model.ConnectedClient
import com.abasing.airslice.domain.model.PendingClientRequest
import kotlinx.coroutines.flow.StateFlow

interface SessionRepository {
    val pendingRequest: StateFlow<PendingClientRequest?>
    val connectedClients: StateFlow<List<ConnectedClient>>

    fun approveConnectionRequest(requestId: String)
    fun denyConnectionRequest(requestId: String)
    fun revokeClientSession(sessionId: String)
}
