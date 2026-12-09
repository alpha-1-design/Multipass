package com.multipass.lockscreen.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.multipass.lockscreen.data.FocusProfile
import com.multipass.lockscreen.usage.UsageRepo

/** Starts the guard again after the phone restarts. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        val profile = FocusProfile(context)
        if (!profile.onboardingDone || !profile.guardEnabled) return
        if (!UsageRepo.hasAccess(context) || !Settings.canDrawOverlays(context)) return
        GuardService.start(context)
    }
}
