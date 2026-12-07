package com.abasing.airslice.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Styled QR renderer. The raw matrix still comes from ZXing — the beauty pass
 * is drawn by hand from the module grid:
 *  - quiet zone of 3 modules on a warm white card,
 *  - "fluid" body modules: every dark module becomes a rounded blob whose
 *    corners only round where no dark neighbor touches, so modules melt into
 *    continuous shapes instead of a checkerboard of hard squares,
 *  - custom finder "eyes": rounded ring + pupil, painted with a blue→violet
 *    gradient so the code carries the app's accent colors.
 *
 * Scanability is preserved on purpose: error correction runs at level H
 * (30% recoverable), the body ink stays near-black navy for contrast, and the
 * eyes are the darkest element on the card. Modern phone cameras read fluid
 * codes like this at a glance.
 */
@Singleton
class QrCodeGenerator @Inject constructor() {

    /** Ink for the body modules — deep navy, reads as black to any scanner. */
    private val bodyInk = 0xFF141A2A.toInt()

    /** Eye gradient stops (AirSlice blue → violet). */
    private val eyeStart = 0xFF2563EB.toInt()
    private val eyeEnd = 0xFF7C3AED.toInt()

    fun generateQrCodeBitmap(content: String, size: Int = 320): Bitmap? {
        if (content.isBlank()) return null
        return try {
            val hints = mapOf(
                EncodeHintType.MARGIN to 0,
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.H,
                EncodeHintType.CHARACTER_SET to "UTF-8",
            )
            val writer = QRCodeWriter()
            val bitMatrix = writer.encode(content, BarcodeFormat.QR_CODE, size, size, hints)

            val modules = bitMatrix.width
            val quietZone = 3
            val totalModules = modules + quietZone * 2
            val modulePx = size.toFloat() / totalModules
            val leftPad = quietZone * modulePx

            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            // Body modules as fluid rounded blobs.
            val inkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bodyInk }
            for (y in 0 until modules) {
                for (x in 0 until modules) {
                    if (!bitMatrix[x, y]) continue
                    // The three finder fields get their own custom painting.
                    if (inFinderZone(x, y, modules)) continue
                    val l = x > 0 && bitMatrix[x - 1, y]
                    val r = x < modules - 1 && bitMatrix[x + 1, y]
                    val u = y > 0 && bitMatrix[x, y - 1]
                    val d = y < modules - 1 && bitMatrix[x, y + 1]
                    val path = modulePath(
                        left = leftPad + x * modulePx,
                        top = leftPad + y * modulePx,
                        size = modulePx,
                        roundTopLeft = !u && !l,
                        roundTopRight = !u && !r,
                        roundBottomLeft = !d && !l,
                        roundBottomRight = !d && !r,
                        radius = modulePx * 0.46f
                    )
                    canvas.drawPath(path, inkPaint)
                }
            }

            // Custom finder eyes at the three 7x7 fields.
            val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, size.toFloat(), size.toFloat(),
                    eyeStart, eyeEnd, Shader.TileMode.CLAMP
                )
            }
            for ((fx, fy) in finderOrigins(modules)) {
                val box = RectF(
                    leftPad + fx * modulePx,
                    leftPad + fy * modulePx,
                    leftPad + (fx + 7) * modulePx,
                    leftPad + (fy + 7) * modulePx
                )
                // Outer rounded ring.
                val ring = Path().apply {
                    addRoundRect(RectF(box), 2.1f * modulePx, 2.1f * modulePx, Path.Direction.CW)
                }
                val innerHole = Path().apply {
                    addRoundRect(
                        RectF(
                            box.left + modulePx, box.top + modulePx,
                            box.right - modulePx, box.bottom - modulePx
                        ),
                        1.35f * modulePx, 1.35f * modulePx, Path.Direction.CW
                    )
                }
                val ringPath = pathDifference(ring, innerHole)
                canvas.drawPath(ringPath, eyePaint)
                // Pupil: soft-cornered dot with a subtle radial shade.
                val pupil = RectF(
                    box.left + 2.1f * modulePx, box.top + 2.1f * modulePx,
                    box.right - 2.1f * modulePx, box.bottom - 2.1f * modulePx
                )
                val pupilPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        pupil.centerX(), pupil.centerY(),
                        pupil.width() * 0.75f,
                        intArrayOf(eyeStart, eyeEnd),
                        floatArrayOf(0.15f, 1f),
                        Shader.TileMode.CLAMP
                    )
                }
                val pupilPath = Path().apply {
                    addRoundRect(pupil, 1.25f * modulePx, 1.25f * modulePx, Path.Direction.CW)
                }
                canvas.drawPath(pupilPath, pupilPaint)
            }

            bitmap
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    /** Top-left origins of the three 7x7 finder fields. */
    private fun finderOrigins(modules: Int): List<Pair<Int, Int>> = listOf(
        0 to 0,
        (modules - 7) to 0,
        0 to (modules - 7)
    )

    /** True inside one of the three finder fields (plus their 1-module skirt). */
    private fun inFinderZone(x: Int, y: Int, modules: Int): Boolean {
        for ((fx, fy) in finderOrigins(modules)) {
            if (x >= fx - 1 && x <= fx + 7 && y >= fy - 1 && y <= fy + 7) return true
        }
        return false
    }

    /** Rounded rect path with per-corner radii — the fluid-module workhorse. */
    private fun modulePath(
        left: Float,
        top: Float,
        size: Float,
        roundTopLeft: Boolean,
        roundTopRight: Boolean,
        roundBottomLeft: Boolean,
        roundBottomRight: Boolean,
        radius: Float
    ): Path {
        val radii = floatArrayOf(
            if (roundTopLeft) radius else 0f, if (roundTopLeft) radius else 0f,
            if (roundTopRight) radius else 0f, if (roundTopRight) radius else 0f,
            if (roundBottomRight) radius else 0f, if (roundBottomRight) radius else 0f,
            if (roundBottomLeft) radius else 0f, if (roundBottomLeft) radius else 0f
        )
        return Path().apply {
            addRoundRect(
                RectF(left, top, left + size, top + size),
                radii, Path.Direction.CW
            )
        }
    }
}

/** Difference of two paths — used to cut the eye ring's inner hole. */
private fun pathDifference(first: Path, second: Path): Path =
    Path().apply { op(first, second, Path.Op.DIFFERENCE) }
