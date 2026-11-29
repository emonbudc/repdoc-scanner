package com.repdoc.scanner.util

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Small QR scan history, kept as a JSON array in SharedPreferences. */
object QrHistory {

    data class Entry(val text: String, val format: String, val time: Long)

    private const val PREFS = "qr_history"
    private const val KEY = "entries"
    private const val MAX_ENTRIES = 50

    fun load(context: Context): List<Entry> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val json = array.getJSONObject(i)
                    add(
                        Entry(
                            text = json.optString("text"),
                            format = json.optString("format", "QR_CODE"),
                            time = json.optLong("time", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun save(context: Context, result: BarcodeScanner.Result) {
        val current = load(context).toMutableList()
        // Same code scanned again moves to the top instead of duplicating.
        current.removeAll { it.text == result.text }
        current.add(0, Entry(result.text, result.format, System.currentTimeMillis()))
        val trimmed = current.take(MAX_ENTRIES)
        val array = JSONArray()
        trimmed.forEach { entry ->
            array.put(
                JSONObject()
                    .put("text", entry.text)
                    .put("format", entry.format)
                    .put("time", entry.time)
            )
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, array.toString())
            .apply()
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY)
            .apply()
    }
}
