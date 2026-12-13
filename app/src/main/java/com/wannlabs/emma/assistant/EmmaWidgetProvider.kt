package com.wannlabs.emma.assistant

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.wannlabs.emma.MainActivity
import com.wannlabs.emma.R

/**
 * Home Screen Widget ("Olvie AI Bar") with 1-tap text overlay, mic input, and Live Voice orb.
 */
class EmmaWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            val views = RemoteViews(context.packageName, R.layout.widget_emma_bar)

            val askIntent = Intent(context, AssistantOverlayActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val askPi = PendingIntent.getActivity(
                context,
                201,
                askIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val micIntent = Intent(context, AssistantOverlayActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(AssistantOverlayActivity.EXTRA_AUTO_LISTEN, true)
            }
            val micPi = PendingIntent.getActivity(
                context,
                202,
                micIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val liveIntent = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(MainActivity.EXTRA_OPEN_LIVE_VOICE, true)
            }
            val livePi = PendingIntent.getActivity(
                context,
                203,
                liveIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            views.setOnClickPendingIntent(R.id.widget_root, askPi)
            views.setOnClickPendingIntent(R.id.widget_prompt, askPi)
            views.setOnClickPendingIntent(R.id.widget_mic, micPi)
            views.setOnClickPendingIntent(R.id.widget_live, livePi)

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
