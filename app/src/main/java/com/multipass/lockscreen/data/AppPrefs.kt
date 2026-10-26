package com.multipass.lockscreen.data

import android.content.Context
import android.content.SharedPreferences

/** Simple app settings (non-secret). */
class AppPrefs(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("multipass_prefs", Context.MODE_PRIVATE)

    var biometricsEnabled: Boolean
        get() = prefs.getBoolean(KEY_BIO, false)
        set(v) = prefs.edit().putBoolean(KEY_BIO, v).apply()

    /** True once the user has added at least one password and accepted activation steps. */
    var setupComplete: Boolean
        get() = prefs.getBoolean(KEY_SETUP_DONE, false)
        set(v) = prefs.edit().putBoolean(KEY_SETUP_DONE, v).apply()

    /** Session lock flag: when the app backgrounds we re-lock. */
    var locked: Boolean
        get() = prefs.getBoolean(KEY_LOCKED, true)
        set(v) = prefs.edit().putBoolean(KEY_LOCKED, v).apply()

    companion object {
        private const val KEY_BIO = "biometrics_enabled"
        private const val KEY_SETUP_DONE = "setup_complete"
        private const val KEY_LOCKED = "locked"
    }
}
