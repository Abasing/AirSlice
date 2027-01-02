package com.abasing.airslice.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Header framing regression tests. The keep-alive patcher delimits response
 * headers by scanning for the CRLFCRLF terminator; the raw-string template the
 * file-response builder once used emitted a leading newline and LF-only line
 * endings, so the terminator never matched, the whole response stayed buffered
 * and every file smaller than the patcher's 16 KB window — 256 px WebP
 * thumbnails above all — was discarded on socket close. Guests therefore saw
 * fallback icons instead of thumbnails on the web guest UI.
 *
 * These tests pin the correct framing so that failure mode cannot return.
 */
class HttpHeaderFramingTest {

    private fun buildHeader(contentLength: Long = 4820L) = HttpHeaderFraming.buildFileResponseHeaders(
        mimeType = "image/webp",
        contentLength = contentLength,
        contentDisposition = "inline; filename=\"IMG_1.webp\"; filename*=UTF-8''IMG_1.webp",
        cacheControl = "public, max-age=86400, immutable"
    )

    @Test
    fun `header starts directly with the status line`() {
        val header = buildHeader()
        assertTrue(
            "Response header must not begin with a newline: \"${
                header.substring(0, 8).replace("\r", "\\r").replace("\n", "\\n")
            }\"",
            header.startsWith("HTTP/1.1 200 OK\r\n")
        )
    }

    @Test
    fun `every header line ends with CRLF and the header ends with CRLFCRLF`() {
        val header = buildHeader()
        val terminatorIndex = header.indexOf("\r\n\r\n")
        assertTrue("Header must contain a CRLFCRLF terminator", terminatorIndex >= 0)
        assertTrue(
            "Nothing may follow the terminator",
            header.substring(terminatorIndex + 4).isEmpty()
        )
        // No bare-LF line endings anywhere: each \n must be preceded by \r
        header.forEachIndexed { i, c ->
            if (c == '\n') {
                assertTrue("Bare LF at index $i — every line ending must be CRLF", i > 0 && header[i - 1] == '\r')
            }
        }
    }

    @Test
    fun `patcher-style scan finds the terminator in the built header`() {
        val bytes = buildHeader().toByteArray(Charsets.ISO_8859_1)
        val end = HttpHeaderFraming.findHeaderEnd(bytes)
        assertTrue("findHeaderEnd must recognize the built header", end >= 0)
        val header = buildHeader()
        assertEquals(header.indexOf("\r\n\r\n"), end)
    }

    @Test
    fun `built header carries the required framing fields`() {
        val header = buildHeader(contentLength = 123456L)
        assertTrue(header.contains("Content-Type: image/webp\r\n"))
        assertTrue(header.contains("Content-Length: 123456\r\n"))
        assertTrue(header.contains("Content-Disposition: inline; filename=\"IMG_1.webp\""))
        assertTrue(header.contains("Cache-Control: public, max-age=86400, immutable\r\n"))
        assertTrue(header.contains("Connection: close\r\n"))
    }

    @Test
    fun `non-ascii filenames survive the header`() {
        val header = HttpHeaderFraming.buildFileResponseHeaders(
            mimeType = "image/webp",
            contentLength = 10L,
            contentDisposition = "inline; filename=\"截图.png\"; filename*=UTF-8''%E6%88%AA%E5%9B%BE.png",
            cacheControl = "no-cache"
        )
        assertTrue(header.contains("截图.png"))
    }

    @Test
    fun `the legacy LF-only header shape is never recognized by the terminator scan`() {
        // Exactly what the old raw-string template put on the wire: leading \n,
        // LF-only line endings, trailing \n + \r\n. Documents why the builder
        // exists: findHeaderEnd cannot see a terminator in this shape, which
        // once made the patcher swallow every small response whole.
        val legacy = "\nHTTP/1.1 200 OK\nContent-Type: image/webp\nContent-Length: 4820\nCache-Control: public\nConnection: close\n\n\r\n"
        assertEquals(-1, HttpHeaderFraming.findHeaderEnd(legacy.toByteArray(Charsets.ISO_8859_1)))
    }

    @Test
    fun `partial header is reported as incomplete`() {
        assertEquals(-1, HttpHeaderFraming.findHeaderEnd("HTTP/1.1 200 OK\r\nContent-Type: image/webp\r\n".toByteArray(Charsets.ISO_8859_1)))
    }
}
