package com.multipass.lockscreen

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.multipass.lockscreen.data.FocusProfile
import com.multipass.lockscreen.data.GoalStore
import com.multipass.lockscreen.data.RuleStore
import com.multipass.lockscreen.service.GuardService
import com.multipass.lockscreen.ui.apps.AppsScreen
import com.multipass.lockscreen.ui.common.PinGate
import com.multipass.lockscreen.ui.home.HomeScreen
import com.multipass.lockscreen.ui.onboarding.OnboardingFlow
import com.multipass.lockscreen.ui.settings.SettingsScreen
import com.multipass.lockscreen.ui.theme.MultiPassTheme
import com.multipass.lockscreen.usage.UsageRepo

/**
 * The whole app is three tabs plus a one-time setup:
 * Today, Apps, Settings. The real work happens in the guard service.
 *
 * The Apps and Settings tabs sit behind the PIN gate: they can turn the
 * guard off, delete rules and change the PIN, so they are exactly what a
 * moment of weakness would go for. Reading today's stats stays open.
 */
class MainActivity : ComponentActivity() {

    private lateinit var profile: FocusProfile
    private lateinit var rules: RuleStore
    private lateinit var goals: GoalStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        profile = FocusProfile(applicationContext)
        rules = RuleStore(applicationContext)
        goals = GoalStore(applicationContext)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
        }

        setContent {
            MultiPassTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    AppRoot()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (profile.onboardingDone && profile.guardEnabled &&
            UsageRepo.hasAccess(this) && Settings.canDrawOverlays(this)
        ) {
            GuardService.start(this)
        }
    }

    @Composable
    private fun AppRoot() {
        var onboarded by remember { mutableStateOf(profile.onboardingDone) }

        if (!onboarded) {
            OnboardingFlow(
                profile = profile,
                rules = rules,
                onDone = {
                    profile.onboardingDone = true
                    profile.committed = true
                    onboarded = true
                },
            )
            return
        }

        // The protected tabs relock every time the app leaves the screen —
        // an unlocked session must never survive being backgrounded.
        var unlocked by remember { mutableStateOf(false) }
        val lifecycleOwner = LocalLifecycleOwner.current
        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_PAUSE) unlocked = false
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }

        var tab by rememberSaveable { mutableStateOf(0) }
        Scaffold(
            bottomBar = {
                NavigationBar {
                    NavigationBarItem(
                        selected = tab == 0,
                        onClick = { tab = 0 },
                        icon = { Icon(Icons.Rounded.Shield, contentDescription = null) },
                        label = { Text("Today") },
                    )
                    NavigationBarItem(
                        selected = tab == 1,
                        onClick = { tab = 1 },
                        icon = { Icon(Icons.Rounded.Apps, contentDescription = null) },
                        label = { Text("Apps") },
                    )
                    NavigationBarItem(
                        selected = tab == 2,
                        onClick = { tab = 2 },
                        icon = { Icon(Icons.Rounded.Tune, contentDescription = null) },
                        label = { Text("Settings") },
                    )
                }
            },
        ) { pad ->
            Box(modifier = Modifier.padding(pad)) {
                when (tab) {
                    0 -> HomeScreen(profile = profile, rules = rules, onGoApps = { tab = 1 })
                    1 -> if (unlocked) {
                        AppsScreen(profile = profile, rules = rules, goals = goals)
                    } else {
                        PinGate(title = "Apps and rules") { unlocked = true }
                    }
                    else -> if (unlocked) {
                        SettingsScreen(profile = profile, rules = rules)
                    } else {
                        PinGate(title = "Settings") { unlocked = true }
                    }
                }
            }
        }
    }
}
