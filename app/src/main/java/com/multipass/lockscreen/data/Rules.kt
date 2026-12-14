package com.multipass.lockscreen.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/**
 * One rule for one app.
 *
 * limitMin = 0 means no daily limit.
 * weekLimitMin = 0 means no rolling seven-day budget.
 * days is a weekday bitmask. ALL_DAYS means the rule repeats every day.
 * windowStartMin / windowEndMin = -1 means "all day". The window can wrap midnight.
 * quietStartMin / quietEndMin = -1 means no quiet hours.
 * workMode = allowed without limit inside workStartMin..workEndMin.
 */
data class AppRule(
    val pkg: String,
    val label: String,
    val tier: Tier,
    val enabled: Boolean = true,
    val limitMin: Int = 0,
    val weekLimitMin: Int = 0,
    val days: Int = ALL_DAYS,
    val windowStartMin: Int = -1,
    val windowEndMin: Int = -1,
    val workMode: Boolean = false,
    val workStartMin: Int = 9 * 60,
    val workEndMin: Int = 17 * 60,
    val quietStartMin: Int = -1,
    val quietEndMin: Int = -1,
    val reason: String = "",
    val createdAt: Long = 0L,
) {
    val hasWindow: Boolean get() = windowStartMin >= 0 && windowEndMin >= 0
    val hasQuiet: Boolean get() = quietStartMin >= 0 && quietEndMin >= 0

    /** True when this rule is active on the weekday of [nowMillis]. */
    fun allowsDay(nowMillis: Long): Boolean {
        if (days == 0) return false
        if (days == ALL_DAYS) return true
        return days and (1 shl dayIndex(nowMillis)) != 0
    }

    /** True when [minuteOfDay] falls inside the daily allowance window. */
    fun insideWindow(minuteOfDay: Int): Boolean =
        if (!hasWindow) true else inPeriod(minuteOfDay, windowStartMin, windowEndMin)

    /** True when [minuteOfDay] falls inside quiet (hard locked) hours. */
    fun insideQuiet(minuteOfDay: Int): Boolean =
        if (!hasQuiet) false else inPeriod(minuteOfDay, quietStartMin, quietEndMin)

    /** True inside the work window, when work mode is on. */
    fun insideWork(minuteOfDay: Int): Boolean =
        workMode && inPeriod(minuteOfDay, workStartMin, workEndMin)

    fun toJson(): JSONObject = JSONObject()
        .put("pkg", pkg).put("label", label).put("tier", tier.name)
        .put("enabled", enabled).put("limit", limitMin)
        .put("weekLimit", weekLimitMin).put("days", days)
        .put("ws", windowStartMin).put("we", windowEndMin)
        .put("work", workMode).put("workS", workStartMin).put("workE", workEndMin)
        .put("qs", quietStartMin).put("qe", quietEndMin)
        .put("reason", reason).put("created", createdAt)

    companion object {
        const val MON = 1
        const val TUE = 2
        const val WED = 4
        const val THU = 8
        const val FRI = 16
        const val SAT = 32
        const val SUN = 64
        const val ALL_DAYS = 0x7F

        fun dayIndex(nowMillis: Long): Int {
            val cal = Calendar.getInstance()
            cal.timeInMillis = nowMillis
            return when (cal.get(Calendar.DAY_OF_WEEK)) {
                Calendar.MONDAY -> 0
                Calendar.TUESDAY -> 1
                Calendar.WEDNESDAY -> 2
                Calendar.THURSDAY -> 3
                Calendar.FRIDAY -> 4
                Calendar.SATURDAY -> 5
                else -> 6
            }
        }

        fun fromJson(o: JSONObject): AppRule = AppRule(
            pkg = o.getString("pkg"),
            label = o.optString("label", o.getString("pkg")),
            tier = runCatching { Tier.valueOf(o.optString("tier", "OTHER")) }
                .getOrDefault(Tier.OTHER),
            enabled = o.optBoolean("enabled", true),
            limitMin = o.optInt("limit", 0),
            weekLimitMin = o.optInt("weekLimit", 0),
            days = o.optInt("days", ALL_DAYS),
            windowStartMin = o.optInt("ws", -1),
            windowEndMin = o.optInt("we", -1),
            workMode = o.optBoolean("work", false),
            workStartMin = o.optInt("workS", 9 * 60),
            workEndMin = o.optInt("workE", 17 * 60),
            quietStartMin = o.optInt("qs", -1),
            quietEndMin = o.optInt("qe", -1),
            reason = o.optString("reason", ""),
            createdAt = o.optLong("created", 0L),
        )
    }
}

/** True when [minute] is inside [start]..[end). Handles periods that cross midnight. */
fun inPeriod(minute: Int, start: Int, end: Int): Boolean {
    if (start == end) return false
    return if (start < end) minute in start until end
    else minute >= start || minute < end
}

/** Minutes between two times of day, going forward. */
fun periodLength(start: Int, end: Int): Int =
    if (start <= end) end - start else 24 * 60 - start + end

/** Rule storage. Plain SharedPreferences: no secrets live here. */
class RuleStore(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("multipass_rules", Context.MODE_PRIVATE)

    fun all(): List<AppRule> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                runCatching { AppRule.fromJson(arr.getJSONObject(i)) }.getOrNull()
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun get(pkg: String): AppRule? = all().firstOrNull { it.pkg == pkg }

    fun upsert(rule: AppRule) {
        val list = all().filterNot { it.pkg == rule.pkg } + rule
        persist(list)
    }

    fun remove(pkg: String) {
        persist(all().filterNot { it.pkg == pkg })
    }

    fun limitedCount(): Int = all().count { it.enabled && (it.limitMin > 0 || it.hasQuiet) }

    private fun persist(list: List<AppRule>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        prefs.edit().putString(KEY, arr.toString()).apply()
    }

    companion object {
        private const val KEY = "rules_v1"
    }
}
