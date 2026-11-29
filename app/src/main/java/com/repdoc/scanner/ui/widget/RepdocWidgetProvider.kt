package com.repdoc.scanner.ui.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.repdoc.scanner.MainActivity
import com.repdoc.scanner.R

/**
 * Home-screen widget (phase 3, 4.4): classic AppWidgetProvider + RemoteViews
 * (no Glance — no new dependency, minSdk 26 is fine). One tap opens Scan,
 * Search or QR; the bottom slot opens the most recent document. The recent
 * slot is refreshed from the app whenever the document list changes — the
 * provider itself never touches the repository.
 */
class RepdocWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) {
            manager.updateAppWidget(id, buildViews(context, null, null))
        }
    }

    companion object {
        const val EXTRA_TARGET = "com.repdoc.scanner.widget.TARGET"
        const val EXTRA_DOC_ID = "com.repdoc.scanner.widget.DOC_ID"
        const val TARGET_SCAN = "scan"
        const val TARGET_SEARCH = "search"
        const val TARGET_QR = "qr"
        const val TARGET_DOC = "doc"

        private fun activityIntent(
            context: Context,
            target: String,
            docId: String? = null
        ): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_MAIN
                addCategory(Intent.CATEGORY_LAUNCHER)
                putExtra(EXTRA_TARGET, target)
                docId?.let { putExtra(EXTRA_DOC_ID, it) }
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            // Unique request code per target so the intents do not overwrite each other.
            val code = when (target) {
                TARGET_SCAN -> 1
                TARGET_SEARCH -> 2
                TARGET_QR -> 3
                TARGET_DOC -> 4
                else -> 0
            }
            return PendingIntent.getActivity(context, code, intent, flags)
        }

        fun buildViews(context: Context, recentName: String?, recentId: String?): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_layout)
            views.setOnClickPendingIntent(R.id.widget_scan, activityIntent(context, TARGET_SCAN))
            views.setOnClickPendingIntent(R.id.widget_search, activityIntent(context, TARGET_SEARCH))
            views.setOnClickPendingIntent(R.id.widget_qr, activityIntent(context, TARGET_QR))
            if (recentName != null && recentId != null) {
                views.setTextViewText(R.id.widget_recent, recentName)
                views.setOnClickPendingIntent(
                    R.id.widget_recent,
                    activityIntent(context, TARGET_DOC, recentId)
                )
            } else {
                views.setTextViewText(R.id.widget_recent, "সাম্প্রতিক ডকুমেন্ট")
                views.setOnClickPendingIntent(
                    R.id.widget_recent,
                    activityIntent(context, TARGET_SEARCH)
                )
            }
            return views
        }

        /** Called from the app when the document list changes: refreshes the recent slot. */
        fun updateRecent(context: Context, recentName: String?, recentId: String?) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(
                ComponentName(context, RepdocWidgetProvider::class.java)
            )
            for (id in ids) {
                manager.updateAppWidget(id, buildViews(context, recentName, recentId))
            }
        }
    }
}
