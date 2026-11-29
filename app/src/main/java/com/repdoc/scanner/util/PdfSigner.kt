package com.repdoc.scanner.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.io.File

/**
 * Stamps a signature image onto a PDF using PDFBox-Android.
 * The signature is drawn at the bottom-right of the chosen page
 * (last page by default), 35% of the page width, with a 36pt margin.
 * The source PDF is never modified — the result is written to [out].
 */
object PdfSigner {

    fun stampSignature(
        source: File,
        signature: File,
        out: File,
        pageIndex: Int = -1
    ): Boolean {
        return runCatching {
            PDDocument.load(source).use { doc ->
                val pages = doc.numberOfPages
                if (pages == 0) return@runCatching false
                val index = if (pageIndex in 0 until pages) pageIndex else pages - 1
                val page = doc.getPage(index)
                val sigBitmap: Bitmap = BitmapFactory.decodeFile(signature.absolutePath)
                    ?: return@runCatching false
                val image = PDImageXObject.createFromByteArray(
                    doc,
                    sigBitmap.toPngBytes(),
                    "signature"
                )
                val box = page.mediaBox
                val width = box.width * 0.35f
                val height = width * sigBitmap.height / sigBitmap.width.toFloat()
                val x = box.width - width - 36f
                val y = 36f
                PDPageContentStream(
                    doc,
                    page,
                    PDPageContentStream.AppendMode.APPEND,
                    true,
                    true
                ).use { stream ->
                    stream.drawImage(image, x, y, width, height)
                }
                doc.save(out)
            }
            true
        }.getOrDefault(false)
    }

    private fun Bitmap.toPngBytes(): ByteArray {
        val stream = java.io.ByteArrayOutputStream()
        compress(Bitmap.CompressFormat.PNG, 100, stream)
        return stream.toByteArray()
    }
}
