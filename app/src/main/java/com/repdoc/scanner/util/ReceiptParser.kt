package com.repdoc.scanner.util

/**
 * Receipt parsing from OCR text: vendor, date, line items and total.
 * Handles Bengali digits (০-৯) and amounts written with ৳ / Tk / BDT.
 */
object ReceiptParser {

    data class Item(val name: String, val amount: Double)

    data class ReceiptData(
        val vendor: String?,
        val date: String?,
        val total: Double?,
        val currency: String?,
        val items: List<Item>
    )

    private val BENGALI_DIGITS = mapOf(
        '০' to '0', '১' to '1', '২' to '2', '৩' to '3', '৪' to '4',
        '৫' to '5', '৬' to '6', '৭' to '7', '৮' to '8', '৯' to '9'
    )

    /** Normalises Bengali digits to ASCII digits. */
    fun normaliseDigits(text: String): String =
        text.map { BENGALI_DIGITS[it] ?: it }.joinToString("")

    private val TOTAL_LABEL = Regex(
        "(?i)(মোট|সর্বমোট|total|grand total|amount payable|net amount|পরিমাণ|bill total)" +
            "\\s*[:\\-]?\\s*(?:৳|Tk|BDT|Rs\\.?)?\\s*([\\d,]+(?:\\.\\d{1,2})?)"
    )
    private val AMOUNT = Regex("(?:৳|Tk|BDT)?\\s*([\\d,]+(?:\\.\\d{1,2})?)")
    private val DATE = Regex(
        "(\\d{1,2}[/.-]\\d{1,2}[/.-]\\d{2,4}|\\d{4}[/.-]\\d{1,2}[/.-]\\d{1,2})"
    )
    private val ITEM_LINE = Regex("^(.*?)\\s+(?:৳|Tk|BDT)?\\s*([\\d,]+(?:\\.\\d{1,2})?)\\s*$")

    fun parse(rawText: String): ReceiptData? {
        val text = normaliseDigits(rawText)
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return null

        // Total: last labelled total wins; otherwise the largest amount.
        val labelled = TOTAL_LABEL.findAll(text).map { it.groupValues[2] }.toList()
        val total = labelled.lastOrNull()?.toDoubleOrNull()
            ?: AMOUNT.findAll(text).mapNotNull { it.groupValues[1].toDoubleOrNull() }
                .maxOrNull()
        if (total == null) return null

        val date = DATE.find(text)?.value
        val currency = when {
            text.contains("৳") -> "৳"
            text.contains("BDT", ignoreCase = true) -> "BDT"
            text.contains("Tk", ignoreCase = true) -> "Tk"
            else -> null
        }
        val vendor = lines.firstOrNull { line ->
            line.length in 3..60 &&
                !TOTAL_LABEL.containsMatchIn(line) &&
                !DATE.containsMatchIn(line) &&
                AMOUNT.find(line)?.value?.let { line.trim() == it } != true
        }
        val items = lines.mapNotNull { line ->
            val match = ITEM_LINE.find(line) ?: return@mapNotNull null
            val name = match.groupValues[1].trim()
            val amount = match.groupValues[2].replace(",", "").toDoubleOrNull()
                ?: return@mapNotNull null
            if (name.length < 2 || name.length > 60) return@mapNotNull null
            if (TOTAL_LABEL.containsMatchIn(line)) return@mapNotNull null
            Item(name, amount)
        }.take(20)

        return ReceiptData(vendor, date, total, currency, items)
    }
}
