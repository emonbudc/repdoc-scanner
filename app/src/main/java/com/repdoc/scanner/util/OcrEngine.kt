package com.repdoc.scanner.util

import android.content.Context
import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

enum class OcrLanguage(
    val code: String,
    val label: String,
    val shortLabel: String
) {
    BANGLA_ENGLISH("ben+eng", "Bangla + English", "BN+EN"),
    BANGLA("ben", "Bangla", "BN"),
    ENGLISH("eng", "English", "EN"),
    HINDI("hin", "Hindi", "HI"),
    HINDI_ENGLISH("hin+eng", "Hindi + English", "HI+EN"),
    ARABIC("ara", "Arabic", "AR"),
    URDU("urd", "Urdu", "UR"),
    NEPALI("nep", "Nepali", "NE")
}

object OcrEngine {

    private val lock = Any()
    private var tess: TessBaseAPI? = null
    private var tessLanguage: String? = null

    suspend fun recognize(
        context: Context,
        bitmap: Bitmap,
        language: OcrLanguage = OcrLanguage.BANGLA_ENGLISH,
        pageSegMode: Int = TessBaseAPI.PageSegMode.PSM_AUTO
    ): String = withContext(Dispatchers.IO) {
        val tesseractText = runCatching {
            recognizeTesseract(context, bitmap, language.code, pageSegMode)
        }.getOrDefault("")
        if (tesseractText.isNotBlank()) return@withContext tesseractText
        runCatching { recognizeMlKit(bitmap) }.getOrDefault("")
    }

    /**
     * Recognizes text on many pages one after another. Tesseract's singleton
     * engine is guarded by [lock], so pages must run sequentially, never in
     * parallel. Progress is reported as (done, total) on the calling thread.
     */
    suspend fun recognizeBatch(
        context: Context,
        bitmaps: List<Bitmap>,
        language: OcrLanguage = OcrLanguage.BANGLA_ENGLISH,
        pageSegMode: Int = TessBaseAPI.PageSegMode.PSM_AUTO,
        onProgress: ((done: Int, total: Int) -> Unit)? = null
    ): List<String> = withContext(Dispatchers.IO) {
        val results = ArrayList<String>(bitmaps.size)
        bitmaps.forEachIndexed { index, bitmap ->
            val text = runCatching { recognize(context, bitmap, language, pageSegMode) }.getOrDefault("")
            results.add(text)
            onProgress?.invoke(index + 1, bitmaps.size)
        }
        results
    }

    private fun recognizeTesseract(
        context: Context,
        bitmap: Bitmap,
        language: String,
        pageSegMode: Int = TessBaseAPI.PageSegMode.PSM_AUTO
    ): String {
        synchronized(lock) {
            val engine = tess ?: TessBaseAPI().also { tess = it }
            if (tessLanguage != language) {
                val dataPath = ensureTrainedData(context).absolutePath
                if (!engine.init(dataPath, language)) {
                    engine.recycle()
                    tess = null
                    tessLanguage = null
                    return ""
                }
                tessLanguage = language
            }
            engine.pageSegMode = pageSegMode
            engine.setImage(bitmap)
            return engine.utF8Text.orEmpty()
        }
    }

    private fun ensureTrainedData(context: Context): File {
        val root = File(context.filesDir, "tesseract")
        val tessdata = File(root, "tessdata").apply { mkdirs() }
        listOf(
            "ben.traineddata",
            "eng.traineddata",
            "hin.traineddata",
            "ara.traineddata",
            "urd.traineddata",
            "nep.traineddata"
        ).forEach { name ->
            val target = File(tessdata, name)
            if (!target.isFile || target.length() == 0L) {
                context.assets.open("tessdata/$name").use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                }
            }
        }
        return root
    }

    private suspend fun recognizeMlKit(bitmap: Bitmap): String {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try {
            suspendCancellableCoroutine { continuation ->
                recognizer.process(InputImage.fromBitmap(bitmap, 0))
                    .addOnSuccessListener { result ->
                        if (continuation.isActive) continuation.resume(result.text)
                    }
                    .addOnFailureListener { error ->
                        if (continuation.isActive) continuation.resumeWithException(error)
                    }
            }
        } finally {
            recognizer.close()
        }
    }
}
