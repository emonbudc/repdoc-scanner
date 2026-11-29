package com.repdoc.scanner.util

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Target (and source) languages for on-device OCR translation. Note: ML Kit
 *  Translate has no Nepali model, so Nepali is not offered here. */
enum class TranslateTarget(val code: String, val label: String) {
    ENGLISH(TranslateLanguage.ENGLISH, "English"),
    BANGLA(TranslateLanguage.BENGALI, "Bangla"),
    HINDI(TranslateLanguage.HINDI, "Hindi"),
    ARABIC(TranslateLanguage.ARABIC, "Arabic"),
    URDU(TranslateLanguage.URDU, "Urdu")
}

/**
 * ML Kit Translate wrapper (phase 3, 4.3). Models download on demand — the
 * APK does not grow, but the first translation needs internet + Google Play
 * Services. When Play Services is missing the calls fail with a friendly
 * message and the app keeps running; translation is simply unavailable.
 * Translations are never saved — shown, copied or shared only.
 */
object TranslateEngine {

    private var translator: Translator? = null
    private var translatorKey: String? = null

    /**
     * Translates [text] from [sourceCode] to [targetCode]. [onStatus] gets
     * short Bengali status lines for the UI ("মডেল ডাউনলোড হচ্ছে…" etc.).
     * Returns Result.success(translated text) or Result.failure with a
     * user-readable message.
     */
    suspend fun translate(
        text: String,
        sourceCode: String,
        targetCode: String,
        onStatus: ((String) -> Unit)? = null
    ): Result<String> {
        if (text.isBlank()) return Result.failure(IllegalArgumentException("খালি লেখা"))
        if (sourceCode == targetCode) return Result.success(text)
        return runCatching {
            val key = "$sourceCode->$targetCode"
            val client = if (translatorKey == key) {
                translator ?: createTranslator(sourceCode, targetCode).also {
                    translator = it
                    translatorKey = key
                }
            } else {
                translator?.close()
                createTranslator(sourceCode, targetCode).also {
                    translator = it
                    translatorKey = key
                }
            }
            val model = TranslateRemoteModel.Builder(targetCode).build()
            val downloaded = suspendCancellableCoroutine { continuation ->
                RemoteModelManager.getInstance()
                    .getDownloadedModels(TranslateRemoteModel::class.java)
                    .addOnSuccessListener { models ->
                        if (continuation.isActive) {
                            continuation.resume(models.any { it.language == targetCode })
                        }
                    }
                    .addOnFailureListener {
                        if (continuation.isActive) continuation.resume(false)
                    }
            }
            if (!downloaded) {
                onStatus?.invoke("অনুবাদের মডেল ডাউনলোড হচ্ছে…")
                suspendCancellableCoroutine<Unit> { continuation ->
                    client.downloadModelIfNeeded(DownloadConditions.Builder().build())
                        .addOnSuccessListener {
                            if (continuation.isActive) continuation.resume(Unit)
                        }
                        .addOnFailureListener { error ->
                            if (continuation.isActive) {
                                continuation.resumeWithException(error)
                            }
                        }
                }
            }
            onStatus?.invoke("অনুবাদ করা হচ্ছে…")
            suspendCancellableCoroutine<String> { continuation ->
                client.translate(text)
                    .addOnSuccessListener { result ->
                        if (continuation.isActive) continuation.resume(result)
                    }
                    .addOnFailureListener { error ->
                        if (continuation.isActive) continuation.resumeWithException(error)
                    }
            }
        }.recoverCatching { error ->
            throw IllegalStateException(friendlyMessage(error), error)
        }
    }

    private fun createTranslator(sourceCode: String, targetCode: String): Translator {
        val options = TranslatorOptions.Builder()
            .setSourceLanguage(sourceCode)
            .setTargetLanguage(targetCode)
            .build()
        return Translation.getClient(options)
    }

    /** Turns ML Kit / Play Services failures into a short Bengali message. */
    private fun friendlyMessage(error: Throwable): String {
        val text = (error.message ?: "").lowercase()
        return when {
            text.contains("play services") || text.contains("unavailable") ||
                text.contains("not available") ->
                "এই ফোনে Google Play Services নেই — অনুবাদ চলবে না"
            text.contains("network") || text.contains("unable to resolve") ||
                text.contains("timeout") ->
                "ইন্টারনেট নেই — প্রথমবার মডেল ডাউনলোড করতে ইন্টারনেট লাগবে"
            text.contains("model") ->
                "অনুবাদের মডেল ডাউনলোড করা যায়নি — পরে আবার চেষ্টা করো"
            else -> "অনুবাদ করা যায়নি — পরে আবার চেষ্টা করো"
        }
    }
}
