package com.wannlabs.emma.search

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.wannlabs.emma.R

/**
 * Home Screen Search Bar Widget ("Olvie Search Bar") — drop-in replacement for the Google Search bar.
 * Provides 1-tap text search, Voice Search, Visual/Camera Search, and Emma AI mode.
 */
class EmmaSearchWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            val views = RemoteViews(context.packageName, R.layout.widget_emma_search)

            val searchPi = PendingIntent.getActivity(
                context,
                601,
                Intent(context, EmmaSearchActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val voicePi = PendingIntent.getActivity(
                context,
                602,
                Intent(context, EmmaSearchActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    putExtra(EmmaSearchActivity.EXTRA_VOICE_SEARCH, true)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val lensPi = PendingIntent.getActivity(
                context,
                603,
                Intent(context, EmmaSearchActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    putExtra(EmmaSearchActivity.EXTRA_VISUAL_SEARCH, true)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val aiPi = PendingIntent.getActivity(
                context,
                604,
                Intent(context, EmmaSearchActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    putExtra(EmmaSearchActivity.EXTRA_FORCE_AI_MODE, true)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            views.setOnClickPendingIntent(R.id.search_widget_root, searchPi)
            views.setOnClickPendingIntent(R.id.search_widget_logo, searchPi)
            views.setOnClickPendingIntent(R.id.search_widget_query, searchPi)
            views.setOnClickPendingIntent(R.id.search_widget_mic, voicePi)
            views.setOnClickPendingIntent(R.id.search_widget_lens, lensPi)
            views.setOnClickPendingIntent(R.id.search_widget_ai, aiPi)

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
