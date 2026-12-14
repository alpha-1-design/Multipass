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

    /**
     * Package in front right now, or null when we know the user is on the
     * launcher.
     *
     * [lastKnown] matters: while the user stays in one app, its resume event
     * ages out of the look-back window and a fresh query can be empty. Without
     * the cached value the guard would think nothing is in front and drop the
     * block screen after a few seconds of normal use.
     *
     * The end of the query is pushed into the future on purpose. If the
     * device clock was ever set ahead, Android keeps filing usage events into
     * a future-dated daily bucket; a query ending at [System.currentTimeMillis]
     * never searches that bucket and silently returns nothing. Events stamped
     * in the future are discarded below.
     */
    fun foregroundPackage(context: Context, lastKnown: String? = null): String? {
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return lastKnown
        val now = System.currentTimeMillis()
        val events = try {
            usm.queryEvents(now - LOOK_BACK_MS, now + CLOCK_SLACK_MS)
        } catch (_: Exception) {
            return lastKnown
        }
        var last = lastKnown
        var sawForegroundChange = false
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.timeStamp > now + EVENT_TOLERANCE_MS) continue
            val resumed =
                event.eventType == UsageEvents.Event.ACTIVITY_RESUMED ||
                    event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
            if (resumed) {
                last = event.packageName ?: last
                sawForegroundChange = true
            } else if (event.eventType == UsageEvents.Event.ACTIVITY_PAUSED &&
                event.packageName == last
            ) {
                // The last app paused and nothing newer resumed: launcher.
                last = null
                sawForegroundChange = true
            }
        }
        if (sawForegroundChange) return last
        if (last != null) return last
        return mostRecentlyUsed(usm, now)
    }

    /** Fallback when there are no foreground events at all. */
    private fun mostRecentlyUsed(usm: UsageStatsManager, now: Long): String? = try {
        usm.queryUsageStats(
            UsageStatsManager.INTERVAL_DAILY,
            now - LOOK_BACK_MS,
            now + CLOCK_SLACK_MS,
        )
            ?.filter { it.lastTimeUsed in 1L..(now + EVENT_TOLERANCE_MS) }
            ?.maxByOrNull { it.lastTimeUsed }
            ?.packageName
    } catch (_: Exception) {
        null
    }

    /** Foreground time in minutes for one app since the start of today. */
    fun minutesToday(context: Context, pkg: String): Int {
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return 0
        val start = startOfToday()
        val now = System.currentTimeMillis()
        return try {
            val stats = usm.queryUsageStats(
                UsageStatsManager.INTERVAL_DAILY, start, now + CLOCK_SLACK_MS
            )
            val total = stats?.filter { it.packageName == pkg }
                ?.sumOf { it.totalTimeInForeground } ?: 0L
            (total / 60_000L).toInt()
        } catch (_: Exception) {
            0
        }
    }

    /** Foreground time in minutes for one app over a rolling seven-day window. */
    fun minutesInLastDays(context: Context, pkg: String, days: Int = 7): Int {
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return 0
        val start = startOfToday() - (days - 1).coerceAtLeast(0) * 86_400_000L
        val now = System.currentTimeMillis()
        return try {
            val stats = usm.queryUsageStats(
                UsageStatsManager.INTERVAL_DAILY, start, now + CLOCK_SLACK_MS
            )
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
            val stats = usm.queryUsageStats(
                UsageStatsManager.INTERVAL_DAILY, start, now + CLOCK_SLACK_MS
            ) ?: return emptyMap()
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
    /** A device whose clock was once ahead files events in a future bucket. */
    private const val CLOCK_SLACK_MS = 7 * 24 * 60 * 60 * 1000L
    /** Ignore event timestamps beyond a small clock-skew allowance. */
    private const val EVENT_TOLERANCE_MS = 5_000L
}
