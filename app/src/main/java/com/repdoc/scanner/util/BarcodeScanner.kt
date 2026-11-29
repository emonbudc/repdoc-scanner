package com.repdoc.scanner.util

import android.graphics.Bitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer

/**
 * Offline QR / barcode decoding with ZXing (no Play Services needed).
 * Works on any [Bitmap]; callers should pass a downscaled frame (≤1000px)
 * and throttle calls — decoding every camera frame is wasteful.
 */
object BarcodeScanner {

    data class Result(val text: String, val format: String)

    private val hints = mapOf(
        DecodeHintType.POSSIBLE_FORMATS to listOf(
            BarcodeFormat.QR_CODE,
            BarcodeFormat.DATA_MATRIX,
            BarcodeFormat.AZTEC,
            BarcodeFormat.PDF_417,
            BarcodeFormat.EAN_13,
            BarcodeFormat.EAN_8,
            BarcodeFormat.UPC_A,
            BarcodeFormat.UPC_E,
            BarcodeFormat.CODE_128,
            BarcodeFormat.CODE_39,
            BarcodeFormat.CODE_93,
            BarcodeFormat.ITF,
            BarcodeFormat.CODABAR
        ),
        DecodeHintType.TRY_HARDER to true
    )

    /** Returns the decoded code, or null when no code is in the frame. */
    fun decode(bitmap: Bitmap): Result? {
        val width = bitmap.width
        val height = bitmap.height
        if (width < 32 || height < 32) return null
        return runCatching {
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
            val source = RGBLuminanceSource(width, height, pixels)
            val binary = BinaryBitmap(HybridBinarizer(source))
            val decoded = MultiFormatReader().apply { setHints(hints) }.decode(binary)
            val text = decoded.text?.trim().orEmpty()
            if (text.isBlank()) null else Result(text, decoded.barcodeFormat.name)
        }.getOrNull()
    }

    fun isUrl(text: String): Boolean {
        val t = text.trim()
        return t.startsWith("http://", ignoreCase = true) ||
            t.startsWith("https://", ignoreCase = true) ||
            t.startsWith("www.", ignoreCase = true)
    }

    fun isPhone(text: String): Boolean {
        val t = text.trim()
        if (t.startsWith("tel:", ignoreCase = true)) return true
        val digits = t.filter { it.isDigit() || it == '+' }
        return digits.length in 7..15 && digits.count { it.isDigit() } >= 7 &&
            t.all { it.isDigit() || it in "+-() " }
    }
}
