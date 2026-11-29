package com.repdoc.scanner.util

import android.content.Context
import android.graphics.Bitmap
import java.io.File
import java.io.FileOutputStream

/**
 * Stores drawn signatures as PNG files under filesDir/signatures/.
 * The most recent signature is the default one used for signing PDFs.
 */
object SignatureStore {

    private fun dir(context: Context): File =
        File(context.filesDir, "signatures").apply { mkdirs() }

    /** Saves a signature bitmap; returns the file, or null on failure. */
    fun save(context: Context, bitmap: Bitmap): File? {
        return runCatching {
            val file = File(dir(context), "signature_${System.currentTimeMillis()}.png")
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            file
        }.getOrNull()
    }

    /** All saved signatures, newest first. */
    fun list(context: Context): List<File> =
        dir(context).listFiles()
            ?.filter { it.name.startsWith("signature_") && it.name.endsWith(".png") }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()

    /** The newest signature, or null when none is saved yet. */
    fun latest(context: Context): File? = list(context).firstOrNull()

    fun delete(file: File): Boolean = runCatching { file.delete() }.getOrDefault(false)
}
