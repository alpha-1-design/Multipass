package com.multipass.lockscreen.util

import kotlin.math.min

/**
 * Exponential backoff after failed unlock attempts:
 * 3 failures → 15 s, then 30 s, 60 s … capped at 5 minutes.
 */
class AttemptThrottle {
    private var consecutiveFailures = 0
    private var lockoutUntilMillis = 0L

    val isActive: Boolean get() = System.currentTimeMillis() < lockoutUntilMillis

    val remainingSeconds: Int
        get() = maxOf(0, ((lockoutUntilMillis - System.currentTimeMillis()) / 1000).toInt())

    fun onSuccess() {
        consecutiveFailures = 0
        lockoutUntilMillis = 0L
    }

    fun onFailure() {
        consecutiveFailures++
        if (consecutiveFailures >= FAILURES_BEFORE_LOCKOUT) {
            val steps = consecutiveFailures - FAILURES_BEFORE_LOCKOUT
            val seconds = min(BASE_SECONDS * (1 shl min(steps, 5)), MAX_SECONDS)
            lockoutUntilMillis = System.currentTimeMillis() + seconds * 1000L
        }
    }

    companion object {
        private const val FAILURES_BEFORE_LOCKOUT = 3
        private const val BASE_SECONDS = 15
        private const val MAX_SECONDS = 300
    }
}
