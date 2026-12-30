package com.recipesnap.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.widget.RemoteViews
import com.recipesnap.app.MainActivity
import com.recipesnap.app.R

/**
 * Home screen widget providing one-tap access to SnapRecipe's Scan Page camera scanner,
 * Photo picker, and Recipe Dock QR scanner. Adapts cleanly between compact (2x1) and
 * full bar (3x1 / 4x1) home-screen sizes.
 */
class RecipeScanWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        for (widgetId in appWidgetIds) {
            updateWidget(context, appWidgetManager, widgetId)
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        updateWidget(context, appWidgetManager, appWidgetId, newOptions)
    }

    companion object {
        const val EXTRA_WIDGET_ACTION = "com.recipesnap.app.EXTRA_WIDGET_ACTION"
        const val ACTION_SCAN_PAGE = "SCAN_PAGE"
        const val ACTION_PICK_PHOTO = "PICK_PHOTO"
        const val ACTION_QR_SCAN = "QR_SCAN"

        private const val REQUEST_SCAN_PAGE = 9001
        private const val REQUEST_PICK_PHOTO = 9002
        private const val REQUEST_QR_SCAN = 9003

        fun updateWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            options: Bundle? = null,
        ) {
            val views = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val compactViews = buildCompactViews(context)
                val fullViews = buildFullBarViews(context)
                RemoteViews(
                    mapOf(
                        SizeF(110f, 56f) to compactViews,
                        SizeF(220f, 56f) to fullViews,
                    )
                )
            } else {
                val opts = options ?: appWidgetManager.getAppWidgetOptions(appWidgetId)
                val minWidthDp = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 220)
                if (minWidthDp < 200) buildCompactViews(context) else buildFullBarViews(context)
            }
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }

        private fun buildCompactViews(context: Context): RemoteViews {
            return RemoteViews(context.packageName, R.layout.widget_scan_compact).apply {
                val scanIntent = buildLaunchPendingIntent(context, ACTION_SCAN_PAGE, REQUEST_SCAN_PAGE)
                setOnClickPendingIntent(R.id.widget_root, scanIntent)
                setOnClickPendingIntent(R.id.widget_btn_scan, scanIntent)
            }
        }

        private fun buildFullBarViews(context: Context): RemoteViews {
            return RemoteViews(context.packageName, R.layout.widget_scan_bar).apply {
                setOnClickPendingIntent(
                    R.id.widget_btn_scan,
                    buildLaunchPendingIntent(context, ACTION_SCAN_PAGE, REQUEST_SCAN_PAGE),
                )
                setOnClickPendingIntent(
                    R.id.widget_btn_photo,
                    buildLaunchPendingIntent(context, ACTION_PICK_PHOTO, REQUEST_PICK_PHOTO),
                )
                setOnClickPendingIntent(
                    R.id.widget_btn_qr,
                    buildLaunchPendingIntent(context, ACTION_QR_SCAN, REQUEST_QR_SCAN),
                )
            }
        }

        private fun buildLaunchPendingIntent(
            context: Context,
            widgetAction: String,
            requestCode: Int,
        ): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                action = "com.recipesnap.app.WIDGET_$widgetAction"
                putExtra(EXTRA_WIDGET_ACTION, widgetAction)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            return PendingIntent.getActivity(context, requestCode, intent, flags)
        }
    }
}
