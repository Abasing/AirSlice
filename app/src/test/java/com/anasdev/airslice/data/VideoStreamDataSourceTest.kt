package com.anasdev.airslice.data

import org.junit.Assert.assertEquals
import org.junit.Test

class VideoStreamDataSourceTest {

    private fun parse(fileLength: Long, rangeHeader: String?) =
        VideoStreamDataSource.parseRangeHeader(fileLength, rangeHeader)

    // ==========================================
    // Full file responses (200 OK)
    // ==========================================

    @Test
    fun missingRangeHeaderReturnsFullFile() {
        val result = parse(10_000L, null)
        assertEquals(VideoRangeRequest.FullFile(10_000L), result)
    }

    @Test
    fun blankRangeHeaderReturnsFullFile() {
        val result = parse(10_000L, "   ")
        assertEquals(VideoRangeRequest.FullFile(10_000L), result)
    }

    @Test
    fun unknownRangeUnitReturnsFullFile() {
        val result = parse(10_000L, "items=0-5")
        assertEquals(VideoRangeRequest.FullFile(10_000L), result)
    }

    @Test
    fun malformedRangeReturnsFullFile() {
        assertEquals(VideoRangeRequest.FullFile(10_000L), parse(10_000L, "bytes=abc-"))
        assertEquals(VideoRangeRequest.FullFile(10_000L), parse(10_000L, "bytes=nope"))
        assertEquals(VideoRangeRequest.FullFile(10_000L), parse(10_000L, "bytes=5-1"))
    }

    @Test
    fun multiRangeRequestIsIgnoredAndReturnsFullFile() {
        val result = parse(10_000L, "bytes=0-99,500-599")
        assertEquals(VideoRangeRequest.FullFile(10_000L), result)
    }

    // ==========================================
    // Partial content responses (206 Partial Content)
    // ==========================================

    @Test
    fun openEndedRangeStartsAtRequestedOffset() {
        val result = parse(10_000L, "bytes=4000-")
        val spec = (result as VideoRangeRequest.Partial).spec
        assertEquals(4000L, spec.startByte)
        assertEquals(9999L, spec.endByte)
        assertEquals(6000L, spec.contentLength)
        assertEquals(10_000L, spec.fileLength)
    }

    @Test
    fun closedRangeIsClampedToFileLength() {
        val result = parse(10_000L, "bytes=9000-99999")
        val spec = (result as VideoRangeRequest.Partial).spec
        assertEquals(9000L, spec.startByte)
        assertEquals(9999L, spec.endByte)
        assertEquals(1000L, spec.contentLength)
    }

    @Test
    fun suffixRangeReturnsLastNBytes() {
        val result = parse(10_000L, "bytes=-500")
        val spec = (result as VideoRangeRequest.Partial).spec
        assertEquals(9500L, spec.startByte)
        assertEquals(9999L, spec.endByte)
        assertEquals(500L, spec.contentLength)
    }

    @Test
    fun suffixRangeLongerThanFileReturnsWholeFile() {
        val result = parse(300L, "bytes=-5000")
        val spec = (result as VideoRangeRequest.Partial).spec
        assertEquals(0L, spec.startByte)
        assertEquals(299L, spec.endByte)
        assertEquals(300L, spec.contentLength)
    }

    @Test
    fun singleByteRangeIsPreserved() {
        val result = parse(10_000L, "bytes=1234-1234")
        val spec = (result as VideoRangeRequest.Partial).spec
        assertEquals(1234L, spec.startByte)
        assertEquals(1234L, spec.endByte)
        assertEquals(1L, spec.contentLength)
    }

    // ==========================================
    // Unsatisfiable responses (416 Range Not Satisfiable)
    // ==========================================

    @Test
    fun startBeyondFileLengthIsUnsatisfiable() {
        val result = parse(10_000L, "bytes=2000000000-")
        assertEquals(VideoRangeRequest.Unsatisfiable(10_000L), result)
    }

    @Test
    fun startEqualToFileLengthIsUnsatisfiable() {
        val result = parse(10_000L, "bytes=10000-")
        assertEquals(VideoRangeRequest.Unsatisfiable(10_000L), result)
    }

    @Test
    fun emptyFileRejectsAnyRange() {
        val result = parse(0L, "bytes=0-")
        assertEquals(VideoRangeRequest.Unsatisfiable(0L), result)
    }

    @Test
    fun emptyFileWithoutRangeServesEmptyFullFile() {
        val result = parse(0L, null)
        assertEquals(VideoRangeRequest.FullFile(0L), result)
    }
}
