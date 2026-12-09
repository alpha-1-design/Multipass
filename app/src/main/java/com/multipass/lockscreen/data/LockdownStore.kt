package com.multipass.lockscreen.data

import android.content.Context
import android.content.SharedPreferences

/**
 * Global "lock me out of the whole phone" state.
 *
 * A lockdown covers every app on the phone for a fixed time — not just the
 * ones with rules. It is started deliberately from Settings and survives
 * reboots (the end time is stored, not a countdown in memory). The only way
 * out early is MultiPass itself: open the app and hold the end button, so
 * quitting is possible but never accidental.
 */
class LockdownStore(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("multipass_lockdown", Context.MODE_PRIVATE)

    /** When the lockdown ends, 0 when none is running. */
    var untilMillis: Long
        get() = prefs.getLong(KEY_UNTIL, 0L)
        private set(v) = prefs.edit().putLong(KEY_UNTIL, v).apply()

    /** Optional note the user wrote when starting it, shown on the overlay. */
    var reason: String
        get() = prefs.getString(KEY_REASON, "") ?: ""
        private set(v) = prefs.edit().putString(KEY_REASON, v).apply()

    val active: Boolean
        get() = untilMillis > System.currentTimeMillis()

    fun remainingMillis(now: Long = System.currentTimeMillis()): Long =
        (untilMillis - now).coerceAtLeast(0L)

    /** Starts (or extends) a lockdown by [minutes]. */
    fun start(minutes: Int, reasonText: String, now: Long = System.currentTimeMillis()) {
        val newUntil = if (active) maxOf(untilMillis, now + minutes * 60_000L)
                       else now + minutes * 60_000L
        untilMillis = newUntil
        if (reasonText.isNotBlank()) reason = reasonText
    }

    fun end() {
        untilMillis = 0L
        reason = ""
    }

    companion object {
        private const val KEY_UNTIL = "until"
        private const val KEY_REASON = "reason"
    }
}
