package com.multipass.lockscreen.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class GoalPeriod { DAILY, WEEKLY }

/**
 * A positive target, deliberately separate from a limit. A limit says "stop";
 * a goal says "this is what a good day looks like".
 */
data class FocusGoal(
    val pkg: String,
    val targetMin: Int,
    val period: GoalPeriod = GoalPeriod.DAILY,
    val streak: Int = 0,
    val lastMetKey: String = "",
    val active: Boolean = true,
)

class GoalStore(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("multipass_goals", Context.MODE_PRIVATE)

    fun all(): List<FocusGoal> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                runCatching { fromJson(arr.getJSONObject(i)) }.getOrNull()
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun get(pkg: String): FocusGoal? = all().firstOrNull { it.pkg == pkg }

    fun upsert(goal: FocusGoal) {
        val list = all().filterNot { it.pkg == goal.pkg } + goal
        persist(list)
    }

    fun remove(pkg: String) {
        persist(all().filterNot { it.pkg == pkg })
    }

    /** Update streak when the target has been reached. Safe to call often. */
    fun sync(
        pkg: String,
        todayMin: Int,
        weekMin: Int,
        nowMillis: Long = System.currentTimeMillis(),
    ): FocusGoal? {
        val goal = get(pkg) ?: return null
        if (!goal.active || goal.targetMin <= 0) return goal

        val met = if (goal.period == GoalPeriod.DAILY) {
            todayMin >= goal.targetMin
        } else {
            weekMin >= goal.targetMin
        }
        if (!met) return goal

        val key = periodKey(goal.period, nowMillis)
        if (goal.lastMetKey == key) return goal

        val previous = periodKey(goal.period, previousPeriodMillis(goal.period, nowMillis))
        val nextStreak = if (goal.lastMetKey == previous) goal.streak + 1 else 1
        val updated = goal.copy(streak = nextStreak, lastMetKey = key)
        upsert(updated)
        return updated
    }

    fun progressText(goal: FocusGoal?, todayMin: Int, weekMin: Int): String {
        if (goal == null) return "No goal"
        val used = if (goal.period == GoalPeriod.DAILY) todayMin else weekMin
        val label = if (goal.period == GoalPeriod.DAILY) "today" else "this week"
        val base = "${used.coerceAtMost(goal.targetMin)}/${goal.targetMin} min $label"
        return if (goal.streak > 0) "$base · ${goal.streak} streak" else base
    }

    private fun persist(list: List<FocusGoal>) {
        val arr = JSONArray()
        list.forEach { arr.put(toJson(it)) }
        prefs.edit().putString(KEY, arr.toString()).apply()
    }

    private fun periodKey(period: GoalPeriod, millis: Long): String {
        val cal = Calendar.getInstance()
        cal.timeInMillis = millis
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        if (period == GoalPeriod.WEEKLY) {
            val offset = when (cal.get(Calendar.DAY_OF_WEEK)) {
                Calendar.SUNDAY -> -6
                else -> Calendar.MONDAY - cal.get(Calendar.DAY_OF_WEEK)
            }
            cal.add(Calendar.DAY_OF_YEAR, offset)
        }
        return DATE.format(Date(cal.timeInMillis))
    }

    private fun previousPeriodMillis(period: GoalPeriod, nowMillis: Long): Long =
        nowMillis - if (period == GoalPeriod.DAILY) 86_400_000L else 7 * 86_400_000L

    private fun toJson(goal: FocusGoal): JSONObject = JSONObject()
        .put("pkg", goal.pkg)
        .put("target", goal.targetMin)
        .put("period", goal.period.name)
        .put("streak", goal.streak)
        .put("lastMet", goal.lastMetKey)
        .put("active", goal.active)

    private fun fromJson(o: JSONObject): FocusGoal = FocusGoal(
        pkg = o.getString("pkg"),
        targetMin = o.optInt("target", 0),
        period = runCatching { GoalPeriod.valueOf(o.optString("period", "DAILY")) }
            .getOrDefault(GoalPeriod.DAILY),
        streak = o.optInt("streak", 0),
        lastMetKey = o.optString("lastMet", ""),
        active = o.optBoolean("active", true),
    )

    companion object {
        private const val KEY = "goals_v1"
        private val DATE = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    }
}
