package com.multipass.lockscreen

import com.multipass.lockscreen.data.AppRule
import com.multipass.lockscreen.data.Tier
import com.multipass.lockscreen.data.inPeriod
import com.multipass.lockscreen.data.periodLength
import com.multipass.lockscreen.ui.common.fmtRemaining
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class TimeAndRulesTest {

    private val originalZone = TimeZone.getDefault()

    @Before
    fun setUp() = TimeZone.setDefault(TimeZone.getTimeZone("UTC"))

    @After
    fun tearDown() = TimeZone.setDefault(originalZone)

    @Test
    fun remainingFormatsMinutesHoursAndDays() {
        assertEquals("moments", fmtRemaining(-1))
        assertEquals("moments", fmtRemaining(0))
        assertEquals("1m", fmtRemaining(61_000))
        assertEquals("1h 0m", fmtRemaining(3_600_000))
        assertEquals("1d 0h", fmtRemaining(86_400_000))
        assertEquals("1d 1h", fmtRemaining(90_000_000))
    }

    @Test
    fun periodHandlesNormalAndWrappingWindows() {
        assertTrue(inPeriod(12 * 60, 9 * 60, 17 * 60))
        assertFalse(inPeriod(8 * 60, 9 * 60, 17 * 60))
        assertFalse(inPeriod(17 * 60, 9 * 60, 17 * 60))
        assertTrue(inPeriod(23 * 60, 22 * 60, 6 * 60))
        assertTrue(inPeriod(3 * 60, 22 * 60, 6 * 60))
        assertFalse(inPeriod(6 * 60, 22 * 60, 6 * 60))
        assertFalse(inPeriod(12 * 60, 12 * 60, 12 * 60))
    }

    @Test
    fun periodLengthCountsForwardAcrossMidnight() {
        assertEquals(480, periodLength(9 * 60, 17 * 60))
        assertEquals(480, periodLength(22 * 60, 6 * 60))
        assertEquals(0, periodLength(5 * 60, 5 * 60))
    }

    @Test
    fun ruleEvaluatesDaysWindowsQuietAndWorkMode() {
        val monday = Calendar.getInstance().apply {
            clear()
            set(2026, Calendar.JANUARY, 5, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val rule = AppRule(
            pkg = "com.tiktok",
            label = "TikTok",
            tier = Tier.BRUTAL,
            days = AppRule.MON,
            limitMin = 5,
            windowStartMin = 9 * 60,
            windowEndMin = 17 * 60,
            quietStartMin = 22 * 60,
            quietEndMin = 6 * 60,
            workMode = true,
            workStartMin = 9 * 60,
            workEndMin = 17 * 60,
        )

        assertTrue(rule.allowsDay(monday))
        assertFalse(rule.allowsDay(monday + 86_400_000L))
        assertTrue(rule.insideWindow(12 * 60))
        assertFalse(rule.insideWindow(8 * 60))
        assertTrue(rule.insideQuiet(23 * 60))
        assertFalse(rule.insideQuiet(12 * 60))
        assertTrue(rule.insideWork(12 * 60))
        assertFalse(rule.insideWork(20 * 60))
    }

    @Test
    fun ruleWithoutQuietOrWorkNeverMatchesThose() {
        val rule = AppRule(pkg = "x", label = "x", tier = Tier.OTHER, days = AppRule.ALL_DAYS)
        assertTrue(rule.insideWindow(0))
        assertFalse(rule.insideQuiet(0))
        assertFalse(rule.insideWork(0))
        assertTrue(rule.allowsDay(0L))
    }
}