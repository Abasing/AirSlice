package com.abasing.airslice.data.qr

import com.google.zxing.BinaryBitmap
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.qrcode.QRCodeReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Reliability gate for the branded QR pass: the exact pixels the app renders
 * (fluid modules, restyled eyes, central logo card) are fed back through
 * ZXing's QRCodeReader, and every decoded payload must match the original
 * connection URL byte for byte.
 *
 * The payloads mirror what HomeViewModel encodes — `http://ip:port?token=hex`
 * — across realistic lengths, including one deliberately long URL that pushes
 * the symbol into version 7, where an alignment pattern sits at the centre
 * underneath the logo card. If any of these ever fail, the renderer is broken,
 * not the test.
 */
class BrandedQrCodeTest {

    private val payloads = listOf(
        // No token (PIN-only pairing flow).
        "http://192.168.1.10:8080",
        // Typical hotspot session with a 32-hex token.
        "http://192.168.43.1:8080?token=e3b0c44298fc1c149afbf4c8996fb924",
        // Alternate port + different network class.
        "http://10.10.10.5:9091?token=5f8a9b2c1d3e4f5061728394a5b6c7d8",
        // USB-tethering style address.
        "http://192.168.42.129:8080?token=8f14e45fceea167a5a36dedd4bea2543",
        // Long URL: forces version 7+ where an alignment pattern sits at the
        // centre and gets covered by the logo card.
        "http://192.168.49.1:8080?token=0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
    )

    private val longPayloadVersionMinModules = 45

    private fun decode(pixels: IntArray, size: Int): String? {
        val source = RGBLuminanceSource(size, size, pixels)
        for (biner in listOf(HybridBinarizer(source), GlobalHistogramBinarizer(source))) {
            try {
                return QRCodeReader().decode(BinaryBitmap(biner)).text
            } catch (_: Exception) {
                // Fall through to the next binarizer.
            }
        }
        return null
    }

    private fun render(
        payload: String,
        sizePx: Int,
        logo: QrLogoPixels? = null,
        style: BrandedQrStyle = BrandedQrStyle()
    ): IntArray = BrandedQrRasterizer.rasterize(QrMatrixEncoder.encode(payload), sizePx, style, logo)

    /** A stand-in "app icon": transparent background, opaque blue glyph disc. */
    private fun syntheticGlyphLogo(side: Int = 256): QrLogoPixels {
        val pixels = IntArray(side * side) // alpha 0 = transparent
        val cx = side / 2f
        val cy = side / 2f
        val radius = side * 0.42f
        val blue = 0xFF2563EB.toInt()
        for (y in 0 until side) {
            for (x in 0 until side) {
                val d = kotlin.math.hypot(x - cx, y - cy)
                if (d <= radius) pixels[y * side + x] = blue
            }
        }
        return QrLogoPixels(pixels, side, side)
    }

    /** Worst case: a fully opaque logo — the card hole is purely data loss. */
    private fun opaqueSquareLogo(side: Int = 256): QrLogoPixels {
        val pixels = IntArray(side * side) { 0xFF3B82F6.toInt() }
        return QrLogoPixels(pixels, side, side)
    }

    @Test
    fun `decoded payload matches for every realistic connection URL`() {
        for (payload in payloads) {
            val pixels = render(payload, 1024, syntheticGlyphLogo())
            val decoded = decode(pixels, 1024)
            assertNotNull("Undecodable branded QR for payload: $payload", decoded)
            assertEquals(payload, decoded)
        }
    }

    @Test
    fun `code without a logo still decodes`() {
        for (payload in payloads) {
            val pixels = render(payload, 512)
            assertEquals(payload, decode(pixels, 512))
        }
    }

    @Test
    fun `opaque logo is the worst case and still decodes`() {
        for (payload in payloads) {
            val pixels = render(payload, 1024, opaqueSquareLogo())
            assertEquals(payload, decode(pixels, 1024))
        }
    }

    @Test
    fun `stays decodable across display render sizes`() {
        val payload = payloads[1]
        for (size in listOf(320, 480, 768, 1024)) {
            val pixels = render(payload, size, syntheticGlyphLogo())
            assertEquals("Failed at render size $size", payload, decode(pixels, size))
        }
    }

    @Test
    fun `long url covers the centre alignment pattern case`() {
        val long = payloads.last()
        val matrix = QrMatrixEncoder.encode(long)
        assertTrue(
            "Payload no longer exercises version 7+ (got ${matrix.size} modules)",
            matrix.size >= longPayloadVersionMinModules
        )
        val pixels = render(long, 1024, syntheticGlyphLogo())
        assertEquals(long, decode(pixels, 1024))
    }

    @Test
    fun `quiet zone is at least four modules on every side`() {
        val size = 800
        val matrix = QrMatrixEncoder.encode(payloads[1])
        val total = matrix.size + BrandedQrStyle().quietZoneModules * 2
        val cell = size.toFloat() / total
        val pad = BrandedQrStyle().quietZoneModules * cell
        val pixels = render(payloads[1], size, syntheticGlyphLogo())
        val centreRow = size / 2
        var firstDark = 0
        while (firstDark < size && isLight(pixels[centreRow * size + firstDark])) firstDark++
        var lastDark = size - 1
        while (lastDark >= 0 && isLight(pixels[centreRow * size + lastDark])) lastDark--
        assertTrue("Left quiet zone too thin: $firstDark < $pad", firstDark >= pad - 2)
        assertTrue("Right quiet zone too thin", size - 1 - lastDark >= pad - 2)

        val centreCol = size / 2
        var firstDarkV = 0
        while (firstDarkV < size && isLight(pixels[firstDarkV * size + centreCol])) firstDarkV++
        var lastDarkV = size - 1
        while (lastDarkV >= 0 && isLight(pixels[lastDarkV * size + centreCol])) lastDarkV--
        assertTrue("Top quiet zone too thin", firstDarkV >= pad - 2)
        assertTrue("Bottom quiet zone too thin", size - 1 - lastDarkV >= pad - 2)
    }

    @Test
    fun `finder fields keep the classic ring-plus-pupil geometry`() {
        val matrix = QrMatrixEncoder.encode(payloads[0])
        val m = matrix.size
        // Outer ring corners and the 3x3 pupil must be dark; the 1-module gap
        // between ring and pupil must stay light.
        for ((fx, fy) in QrMatrix.finderOrigins(m)) {
            assertTrue(matrix[fx, fy])
            assertTrue(matrix[fx + 6, fy])
            assertTrue(matrix[fx, fy + 6])
            assertTrue(matrix[fx + 6, fy + 6])
            assertTrue(matrix[fx + 3, fy + 3])
            assertTrue(!matrix[fx + 1, fy + 1])
            assertTrue(!matrix[fx + 5, fy + 5])
        }
    }

    @Test
    fun `blank payload is rejected by the encoder`() {
        assertThrows(IllegalArgumentException::class.java) {
            QrMatrixEncoder.encode("   ")
        }
    }

    @Test
    fun `card hole clears body modules so the icon area stays clean`() {
        val size = 800
        val pixels = render(payloads[1], size, syntheticGlyphLogo())
        // The pixel dead centre of the code must sit inside the white card
        // (either card background or glyph ink), never on a QR module.
        val centre = size / 2 + size / 2 * size
        assertTrue(isLight(pixels[centre]) || pixels[centre] == 0xFF2563EB.toInt())
    }

    private fun isLight(argb: Int): Boolean {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        return r + g + b > 3 * 160
    }
}
