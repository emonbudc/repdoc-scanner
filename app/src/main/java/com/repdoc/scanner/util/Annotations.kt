package com.repdoc.scanner.util

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import org.json.JSONArray
import org.json.JSONObject

/**
 * Doodle / annotation data for one page. Coordinates are normalised
 * (0..1) fractions of the page image, so annotations survive any zoom
 * or resize. Serialised to a small JSON string stored on the page.
 *
 * {"strokes":[[[x,y],[x,y]]],"texts":[{"x":0.5,"y":0.5,"text":"note"}]}
 */
object Annotations {

    data class TextNote(val x: Float, val y: Float, val text: String)

    data class Data(
        val strokes: List<List<Pair<Float, Float>>> = emptyList(),
        val texts: List<TextNote> = emptyList()
    ) {
        val isEmpty: Boolean get() = strokes.isEmpty() && texts.isEmpty()
    }

    fun toJson(data: Data): String? {
        if (data.isEmpty) return null
        val json = JSONObject()
        val strokesJson = JSONArray()
        for (stroke in data.strokes) {
            val points = JSONArray()
            for ((x, y) in stroke) {
                points.put(JSONArray().put(x.toDouble()).put(y.toDouble()))
            }
            strokesJson.put(points)
        }
        json.put("strokes", strokesJson)
        val textsJson = JSONArray()
        for (note in data.texts) {
            textsJson.put(
                JSONObject()
                    .put("x", note.x.toDouble())
                    .put("y", note.y.toDouble())
                    .put("text", note.text)
            )
        }
        json.put("texts", textsJson)
        return json.toString()
    }

    fun fromJson(json: String?): Data {
        if (json.isNullOrBlank()) return Data()
        return runCatching {
            val obj = JSONObject(json)
            val strokes = ArrayList<List<Pair<Float, Float>>>()
            val strokesJson = obj.optJSONArray("strokes") ?: JSONArray()
            for (i in 0 until strokesJson.length()) {
                val pointsJson = strokesJson.optJSONArray(i) ?: continue
                val points = ArrayList<Pair<Float, Float>>()
                for (j in 0 until pointsJson.length()) {
                    val point = pointsJson.optJSONArray(j) ?: continue
                    if (point.length() >= 2) {
                        points.add(point.optDouble(0).toFloat() to point.optDouble(1).toFloat())
                    }
                }
                if (points.size >= 2) strokes.add(points)
            }
            val texts = ArrayList<TextNote>()
            val textsJson = obj.optJSONArray("texts") ?: JSONArray()
            for (i in 0 until textsJson.length()) {
                val note = textsJson.optJSONObject(i) ?: continue
                val text = note.optString("text")
                if (text.isNotBlank()) {
                    texts.add(
                        TextNote(
                            note.optDouble("x").toFloat(),
                            note.optDouble("y").toFloat(),
                            text
                        )
                    )
                }
            }
            Data(strokes, texts)
        }.getOrDefault(Data())
    }

    /**
     * Draws annotations onto a mutable copy of [bitmap] (red pen, teal
     * text) and returns it. Used when exporting a page to PDF / JPG so
     * the doodles travel with the file.
     */
    fun flatten(bitmap: Bitmap, json: String?): Bitmap {
        val data = fromJson(json)
        if (data.isEmpty) return bitmap
        val out = bitmap.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.RED
            style = Paint.Style.STROKE
            strokeWidth = (bitmap.width * 0.006f).coerceAtLeast(3f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        for (stroke in data.strokes) {
            val path = Path()
            path.moveTo(stroke[0].first * bitmap.width, stroke[0].second * bitmap.height)
            for ((x, y) in stroke.drop(1)) {
                path.lineTo(x * bitmap.width, y * bitmap.height)
            }
            canvas.drawPath(path, pen)
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#00796B")
            textSize = (bitmap.width * 0.035f).coerceAtLeast(24f)
        }
        for (note in data.texts) {
            canvas.drawText(
                note.text,
                note.x * bitmap.width,
                note.y * bitmap.height,
                textPaint
            )
        }
        return out
    }
}
