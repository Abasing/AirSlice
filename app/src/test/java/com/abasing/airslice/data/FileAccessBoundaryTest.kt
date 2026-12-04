package com.abasing.airslice.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FileAccessBoundaryTest {

    private val root = "/storage/emulated/0"

    @Test
    fun targetInsideRootIsAllowed() {
        assertTrue(FileAccessBoundary.isWithinRoot(root, "/storage/emulated/0/Movies"))
        assertTrue(FileAccessBoundary.isWithinRoot(root, "/storage/emulated/0/Movies/movie.mp4"))
    }

    @Test
    fun rootItselfIsAllowed() {
        assertTrue(FileAccessBoundary.isWithinRoot(root, root))
    }

    @Test
    fun siblingDirectoryWithOverlappingPrefixIsRejected() {
        assertFalse(FileAccessBoundary.isWithinRoot(root, "/storage/emulated/0-private/data"))
        assertFalse(FileAccessBoundary.isWithinRoot(root, "/storage/emulated/02/Movies"))
    }

    @Test
    fun pathsOutsideRootAreRejected() {
        assertFalse(FileAccessBoundary.isWithinRoot(root, "/data/data/com.example.sharedprefs.xml"))
        assertFalse(FileAccessBoundary.isWithinRoot(root, "/system/etc/hosts"))
        assertFalse(FileAccessBoundary.isWithinRoot(root, "/proc/self/cmdline"))
        assertFalse(FileAccessBoundary.isWithinRoot(root, "/"))
    }

    @Test
    fun rootWithTrailingSeparatorStillBoundsTargets() {
        val rootWithSlash = "/storage/emulated/0/"
        assertTrue(FileAccessBoundary.isWithinRoot(rootWithSlash, "/storage/emulated/0/Movies"))
        assertFalse(FileAccessBoundary.isWithinRoot(rootWithSlash, "/storage/emulated/0-private/data"))
    }

    @Test
    fun emptyTargetPathIsRejected() {
        assertFalse(FileAccessBoundary.isWithinRoot(root, ""))
    }
}
