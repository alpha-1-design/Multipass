package com.multipass.lockscreen.widget

import android.appwidget.AppWidgetProvider
import android.content.Context

/**
 * Home-screen widget: today's remaining limit, the active focus countdown,
 * and the top limited apps. Updates itself every 15 minutes through WorkManager
 * and immediately when the app first builds the widget.
 */
class MultipassWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: android.appwidget.AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        WidgetScheduler.ensure(context)
        WidgetUpdater.updateAll(context)
    }
}