package com.repdoc.scanner.util

import android.content.Context
import com.repdoc.scanner.data.Document
import java.io.File

object ImageExporter {

    /**
     * Exports every page as a JPG. When [seal] is true, a
     * `<page>.jpg.auth.txt` SHA-256 seal is written next to each JPG.
     */
    fun export(context: Context, document: Document, seal: Boolean = false): List<File> {
        if (document.pages.isEmpty()) return emptyList()
        val safeName = document.name.replace(Regex("[^A-Za-z0-9._ -]"), "_").ifBlank { "Document" }
        val dir = File(
            context.filesDir,
            "exports/${safeName}_images_${System.currentTimeMillis()}"
        ).apply { mkdirs() }
        val files = ArrayList<File>()
        document.pages.forEachIndexed { index, page ->
            val source = File(page.imagePath)
            if (!source.isFile) return@forEachIndexed
            val output = File(dir, "page_${index + 1}.jpg")
            val done = if (!page.annotationsJson.isNullOrBlank()) {
                // Flatten doodles into the exported JPG.
                val bitmap = ImageProcessor.decodeFile(page.imagePath, 2400)
                if (bitmap != null) {
                    val flat = Annotations.flatten(bitmap, page.annotationsJson)
                    val ok = ImageProcessor.saveJpeg(flat, output, 94)
                    if (flat !== bitmap) bitmap.recycle()
                    flat.recycle()
                    ok
                } else false
            } else {
                runCatching { source.copyTo(output, overwrite = true) }.isSuccess
            }
            if (done) {
                if (seal) ExportUtils.saveAuthSeal(output)
                files.add(output)
            }
        }
        return files
    }
}
