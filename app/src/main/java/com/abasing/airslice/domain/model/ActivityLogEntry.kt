package com.abasing.airslice.domain.model

import java.util.UUID

/** What kind of event a Recent Activity row describes. */
enum class ActivityLogKind {
    CONNECTED,
    DISCONNECTED,
    STREAMING_VIDEO,
    DOWNLOADING,
    UPLOADING,
    VIEWING_MEDIA,
    BROWSING
}

/**
 * One Recent Activity entry shown below the Connected Devices card on the
 * host home screen. Entries are in-memory only (cleared when the process
 * dies) and capped by the session manager, so the feed can never grow.
 */
data class ActivityLogEntry(
    val id: String = UUID.randomUUID().toString(),
    val deviceAndBrowser: String,
    val clientIp: String,
    val kind: ActivityLogKind,
    val targetFileName: String? = null,
    val timestampMillis: Long
)
