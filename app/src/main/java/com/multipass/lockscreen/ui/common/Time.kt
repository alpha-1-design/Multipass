package com.multipass.lockscreen.ui.common

/** "3d 2h", "1h 24m", "12m" — countdowns at minute scale and up. */
fun fmtRemaining(millis: Long): String {
    val totalMin = millis / 60_000L
    if (totalMin <= 0) return "moments"
    val d = totalMin / (24 * 60)
    val h = (totalMin % (24 * 60)) / 60
    val m = totalMin % 60
    return when {
        d > 0 -> "${d}d ${h}h"
        h > 0 -> "${h}h ${m}m"
        else -> "${m}m"
    }
}
