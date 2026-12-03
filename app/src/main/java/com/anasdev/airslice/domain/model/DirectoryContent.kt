package com.anasdev.airslice.domain.model

data class DirectoryContent(
    val currentPath: String,
    val parentPath: String?,
    val folderName: String,
    val totalItems: Int,
    val items: List<FileMetadata>,
    /** True when the listing could not be produced by a healthy full scan, so the
     *  guest must see the self-healing explainer instead of a bare empty wall. */
    val permissionLimited: Boolean = false,
    /**
     * Machine-readable reason for the state of this listing, streamed to the guest
     * so the browser can show the exact truth instead of guessing. One of:
     *  - "ok"                 direct scan succeeded and produced the items
     *  - "media_backed"       direct scan denied; MediaStore reconstructed the items
     *  - "scan_denied"        direct scan denied AND MediaStore empty (storage locked)
     *  - "root_fallback"      everything denied; standard public dirs probed instead
     *  - "unreachable"        the directory itself failed exists/isDirectory checks
     *  - "scope_invalid"      shared-folder scope active but none of the folders resolve
     *  - "scope_ok"           shared-folder scope active and folders resolved fine
     *  - "empty"              genuine empty folder (scan healthy, nothing inside)
     */
    val diagnostic: String = "ok",
    /** Whether the host app holds All-Files-Access (or legacy read permission). */
    val storageAccessGranted: Boolean = true,
    /** Number of folders configured in the share scope (0 = whole storage shared). */
    val sharedFolderCount: Int = 0,
)
