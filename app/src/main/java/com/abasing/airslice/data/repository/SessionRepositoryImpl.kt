package com.abasing.airslice.data.repository

import com.abasing.airslice.data.DeviceAuditEvent
import com.abasing.airslice.data.DeviceDirectory
import com.abasing.airslice.data.KnownDevice
import com.abasing.airslice.data.ConnectedSessionManager
import com.abasing.airslice.data.ConnectionApprovalManager
import com.abasing.airslice.domain.model.ActivityLogEntry
import com.abasing.airslice.domain.model.ConnectedClient
import com.abasing.airslice.domain.model.PendingClientRequest
import com.abasing.airslice.domain.repository.SessionRepository
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SessionRepositoryImpl @Inject constructor(
    private val connectionApprovalManager: ConnectionApprovalManager,
    private val connectedSessionManager: ConnectedSessionManager,
    private val deviceDirectory: DeviceDirectory
) : SessionRepository {

    override val pendingRequest: StateFlow<PendingClientRequest?>
        get() = connectionApprovalManager.pendingRequest

    override val connectedClients: StateFlow<List<ConnectedClient>>
        get() = connectedSessionManager.connectedClients

    override val activityLog: StateFlow<List<ActivityLogEntry>>
        get() = connectedSessionManager.activityLog

    override fun clearActivityLog() {
        connectedSessionManager.clearActivityLog()
    }

    override fun approveConnectionRequest(requestId: String) {
        connectionApprovalManager.approveRequest(requestId)
    }

    override fun denyConnectionRequest(requestId: String) {
        connectionApprovalManager.denyRequest(requestId)
    }

    override fun revokeClientSession(sessionId: String) {
        connectedSessionManager.revokeSession(sessionId)
    }

    override fun revokeClientIp(clientIp: String) {
        connectedSessionManager.revokeSessionForIp(clientIp)
    }

    override val knownDevices: StateFlow<List<KnownDevice>>
        get() = deviceDirectory.knownDevices

    override fun auditFor(clientIp: String): List<DeviceAuditEvent> {
        return deviceDirectory.auditFor(clientIp)
    }

    override fun renameDevice(clientIp: String, name: String) {
        deviceDirectory.renameDevice(clientIp, name)
    }

    override fun forgetDevice(clientIp: String) {
        deviceDirectory.forgetDevice(clientIp)
    }
}
