package com.repdoc.scanner.util

import android.content.Context
import android.graphics.Bitmap
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import java.io.File

/**
 * Wireless printing through the Android Print Framework (system print
 * service — Wi-Fi printers, or "Save as PDF" when no printer exists).
 * No third-party SDK, no extra permissions.
 */
object PrintHelper {

    /** Prints a PDF file as-is. */
    fun printPdf(context: Context, file: File, jobName: String) {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
            ?: return
        printManager.print(jobName, PdfFileAdapter(file), null)
    }

    /** Renders bitmaps into a temporary PDF and prints it. */
    fun printImages(context: Context, bitmaps: List<Bitmap>, jobName: String): Boolean {
        if (bitmaps.isEmpty()) return false
        val temp = File(context.cacheDir, "print_${System.currentTimeMillis()}.pdf")
        return try {
            if (!PdfTools.createPdf(bitmaps, temp)) return false
            printPdf(context, temp, jobName)
            true
        } catch (_: Throwable) {
            temp.delete()
            false
        }
    }

    private class PdfFileAdapter(private val file: File) : PrintDocumentAdapter() {
        override fun onLayout(
            oldAttributes: PrintAttributes?,
            newAttributes: PrintAttributes?,
            cancellationSignal: CancellationSignal?,
            callback: LayoutResultCallback?,
            extras: android.os.Bundle?
        ) {
            if (cancellationSignal?.isCanceled == true) {
                callback?.onLayoutCancelled()
                return
            }
            val info = PrintDocumentInfo.Builder(file.name)
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                .build()
            callback?.onLayoutFinished(info, newAttributes != oldAttributes)
        }

        override fun onWrite(
            pages: Array<out PageRange>?,
            destination: ParcelFileDescriptor?,
            cancellationSignal: CancellationSignal?,
            callback: WriteResultCallback?
        ) {
            if (destination == null) {
                callback?.onWriteFailed("No output")
                return
            }
            runCatching {
                file.inputStream().use { input ->
                    ParcelFileDescriptor.AutoCloseOutputStream(destination).use { output ->
                        input.copyTo(output)
                    }
                }
                callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            }.onFailure {
                callback?.onWriteFailed(it.message)
            }
        }
    }
}
