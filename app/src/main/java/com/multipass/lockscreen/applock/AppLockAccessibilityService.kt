package com.multipass.lockscreen.applock

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import com.multipass.lockscreen.MainActivity

/**
 * Watches window changes. When a protected app comes to the foreground and
 * there is no active unlock session, launches MultiPass in "gate" mode.
 */
class AppLockAccessibilityService : AccessibilityService() {

    private lateinit var store: AppLockStore
    private var lastBlockedPkg: String? = null
    private var lastBlockAt: Long = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        store = AppLockStore(applicationContext)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        if (!::store.isInitialized) store = AppLockStore(applicationContext)
        if (!store.enabled) return

        val pkg = event.packageName?.toString() ?: return
        // Never lock ourselves or the system UI.
        if (pkg == packageName) return
        if (pkg.startsWith("com.android.systemui")) return
        if (pkg == "com.android.launcher3" || pkg.contains("launcher", ignoreCase = true)) {
            // Leaving a protected app clears nothing; session timeout handles re-lock.
            return
        }

        if (!store.isProtected(pkg)) return
        if (store.hasActiveSession(pkg)) return

        // Debounce rapid repeat events for the same package.
        val now = System.currentTimeMillis()
        if (pkg == lastBlockedPkg && now - lastBlockAt < 800) return
        lastBlockedPkg = pkg
        lastBlockAt = now

        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            putExtra(MainActivity.EXTRA_GATE_PACKAGE, pkg)
        }
        startActivity(intent)
    }

    override fun onInterrupt() { /* no-op */ }
}
