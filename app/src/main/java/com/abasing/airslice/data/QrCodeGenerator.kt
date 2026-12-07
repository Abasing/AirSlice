package com.abasing.airslice.data

import android.graphics.Bitmap
import com.abasing.airslice.data.qr.BrandedQrRasterizer
import com.abasing.airslice.data.qr.BrandedQrStyle
import com.abasing.airslice.data.qr.QrLogoPixels
import com.abasing.airslice.data.qr.QrMatrixEncoder
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Android facade for the branded QR pipeline. All the real work lives in the
 * dependency-free [com.abasing.airslice.data.qr] package:
 *
 *  - [QrMatrixEncoder] encodes the exact guest URL with error correction H,
 *  - [BrandedQrRasterizer] paints the branded code (fluid modules, styled
 *    finder eyes, white card + app icon) into a pixel buffer,
 *  - this class only converts that buffer into a [Bitmap].
 *
 * Keeping the split means the renderer is unit-tested end to end: tests
 * rasterize with the same inputs the app uses and decode the result with
 * ZXing's reader, asserting the payload survives round-trip.
 */
@Singleton
class QrCodeGenerator @Inject constructor() {

    /**
     * Renders the branded QR for [content]. [logo] is the app icon shown in
     * the centre; pass null for a logo-less branded code.
     */
    fun generateQrCodeBitmap(content: String, size: Int, logo: QrLogoPixels? = null): Bitmap? {
        if (content.isBlank()) return null
        return try {
            val matrix = QrMatrixEncoder.encode(content)
            val pixels = BrandedQrRasterizer.rasterize(matrix, size, BrandedQrStyle(), logo)
            Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, size, 0, 0, size, size)
            }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }
}
