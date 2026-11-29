package com.repdoc.scanner.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import com.repdoc.scanner.data.Document
import java.io.File

object PdfExporter {

    private const val PORTRAIT_WIDTH = 595
    private const val LANDSCAPE_WIDTH = 842

    fun export(context: Context, document: Document): File? {
        if (document.pages.isEmpty()) return null
        val dir = File(context.filesDir, "exports").apply { mkdirs() }
        val safeName = document.name.replace(Regex("[^A-Za-z0-9._ -]"), "_").ifBlank { "Document" }
        val output = File(dir, "${safeName}_${System.currentTimeMillis()}.pdf")
        val pdf = PdfDocument()
        try {
            document.pages.forEachIndexed { index, page ->
                var bitmap = decodePage(page.imagePath) ?: return@forEachIndexed
                try {
                    if (!page.annotationsJson.isNullOrBlank()) {
                        val flat = Annotations.flatten(bitmap, page.annotationsJson)
                        if (flat !== bitmap) {
                            bitmap.recycle()
                            bitmap = flat
                        }
                    }
                    val pageWidth = if (bitmap.width >= bitmap.height) LANDSCAPE_WIDTH else PORTRAIT_WIDTH
                    val pageHeight = (pageWidth.toFloat() * bitmap.height / bitmap.width)
                        .toInt()
                        .coerceAtLeast(1)
                    val info = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, index + 1).create()
                    val pdfPage = pdf.startPage(info)
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                    pdfPage.canvas.drawBitmap(
                        bitmap,
                        null,
                        RectF(0f, 0f, pageWidth.toFloat(), pageHeight.toFloat()),
                        paint
                    )
                    pdf.finishPage(pdfPage)
                } finally {
                    bitmap.recycle()
                }
            }
            output.outputStream().use { pdf.writeTo(it) }
            return output
        } catch (_: Throwable) {
            output.delete()
            return null
        } finally {
            pdf.close()
        }
    }

    private fun decodePage(path: String): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, 2200)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(path, options)
    }

    private fun sampleSize(width: Int, height: Int, maxDimension: Int): Int {
        var sample = 1
        while (width / sample > maxDimension || height / sample > maxDimension) {
            sample *= 2
        }
        return sample
    }
}
