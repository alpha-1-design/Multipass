package com.multipass.lockscreen

import com.multipass.lockscreen.data.AppRule
import com.multipass.lockscreen.data.Tier
import com.multipass.lockscreen.data.inPeriod
import com.multipass.lockscreen.policy.BlockKind
import com.multipass.lockscreen.policy.PolicyEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/**
 * The decision engine is the whole product: it decides when an app is covered
 * and which escape routes exist. These tests need no device and no Android
 * runtime; they must stay green before any APK is built.
 */
class PolicyEngineTest {

    private fun at(hour: Int, minute: Int = 0): Long {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, hour)
        cal.set(Calendar.MINUTE, minute)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    private fun rule(
        tier: Tier = Tier.HEAVY,
        limitMin: Int = 0,
        weekLimitMin: Int = 0,
        days: Int = AppRule.ALL_DAYS,
        windowStartMin: Int = -1,
        windowEndMin: Int = -1,
        workMode: Boolean = false,
        quietStartMin: Int = -1,
        quietEndMin: Int = -1,
    ) = AppRule(
        pkg = "com.example.app",
        label = "Example",
        tier = tier,
        limitMin = limitMin,
        weekLimitMin = weekLimitMin,
        days = days,
        windowStartMin = windowStartMin,
        windowEndMin = windowEndMin,
        workMode = workMode,
        quietStartMin = quietStartMin,
        quietEndMin = quietEndMin,
    )

    private fun todayBit(): Int = 1 shl AppRule.dayIndex(System.currentTimeMillis())

    private fun anotherDayBit(): Int = if (todayBit() == AppRule.MON) AppRule.TUE else AppRule.MON

    @Test
    fun daily_limit_blocks_and_points_to_tomorrow() {
        val now = at(14)
        val decision = PolicyEngine.evaluate(rule(limitMin = 5), usedMin = 5, nowMillis = now)

        assertTrue(decision.blocked)
        assertEquals(BlockKind.LIMIT, decision.kind)
        assertEquals(PolicyEngine.startOfTomorrow(now), decision.nextOpenAt)
    }

    @Test
    fun active_password_pass_opens_an_app_even_over_its_limit() {
        val now = at(14)
        val decision = PolicyEngine.evaluate(
            rule = rule(limitMin = 5),
            usedMin = 30,
            nowMillis = now,
            passUntil = now + 60_000L,
        )

        assertFalse(decision.blocked)
    }

    @Test
    fun quiet_hours_beat_the_daily_window() {
        val now = at(23)
        val decision = PolicyEngine.evaluate(
            rule = rule(
                limitMin = 15,
                windowStartMin = 8 * 60,
                windowEndMin = 22 * 60,
                quietStartMin = 22 * 60,
                quietEndMin = 6 * 60,
            ),
            usedMin = 1,
            nowMillis = now,
        )

        assertTrue(decision.blocked)
        assertEquals(BlockKind.QUIET, decision.kind)
    }

    @Test
    fun work_mode_leaves_a_messaging_app_open_during_work_hours() {
        val now = at(10)
        val decision = PolicyEngine.evaluate(
            rule = rule(tier = Tier.MESSAGING, workMode = true, limitMin = 20),
            usedMin = 50,
            nowMillis = now,
        )

        assertFalse(decision.blocked)
    }

    @Test
    fun outside_the_allowance_window_blocks() {
        val now = at(13)
        val decision = PolicyEngine.evaluate(
            rule = rule(limitMin = 15, windowStartMin = 9 * 60, windowEndMin = 12 * 60),
            usedMin = 1,
            nowMillis = now,
        )

        assertTrue(decision.blocked)
        assertEquals(BlockKind.WINDOW, decision.kind)
    }

    @Test
    fun focus_session_on_a_brutal_app_has_no_emergency_exit() {
        val now = at(14)
        val brutal = rule(tier = Tier.BRUTAL)
        val decision = PolicyEngine.evaluate(
            rule = brutal,
            usedMin = 1,
            nowMillis = now,
            sessionApps = setOf(brutal.pkg),
            sessionEnd = now + 3_600_000L,
        )
        val pass = PolicyEngine.passState(brutal, decision, emergencyUsedToday = false)

        assertEquals(BlockKind.SESSION, decision.kind)
        assertTrue(pass.sessionWithNoExit)
        assertFalse(pass.canUseEmergency)
        assertTrue(pass.canUsePassword)
    }

    @Test
    fun time_periods_can_wrap_midnight() {
        assertTrue(inPeriod(30, 22 * 60, 6 * 60))
        assertTrue(inPeriod(22 * 60, 22 * 60, 6 * 60))
        assertFalse(inPeriod(12 * 60, 22 * 60, 6 * 60))
        assertFalse(inPeriod(600, 600, 600))
        assertTrue(inPeriod(9 * 60, 9 * 60, 17 * 60))
    }

    @Test
    fun next_window_start_rolls_to_the_next_day() {
        val now = at(13)
        val next = PolicyEngine.nextWindowStart(
            rule(windowStartMin = 9 * 60, windowEndMin = 12 * 60),
            nowMillis = now,
        )

        val tomorrowNine = Calendar.getInstance().apply {
            timeInMillis = now
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 9)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        assertEquals(tomorrowNine, next)
        assertTrue(next!! > now)
    }

    @Test
    fun unscheduled_weekday_blocks() {
        val now = System.currentTimeMillis()
        val decision = PolicyEngine.evaluate(
            rule = rule(days = anotherDayBit()),
            usedMin = 0,
            nowMillis = now,
        )

        assertTrue(decision.blocked)
        assertEquals(BlockKind.SCHEDULE, decision.kind)
        assertTrue(decision.nextOpenAt!! > now)
    }

    @Test
    fun scheduled_weekday_stays_open() {
        val decision = PolicyEngine.evaluate(
            rule = rule(days = todayBit()),
            usedMin = 0,
            nowMillis = System.currentTimeMillis(),
        )

        assertFalse(decision.blocked)
    }

    @Test
    fun weekly_budget_blocks_when_seven_day_usage_is_spent() {
        val decision = PolicyEngine.evaluate(
            rule = rule(weekLimitMin = 600),
            usedMin = 10,
            weekUsedMin = 600,
            nowMillis = System.currentTimeMillis(),
        )

        assertTrue(decision.blocked)
        assertEquals(BlockKind.WEEK, decision.kind)
        assertEquals(600, decision.limitMin)
    }
}
