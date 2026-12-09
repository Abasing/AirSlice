package com.abasing.airslice.data

/**
 * HTTP response header framing shared by the file-response builder and the
 * keep-alive header patcher.
 *
 * Every response header on this server must be CRLF-terminated and end with a
 * proper CRLFCRLF terminator. The keep-alive patcher delimits headers by
 * scanning for that terminator: the raw-string template this object replaces
 * emitted a leading newline and LF-only line endings, so the terminator never
 * matched, the patcher buffered the whole response, and anything smaller than
 * the patcher's 16 KB window — 256 px WebP thumbnails above all — was
 * discarded when the socket closed. Guests received zero bytes and rendered
 * fallback icons instead of thumbnails.
 *
 * Builders must go through [buildFileResponseHeaders]; tests assert the exact
 * framing so the failure mode cannot return silently.
 */
internal object HttpHeaderFraming {

    const val CR: Byte = '\r'.code.toByte()
    const val LF: Byte = '\n'.code.toByte()
    val END_OF_HEADER = byteArrayOf(CR, LF, CR, LF)

    /** Index of the CRLFCRLF header terminator in [bytes], or -1 while the header is still incomplete. */
    fun findHeaderEnd(bytes: ByteArray): Int {
        var i = 0
        while (i + 3 < bytes.size) {
            if (bytes[i] == CR && bytes[i + 1] == LF && bytes[i + 2] == CR && bytes[i + 3] == LF) {
                return i
            }
            i++
        }
        return -1
    }

    /**
     * CRLF-framed 200 OK header for streamed file responses (thumbnails,
     * views, downloads). StringBuilder assembly makes it impossible to emit
     * the LF-only line endings that once blanked every small response.
     */
    fun buildFileResponseHeaders(
        mimeType: String,
        contentLength: Long,
        contentDisposition: String,
        cacheControl: String,
    ): String {
        val sb = StringBuilder()
        sb.append("HTTP/1.1 200 OK\r\n")
        sb.append("Content-Type: ").append(mimeType).append("\r\n")
        sb.append("Content-Length: ").append(contentLength).append("\r\n")
        sb.append("Content-Disposition: ").append(contentDisposition).append("\r\n")
        sb.append("Cache-Control: ").append(cacheControl).append("\r\n")
        sb.append("Connection: close\r\n\r\n")
        return sb.toString()
    }
}
