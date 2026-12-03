package com.anasdev.airslice.domain.model

data class DirectoryContent(
    val currentPath: String,
    val parentPath: String?,
    val folderName: String,
    val totalItems: Int,
    val items: List<FileMetadata>,
    /** True when direct filesystem listing was unavailable and the listing is
     *  backed by MediaStore only (scoped-storage permission not granted). */
    val permissionLimited: Boolean = false,
)
