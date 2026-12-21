package com.multipass.lockscreen.widget

import android.content.Context
import com.multipass.lockscreen.data.AppRule
import com.multipass.lockscreen.data.FocusProfile
import com.multipass.lockscreen.data.RuleStore
import com.multipass.lockscreen.usage.UsageRepo

data class WidgetAppStat(
    val label: String,
    val used: Int,
    val limit: Int,
)

data class WidgetStats(
    val hasUsage: Boolean,
    val totalLimit: Int,
    val totalUsed: Int,
    val topApps: List<WidgetAppStat>,
    val sessionActive: Boolean,
    val sessionEnd: Long,
    val sessionLabel: String,
    val sessionAppCount: Int,
    val callShield: Boolean,
) {
    val remaining: Int
        get() = (totalLimit - totalUsed).coerceAtLeast(0)

    val progress: Int
        get() = if (totalLimit <= 0) 0 else (totalUsed * 100 / totalLimit).coerceIn(0, 100)
}

object WidgetStatsLoader {

    fun load(context: Context): WidgetStats {
        val profile = FocusProfile(context)
        val rules = RuleStore(context).all()
        val usage = UsageRepo.minutesTodayAll(context)
        val used = rules.associate { it.pkg to profile.usedMinutes(it.pkg, usage[it.pkg] ?: 0) }
        return from(
            rules = rules,
            usedMinutes = used,
            now = System.currentTimeMillis(),
            sessionEnd = profile.sessionEnd(),
            sessionLabel = profile.sessionLabel(),
            sessionAppCount = profile.sessionApps().size,
            callShield = profile.callShieldEnabled,
            hasUsage = UsageRepo.hasAccess(context),
        )
    }

    fun from(
        rules: List<AppRule>,
        usedMinutes: Map<String, Int>,
        now: Long,
        sessionEnd: Long,
        sessionLabel: String,
        sessionAppCount: Int,
        callShield: Boolean,
        hasUsage: Boolean,
    ): WidgetStats {
        val limited = rules.filter { it.enabled && it.limitMin > 0 }
        val totalLimit = limited.sumOf { it.limitMin }
        val totalUsed = limited.sumOf { rule ->
            (usedMinutes[rule.pkg] ?: 0).coerceAtMost(rule.limitMin)
        }
        val topApps = limited
            .sortedWith(
                compareByDescending<AppRule> { (usedMinutes[it.pkg] ?: 0).coerceAtMost(it.limitMin) }
                    .thenBy { it.limitMin - (usedMinutes[it.pkg] ?: 0) },
            )
            .take(3)
            .map { rule ->
                WidgetAppStat(
                    label = rule.label,
                    used = (usedMinutes[rule.pkg] ?: 0).coerceAtMost(rule.limitMin),
                    limit = rule.limitMin,
                )
            }

        return WidgetStats(
            hasUsage = hasUsage,
            totalLimit = totalLimit,
            totalUsed = totalUsed,
            topApps = topApps,
            sessionActive = sessionAppCount > 0 && sessionEnd > now,
            sessionEnd = sessionEnd,
            sessionLabel = sessionLabel,
            sessionAppCount = sessionAppCount,
            callShield = callShield,
        )
    }
}