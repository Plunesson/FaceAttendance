package com.example.faceattendance.ml

import android.graphics.Bitmap
import android.graphics.Rect
import kotlin.math.max
import kotlin.math.roundToInt

/** Cropping + sharpness measurement shared by registration and (Batch 4) recognition. */
object FaceCropper {

    /** Margin added around ML Kit's tight face box before cropping (fraction of the longer side). */
    private const val CROP_SCALE = 1.25f

    /**
     * Square crop centered on the face box (expanded by [CROP_SCALE]), clamped to the bitmap,
     * resized to 112x112. The same function MUST be used for enrolment and recognition.
     */
    fun crop(source: Bitmap, box: Rect): Bitmap {
        val side = (max(box.width(), box.height()) * CROP_SCALE).roundToInt().coerceAtLeast(1)
        val cx = box.exactCenterX()
        val cy = box.exactCenterY()
        val left = (cx - side / 2f).roundToInt().coerceIn(0, source.width - 1)
        val top = (cy - side / 2f).roundToInt().coerceIn(0, source.height - 1)
        val right = (cx + side / 2f).roundToInt().coerceIn(left + 1, source.width)
        val bottom = (cy + side / 2f).roundToInt().coerceIn(top + 1, source.height)
        val cropped = Bitmap.createBitmap(source, left, top, right - left, bottom - top)
        val scaled = Bitmap.createScaledBitmap(cropped, FaceEmbedder.INPUT_SIZE, FaceEmbedder.INPUT_SIZE, true)
        if (scaled !== cropped) cropped.recycle()
        return scaled
    }

    /**
     * Variance of the 3x3 Laplacian of the grayscale image. Higher = sharper.
     * Compared against [FaceQuality.BLUR_THRESHOLD].
     */
    fun laplacianVariance(bitmap: Bitmap): Double {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 3 || h < 3) return 0.0
        val px = IntArray(w * h)
        bitmap.getPixels(px, 0, w, 0, 0, w, h)
        val gray = IntArray(w * h)
        for (i in px.indices) {
            val p = px[i]
            gray[i] = (((p shr 16) and 0xFF) * 299 + ((p shr 8) and 0xFF) * 587 + (p and 0xFF) * 114) / 1000
        }
        var sum = 0.0
        var sumSq = 0.0
        var n = 0
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val i = y * w + x
                val lap = gray[i - w] + gray[i + w] + gray[i - 1] + gray[i + 1] - 4 * gray[i]
                sum += lap
                sumSq += lap.toDouble() * lap
                n++
            }
        }
        val mean = sum / n
        return sumSq / n - mean * mean
    }
}
