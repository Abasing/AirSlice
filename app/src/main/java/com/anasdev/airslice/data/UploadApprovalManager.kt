package com.anasdev.airslice.data

import com.anasdev.airslice.domain.model.ApprovalStatus
import com.anasdev.airslice.domain.model.PendingUploadRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Approval gate for guest -> host file transfers. A guest can no longer push a
 * file straight into phone storage: it first asks, the host sees a live
 * notification, and only an explicit approval lets the bytes through.
 */
@Singleton
class UploadApprovalManager @Inject constructor() {

    private val activeRequests = ConcurrentHashMap<String, PendingUploadRequest>()

    private val _pendingRequest = MutableStateFlow<PendingUploadRequest?>(null)
    val pendingRequest: StateFlow<PendingUploadRequest?> = _pendingRequest.asStateFlow()

    fun createRequest(clientIp: String, fileName: String, sizeBytes: Long): PendingUploadRequest {
        val request = PendingUploadRequest(
            requestId = UUID.randomUUID().toString(),
            clientIp = clientIp,
            fileName = fileName,
            sizeBytes = sizeBytes
        )
        activeRequests[request.requestId] = request
        _pendingRequest.value = request
        return request
    }

    fun statusOf(requestId: String): ApprovalStatus {
        return activeRequests[requestId]?.status ?: ApprovalStatus.DENIED
    }

    fun approve(requestId: String) {
        val req = activeRequests[requestId] ?: return
        activeRequests[requestId] = req.copy(status = ApprovalStatus.APPROVED)
        if (_pendingRequest.value?.requestId == requestId) {
            _pendingRequest.value = null
        }
    }

    fun deny(requestId: String) {
        val req = activeRequests[requestId] ?: return
        activeRequests[requestId] = req.copy(status = ApprovalStatus.DENIED)
        if (_pendingRequest.value?.requestId == requestId) {
            _pendingRequest.value = null
        }
    }

    fun clearPending() {
        _pendingRequest.value = null
    }

    /** Pairing-style reset when the host URL changes / server restarts. */
    fun clearAll() {
        activeRequests.clear()
        _pendingRequest.value = null
    }

    /** One approved transfer is consumed exactly once by the actual upload. */
    fun consumeIfApproved(requestId: String, clientIp: String): Boolean {
        val req = activeRequests[requestId] ?: return false
        if (req.status != ApprovalStatus.APPROVED) return false
        if (normalize(req.clientIp) != normalize(clientIp)) return false
        activeRequests.remove(requestId)
        if (_pendingRequest.value?.requestId == requestId) {
            _pendingRequest.value = null
        }
        return true
    }

    private fun normalize(ip: String): String = ip.trim().removePrefix("::ffff:")
}
