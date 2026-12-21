package com.multipass.lockscreen.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.View
import android.widget.RemoteViews
import com.multipass.lockscreen.MainActivity
import com.multipass.lockscreen.R
import com.multipass.lockscreen.ui.common.fmtMin
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object WidgetUpdater {

    fun updateAll(context: Context) {
        val manager = context.getSystemService(AppWidgetManager::class.java) ?: return
        val widgets = ComponentName(context, MultipassWidgetProvider::class.java)
        val ids = manager.getAppWidgetIds(widgets)
        if (ids.isEmpty()) return
        val stats = WidgetStatsLoader.load(context)
        ids.forEach { id -> context.updateWidget(id, manager, stats) }
    }

    private fun Context.updateWidget(id: Int, manager: AppWidgetManager, stats: WidgetStats) {
        val views = RemoteViews(packageName, R.layout.multipass_widget)

        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        views.setOnClickPendingIntent(R.id.openButton, open)

        if (!stats.hasUsage) {
            views.setViewVisibility(R.id.contentRoot, View.GONE)
            views.setViewVisibility(R.id.usageCard, View.VISIBLE)
            val settings = PendingIntent.getActivity(
                this,
                1,
                Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.usageButton, settings)
        } else {
            views.setViewVisibility(R.id.contentRoot, View.VISIBLE)
            views.setViewVisibility(R.id.usageCard, View.GONE)

            views.setTextViewText(
                R.id.remaining,
                if (stats.totalLimit > 0) "${fmtMin(stats.remaining)} left" else "No limits yet",
            )
            views.setTextViewText(
                R.id.limitText,
                if (stats.totalLimit > 0) {
                    "of ${fmtMin(stats.totalLimit)} used today"
                } else {
                    "Add limits in Multipass"
                },
            )
            views.setInt(R.id.progress, "setProgress", stats.progress)

            if (stats.sessionActive) {
                val clock = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(stats.sessionEnd))
                views.setTextViewText(
                    R.id.sessionText,
                    "Focus · ${stats.sessionLabel} · ${stats.sessionAppCount} apps · ends $clock",
                )
                views.setViewVisibility(R.id.sessionText, View.VISIBLE)
            } else if (stats.callShield) {
                views.setTextViewText(R.id.sessionText, "Call shield on")
                views.setViewVisibility(R.id.sessionText, View.VISIBLE)
            } else {
                views.setViewVisibility(R.id.sessionText, View.GONE)
            }

            val apps = if (stats.topApps.isEmpty()) {
                "No limited apps yet"
            } else {
                stats.topApps.joinToString("\n") { "${it.label} · ${it.used}/${it.limit} min" }
            }
            views.setTextViewText(R.id.appsText, apps)
        }

        manager.updateAppWidget(id, views)
    }
}