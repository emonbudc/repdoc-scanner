package com.repdoc.scanner.util

import android.graphics.Bitmap
import android.graphics.RectF
import kotlin.math.max
import kotlin.math.min

/**
 * Counts separate objects in a photo (coins, pills, screws, …) in
 * pure Kotlin: greyscale → Otsu threshold → connected-components
 * labelling. The foreground is whichever side of the threshold is
 * the minority (the background normally dominates the frame).
 */
object ObjectCounter {

    data class CountResult(val count: Int, val boxes: List<RectF>)

    private const val MAX_DIM = 800

    fun count(bitmap: Bitmap): CountResult {
        return runCatching {
            val scale = minOf(1f, MAX_DIM / max(bitmap.width, bitmap.height).toFloat())
            val w = (bitmap.width * scale).toInt().coerceAtLeast(1)
            val h = (bitmap.height * scale).toInt().coerceAtLeast(1)
            val small = Bitmap.createScaledBitmap(bitmap, w, h, true)
            val gray = toGray(small)
            if (small !== bitmap) small.recycle()
            val threshold = otsu(gray)
            // Foreground = minority class (background dominates the frame).
            var dark = 0
            for (v in gray) if (v <= threshold) dark++
            val foregroundDark = dark * 2 <= gray.size
            val binary = BooleanArray(w * h) { i ->
                if (foregroundDark) gray[i] <= threshold else gray[i] > threshold
            }
            val labels = labelComponents(binary, w, h)
            val minArea = (w * h * 0.0005).toInt().coerceAtLeast(12)
            val maxArea = (w * h * 0.4).toInt()
            val boxes = ArrayList<RectF>()
            for ((_, rect) in labels) {
                val area = rect.area
                if (area < minArea || area > maxArea) continue
                val bw = rect.right - rect.left
                val bh = rect.bottom - rect.top
                if (bw <= 0 || bh <= 0) continue
                // Reject long thin streaks (edges, wires, shadows).
                if (max(bw, bh) / min(bw, bh).toFloat() > 5f) continue
                boxes.add(
                    RectF(
                        rect.left / w.toFloat(),
                        rect.top / h.toFloat(),
                        rect.right / w.toFloat(),
                        rect.bottom / h.toFloat()
                    )
                )
            }
            CountResult(boxes.size, boxes)
        }.getOrDefault(CountResult(0, emptyList()))
    }

    private data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val area: Int get() = (right - left) * (bottom - top)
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

    /** Otsu's method: threshold that maximises between-class variance. */
    private fun otsu(gray: IntArray): Int {
        val hist = IntArray(256)
        for (v in gray) hist[v]++
        val total = gray.size
        var sum = 0L
        for (i in 0..255) sum += i.toLong() * hist[i]
        var sumB = 0L
        var wB = 0
        var maxVariance = -1.0
        var threshold = 127
        for (i in 0..255) {
            wB += hist[i]
            if (wB == 0) continue
            val wF = total - wB
            if (wF == 0) break
            sumB += i.toLong() * hist[i]
            val mB = sumB.toDouble() / wB
            val mF = (sum - sumB).toDouble() / wF
            val variance = wB.toDouble() * wF * (mB - mF) * (mB - mF)
            if (variance > maxVariance) {
                maxVariance = variance
                threshold = i
            }
        }
        return threshold
    }

    /**
     * Two-pass connected-components labelling (4-connectivity) with a
     * union-find. Returns label → bounding box.
     */
    private fun labelComponents(binary: BooleanArray, w: Int, h: Int): Map<Int, Box> {
        val labels = IntArray(w * h)
        // One entry per possible label (worst case: every pixel its own).
        val parent = IntArray(w * h + 2) { it }
        fun find(x: Int): Int {
            var root = x
            while (parent[root] != root) root = parent[root]
            var cur = x
            while (parent[cur] != root) {
                val next = parent[cur]
                parent[cur] = root
                cur = next
            }
            return root
        }
        fun union(a: Int, b: Int) {
            val ra = find(a)
            val rb = find(b)
            if (ra != rb) parent[max(ra, rb)] = min(ra, rb)
        }
        var nextLabel = 1
        for (y in 0 until h) {
            for (x in 0 until w) {
                val i = y * w + x
                if (!binary[i]) continue
                val left = if (x > 0) labels[i - 1] else 0
                val up = if (y > 0) labels[i - w] else 0
                when {
                    left == 0 && up == 0 -> {
                        labels[i] = nextLabel
                        nextLabel++
                    }
                    left != 0 && up == 0 -> labels[i] = left
                    left == 0 && up != 0 -> labels[i] = up
                    left == up -> labels[i] = left
                    else -> {
                        labels[i] = min(left, up)
                        union(left, up)
                    }
                }
            }
        }
        val boxes = HashMap<Int, Box>()
        for (y in 0 until h) {
            for (x in 0 until w) {
                val i = y * w + x
                val label = labels[i]
                if (label == 0) continue
                val root = find(label)
                val cur = boxes[root]
                boxes[root] = if (cur == null) {
                    Box(x, y, x + 1, y + 1)
                } else {
                    Box(
                        min(cur.left, x),
                        min(cur.top, y),
                        max(cur.right, x + 1),
                        max(cur.bottom, y + 1)
                    )
                }
            }
        }
        return boxes
    }
}
