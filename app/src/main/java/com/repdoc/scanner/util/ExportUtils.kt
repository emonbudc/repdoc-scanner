package com.repdoc.scanner.util

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ExportUtils {

    fun saveToDownloads(
        context: Context,
        file: File,
        displayName: String,
        mimeType: String
    ): Uri? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, displayName)
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
        return runCatching {
            val output = resolver.openOutputStream(uri)
                ?: error("Could not open output stream")
            output.use { stream ->
                file.inputStream().use { input -> input.copyTo(stream) }
            }
            val done = ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING, 0)
            }
            resolver.update(uri, done, null, null)
            uri
        }.getOrElse {
            runCatching { resolver.delete(uri, null, null) }
            null
        }
    }

    fun legacyDownloadsDir(): File =
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)

    /** Writes plain text to Downloads as a .txt file (UTF-8, Bangla-safe). */
    fun saveText(context: Context, text: String, displayName: String): Uri? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val temp = File(context.cacheDir, "export_${System.currentTimeMillis()}.txt")
        return try {
            temp.writeText(text, Charsets.UTF_8)
            saveToDownloads(context, temp, displayName, "text/plain")
        } catch (_: Throwable) {
            null
        } finally {
            temp.delete()
        }
    }

    // ---- JPG authenticity seals (SHA-256) ----

    /** SHA-256 hex of a file's bytes, or null on failure. */
    fun sha256(file: File): String? {
        return runCatching {
            val digest = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { input ->
                val buffer = ByteArray(8192)
                var read: Int
                while (input.read(buffer).also { read = it } != -1) {
                    digest.update(buffer, 0, read)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        }.getOrNull()
    }

    /** Seal file name for an image, e.g. "page_1.jpg" -> "page_1.jpg.auth.txt". */
    fun sealFileName(imageName: String): String = "$imageName.auth.txt"

    /**
     * Writes a `<image>.auth.txt` seal next to [imageFile] containing its
     * SHA-256 hash, file name and creation time. Anyone can later verify
     * the JPG was not modified by recomputing the hash (see
     * [verifyAuthSeal]). Returns the seal file, or null on failure.
     */
    fun saveAuthSeal(imageFile: File): File? {
        val hash = sha256(imageFile) ?: return null
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val seal = File(imageFile.parentFile, sealFileName(imageFile.name))
        return runCatching {
            seal.writeText(
                "Repdoc Scanner authenticity seal\n" +
                    "File: ${imageFile.name}\n" +
                    "SHA-256: $hash\n" +
                    "Created: $stamp\n",
                Charsets.UTF_8
            )
            seal
        }.getOrNull()
    }

    /**
     * Verifies a JPG against its seal file: true only when the seal's
     * recorded SHA-256 matches the image's current hash.
     */
    fun verifyAuthSeal(imageFile: File, sealFile: File): Boolean {
        if (!imageFile.isFile || !sealFile.isFile) return false
        val recorded = runCatching {
            sealFile.readLines(Charsets.UTF_8)
                .firstOrNull { it.startsWith("SHA-256:") }
                ?.removePrefix("SHA-256:")
                ?.trim()
        }.getOrNull() ?: return false
        if (recorded.isNullOrBlank()) return false
        return sha256(imageFile)?.equals(recorded, ignoreCase = true) == true
    }
}
