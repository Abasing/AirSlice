package com.abasing.airslice.domain.model

data class PendingUploadRequest(
    val requestId: String,
    val clientIp: String,
    val fileName: String,
    val sizeBytes: Long,
    val status: ApprovalStatus = ApprovalStatus.PENDING,
    val createdAtMs: Long = System.currentTimeMillis()
)
