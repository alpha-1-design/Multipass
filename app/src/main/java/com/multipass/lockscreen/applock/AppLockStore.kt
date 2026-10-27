package com.multipass.lockscreen.applock

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray

/**
 * Which apps MultiPass protects, and short unlock sessions after a successful
 * multi-stage unlock (so the user can use the app without being re-prompted
 * every second).
 */
class AppLockStore(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("multipass_app_lock", Context.MODE_PRIVATE)

    /** Master switch — Accessibility must also be enabled. */
    var enabled: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, false)
        set(v) = prefs.edit().putBoolean(KEY_ENABLED, v).apply()

    fun lockedPackages(): Set<String> {
        val raw = prefs.getString(KEY_PACKAGES, null) ?: return emptySet()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.getString(it) }.toSet()
        } catch (_: Exception) {
            emptySet()
        }
    }

    fun setLockedPackages(packages: Set<String>) {
        val arr = JSONArray()
        packages.forEach { arr.put(it) }
        prefs.edit().putString(KEY_PACKAGES, arr.toString()).apply()
    }

    fun isProtected(packageName: String): Boolean =
        enabled && packageName in lockedPackages()

    /**
     * After the user passes all stages for [packageName], allow that package
     * for [SESSION_MS] without re-locking.
     */
    fun grantSession(packageName: String) {
        prefs.edit()
            .putString(KEY_SESSION_PKG, packageName)
            .putLong(KEY_SESSION_UNTIL, System.currentTimeMillis() + SESSION_MS)
            .apply()
    }

    fun clearSession() {
        prefs.edit().remove(KEY_SESSION_PKG).remove(KEY_SESSION_UNTIL).apply()
    }

    fun hasActiveSession(packageName: String): Boolean {
        val pkg = prefs.getString(KEY_SESSION_PKG, null) ?: return false
        val until = prefs.getLong(KEY_SESSION_UNTIL, 0L)
        if (pkg != packageName) return false
        if (System.currentTimeMillis() > until) {
            clearSession()
            return false
        }
        return true
    }

    companion object {
        private const val KEY_ENABLED = "app_lock_enabled"
        private const val KEY_PACKAGES = "locked_packages"
        private const val KEY_SESSION_PKG = "session_pkg"
        private const val KEY_SESSION_UNTIL = "session_until"
        /** How long the user may use a protected app after unlocking. */
        const val SESSION_MS = 3 * 60 * 1000L // 3 minutes
    }
}
