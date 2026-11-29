package com.repdoc.scanner.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object PdfTools {

    fun displayName(context: Context, uri: Uri): String {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (index >= 0) cursor.getString(index)
                        else null
                    } else null
                }
        }.getOrNull() ?: "document.pdf"
    }

    fun pageCount(context: Context, uri: Uri): Int {
        return runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { descriptor ->
                PdfRenderer(descriptor).use { it.pageCount }
            } ?: 0
        }.getOrDefault(0)
    }

    fun saveImages(context: Context, bitmaps: List<Bitmap>, baseName: String): Int {
        val safe = baseName.replace(Regex("[^A-Za-z0-9._ -]"), "_").ifBlank { "PDF" }
        var saved = 0
        bitmaps.forEachIndexed { index, bitmap ->
            val temp = File(context.cacheDir, "pdf_image_${System.currentTimeMillis()}_${index + 1}.jpg")
            try {
                if (ImageProcessor.saveJpeg(bitmap, temp, 94)) {
                    val uri = ExportUtils.saveToDownloads(
                        context,
                        temp,
                        "${safe}_page_${index + 1}.jpg",
                        "image/jpeg"
                    )
                    if (uri != null) saved++
                }
            } finally {
                temp.delete()
            }
        }
        return saved
    }

    fun createPdf(bitmaps: List<Bitmap>, output: File): Boolean {
        if (bitmaps.isEmpty()) return false
        val pdf = PdfDocument()
        return try {
            bitmaps.forEachIndexed { index, bitmap ->
                val pageWidth = if (bitmap.width >= bitmap.height) 842 else 595
                val pageHeight = (pageWidth.toFloat() * bitmap.height / bitmap.width)
                    .roundToInt()
                    .coerceAtLeast(1)
                val info = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, index + 1).create()
                val page = pdf.startPage(info)
                page.canvas.drawBitmap(
                    bitmap,
                    null,
                    RectF(0f, 0f, pageWidth.toFloat(), pageHeight.toFloat()),
                    Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                )
                pdf.finishPage(page)
            }
            output.outputStream().use { pdf.writeTo(it) }
            true
        } catch (_: Throwable) {
            output.delete()
            false
        } finally {
            pdf.close()
        }
    }

    fun fileSize(context: Context, uri: Uri): Long {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val index = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (index >= 0) cursor.getLong(index) else -1L
                    } else -1L
                } ?: -1L
        }.getOrDefault(-1L)
    }

    /**
     * Shrinks a PDF by rendering each page (max 1600px) and JPEG-round-tripping
     * it at the chosen quality before writing it back out. Returns the output
     * file size in bytes, or 0 on failure. Pages become images (like merge) —
     * true vector/JBIG2 compression is out of scope for this phase.
     */
    fun compress(context: Context, uri: Uri, quality: Int, output: File): Long {
        return runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    val bitmaps = ArrayList<Bitmap>()
                    try {
                        for (index in 0 until min(renderer.pageCount, 300)) {
                            renderer.openPage(index).use { page ->
                                val longest = max(page.width, page.height).coerceAtLeast(1)
                                val scale = min(2.0f, 1600f / longest)
                                val width = (page.width * scale).roundToInt().coerceAtLeast(1)
                                val height = (page.height * scale).roundToInt().coerceAtLeast(1)
                                val bitmap = Bitmap.createBitmap(
                                    width,
                                    height,
                                    Bitmap.Config.ARGB_8888
                                )
                                Canvas(bitmap).drawColor(Color.WHITE)
                                page.render(
                                    bitmap,
                                    null,
                                    null,
                                    PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY
                                )
                                val temp = File(
                                    context.cacheDir,
                                    "compress_${System.currentTimeMillis()}_$index.jpg"
                                )
                                try {
                                    val decoded = if (ImageProcessor.saveJpeg(bitmap, temp, quality)) {
                                        ImageProcessor.decodeFile(temp.absolutePath)
                                    } else null
                                    if (decoded != null && decoded !== bitmap) {
                                        bitmaps.add(decoded)
                                        bitmap.recycle()
                                    } else {
                                        bitmaps.add(bitmap)
                                    }
                                } finally {
                                    temp.delete()
                                }
                            }
                        }
                        if (bitmaps.isEmpty()) 0L
                        else if (createPdf(bitmaps, output)) output.length() else 0L
                    } finally {
                        bitmaps.forEach { it.recycle() }
                    }
                }
            } ?: 0L
        }.getOrDefault(0L)
    }

    /**
     * Draws [text] on every page (bottom-right, semi-transparent) and writes
     * the result out. Returns true on success. Pages become images (same as
     * compress/merge) — the watermark is baked into the rendered pages.
     */
    fun addWatermarkToPdf(context: Context, uri: Uri, text: String, output: File): Boolean {
        if (text.isBlank()) return false
        return runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    val bitmaps = ArrayList<Bitmap>()
                    try {
                        for (index in 0 until min(renderer.pageCount, 300)) {
                            renderer.openPage(index).use { page ->
                                val longest = max(page.width, page.height).coerceAtLeast(1)
                                val scale = min(2.0f, 1600f / longest)
                                val width = (page.width * scale).roundToInt().coerceAtLeast(1)
                                val height = (page.height * scale).roundToInt().coerceAtLeast(1)
                                val bitmap = Bitmap.createBitmap(
                                    width,
                                    height,
                                    Bitmap.Config.ARGB_8888
                                )
                                Canvas(bitmap).drawColor(Color.WHITE)
                                page.render(
                                    bitmap,
                                    null,
                                    null,
                                    PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY
                                )
                                val marked = ImageProcessor.addWatermark(bitmap, text)
                                bitmap.recycle()
                                bitmaps.add(marked)
                            }
                        }
                        bitmaps.isNotEmpty() && createPdf(bitmaps, output)
                    } finally {
                        bitmaps.forEach { it.recycle() }
                    }
                }
            } ?: false
        }.getOrDefault(false)
    }

    fun split(context: Context, uri: Uri, pageIndices: List<Int>, output: File): Int {
        if (pageIndices.isEmpty()) return 0
        return runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    val bitmaps = ArrayList<Bitmap>()
                    try {
                        for (index in pageIndices.sorted()) {
                            if (index !in 0 until renderer.pageCount) continue
                            renderer.openPage(index).use { page ->
                                val longest = max(page.width, page.height).coerceAtLeast(1)
                                val scale = min(2.0f, 2200f / longest)
                                val width = (page.width * scale).roundToInt().coerceAtLeast(1)
                                val height = (page.height * scale).roundToInt().coerceAtLeast(1)
                                val bitmap = Bitmap.createBitmap(
                                    width,
                                    height,
                                    Bitmap.Config.ARGB_8888
                                )
                                Canvas(bitmap).drawColor(Color.WHITE)
                                page.render(
                                    bitmap,
                                    null,
                                    null,
                                    PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY
                                )
                                bitmaps.add(bitmap)
                            }
                        }
                        if (bitmaps.isEmpty()) 0
                        else if (createPdf(bitmaps, output)) bitmaps.size else 0
                    } finally {
                        bitmaps.forEach { it.recycle() }
                    }
                }
            } ?: 0
        }.getOrDefault(0)
    }

    fun merge(context: Context, uris: List<Uri>, output: File, maxPages: Int = 300): Int {
        if (uris.isEmpty()) return 0
        val pdf = PdfDocument()
        var pageIndex = 0
        return try {
            for (uri in uris) {
                if (pageIndex >= maxPages) break
                runCatching {
                    context.contentResolver.openFileDescriptor(uri, "r")?.use { descriptor ->
                        PdfRenderer(descriptor).use { renderer ->
                            for (index in 0 until renderer.pageCount) {
                                if (pageIndex >= maxPages) break
                                renderer.openPage(index).use { page ->
                                    val longest = max(page.width, page.height).coerceAtLeast(1)
                                    val scale = min(2.0f, 2200f / longest)
                                    val width = (page.width * scale).roundToInt().coerceAtLeast(1)
                                    val height = (page.height * scale).roundToInt().coerceAtLeast(1)
                                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                                    try {
                                        Canvas(bitmap).drawColor(Color.WHITE)
                                        page.render(
                                            bitmap,
                                            null,
                                            null,
                                            PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY
                                        )
                                        val pageWidth = if (width >= height) 842 else 595
                                        val pageHeight = (pageWidth.toFloat() * height / width)
                                            .roundToInt()
                                            .coerceAtLeast(1)
                                        val info = PdfDocument.PageInfo.Builder(
                                            pageWidth,
                                            pageHeight,
                                            pageIndex + 1
                                        ).create()
                                        val outPage = pdf.startPage(info)
                                        outPage.canvas.drawBitmap(
                                            bitmap,
                                            null,
                                            RectF(0f, 0f, pageWidth.toFloat(), pageHeight.toFloat()),
                                            Paint(
                                                Paint.ANTI_ALIAS_FLAG or
                                                    Paint.FILTER_BITMAP_FLAG
                                            )
                                        )
                                        pdf.finishPage(outPage)
                                        pageIndex++
                                    } finally {
                                        bitmap.recycle()
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (pageIndex == 0) {
                output.delete()
                0
            } else {
                output.outputStream().use { pdf.writeTo(it) }
                pageIndex
            }
        } catch (_: Throwable) {
            output.delete()
            0
        } finally {
            pdf.close()
        }
    }
}
