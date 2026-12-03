package com.anasdev.airslice.data

import java.io.File
import java.io.RandomAccessFile
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Parses the ISO base media file format (MP4) boxes needed for media capability
 * reporting and audio track selection. Two responsibilities:
 *
 * 1. [analyze] reads a file's moov box and reports its audio and video tracks
 *    (codec, language, channel count, display resolution) plus the byte range the
 *    moov occupies in the file.
 * 2. [reorderAudioTracks] rewrites a moov box so a chosen audio track becomes the
 *    first audio track in demuxer order. Browsers play the first audio track of an
 *    MP4 and the HTMLMediaElement audioTracks API is unavailable in Chromium, so
 *    moving the wanted trak forward is the only way to offer track switching for
 *    every browser without remuxing or re-encoding: chunk offsets stay untouched
 *    because only trak children swap positions inside moov and every box keeps its
 *    exact size.
 *
 * All parsing is defensive: malformed, truncated or hostile files return null or
 * degrade to unknown values instead of throwing, and callers must fall back to
 * serving the file untouched.
 */
@Singleton
class Mp4TrackAnalyzer @Inject constructor() {

    data class Mp4AudioTrack(
        val trackId: Int,
        val codecFourcc: String,
        val language: String,
        val channelCount: Int?
    )

    data class Mp4VideoTrack(
        val codecFourcc: String,
        val width: Int,
        val height: Int
    )

    data class Mp4MediaInfo(
        val audioTracks: List<Mp4AudioTrack>,
        val videoTrack: Mp4VideoTrack?,
        val moovOffset: Long,
        val moovLength: Int
    )

    /** moov boxes larger than this are refused so a hostile file cannot balloon memory. */
    companion object {
        const val MAX_MOOV_BYTES = 16 * 1024 * 1024
        private const val MAX_TOP_LEVEL_BOXES = 64
        private const val MAX_CHILD_BOXES = 256

        /** Renders a big-endian fourcc integer as its ASCII text, for tests and logs. */
        fun fourccToString(value: Int): String {
            val bytes = ByteArray(4)
            for (i in 0..3) bytes[i] = ((value ushr (8 * (3 - i))) and 0xFF).toByte()
            return String(bytes, Charsets.ISO_8859_1)
        }

        private fun fourcc(text: String): Int {
            val bytes = text.toByteArray(Charsets.ISO_8859_1)
            return ((bytes[0].toInt() and 0xFF) shl 24) or
                    ((bytes[1].toInt() and 0xFF) shl 16) or
                    ((bytes[2].toInt() and 0xFF) shl 8) or
                    (bytes[3].toInt() and 0xFF)
        }

        private val BOX_FTYP = fourcc("ftyp")
        private val BOX_MOOV = fourcc("moov")
        private val BOX_TRAK = fourcc("trak")
        private val BOX_TKHD = fourcc("tkhd")
        private val BOX_MDIA = fourcc("mdia")
        private val BOX_MDHD = fourcc("mdhd")
        private val BOX_HDLR = fourcc("hdlr")
        private val BOX_MINF = fourcc("minf")
        private val BOX_STBL = fourcc("stbl")
        private val BOX_STSD = fourcc("stsd")
        private val HANDLER_SOUN = fourcc("soun")
        private val HANDLER_VIDE = fourcc("vide")
    }

    private class TopLevelBox(
        val type: Int,
        val start: Long,
        val payloadStart: Long,
        val end: Long
    )

    /** Box within an in-memory moov array; moov boxes are capped at MAX_MOOV_BYTES so Int offsets are safe. */
    private class Box(
        val type: Int,
        val start: Int,
        val payloadStart: Int,
        val end: Int
    )

    /** LRU cache of reordered moov boxes keyed by file identity and chosen track. */
    private val reorderCache = object : LinkedHashMap<String, ByteArray>(0, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ByteArray>): Boolean = size > 4
    }

    /** LRU cache of analysis results so range-request bursts do not re-walk the file. */
    private val analysisCache = object : LinkedHashMap<String, Mp4MediaInfo>(0, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Mp4MediaInfo>): Boolean = size > 8
    }

    /**
     * Cached variant of [analyze] for request handling: seeks during playback fire
     * many range requests against the same file, and each would otherwise re-read
     * the moov box from disk.
     */
    fun getCachedMediaInfo(file: File): Mp4MediaInfo? {
        val key = "${file.absolutePath}|${file.lastModified()}|${file.length()}"
        synchronized(analysisCache) {
            analysisCache[key]?.let { return it }
        }
        val info = analyze(file) ?: return null
        synchronized(analysisCache) {
            analysisCache[key] = info
        }
        return info
    }

    //region analyze

    /**
     * Walks the file's top-level boxes, reads the moov box and returns its track
     * inventory, or null when the file is not a readable MP4, the moov is missing
     * or too large, or the boxes are too malformed to trust.
     */
    fun analyze(file: File): Mp4MediaInfo? {
        return try {
            RandomAccessFile(file, "r").use { raf ->
                val fileLength = raf.length()
                if (fileLength < 8L) return null

                var moovBox: TopLevelBox? = null
                var position = 0L
                var topLevelBoxes = 0

                while (position + 8L <= fileLength && topLevelBoxes < MAX_TOP_LEVEL_BOXES) {
                    topLevelBoxes++
                    val box = readTopLevelBoxHeader(raf, position) ?: return null
                    if (box.end > fileLength) return null

                    if (box.type == BOX_MOOV) {
                        moovBox = box
                        break
                    }
                    position = box.end
                }

                val moov = moovBox ?: return null
                if (moov.end - moov.start > MAX_MOOV_BYTES) return null

                val moovBytes = ByteArray((moov.end - moov.start).toInt())
                raf.seek(moov.start)
                raf.readFully(moovBytes)

                parseMoov(moovBytes, moov.start)
            }
        } catch (_: Exception) {
            null
        }
    }

    /** Reads the moov bytes of an already analyzed file. */
    private fun readMoovBytes(file: File, info: Mp4MediaInfo): ByteArray? {
        return try {
            RandomAccessFile(file, "r").use { raf ->
                val bytes = ByteArray(info.moovLength)
                raf.seek(info.moovOffset)
                raf.readFully(bytes)
                bytes
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Returns the moov bytes reordered so the audio track with [trackId] plays by
     * default, reading and reordering on first use and caching afterwards.
     */
    fun getReorderedMoov(file: File, info: Mp4MediaInfo, trackId: Int): ByteArray? {
        val key = "${file.absolutePath}|${file.lastModified()}|${file.length()}|$trackId"
        synchronized(reorderCache) {
            reorderCache[key]?.let { return it }
        }
        val moovBytes = readMoovBytes(file, info) ?: return null
        val reordered = reorderAudioTracks(moovBytes, trackId) ?: return null
        synchronized(reorderCache) {
            reorderCache[key] = reordered
        }
        return reordered
    }

    /** Parses a moov byte array into track info; exposed for tests. */
    fun parseMoov(moovBytes: ByteArray, moovOffsetInFile: Long): Mp4MediaInfo? {
        val moov = walkBox(moovBytes, 0, moovBytes.size, requireType = BOX_MOOV) ?: return null
        val children = walkChildren(moovBytes, moov.payloadStart, moov.end)

        val audioTracks = mutableListOf<Mp4AudioTrack>()
        var videoTrack: Mp4VideoTrack? = null

        for (trak in children) {
            if (trak.type != BOX_TRAK) continue
            val trakChildren = walkChildren(moovBytes, trak.payloadStart, trak.end)

            val trackId = trakChildren.firstOrNull { it.type == BOX_TKHD }
                ?.let { readTkhdTrackId(moovBytes, it) } ?: continue
            val widthHeight = trakChildren.firstOrNull { it.type == BOX_TKHD }
                ?.let { readTkhdDimensions(moovBytes, it) }

            val mdia = trakChildren.firstOrNull { it.type == BOX_MDIA } ?: continue
            val mdiaChildren = walkChildren(moovBytes, mdia.payloadStart, mdia.end)

            val handler = mdiaChildren.firstOrNull { it.type == BOX_HDLR }
                ?.let { readHdlrHandlerType(moovBytes, it) } ?: continue
            val language = mdiaChildren.firstOrNull { it.type == BOX_MDHD }
                ?.let { readMdhdLanguage(moovBytes, it) } ?: "und"

            val stsd = findBoxPath(moovBytes, mdia, listOf(BOX_MINF, BOX_STBL, BOX_STSD))
            val sampleEntry = stsd?.let { readFirstSampleEntry(moovBytes, it) }

            when (handler) {
                HANDLER_SOUN -> audioTracks.add(
                    Mp4AudioTrack(
                        trackId = trackId,
                        codecFourcc = sampleEntry?.let { fourccToString(it.format) } ?: "unknown",
                        language = language,
                        channelCount = sampleEntry?.let { readAudioChannelCount(moovBytes, it) }
                    )
                )
                HANDLER_VIDE -> videoTrack = Mp4VideoTrack(
                    codecFourcc = sampleEntry?.let { fourccToString(it.format) } ?: "unknown",
                    width = widthHeight?.first ?: 0,
                    height = widthHeight?.second ?: 0
                )
            }
        }

        if (audioTracks.isEmpty() && videoTrack == null) return null
        return Mp4MediaInfo(
            audioTracks = audioTracks,
            videoTrack = videoTrack,
            moovOffset = moovOffsetInFile,
            moovLength = moovBytes.size
        )
    }

    //endregion

    //region reorder

    /**
     * Returns a copy of [moovBytes] in which the audio trak with [targetTrackId] is
     * moved to the first audio position in demuxer order, or null when the track id
     * is unknown, the moov is malformed, or the track is already first. The result
     * is byte-identical in length to the input.
     */
    fun reorderAudioTracks(moovBytes: ByteArray, targetTrackId: Int): ByteArray? {
        val moov = walkBox(moovBytes, 0, moovBytes.size, requireType = BOX_MOOV) ?: return null
        val children = walkChildren(moovBytes, moov.payloadStart, moov.end)

        val audioTraks = children.filter { it.type == BOX_TRAK && trakHandler(moovBytes, it) == HANDLER_SOUN }
        val target = audioTraks.firstOrNull { trak ->
            val tkhd = walkChildren(moovBytes, trak.payloadStart, trak.end).firstOrNull { it.type == BOX_TKHD }
            tkhd != null && readTkhdTrackId(moovBytes, tkhd) == targetTrackId
        } ?: return null
        if (target === audioTraks.firstOrNull()) return null // already the default track

        val reordered = mutableListOf<Box>()
        var targetMoved = false
        for (child in children) {
            if (child === target) continue
            if (!targetMoved && child.type == BOX_TRAK && trakHandler(moovBytes, child) == HANDLER_SOUN) {
                reordered.add(target)
                targetMoved = true
            }
            reordered.add(child)
        }
        if (!targetMoved) reordered.add(target)

        val output = ByteArray(moovBytes.size)
        // moov header (size + type) and everything before the first child stay identical
        System.arraycopy(moovBytes, 0, output, 0, moov.payloadStart)

        var writePos = moov.payloadStart
        for (box in reordered) {
            val length = box.end - box.start
            System.arraycopy(moovBytes, box.start, output, writePos, length)
            writePos += length
        }
        return if (writePos == moovBytes.size) output else null
    }

    //endregion

    //region box walking

    private fun readTopLevelBoxHeader(raf: RandomAccessFile, position: Long): TopLevelBox? {
        raf.seek(position)
        val header = ByteArray(8)
        raf.readFully(header)
        val size32 = readInt(header, 0)
        val type = readInt(header, 4)
        return if (size32 == 1) {
            val large = ByteArray(8)
            raf.readFully(large)
            val size64 = readLong(large, 0)
            if (size64 < 16L) null else TopLevelBox(type, position, position + 16, position + size64)
        } else if (size32 == 0 || size32 < 8) {
            null // size-to-EOF boxes are not worth supporting for track switching
        } else {
            TopLevelBox(type, position, position + 8, position + size32)
        }
    }

    private fun walkBox(bytes: ByteArray, start: Int, end: Int, requireType: Int? = null): Box? {
        if (start < 0 || end > bytes.size || end - start < 8) return null
        val size = readInt(bytes, start)
        val type = readInt(bytes, start + 4)
        if (size < 8 || start + size > end) return null
        if (requireType != null && type != requireType) return null
        return Box(type, start, start + 8, start + size)
    }

    private fun walkChildren(bytes: ByteArray, start: Int, end: Int): List<Box> {
        val children = mutableListOf<Box>()
        var position = start
        while (position + 8 <= end && children.size < MAX_CHILD_BOXES) {
            val size = readInt(bytes, position)
            if (size < 8 || position + size > end) break
            children.add(Box(readInt(bytes, position + 4), position, position + 8, position + size))
            position += size
        }
        return children
    }

    /** Finds the box reached by walking box:parent1:parent2:target below [ancestor]. */
    private fun findBoxPath(bytes: ByteArray, ancestor: Box, path: List<Int>): Box? {
        if (path.isEmpty()) return null
        return findPathRecursive(bytes, ancestor, path, 0)
    }

    private fun findPathRecursive(bytes: ByteArray, box: Box, path: List<Int>, depth: Int): Box? {
        for (child in walkChildren(bytes, box.payloadStart, box.end)) {
            if (child.type == path[depth]) {
                if (depth + 1 == path.size) return child
                val found = findPathRecursive(bytes, child, path, depth + 1)
                if (found != null) return found
            }
        }
        return null
    }

    //endregion

    //region field readers

    private data class SampleEntry(val format: Int, val entryStart: Int, val entryEnd: Int)

    private fun trakHandler(bytes: ByteArray, trak: Box): Int {
        val children = walkChildren(bytes, trak.payloadStart, trak.end)
        val mdia = children.firstOrNull { it.type == BOX_MDIA } ?: return -1
        val mdiaChildren = walkChildren(bytes, mdia.payloadStart, mdia.end)
        return mdiaChildren.firstOrNull { it.type == BOX_HDLR }
            ?.let { readHdlrHandlerType(bytes, it) } ?: -1
    }

    private fun readTkhdTrackId(bytes: ByteArray, tkhd: Box): Int? {
        val version = bytes[tkhd.payloadStart].toInt() and 0xFF
        // body = ver/flags(4); v0: creation(4)+modification(4) then track_ID
        //                     v1: creation(8)+modification(8) then track_ID
        return when (version) {
            1 -> if (tkhd.payloadStart + 24 <= tkhd.end) readInt(bytes, tkhd.payloadStart + 20) else null
            0 -> if (tkhd.payloadStart + 16 <= tkhd.end) readInt(bytes, tkhd.payloadStart + 12) else null
            else -> null
        }
    }

    /** width/height from the tkhd tail as 16.16 fixed point, rounded down. */
    private fun readTkhdDimensions(bytes: ByteArray, tkhd: Box): Pair<Int, Int>? {
        if (tkhd.end - 8 < tkhd.payloadStart) return null
        val widthRaw = readInt(bytes, tkhd.end - 8)
        val heightRaw = readInt(bytes, tkhd.end - 4)
        val width = (widthRaw ushr 16)
        val height = (heightRaw ushr 16)
        return Pair(width, height)
    }

    private fun readHdlrHandlerType(bytes: ByteArray, hdlr: Box): Int? {
        // ver/flags (4) + pre_defined (4), then the handler fourcc
        if (hdlr.payloadStart + 12 > hdlr.end) return null
        return readInt(bytes, hdlr.payloadStart + 8)
    }

    private fun readMdhdLanguage(bytes: ByteArray, mdhd: Box): String? {
        val version = bytes[mdhd.payloadStart].toInt() and 0xFF
        val langPos = when (version) {
            1 -> mdhd.payloadStart + 8 + 24 // ver/flags + 8+8+4+8
            0 -> mdhd.payloadStart + 4 + 16 // ver/flags + 4+4+4+4
            else -> return null
        }
        if (langPos + 2 > mdhd.end) return null
        val packed = ((bytes[langPos].toInt() and 0xFF) shl 8) or (bytes[langPos + 1].toInt() and 0xFF)
        if (packed == 0) return null
        val chars = CharArray(3)
        for (i in 0..2) {
            val value = ((packed shr (2 - i) * 5) and 0x1F)
            if (value == 0) return null
            chars[i] = ('a' + (value - 1))
        }
        return String(chars)
    }

    private fun readFirstSampleEntry(bytes: ByteArray, stsd: Box): SampleEntry? {
        if (stsd.payloadStart + 8 > stsd.end) return null // ver/flags + entry_count
        val entryStart = stsd.payloadStart + 8
        val entrySize = readInt(bytes, entryStart)
        if (entrySize < 8 || entryStart + entrySize > stsd.end) return null
        val format = readInt(bytes, entryStart + 4)
        return SampleEntry(format, entryStart, entryStart + entrySize)
    }

    /** channelcount sits at entry + 8 (SampleEntry fixed part) + 8 (two reserved u32). */
    private fun readAudioChannelCount(bytes: ByteArray, entry: SampleEntry): Int? {
        val pos = entry.entryStart + 16 + 8
        if (pos + 2 > entry.entryEnd) return null
        val count = ((bytes[pos].toInt() and 0xFF) shl 8) or (bytes[pos + 1].toInt() and 0xFF)
        return if (count in 1..16) count else null
    }

    private fun readInt(bytes: ByteArray, offset: Int): Int {
        return ((bytes[offset].toInt() and 0xFF) shl 24) or
                ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
                ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
                (bytes[offset + 3].toInt() and 0xFF)
    }

    private fun readLong(bytes: ByteArray, offset: Int): Long {
        var value = 0L
        for (i in 0..7) value = (value shl 8) or (bytes[offset + i].toLong() and 0xFF)
        return value
    }

    //endregion
}
