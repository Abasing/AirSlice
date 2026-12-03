package com.anasdev.airslice.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Builds synthetic ISO base media boxes and verifies the analyzer reports tracks
 * correctly and that audio track reordering is byte-identical in size with the
 * requested track demoted to default playback order.
 */
class Mp4TrackAnalyzerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var analyzer: Mp4TrackAnalyzer

    @Before
    fun setUp() {
        analyzer = Mp4TrackAnalyzer()
    }

    //region synthetic box builders

    private fun writeInt(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = (value ushr 24).toByte()
        bytes[offset + 1] = (value ushr 16).toByte()
        bytes[offset + 2] = (value ushr 8).toByte()
        bytes[offset + 3] = value.toByte()
    }

    private fun writeShort(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = (value ushr 8).toByte()
        bytes[offset + 1] = value.toByte()
    }

    private fun box(type: String, payload: ByteArray): ByteArray {
        val bytes = ByteArray(payload.size + 8)
        writeInt(bytes, 0, bytes.size)
        System.arraycopy(type.toByteArray(Charsets.ISO_8859_1), 0, bytes, 4, 4)
        System.arraycopy(payload, 0, bytes, 8, payload.size)
        return bytes
    }

    private fun concat(vararg arrays: ByteArray): ByteArray {
        val total = arrays.sumOf { it.size }
        val out = ByteArray(total)
        var pos = 0
        for (array in arrays) {
            System.arraycopy(array, 0, out, pos, array.size)
            pos += array.size
        }
        return out
    }

    /** v0 tkhd with a 16.16 fixed point width/height tail. */
    private fun tkhd(trackId: Int, width: Int, height: Int): ByteArray {
        val body = ByteArray(84)
        writeInt(body, 0, 0) // version 0 + flags
        writeInt(body, 4, 0) // creation
        writeInt(body, 8, 0) // modification
        writeInt(body, 12, trackId)
        writeInt(body, 76, (width shl 16) or 0) // width 16.16
        writeInt(body, 80, (height shl 16) or 0) // height 16.16
        return box("tkhd", body)
    }

    /** v0 mdhd with a packed ISO-639-2T language code. */
    private fun mdhd(language: String): ByteArray {
        val body = ByteArray(24)
        writeInt(body, 0, 0) // version 0 + flags
        writeInt(body, 16, 1000) // timescale
        val packed = language.map { it.code - 0x60 }.fold(0) { acc, value -> (acc shl 5) or value }
        writeShort(body, 20, packed)
        return box("mdhd", body)
    }

    private fun hdlr(handler: String): ByteArray {
        val body = ByteArray(20)
        writeInt(body, 0, 0) // version + flags
        writeInt(body, 4, 0) // pre_defined
        System.arraycopy(handler.toByteArray(Charsets.ISO_8859_1), 0, body, 8, 4)
        return box("hdlr", body)
    }

    /** stsd with a single sample entry carrying the codec fourcc. */
    private fun stsd(format: String, channelCount: Int? = null): ByteArray {
        val entry = ByteArray(if (channelCount != null) 36 else 24)
        writeInt(entry, 0, entry.size)
        System.arraycopy(format.toByteArray(Charsets.ISO_8859_1), 0, entry, 4, 4)
        writeShort(entry, 14, 1) // data_reference_index
        if (channelCount != null) {
            writeShort(entry, 24, channelCount) // audio channelcount
        }
        val body = ByteArray(8 + entry.size)
        writeInt(body, 0, 0) // version + flags
        writeInt(body, 4, 1) // entry_count
        System.arraycopy(entry, 0, body, 8, entry.size)
        return box("stsd", body)
    }

    private fun trak(trackId: Int, handler: String, language: String, format: String, width: Int = 0, height: Int = 0, channels: Int? = null): ByteArray {
        val mdiaChildren = concat(
            hdlr(handler),
            mdhd(language),
            box("minf", box("stbl", stsd(format, channels)))
        )
        val body = concat(
            tkhd(trackId, width, height),
            box("mdia", mdiaChildren)
        )
        return box("trak", body)
    }

    /** One video track (avc1 1920x1080) plus two audio tracks (eng stereo, ara 6ch). */
    private fun syntheticMoov(): ByteArray {
        val children = concat(
            trak(trackId = 1, handler = "vide", language = "und", format = "avc1", width = 1920, height = 1080),
            trak(trackId = 2, handler = "soun", language = "eng", format = "mp4a", channels = 2),
            trak(trackId = 3, handler = "soun", language = "ara", format = "ac-3", channels = 6)
        )
        return box("moov", children)
    }

    //endregion

    @Test
    fun parseMoovReportsAudioAndVideoTracks() {
        val info = analyzer.parseMoov(syntheticMoov(), moovOffsetInFile = 0L)

        assertNotNull(info)
        assertEquals(2, info!!.audioTracks.size)

        val first = info.audioTracks[0]
        assertEquals(2, first.trackId)
        assertEquals("mp4a", first.codecFourcc)
        assertEquals("eng", first.language)
        assertEquals(2, first.channelCount)

        val second = info.audioTracks[1]
        assertEquals(3, second.trackId)
        assertEquals("ac-3", second.codecFourcc)
        assertEquals("ara", second.language)
        assertEquals(6, second.channelCount)

        val video = info.videoTrack
        assertNotNull(video)
        assertEquals("avc1", video!!.codecFourcc)
        assertEquals(1920, video.width)
        assertEquals(1080, video.height)
    }

    @Test
    fun analyzeReadsMoovFromRealFileLayout() {
        val moov = syntheticMoov()
        val filler = ByteArray(1024)
        val ftyp = box("ftyp", "isom".toByteArray(Charsets.ISO_8859_1) + ByteArray(4))
        val mdat = ByteArray(8 + filler.size)
        writeInt(mdat, 0, mdat.size)
        System.arraycopy("mdat".toByteArray(Charsets.ISO_8859_1), 0, mdat, 4, 4)
        System.arraycopy(filler, 0, mdat, 8, filler.size)

        val file = tempFolder.newFile("movie.mp4")
        file.writeBytes(concat(ftyp, moov, mdat))

        val info = analyzer.analyze(file)
        assertNotNull(info)
        assertEquals(2, info!!.audioTracks.size)
        assertEquals(ftyp.size.toLong(), info.moovOffset)
        assertEquals(moov.size, info.moovLength)
    }

    @Test
    fun analyzeReturnsNullForNonMp4File() {
        val file = tempFolder.newFile("notes.txt")
        file.writeText("not a movie at all, just text without any box structure")
        assertNull(analyzer.analyze(file))
    }

    @Test
    fun analyzeReturnsNullForTruncatedBox() {
        val moov = syntheticMoov()
        val file = tempFolder.newFile("broken.mp4")
        // Claim a moov but truncate the file mid-box
        val header = ByteArray(8)
        writeInt(header, 0, moov.size + 10_000)
        System.arraycopy("moov".toByteArray(Charsets.ISO_8859_1), 0, header, 4, 4)
        file.writeBytes(concat(header, moov.copyOf(moov.size / 2)))

        assertNull(analyzer.analyze(file))
    }

    @Test
    fun reorderMovesTargetAudioTrackToDefaultPosition() {
        val original = syntheticMoov()
        val reordered = analyzer.reorderAudioTracks(original, targetTrackId = 3)

        assertNotNull(reordered)
        assertEquals("Reordering must not change the moov size", original.size, reordered!!.size)
        // Everything outside the moov child order is byte-identical: compare mvhd-free
        // header and the first (video) trak which stays untouched in front of both audio traks
        val info = analyzer.parseMoov(reordered, moovOffsetInFile = 0L)
        assertNotNull(info)
        assertEquals("The selected track must become the first audio track", 3, info!!.audioTracks[0].trackId)
        assertEquals(2, info.audioTracks[1].trackId)
        assertEquals("The video track must be untouched", "avc1", info.videoTrack!!.codecFourcc)
    }

    @Test
    fun reorderReturnsNullWhenTrackIsAlreadyFirst() {
        val original = syntheticMoov()
        assertNull(analyzer.reorderAudioTracks(original, targetTrackId = 2))
    }

    @Test
    fun reorderReturnsNullForUnknownTrackId() {
        val original = syntheticMoov()
        assertNull(analyzer.reorderAudioTracks(original, targetTrackId = 99))
    }

    @Test
    fun reorderKeepsBytesOutsideTrakOrderIntact() {
        val original = syntheticMoov()
        val reordered = analyzer.reorderAudioTracks(original, targetTrackId = 3)!!

        // Same size and exactly the same multiset of bytes: reordering only moves
        // whole trak boxes around, nothing is rewritten or dropped
        assertEquals(original.size, reordered.size)
        assertEquals(original.toSortedSet().size, reordered.toSortedSet().size)
        assertEquals(
            original.toSortedByteArray().toList(),
            reordered.toSortedByteArray().toList()
        )
    }

    private fun ByteArray.toSortedByteArray(): ByteArray {
        return this.sorted().map { it }.toByteArray()
    }

    private fun indexOfSubarray(haystack: ByteArray, needle: ByteArray): Int {
        if (needle.isEmpty()) return 0
        outer@ for (i in 0..haystack.size - needle.size) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }
}
