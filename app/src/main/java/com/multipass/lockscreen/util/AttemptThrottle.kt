package com.multipass.lockscreen.util

import android.content.Context
import android.content.SharedPreferences
import kotlin.math.min

/**
 * Exponential backoff after failed unlock attempts:
 * 3 failures → 15 s, then 30 s, 60 s … capped at 5 minutes.
 *
 * The counters are persisted to plain shared preferences (nothing secret
 * lives here), so closing the app or rebooting the phone cannot reset the
 * wait. Only a correct PIN clears it.
 */
class AttemptThrottle(context: Context? = null) {

    private val prefs: SharedPreferences? =
        context?.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    val isActive: Boolean
        get() = System.currentTimeMillis() < lockoutUntil

    val remainingSeconds: Int
        get() = maxOf(0, ((lockoutUntil - System.currentTimeMillis()) / 1000).toInt())

    fun onSuccess() {
        failures = 0
        lockoutUntil = 0L
    }

    fun onFailure() {
        val n = failures + 1
        failures = n
        if (n >= FAILURES_BEFORE_LOCKOUT) {
            val steps = min(n - FAILURES_BEFORE_LOCKOUT, 5)
            val seconds = min(BASE_SECONDS * (1 shl steps), MAX_SECONDS)
            lockoutUntil = System.currentTimeMillis() + seconds * 1000L
        }
    }

    private var failures: Int
        get() = prefs?.getInt(KEY_FAILURES, 0) ?: 0
        set(value) {
            prefs?.edit()?.putInt(KEY_FAILURES, value)?.apply()
        }

    private var lockoutUntil: Long
        get() = prefs?.getLong(KEY_UNTIL, 0L) ?: 0L
        set(value) {
            prefs?.edit()?.putLong(KEY_UNTIL, value)?.apply()
        }

    companion object {
        private const val NAME = "multipass_throttle"
        private const val KEY_FAILURES = "failures"
        private const val KEY_UNTIL = "lockout_until"
        private const val FAILURES_BEFORE_LOCKOUT = 3
        private const val BASE_SECONDS = 15
        private const val MAX_SECONDS = 300
    }
}
