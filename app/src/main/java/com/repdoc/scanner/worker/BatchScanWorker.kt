package com.repdoc.scanner.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.repdoc.scanner.R
import com.repdoc.scanner.data.DocumentRepository
import com.repdoc.scanner.util.AutoCrop
import com.repdoc.scanner.util.DocumentFilter
import com.repdoc.scanner.util.ImageProcessor
import com.repdoc.scanner.util.NativeFilters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Background batch scan (phase 3, 4.5): takes gallery image URIs, crops
 * (AutoCrop), applies the Magic Color filter and appends the pages to a
 * document — even while the app is closed. Runs as a foreground service with
 * a progress notification, so the system does not kill it; WorkManager
 * retries it after a reboot. NativeFilters is re-initialized here because
 * the worker may run in a fresh process where AppViewModel never started.
 */
class BatchScanWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {

    companion object {
        const val TAG = "batch-scan"
        const val KEY_URIS = "uris"
        const val KEY_DOCUMENT_ID = "document_id"
        const val KEY_DONE = "done"
        const val KEY_TOTAL = "total"
        private const val CHANNEL_ID = "batch_scan"
        private const val NOTIFICATION_ID = 1001
    }

    override suspend fun doWork(): Result {
        val uris = inputData.getStringArray(KEY_URIS)
            ?.map { Uri.parse(it) }
            .orEmpty()
        if (uris.isEmpty()) return Result.success()
        val total = uris.size
        setForeground(createForegroundInfo(0, total))
        NativeFilters.initialize(applicationContext)
        val repository = DocumentRepository(applicationContext)
        repository.reload()
        var documentId = inputData.getString(KEY_DOCUMENT_ID)
        var done = 0
        return try {
            for (uri in uris) {
                if (isStopped) break
                withContext(Dispatchers.IO) {
                    val bitmap = ImageProcessor.decodeBitmap(applicationContext, uri, 2400)
                    if (bitmap != null) {
                        try {
                            val detected = runCatching {
                                AutoCrop.detect(applicationContext, bitmap)
                            }.getOrNull()
                            val cropped = if (detected != null) {
                                AutoCrop.crop(bitmap, detected.corners)
                            } else {
                                bitmap
                            }
                            val filtered = NativeFilters.apply(cropped, DocumentFilter.MAGIC_COLOR)
                            val id = documentId
                                ?: repository.createDocument().id.also { documentId = it }
                            repository.addPage(id, filtered, original = cropped)
                            if (filtered !== cropped) filtered.recycle()
                            if (cropped !== bitmap) cropped.recycle()
                        } finally {
                            bitmap.recycle()
                        }
                    }
                }
                done++
                setProgress(workDataOf(KEY_DONE to done, KEY_TOTAL to total))
                setForeground(createForegroundInfo(done, total))
            }
            Result.success(workDataOf(KEY_DONE to done, KEY_TOTAL to total))
        } catch (_: Throwable) {
            // Partial work is kept; retry only when nothing was processed.
            if (done > 0) {
                Result.success(workDataOf(KEY_DONE to done, KEY_TOTAL to total))
            } else {
                Result.retry()
            }
        }
    }

    private fun createForegroundInfo(done: Int, total: Int): ForegroundInfo {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE)
            as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Background scanning",
                NotificationManager.IMPORTANCE_LOW
            )
            manager.createNotificationChannel(channel)
        }
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_capture_add)
            .setContentTitle("Repdoc Scanner")
            .setContentText(
                if (done >= total) "Background scan finished ($total pages)"
                else "Processing in background — $done/$total"
            )
            .setProgress(total, done, false)
            .setOngoing(done < total)
            .build()
        return ForegroundInfo(NOTIFICATION_ID, notification)
    }
}
