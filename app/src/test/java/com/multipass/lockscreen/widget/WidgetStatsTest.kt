package com.multipass.lockscreen.widget

import com.multipass.lockscreen.data.AppRule
import com.multipass.lockscreen.data.Tier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetStatsTest {

    private val rules = listOf(
        AppRule(pkg = "com.youtube", label = "YouTube", tier = Tier.BRUTAL, limitMin = 15),
        AppRule(pkg = "com.instagram", label = "Instagram", tier = Tier.BRUTAL, limitMin = 10),
        AppRule(pkg = "com.phone", label = "Phone", tier = Tier.ESSENTIAL, limitMin = 0),
    )

    @Test
    fun totalsAreCappedAtEachLimit() {
        val stats = WidgetStatsLoader.from(
            rules = rules,
            usedMinutes = mapOf("com.youtube" to 12, "com.instagram" to 30),
            now = 0L,
            sessionEnd = 0L,
            sessionLabel = "",
            sessionAppCount = 0,
            callShield = false,
            hasUsage = true,
        )

        assertEquals(25, stats.totalLimit)
        assertEquals(22, stats.totalUsed)
        assertEquals(3, stats.remaining)
        assertEquals(88, stats.progress)
        assertEquals(2, stats.topApps.size)
        assertEquals("YouTube", stats.topApps[0].label)
        assertEquals(12, stats.topApps[0].used)
        assertEquals("Instagram", stats.topApps[1].label)
        assertEquals(10, stats.topApps[1].used)
    }

    @Test
    fun activeSessionIsReported() {
        val stats = WidgetStatsLoader.from(
            rules = rules,
            usedMinutes = emptyMap(),
            now = 1_000L,
            sessionEnd = 61_000L,
            sessionLabel = "Deep focus",
            sessionAppCount = 2,
            callShield = true,
            hasUsage = true,
        )

        assertTrue(stats.sessionActive)
        assertTrue(stats.callShield)
        assertEquals(25, stats.remaining)
    }

    @Test
    fun emptyRulesProduceNoLimit() {
        val stats = WidgetStatsLoader.from(
            rules = emptyList(),
            usedMinutes = emptyMap(),
            now = 0L,
            sessionEnd = 0L,
            sessionLabel = "",
            sessionAppCount = 0,
            callShield = false,
            hasUsage = false,
        )

        assertEquals(0, stats.totalLimit)
        assertEquals(0, stats.remaining)
        assertTrue(stats.topApps.isEmpty())
        assertFalse(stats.sessionActive)
        assertFalse(stats.hasUsage)
    }
}