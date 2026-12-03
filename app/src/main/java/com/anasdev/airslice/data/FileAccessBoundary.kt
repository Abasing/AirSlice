package com.anasdev.airslice.data

import java.io.File

/**
 * Canonical path boundary shared by every file-serving endpoint.
 *
 * Guest requests may only reach paths inside the shared storage root.
 * The check operates on canonical paths so symlinks and `..` segments
 * cannot escape the root, and compares against the root path plus a
 * trailing separator so sibling directories with overlapping prefixes
 * (e.g. `/storage/emulated/0-private`) are rejected.
 */
object FileAccessBoundary {

    fun isWithinRoot(rootCanonicalPath: String, targetCanonicalPath: String): Boolean {
        if (targetCanonicalPath == rootCanonicalPath) return true
        val prefix = if (rootCanonicalPath.endsWith(File.separator)) {
            rootCanonicalPath
        } else {
            rootCanonicalPath + File.separator
        }
        return targetCanonicalPath.startsWith(prefix)
    }
}
