package com.multipass.lockscreen.policy

import com.multipass.lockscreen.data.AppRule
import com.multipass.lockscreen.data.Tier
import java.util.Calendar

enum class BlockKind { SESSION, LIMIT, WINDOW, QUIET, LOCKDOWN }

/**
 * The answer for one app at one moment.
 *
 * nextOpenAt = when the app opens again, or null when that is a session end
 * (shown as a clock time) or unknown.
 */
data class Decision(
    val blocked: Boolean = false,
    val kind: BlockKind? = null,
    val title: String = "",
    val detail: String = "",
    val nextOpenAt: Long? = null,
    val usedMin: Int = 0,
    val limitMin: Int = 0,
    val remainingMin: Int = 0,
)

/** What the user may do with the block screen. */
data class PassState(
    val canUsePassword: Boolean,
    val canUseEmergency: Boolean,
    val sessionWithNoExit: Boolean,
)

object PolicyEngine {

    /**
     * Decide what to do with [rule] right now.
     *
     * Order matters:
     * 1. an active focus session wins over everything,
     * 2. an active pass (password) opens the app,
     * 3. quiet hours block,
     * 4. work hours open a work app,
     * 5. daily allowance window,
     * 6. daily allowance.
     */
    fun evaluate(
        rule: AppRule,
        usedMin: Int,
        nowMillis: Long = System.currentTimeMillis(),
        sessionApps: Set<String> = emptySet(),
        sessionEnd: Long = 0L,
        passUntil: Long = 0L,
    ): Decision {
        if (!rule.enabled) return Decision()
        val minute = minuteOfDay(nowMillis)

        if (rule.pkg in sessionApps && nowMillis < sessionEnd) {
            return Decision(
                blocked = true,
                kind = BlockKind.SESSION,
                title = "Focus session",
                detail = "This app stays closed until ${clock(sessionEnd)}.",
                usedMin = usedMin,
                limitMin = rule.limitMin,
                nextOpenAt = sessionEnd,
                remainingMin = 0,
            )
        }

        if (passUntil > nowMillis) return Decision(usedMin = usedMin, limitMin = rule.limitMin)

        if (rule.insideQuiet(minute)) {
            return Decision(
                blocked = true,
                kind = BlockKind.QUIET,
                title = "Quiet hours",
                detail = "You closed this app from ${clockMin(rule.quietStartMin)} to ${clockMin(rule.quietEndMin)}.",
                nextOpenAt = regularOpenAt(rule, nowMillis),
                usedMin = usedMin,
                limitMin = rule.limitMin,
            )
        }

        if (rule.insideWork(minute) && rule.tier == Tier.MESSAGING) {
            return Decision(usedMin = usedMin, limitMin = rule.limitMin)
        }

        if (rule.limitMin > 0 || rule.hasWindow) {
            if (!rule.insideWindow(minute)) {
                return Decision(
                    blocked = true,
                    kind = BlockKind.WINDOW,
                    title = "Not your time yet",
                    detail = "Your ${rule.limitMin.coerceAtLeast(1)} minutes open at ${clockMin(rule.windowStartMin)}.",
                    nextOpenAt = nextWindowStart(rule, nowMillis),
                    usedMin = usedMin,
                    limitMin = rule.limitMin,
                )
            }
        }

        if (rule.limitMin > 0 && usedMin >= rule.limitMin) {
            return Decision(
                blocked = true,
                kind = BlockKind.LIMIT,
                title = "Time is up",
                detail = "You used all ${rule.limitMin} minutes today.",
                // With no window set, the day limit resets at midnight. The
                // old code returned null here, so the block screen could only
                // say "Back tomorrow" with no countdown at all.
                nextOpenAt = nextWindowStart(rule, nowMillis) ?: startOfTomorrow(nowMillis),
                usedMin = usedMin,
                limitMin = rule.limitMin,
                remainingMin = 0,
            )
        }

        return Decision(
            usedMin = usedMin,
            limitMin = rule.limitMin,
            remainingMin = if (rule.limitMin > 0) (rule.limitMin - usedMin).coerceAtLeast(0) else 0,
        )
    }

    /**
     * Which escape routes to show. The plan:
     * - a focus session on a brutal app has no exit,
     * - every other block accepts the password once a day per app,
     * - essential apps never get a block screen at all.
     */
    fun passState(rule: AppRule, decision: Decision, emergencyUsedToday: Boolean): PassState {
        val brutalSession = decision.kind == BlockKind.SESSION && rule.tier == Tier.BRUTAL
        return PassState(
            canUsePassword = rule.tier != Tier.ESSENTIAL,
            canUseEmergency = !brutalSession && !emergencyUsedToday && rule.tier != Tier.ESSENTIAL,
            sessionWithNoExit = brutalSession,
        )
    }

    fun minuteOfDay(millis: Long): Int {
        val cal = Calendar.getInstance()
        cal.timeInMillis = millis
        return cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
    }

    /** Next moment the app opens again, or null when the window is not set. */
    fun nextWindowStart(rule: AppRule, nowMillis: Long = System.currentTimeMillis()): Long? {
        if (!rule.hasWindow) return null
        val target = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, rule.windowStartMin / 60)
            set(Calendar.MINUTE, rule.windowStartMin % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (target.timeInMillis <= nowMillis) target.add(Calendar.DAY_OF_YEAR, 1)
        return target.timeInMillis
    }

    private fun regularOpenAt(rule: AppRule, nowMillis: Long): Long? =
        nextWindowStart(rule, nowMillis) ?: startOfTomorrow(nowMillis)

    fun startOfTomorrow(nowMillis: Long): Long {
        val cal = Calendar.getInstance()
        cal.timeInMillis = nowMillis
        cal.add(Calendar.DAY_OF_YEAR, 1)
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    fun clock(millis: Long): String {
        val cal = Calendar.getInstance()
        cal.timeInMillis = millis
        return String.format("%02d:%02d", cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE))
    }

    fun clockMin(minuteOfDay: Int): String {
        if (minuteOfDay < 0) return "all day"
        return String.format("%02d:%02d", (minuteOfDay / 60) % 24, minuteOfDay % 60)
    }
}
