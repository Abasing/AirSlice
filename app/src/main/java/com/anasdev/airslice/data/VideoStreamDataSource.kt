package com.anasdev.airslice.data

import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.channels.Channels
import javax.inject.Inject
import javax.inject.Singleton

data class ByteRangeSpec(
    val startByte: Long,
    val endByte: Long,
    val contentLength: Long,
    val fileLength: Long,
)

/**
 * Outcome of parsing an HTTP Range header against a media file.
 *
 * [FullFile] means the server should ignore the range request and serve the
 * whole resource with `200 OK` (missing header, unknown unit, or malformed
 * syntax). [Unsatisfiable] means the range was syntactically valid but cannot
 * be served, which maps to `416 Range Not Satisfiable`. [Partial] maps to
 * `206 Partial Content`.
 */
sealed class VideoRangeRequest {
    data class FullFile(val fileLength: Long) : VideoRangeRequest()
    data class Partial(val spec: ByteRangeSpec) : VideoRangeRequest()
    data class Unsatisfiable(val fileLength: Long) : VideoRangeRequest()
}

@Singleton
class VideoStreamDataSource @Inject constructor(
    private val serverDispatchers: ServerDispatchers,
    private val directBufferPool: DirectBufferPool
) {

    companion object {

        /**
         * Parses an HTTP Range header (e.g. `bytes=0-1024`, `bytes=2000000000-`,
         * `bytes=-500`) against the given file length, following RFC 9110
         * section 14.2. Malformed ranges are ignored rather than rejected.
         */
        fun parseRangeHeader(fileLength: Long, rangeHeader: String?): VideoRangeRequest {
            if (rangeHeader.isNullOrBlank() || !rangeHeader.startsWith("bytes=")) {
                return VideoRangeRequest.FullFile(fileLength)
            }
            if (fileLength <= 0L) {
                return VideoRangeRequest.Unsatisfiable(fileLength)
            }

            val rangeValue = rangeHeader.substringAfter("bytes=").trim()
            if (rangeValue.isEmpty() || rangeValue.contains(',')) {
                // Multiple ranges are unsupported; ignore the header and serve the full file.
                return VideoRangeRequest.FullFile(fileLength)
            }

            val dashIndex = rangeValue.indexOf('-')
            if (dashIndex < 0) {
                return VideoRangeRequest.FullFile(fileLength)
            }

            val startToken = rangeValue.substring(0, dashIndex).trim()
            val endToken = rangeValue.substring(dashIndex + 1).trim()

            return if (startToken.isEmpty()) {
                // Suffix range `bytes=-N`: the last N bytes of the file.
                val suffixLength = endToken.toLongOrNull()
                    ?: return VideoRangeRequest.FullFile(fileLength)
                if (suffixLength <= 0L) {
                    return VideoRangeRequest.FullFile(fileLength)
                }
                val startByte = (fileLength - suffixLength).coerceAtLeast(0L)
                VideoRangeRequest.Partial(
                    ByteRangeSpec(
                        startByte = startByte,
                        endByte = fileLength - 1L,
                        contentLength = fileLength - startByte,
                        fileLength = fileLength,
                    )
                )
            } else {
                val startByte = startToken.toLongOrNull()
                    ?: return VideoRangeRequest.FullFile(fileLength)
                if (startByte < 0L || startByte >= fileLength) {
                    return VideoRangeRequest.Unsatisfiable(fileLength)
                }
                val endByte = (endToken.toLongOrNull() ?: fileLength - 1L).coerceAtMost(fileLength - 1L)
                if (endByte < startByte) {
                    return VideoRangeRequest.FullFile(fileLength)
                }
                VideoRangeRequest.Partial(
                    ByteRangeSpec(
                        startByte = startByte,
                        endByte = endByte,
                        contentLength = endByte - startByte + 1L,
                        fileLength = fileLength,
                    )
                )
            }
        }
    }

    /**
     * Seeks directly to requested start byte offset in the file using [FileInputStream.channel]
     * and streams requested byte content length directly into [outputStream]
     * using a Zero-GC 512 KB Direct Memory Buffer borrowed from [DirectBufferPool] on [serverDispatchers.heavyTransferDispatcher].
     */
    suspend fun streamByteRange(
        file: File,
        rangeSpec: ByteRangeSpec,
        outputStream: OutputStream,
    ) = withContext(serverDispatchers.heavyTransferDispatcher) {
        if (!file.exists() || !file.canRead() || rangeSpec.contentLength <= 0L) return@withContext

        try {
            FileInputStream(file).use { fis ->
                val channel = fis.channel
                channel.position(rangeSpec.startByte)

                val outChannel = Channels.newChannel(outputStream)

                directBufferPool.useBuffer { buffer ->
                    var remainingBytesToRead = rangeSpec.contentLength

                    while (remainingBytesToRead > 0L) {
                        buffer.clear()
                        if (remainingBytesToRead < buffer.capacity()) {
                            buffer.limit(remainingBytesToRead.toInt())
                        }

                        val bytesRead = channel.read(buffer)
                        if (bytesRead <= 0) break

                        buffer.flip()
                        outChannel.write(buffer)
                        remainingBytesToRead -= bytesRead
                    }
                    outputStream.flush()
                }
            }
        } catch (_: IOException) {
            // Gracefully handle client disconnects (tab closed / user scrubbed video)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
