package com.abasing.airslice.data.qr

/**
 * Visual knobs of the branded QR pass. Pure data — tweaking this never touches
 * the encoded payload, and [QrMatrixEncoder] never touches this.
 *
 * Defaults follow the AirSlice identity:
 *  - near-black navy body ink for maximum scanner contrast,
 *  - AirSlice blue reserved for the three finder eyes,
 *  - clean white background (the tile stays light in both app themes),
 *  - a central white card carrying the app icon.
 */
data class BrandedQrStyle(
    val background: Int = 0xFFFFFFFF.toInt(),
    val bodyInk: Int = 0xFF141A2A.toInt(),
    val eyeInk: Int = 0xFF2563EB.toInt(),
    /** Scanner-grade quiet zone. The spec minimum is 4 modules. */
    val quietZoneModules: Int = 4,
    /** Central white card side, as a fraction of the whole code width. */
    val logoCardFraction: Float = 0.20f,
    /** App icon side inside the card — kept conservative for reliability. */
    val logoFraction: Float = 0.15f,
    /** Corner radius of the white card, relative to its side. */
    val logoCardRadiusFraction: Float = 0.30f,
    /** Body-module corner rounding, relative to one module. */
    val moduleRoundRadius: Float = 0.46f,
)

/**
 * The embedded application icon as straight-ARGB pixels (transparent where the
 * glyph does not draw). The rasterizer scales it into the central card.
 */
class QrLogoPixels(val pixels: IntArray, val width: Int, val height: Int)

/**
 * Pure-Kotlin software rasterizer for the branded QR code — no android.* or
 * Compose types, so the exact pixels the app shows can be generated and
 * decoded inside plain JVM unit tests.
 *
 * Painting order (each op only covers the previous ones it must):
 *  1. white background + quiet zone,
 *  2. "fluid" body modules — every dark module becomes a rounded blob whose
 *     corners only round where no dark neighbor touches, so runs of modules
 *     melt into continuous shapes instead of a hard checkerboard,
 *  3. the three finder eyes — rounded ring + pupil, drawn in the brand blue,
 *  4. the central white logo card (this is what clears the data modules under
 *     the icon; error correction level H absorbs the loss),
 *  5. the app icon itself, bilinearly scaled into that card.
 *
 * Every shape is rasterized with a 3x3 supersample so edges stay crisp at any
 * output size, and the finder/quiet-zone geometry stays true to the QR spec.
 */
object BrandedQrRasterizer {

    /**
     * Renders [matrix] into a row-major ARGB pixel array of [sizePx] x
     * [sizePx]. [logo] is optional but the home screen always provides the
     * app icon; without it the card is simply an empty white tile.
     */
    fun rasterize(
        matrix: QrMatrix,
        sizePx: Int,
        style: BrandedQrStyle = BrandedQrStyle(),
        logo: QrLogoPixels? = null,
    ): IntArray {
        require(sizePx >= 64) { "QR render size too small: $sizePx" }
        val m = matrix.size
        val quiet = style.quietZoneModules
        val total = m + quiet * 2
        val cell = sizePx.toFloat() / total
        val pad = quiet * cell

        val buffer = IntArray(sizePx * sizePx)
        // 1. Background + quiet zone.
        buffer.fill(style.background)

        // 2. Fluid body modules.
        val radius = style.moduleRoundRadius * cell
        for (y in 0 until m) {
            for (x in 0 until m) {
                if (!matrix[x, y]) continue
                if (inFinderZone(x, y, m)) continue
                val l = x > 0 && matrix[x - 1, y]
                val r = x < m - 1 && matrix[x + 1, y]
                val u = y > 0 && matrix[x, y - 1]
                val d = y < m - 1 && matrix[x, y + 1]
                val x0 = pad + x * cell
                val y0 = pad + y * cell
                paintShape(
                    buffer, sizePx, x0, y0, x0 + cell, y0 + cell, style.bodyInk
                ) { px, py ->
                    insideRoundedRect(
                        px, py, x0, y0, x0 + cell, y0 + cell,
                        if (!u && !l) radius else 0f,
                        if (!u && !r) radius else 0f,
                        if (!d && !r) radius else 0f,
                        if (!d && !l) radius else 0f
                    )
                }
            }
        }

        // 3. The three finder eyes, restyled but unmistakably finders.
        for ((fx, fy) in QrMatrix.finderOrigins(m)) {
            val bx0 = pad + fx * cell
            val by0 = pad + fy * cell
            val bx1 = bx0 + 7 * cell
            val by1 = by0 + 7 * cell
            val outerRadius = 2.2f * cell
            val innerRadius = 1.4f * cell
            // Ring: 7x7 outer plate minus the 1-module-wide inner hole.
            paintShape(buffer, sizePx, bx0, by0, bx1, by1, style.eyeInk) { px, py ->
                insideRoundedRect(px, py, bx0, by0, bx1, by1, outerRadius, outerRadius, outerRadius, outerRadius) &&
                    !insideRoundedRect(
                        px, py, bx0 + cell, by0 + cell, bx1 - cell, by1 - cell,
                        innerRadius, innerRadius, innerRadius, innerRadius
                    )
            }
            // Pupil.
            val px0 = bx0 + 2.1f * cell
            val py0 = by0 + 2.1f * cell
            val px1 = bx1 - 2.1f * cell
            val py1 = by1 - 2.1f * cell
            val pupilRadius = 1.25f * cell
            paintShape(buffer, sizePx, px0, py0, px1, py1, style.eyeInk) { px, py ->
                insideRoundedRect(px, py, px0, py0, px1, py1, pupilRadius, pupilRadius, pupilRadius, pupilRadius)
            }
        }

        // 4. Central white card — the protective area around the app icon.
        val centre = pad + m * cell / 2f
        val cardSide = style.logoCardFraction * sizePx
        val cardRadius = style.logoCardRadiusFraction * cardSide
        val cardX0 = centre - cardSide / 2f
        val cardY0 = cardX0
        val cardX1 = cardX0 + cardSide
        val cardY1 = cardY0 + cardSide
        paintShape(buffer, sizePx, cardX0, cardY0, cardX1, cardY1, style.background) { px, py ->
            insideRoundedRect(px, py, cardX0, cardY0, cardX1, cardY1, cardRadius, cardRadius, cardRadius, cardRadius)
        }

        // 5. The app icon, bilinearly scaled into the card.
        if (logo != null && logo.width > 0 && logo.height > 0) {
            val logoSide = style.logoFraction * sizePx
            val inset = (cardSide - logoSide) / 2f
            val lx0 = cardX0 + inset
            val ly0 = cardY0 + inset
            drawLogo(buffer, sizePx, logo, lx0, ly0, logoSide, logoSide)
        }
        return buffer
    }

    /** True inside one of the three finder fields (their separators stay light). */
    private fun inFinderZone(x: Int, y: Int, m: Int): Boolean {
        for ((fx, fy) in QrMatrix.finderOrigins(m)) {
            if (x >= fx - 1 && x <= fx + 7 && y >= fy - 1 && y <= fy + 7) return true
        }
        return false
    }

    /**
     * Point-in-rounded-rect with per-corner radii (topLeft, topRight,
     * bottomRight, bottomLeft). Exact boolean test — anti-aliasing comes from
     * the supersampling in [paintShape].
     */
    private fun insideRoundedRect(
        px: Float,
        py: Float,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        rTL: Float,
        rTR: Float,
        rBR: Float,
        rBL: Float
    ): Boolean {
        if (px < left || px > right || py < top || py > bottom) return false
        if (rTL > 0f && px < left + rTL && py < top + rTL) {
            return dist2(px, py, left + rTL, top + rTL) <= rTL * rTL
        }
        if (rTR > 0f && px > right - rTR && py < top + rTR) {
            return dist2(px, py, right - rTR, top + rTR) <= rTR * rTR
        }
        if (rBR > 0f && px > right - rBR && py > bottom - rBR) {
            return dist2(px, py, right - rBR, bottom - rBR) <= rBR * rBR
        }
        if (rBL > 0f && px < left + rBL && py > bottom - rBL) {
            return dist2(px, py, left + rBL, bottom - rBL) <= rBL * rBL
        }
        return true
    }

    private fun dist2(ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = ax - bx
        val dy = ay - by
        return dx * dx + dy * dy
    }

    /**
     * Paints one anti-aliased shape onto [buffer]. [inside] is an exact point
     * test; coverage per pixel is the fraction of a 3x3 supersample grid that
     * passes it, then blended source-over in [color].
     */
    private inline fun paintShape(
        buffer: IntArray,
        width: Int,
        x0f: Float,
        y0f: Float,
        x1f: Float,
        y1f: Float,
        color: Int,
        inside: (Float, Float) -> Boolean
    ) {
        val height = buffer.size / width
        val px0 = (x0f.toInt() - 1).coerceAtLeast(0)
        val py0 = (y0f.toInt() - 1).coerceAtLeast(0)
        val px1 = (x1f.toInt() + 1).coerceAtMost(width)
        val py1 = (y1f.toInt() + 1).coerceAtMost(height)
        for (py in py0 until py1) {
            val rowBase = py * width
            for (px in px0 until px1) {
                var hit = 0
                for (sy in 0..2) {
                    val sampleY = py + (sy + 0.5f) / 3f - 0.5f
                    for (sx in 0..2) {
                        val sampleX = px + (sx + 0.5f) / 3f - 0.5f
                        if (inside(sampleX, sampleY)) hit++
                    }
                }
                if (hit == 0) continue
                buffer[rowBase + px] = blend(buffer[rowBase + px], color, hit / 9f)
            }
        }
    }

    /** Source-over blend of [color] at [coverage] onto an opaque [dst] pixel. */
    private fun blend(dst: Int, color: Int, coverage: Float): Int {
        val srcA = ((color ushr 24) / 255f) * coverage
        val inv = 1f - srcA
        val dr = (dst ushr 16) and 0xFF
        val dg = (dst ushr 8) and 0xFF
        val db = dst and 0xFF
        val sr = (color ushr 16) and 0xFF
        val sg = (color ushr 8) and 0xFF
        val sb = color and 0xFF
        val r = (sr * srcA + dr * inv).toInt().coerceIn(0, 255)
        val g = (sg * srcA + dg * inv).toInt().coerceIn(0, 255)
        val b = (sb * srcA + db * inv).toInt().coerceIn(0, 255)
        return 0xFF000000.toInt() or (r shl 16) or (g shl 8) or b
    }

    /**
     * Composites [logo] into the rectangle at ([x0], [y0]) with side [side],
     * bilinearly filtered, alpha-blended over what is already there (the white
     * card). Sampling is alpha-correct: colors are premultiplied before the
     * bilinear weights are applied so transparent edges never bleed.
     */
    private fun drawLogo(
        buffer: IntArray,
        width: Int,
        logo: QrLogoPixels,
        x0: Float,
        y0: Float,
        sideX: Float,
        sideY: Float
    ) {
        val height = buffer.size / width
        val px0 = (x0.toInt()).coerceAtLeast(0)
        val py0 = (y0.toInt()).coerceAtLeast(0)
        val px1 = ((x0 + sideX).toInt() + 1).coerceAtMost(width)
        val py1 = ((y0 + sideY).toInt() + 1).coerceAtMost(height)
        val lw = logo.width
        val lh = logo.height
        val scaleX = (lw - 1).toFloat() / (sideX - 1f)
        val scaleY = (lh - 1).toFloat() / (sideY - 1f)
        for (py in py0 until py1) {
            val rowBase = py * width
            for (px in px0 until px1) {
                val fx = (px - x0) * scaleX
                val fy = (py - y0) * scaleY
                if (fx < 0f || fy < 0f || fx > lw - 1 || fy > lh - 1) continue
                val xI = fx.toInt().coerceAtMost(lw - 2)
                val yI = fy.toInt().coerceAtMost(lh - 2)
                val tx = fx - xI
                val ty = fy - yI
                val sampled = bilinear(logo, lw, xI, yI, tx, ty)
                val a = ((sampled ushr 24) / 255f)
                if (a <= 0f) continue
                val inv = 1f - a
                val dst = buffer[rowBase + px]
                val dr = (dst ushr 16) and 0xFF
                val dg = (dst ushr 8) and 0xFF
                val db = dst and 0xFF
                val r = (((sampled ushr 16) and 0xFF) * a + dr * inv).toInt().coerceIn(0, 255)
                val g = (((sampled ushr 8) and 0xFF) * a + dg * inv).toInt().coerceIn(0, 255)
                val b = ((sampled and 0xFF) * a + db * inv).toInt().coerceIn(0, 255)
                buffer[rowBase + px] = 0xFF000000.toInt() or (r shl 16) or (g shl 8) or b
            }
        }
    }

    /** Alpha-premultiplied bilinear sample of the straight-ARGB logo buffer. */
    private fun bilinear(
        logo: QrLogoPixels,
        lw: Int,
        xI: Int,
        yI: Int,
        tx: Float,
        ty: Float
    ): Int {
        val p00 = logo.pixels[yI * lw + xI]
        val p10 = logo.pixels[yI * lw + xI + 1]
        val p01 = logo.pixels[(yI + 1) * lw + xI]
        val p11 = logo.pixels[(yI + 1) * lw + xI + 1]
        // Premultiply each corner so transparent neighbors cannot bleed color.
        val r00 = (p00 ushr 16) and 0xFF; val g00 = (p00 ushr 8) and 0xFF; val b00 = p00 and 0xFF; val a00 = (p00 ushr 24) / 255f
        val r10 = (p10 ushr 16) and 0xFF; val g10 = (p10 ushr 8) and 0xFF; val b10 = p10 and 0xFF; val a10 = (p10 ushr 24) / 255f
        val r01 = (p01 ushr 16) and 0xFF; val g01 = (p01 ushr 8) and 0xFF; val b01 = p01 and 0xFF; val a01 = (p01 ushr 24) / 255f
        val r11 = (p11 ushr 16) and 0xFF; val g11 = (p11 ushr 8) and 0xFF; val b11 = p11 and 0xFF; val a11 = (p11 ushr 24) / 255f
        val w00 = (1f - tx) * (1f - ty)
        val w10 = tx * (1f - ty)
        val w01 = (1f - tx) * ty
        val w11 = tx * ty
        val r = r00 * a00 * w00 + r10 * a10 * w10 + r01 * a01 * w01 + r11 * a11 * w11
        val g = g00 * a00 * w00 + g10 * a10 * w10 + g01 * a01 * w01 + g11 * a11 * w11
        val b = b00 * a00 * w00 + b10 * a10 * w10 + b01 * a01 * w01 + b11 * a11 * w11
        val a = a00 * w00 + a10 * w10 + a01 * w01 + a11 * w11
        if (a <= 0f) return 0
        // Un-premultiply for the source-over blend in [drawLogo].
        val rOut = (r / a).toInt().coerceIn(0, 255)
        val gOut = (g / a).toInt().coerceIn(0, 255)
        val bOut = (b / a).toInt().coerceIn(0, 255)
        val aOut = (a * 255).toInt().coerceIn(0, 255)
        return (aOut shl 24) or (rOut shl 16) or (gOut shl 8) or bOut
    }
}
