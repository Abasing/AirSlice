package com.abasing.airslice.data.qr

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/**
 * The raw QR symbol as a square module grid. Pure data: no Android or Compose
 * types live here, so the matrix can be produced, inspected and decoded in
 * plain JVM unit tests.
 *
 * Coordinates run [0, size) in symbol modules — the quiet zone is NOT part of
 * the grid; the renderer adds it around the symbol.
 */
class QrMatrix(val size: Int, private val modules: BooleanArray) {

    /** True when the module at column [x], row [y] is dark. */
    operator fun get(x: Int, y: Int): Boolean = modules[y * size + x]

    companion object {
        /** Top-left origin of each of the three 7x7 finder fields. */
        fun finderOrigins(size: Int): List<Pair<Int, Int>> = listOf(
            0 to 0,
            (size - 7) to 0,
            0 to (size - 7)
        )
    }
}

/**
 * Connection-logic side of QR generation: turns the exact guest URL into a
 * module grid. Deliberately separated from [BrandedQrRasterizer] so the
 * styling can change (or a new visual pass can be added) without ever touching
 * what gets encoded, and vice versa.
 *
 * Encoding contract that the whole app depends on — do not weaken:
 *  - error correction level **H** (30% of codewords recoverable), which is what
 *    allows the central logo hole to stay scannable;
 *  - ZXing quiet-zone margin 0 — the renderer draws its own, properly sized,
 *    so tests can assert on it.
 */
object QrMatrixEncoder {

    /** Encodes [payload] into a raw symbol grid. Throws on blank input. */
    fun encode(payload: String): QrMatrix {
        require(payload.isNotBlank()) { "QR payload is blank" }
        val hints = mapOf(
            EncodeHintType.MARGIN to 0,
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.H,
            EncodeHintType.CHARACTER_SET to "UTF-8",
        )
        // Encoding at 1x1 with margin 0 makes ZXing emit the symbol 1:1 —
        // one output module per QR module, no scaling artifacts.
        val raw = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, 1, 1, hints)
        val size = raw.width
        val modules = BooleanArray(size * size)
        for (y in 0 until size) {
            for (x in 0 until size) {
                modules[y * size + x] = raw[x, y]
            }
        }
        return QrMatrix(size, modules)
    }
}
