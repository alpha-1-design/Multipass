package com.multipass.lockscreen.usage

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process
import java.util.Calendar

/**
 * Reads phone usage through Usage Access.
 *
 * Android has no "app opened" callback. We poll the usage event log and read
 * the last app that came to the front. There is a delay of about one second.
 */
object UsageRepo {

    fun hasAccess(context: Context): Boolean = try {
        val ops = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ops.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName
                )
            } else {
                @Suppress("DEPRECATION")
                ops.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName
                )
            }
        mode == AppOpsManager.MODE_ALLOWED
    } catch (_: Exception) {
        false
    }

    /** Package in front right now, or null when we cannot tell. */
    fun foregroundPackage(context: Context): String? {
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return null
        val end = System.currentTimeMillis()
        val events = try {
            usm.queryEvents(end - LOOK_BACK_MS, end)
        } catch (_: Exception) {
            return null
        }
        var last: String? = null
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val resumed =
                event.eventType == UsageEvents.Event.ACTIVITY_RESUMED ||
                    event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
            if (resumed) {
                last = event.packageName ?: last
            } else if (event.eventType == UsageEvents.Event.ACTIVITY_PAUSED &&
                event.packageName == last
            ) {
                // The last app paused and nothing newer resumed: user is on the launcher.
                last = null
            }
        }
        return last
    }

    /** Foreground time in minutes for one app since the start of today. */
    fun minutesToday(context: Context, pkg: String): Int {
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return 0
        val start = startOfToday()
        val now = System.currentTimeMillis()
        return try {
            val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, now)
            val total = stats?.filter { it.packageName == pkg }
                ?.sumOf { it.totalTimeInForeground } ?: 0L
            (total / 60_000L).toInt()
        } catch (_: Exception) {
            0
        }
    }

    /** Minutes used today for every app that has use time. */
    fun minutesTodayAll(context: Context): Map<String, Int> {
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return emptyMap()
        val start = startOfToday()
        val now = System.currentTimeMillis()
        return try {
            val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, now)
                ?: return emptyMap()
            stats.groupBy { it.packageName }
                .mapValues { (_, list) -> (list.sumOf { it.totalTimeInForeground } / 60_000L).toInt() }
                .filterValues { it > 0 }
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun startOfToday(): Long {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    private const val LOOK_BACK_MS = 15_000L
}
