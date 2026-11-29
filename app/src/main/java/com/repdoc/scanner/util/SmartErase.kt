package com.repdoc.scanner.util

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import androidx.compose.ui.geometry.Offset
import java.util.ArrayDeque
import kotlin.math.max

/**
 * Smart Erase in pure Kotlin (no OpenCV — the SDK would add ~80 MB
 * to the APK). Removes a brushed region by diffusion inpainting:
 * masked pixels are filled from the boundary inward, each new pixel
 * taking the average of its already-known neighbours, then smoothed.
 * Works on a downscaled copy (max 1000px) and composites only the
 * erased region back onto the full-resolution original.
 */
object SmartErase {

    private const val WORKING_MAX_DIM = 1000

    /**
     * @param strokes brush strokes in normalised (0..1) coordinates
     * @param brushFraction brush diameter as a fraction of image width
     */
    fun erase(
        bitmap: Bitmap,
        strokes: List<List<Offset>>,
        brushFraction: Float = 0.06f
    ): Bitmap {
        if (strokes.isEmpty()) return bitmap
        return runCatching {
            val scale = minOf(
                1f,
                WORKING_MAX_DIM / max(bitmap.width, bitmap.height).toFloat()
            )
            val workW = (bitmap.width * scale).toInt().coerceAtLeast(1)
            val workH = (bitmap.height * scale).toInt().coerceAtLeast(1)
            val working = Bitmap.createScaledBitmap(bitmap, workW, workH, true)
            val brushPx = (brushFraction * workW).coerceAtLeast(6f)
            val mask = strokeMask(workW, workH, strokes, brushPx)
            val inpainted = inpaint(working, mask)
            working.recycle()
            mask.recycle()
            if (inpainted == null) return@runCatching bitmap
            val upscaled = Bitmap.createScaledBitmap(
                inpainted, bitmap.width, bitmap.height, true
            )
            inpainted.recycle()
            // Composite only the masked region onto the original.
            val fullMask = strokeMask(
                bitmap.width, bitmap.height, strokes,
                brushFraction * bitmap.width
            )
            val layer = upscaled.copy(Bitmap.Config.ARGB_8888, true)
            Canvas(layer).apply {
                val paint = Paint().apply {
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
                }
                drawBitmap(fullMask, 0f, 0f, paint)
            }
            fullMask.recycle()
            val out = bitmap.copy(Bitmap.Config.ARGB_8888, true)
            Canvas(out).drawBitmap(layer, 0f, 0f, null)
            layer.recycle()
            upscaled.recycle()
            out
        }.getOrDefault(bitmap)
    }

    /** White strokes on a black bitmap, brush as round dots + joins. */
    private fun strokeMask(
        width: Int,
        height: Int,
        strokes: List<List<Offset>>,
        brushPx: Float
    ): Bitmap {
        val mask = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(mask)
        canvas.drawColor(Color.BLACK)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = brushPx
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        for (stroke in strokes) {
            if (stroke.size < 2) continue
            val path = android.graphics.Path()
            path.moveTo(stroke[0].x * width, stroke[0].y * height)
            for (point in stroke.drop(1)) {
                path.lineTo(point.x * width, point.y * height)
            }
            canvas.drawPath(path, paint)
        }
        return mask
    }

    /**
     * Diffusion inpaint: returns a new bitmap with the white mask
     * region filled, or null when there is nothing to fill from.
     */
    private fun inpaint(bitmap: Bitmap, mask: Bitmap): Bitmap? {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val maskPixels = IntArray(w * h)
        mask.getPixels(maskPixels, 0, w, 0, 0, w, h)
        val known = BooleanArray(w * h) { i -> (maskPixels[i] and 0xFF) < 128 }
        if (known.all { it }) return null // nothing masked
        if (known.none { it }) return null // everything masked: nothing to fill from

        val queue = ArrayDeque<Int>()
        fun neighbours(i: Int): IntArray {
            val x = i % w
            val y = i / w
            val out = IntArray(4)
            var n = 0
            if (x > 0) out[n++] = i - 1
            if (x < w - 1) out[n++] = i + 1
            if (y > 0) out[n++] = i - w
            if (y < h - 1) out[n++] = i + w
            return out.copyOf(n)
        }
        for (i in pixels.indices) {
            if (!known[i] && neighbours(i).any { known[it] }) queue.add(i)
        }
        val filled = ArrayList<Int>()
        while (queue.isNotEmpty()) {
            val i = queue.removeFirst()
            if (known[i]) continue
            var r = 0
            var g = 0
            var b = 0
            var count = 0
            for (n in neighbours(i)) {
                if (known[n]) {
                    val p = pixels[n]
                    r += (p shr 16) and 0xFF
                    g += (p shr 8) and 0xFF
                    b += p and 0xFF
                    count++
                }
            }
            if (count == 0) continue
            pixels[i] = (0xFF shl 24) or ((r / count) shl 16) or ((g / count) shl 8) or (b / count)
            known[i] = true
            filled.add(i)
            for (n in neighbours(i)) {
                if (!known[n]) queue.add(n)
            }
        }
        // Two smoothing passes over the filled region to soften banding.
        repeat(2) {
            val snapshot = pixels.copyOf()
            for (i in filled) {
                var r = 0
                var g = 0
                var b = 0
                var count = 0
                for (n in neighbours(i)) {
                    val p = snapshot[n]
                    r += (p shr 16) and 0xFF
                    g += (p shr 8) and 0xFF
                    b += p and 0xFF
                    count++
                }
                if (count > 0) {
                    pixels[i] = (0xFF shl 24) or ((r / count) shl 16) or
                        ((g / count) shl 8) or (b / count)
                }
            }
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }
}
