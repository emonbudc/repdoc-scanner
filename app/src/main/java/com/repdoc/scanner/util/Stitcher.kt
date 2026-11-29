package com.repdoc.scanner.util

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import kotlin.math.min

/**
 * Long-image stitching in pure Kotlin (no OpenCV — the SDK would add
 * ~80 MB to the APK). Vertically joins photos that overlap, e.g. two
 * halves of a long receipt or a tall whiteboard.
 *
 * The join is found by searching the overlap between the bottom strip
 * of the upper image and the top strip of the lower image for the
 * smallest mean squared difference on downscaled greyscale copies.
 * The seam is blended 50/50 across the overlap band.
 */
object Stitcher {

    private const val SEARCH_WIDTH = 480
    private const val MAX_OVERLAP_FRACTION = 0.4f

    /** Stitches [bitmaps] top-to-bottom in order. Returns null when < 2. */
    fun stitchAll(bitmaps: List<Bitmap>): Bitmap? {
        if (bitmaps.size < 2) return null
        var result = bitmaps[0]
        for (i in 1 until bitmaps.size) {
            result = stitchPair(result, bitmaps[i]) ?: return null
        }
        return result
    }

    /** Joins [top] above [bottom], aligning their overlapping strip. */
    fun stitchPair(top: Bitmap, bottom: Bitmap): Bitmap? {
        return runCatching {
            val width = min(top.width, bottom.width)
            val topScaled = scaleToWidth(top, width)
            val bottomScaled = scaleToWidth(bottom, width)
            val overlap = findOverlap(topScaled, bottomScaled)
            val outHeight = topScaled.height + bottomScaled.height - overlap
            val out = Bitmap.createBitmap(width, outHeight, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            canvas.drawBitmap(topScaled, 0f, 0f, null)
            canvas.drawBitmap(bottomScaled, 0f, (topScaled.height - overlap).toFloat(), null)
            if (overlap > 0) {
                // 50/50 blend across the overlap band to hide the seam.
                val blendPaint = Paint().apply { alpha = 128 }
                val src = Rect(0, topScaled.height - overlap, width, topScaled.height)
                val dst = Rect(0, topScaled.height - overlap, width, topScaled.height)
                canvas.drawBitmap(topScaled, src, dst, blendPaint)
            }
            if (topScaled !== top) topScaled.recycle()
            if (bottomScaled !== bottom) bottomScaled.recycle()
            out
        }.getOrNull()
    }

    private fun scaleToWidth(bitmap: Bitmap, width: Int): Bitmap {
        if (bitmap.width == width) return bitmap
        val height = (bitmap.height.toFloat() * width / bitmap.width).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, width, height, true)
    }

    /**
     * Best overlap in pixels (0 = no overlap found, plain stack).
     * Compares greyscale rows, sampled for speed.
     */
    fun findOverlap(top: Bitmap, bottom: Bitmap): Int {
        val smallTop = scaleToWidth(top, SEARCH_WIDTH)
        val smallBottom = scaleToWidth(bottom, SEARCH_WIDTH)
        val grayTop = toGray(smallTop)
        val grayBottom = toGray(smallBottom)
        val topHeight = smallTop.height
        val bottomHeight = smallBottom.height
        if (smallTop !== top) smallTop.recycle()
        if (smallBottom !== bottom) smallBottom.recycle()

        val w = SEARCH_WIDTH
        val maxOverlap = min(
            (min(topHeight, bottomHeight) * MAX_OVERLAP_FRACTION).toInt(),
            400
        )
        var bestOverlap = 0
        var bestScore = Double.MAX_VALUE
        var overlap = 10
        while (overlap <= maxOverlap) {
            var sum = 0.0
            var count = 0
            var row = 0
            while (row < overlap) {
                val topRow = topHeight - overlap + row
                var x = 0
                while (x < w) {
                    val diff = grayTop[topRow * w + x] - grayBottom[row * w + x]
                    sum += diff * diff
                    count++
                    x += 4
                }
                row += 2
            }
            val score = if (count > 0) sum / count else Double.MAX_VALUE
            if (score < bestScore) {
                bestScore = score
                bestOverlap = overlap
            }
            overlap += 2
        }
        // Reject weak matches: plain stacking looks better than a bad join.
        return if (bestScore < 1200.0) bestOverlap else 0
    }

    private fun toGray(bitmap: Bitmap): IntArray {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        for (i in pixels.indices) {
            val p = pixels[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            pixels[i] = (r * 299 + g * 587 + b * 114) / 1000
        }
        return pixels
    }
}
