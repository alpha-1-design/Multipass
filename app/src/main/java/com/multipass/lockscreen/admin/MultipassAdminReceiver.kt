package com.multipass.lockscreen.admin

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent

/**
 * Device admin receiver. The only policy MultiPass asks for is force-lock,
 * used for exactly one thing: turning the screen off the moment a lockdown
 * starts, so the locked-down phone can begin resting immediately.
 * No wipe, no password rules, no camera lock.
 */
class MultipassAdminReceiver : DeviceAdminReceiver() {
    override fun onEnabled(context: Context, intent: Intent) {
        // Nothing to record; the lock request happens from the Settings screen.
    }
}
