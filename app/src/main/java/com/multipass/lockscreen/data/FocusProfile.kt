package com.multipass.lockscreen.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Everything the guard needs at runtime: the on/off switch, the active focus
 * session, short password passes, the once-a-day emergency log, and a local
 * use-time counter that fills the gap while Usage Access catches up.
 */
class FocusProfile(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("multipass_focus", Context.MODE_PRIVATE)

    /** True when onboarding is finished and the plan is committed. */
    var onboardingDone: Boolean
        get() = prefs.getBoolean(KEY_ONBOARDING, false)
        set(v) = prefs.edit().putBoolean(KEY_ONBOARDING, v).apply()

    /** Master switch for the foreground guard. */
    var guardEnabled: Boolean
        get() = prefs.getBoolean(KEY_GUARD, true)
        set(v) = prefs.edit().putBoolean(KEY_GUARD, v).apply()

    /** DNS-level adult filtering through a family resolver. */
    var webFenceEnabled: Boolean
        get() = prefs.getBoolean(KEY_WEB_FENCE, false)
        set(v) = prefs.edit().putBoolean(KEY_WEB_FENCE, v).apply()

    /** Silence incoming calls while a focus session or the shield is on. */
    var callShieldEnabled: Boolean
        get() = prefs.getBoolean(KEY_CALL_SHIELD, false)
        set(v) = prefs.edit().putBoolean(KEY_CALL_SHIELD, v).apply()

    var ownerName: String
        get() = prefs.getString(KEY_NAME, "") ?: ""
        set(v) = prefs.edit().putString(KEY_NAME, v).apply()

    /** Set once the user saw the whole plan and held the commit button. */
    var committed: Boolean
        get() = prefs.getBoolean(KEY_COMMITTED, false)
        set(v) = prefs.edit().putBoolean(KEY_COMMITTED, v).apply()

    // Focus session
    fun startSession(apps: Set<String>, minutes: Int, label: String) {
        val arr = JSONArray()
        apps.forEach { arr.put(it) }
        prefs.edit()
            .putString(KEY_SESSION_APPS, arr.toString())
            .putLong(KEY_SESSION_END, System.currentTimeMillis() + minutes * 60_000L)
            .putString(KEY_SESSION_LABEL, label)
            .apply()
    }

    fun endSession() {
        prefs.edit()
            .remove(KEY_SESSION_APPS).remove(KEY_SESSION_END).remove(KEY_SESSION_LABEL).apply()
    }

    fun sessionApps(): Set<String> {
        val raw = prefs.getString(KEY_SESSION_APPS, null) ?: return emptySet()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.getString(it) }.toSet()
        } catch (_: Exception) {
            emptySet()
        }
    }

    fun sessionEnd(): Long = prefs.getLong(KEY_SESSION_END, 0L)

    fun sessionLabel(): String = prefs.getString(KEY_SESSION_LABEL, "") ?: ""

    fun sessionActive(now: Long = System.currentTimeMillis()): Boolean =
        sessionApps().isNotEmpty() && sessionEnd() > now

    // Password pass
    /** After the password, the app stays open until this moment. */
    fun passUntil(pkg: String): Long = passMap().optLong(pkg, 0L)

    fun grantPass(pkg: String, minutes: Int = PASS_MINUTES) {
        val map = passMap()
        map.put(pkg, System.currentTimeMillis() + minutes * 60_000L)
        prefs.edit().putString(KEY_PASSES, map.toString()).apply()
    }

    fun clearPass(pkg: String) {
        val map = passMap()
        map.remove(pkg)
        prefs.edit().putString(KEY_PASSES, map.toString()).apply()
    }

    private fun passMap(): JSONObject = try {
        JSONObject(prefs.getString(KEY_PASSES, null) ?: "{}")
    } catch (_: Exception) {
        JSONObject()
    }

    // Emergency (one per app per day)
    fun emergencyUsedToday(pkg: String): Boolean = emergencyMap().optString(pkg, "") == todayKey()

    fun markEmergency(pkg: String) {
        val map = emergencyMap()
        map.put(pkg, todayKey())
        prefs.edit().putString(KEY_EMERGENCY, map.toString()).apply()
    }

    private fun emergencyMap(): JSONObject = try {
        JSONObject(prefs.getString(KEY_EMERGENCY, null) ?: "{}")
    } catch (_: Exception) {
        JSONObject()
    }

    // Local use counter (fills the gap before Usage Access updates).
    // The JSON lives in memory and is flushed to preferences at most every
    // WRITE_MS, so the 1.2 s guard tick does not rewrite the file constantly.
    // If the process dies, at most WRITE_MS of local counting is lost — the
    // official UsageStats numbers stay the primary source and are max()-ed
    // against this one, so accuracy recovers immediately.
    private var usageCache: JSONObject? = null
    private var lastUsageWrite = 0L

    fun addForeground(pkg: String, deltaMs: Long) {
        if (deltaMs <= 0 || deltaMs > 60_000L) return
        val day = todayKey()
        val all = usageJson()
        val dayObj = all.optJSONObject(day) ?: JSONObject()
        dayObj.put(pkg, dayObj.optLong(pkg, 0L) + deltaMs)
        all.put(day, dayObj)
        // Keep a rolling week so weekly budgets survive a restart.
        val keep = (0 until USAGE_HISTORY_DAYS).map { offset ->
            dateKey(System.currentTimeMillis() - offset * 86_400_000L)
        }.toSet()
        all.keys().asSequence().toList().filterNot { it in keep }.forEach { all.remove(it) }
        val now = System.currentTimeMillis()
        if (now - lastUsageWrite >= WRITE_MS) {
            prefs.edit().putString(KEY_USAGE, all.toString()).apply()
            lastUsageWrite = now
        }
    }

    fun localMinutes(pkg: String): Int {
        val ms = usageJson().optJSONObject(todayKey())?.optLong(pkg, 0L) ?: 0L
        return (ms / 60_000L).toInt()
    }

    /** Best known minutes for an app today: the larger of the two sources. */
    fun usedMinutes(pkg: String, statMinutes: Int): Int = maxOf(statMinutes, localMinutes(pkg))

    /** Locally counted minutes over the rolling seven-day window. */
    fun weekMinutes(pkg: String): Int {
        val all = usageJson()
        var ms = 0L
        for (offset in 0 until USAGE_HISTORY_DAYS) {
            val day = dateKey(System.currentTimeMillis() - offset * 86_400_000L)
            ms += all.optJSONObject(day)?.optLong(pkg, 0L) ?: 0L
        }
        return (ms / 60_000L).toInt()
    }

    fun todayKey(): String = dateKey(System.currentTimeMillis())

    private fun dateKey(millis: Long): String = DATE.format(Date(millis))

    private fun usageJson(): JSONObject {
        usageCache?.let { return it }
        val parsed = try {
            JSONObject(prefs.getString(KEY_USAGE, null) ?: "{}")
        } catch (_: Exception) {
            JSONObject()
        }
        usageCache = parsed
        return parsed
    }

    companion object {
        const val PASS_MINUTES = 5
        private const val KEY_ONBOARDING = "onboarding_done"
        private const val KEY_GUARD = "guard_enabled"
        private const val KEY_WEB_FENCE = "web_fence_enabled"
        private const val KEY_CALL_SHIELD = "call_shield_enabled"
        private const val KEY_NAME = "owner_name"
        private const val KEY_COMMITTED = "committed"
        private const val KEY_SESSION_APPS = "session_apps"
        private const val KEY_SESSION_END = "session_end"
        private const val KEY_SESSION_LABEL = "session_label"
        private const val KEY_PASSES = "passes"
        private const val KEY_EMERGENCY = "emergency"
        private const val KEY_USAGE = "local_usage"
        private const val WRITE_MS = 30_000L
        private const val USAGE_HISTORY_DAYS = 7
        private val DATE = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    }
}