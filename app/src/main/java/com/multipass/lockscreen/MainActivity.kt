package com.multipass.lockscreen

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.multipass.lockscreen.data.AppPrefs
import com.multipass.lockscreen.data.PasswordVault
import com.multipass.lockscreen.ui.lock.LockScreen
import com.multipass.lockscreen.ui.setup.SetupScreen
import com.multipass.lockscreen.ui.theme.MultiPassTheme

class MainActivity : ComponentActivity() {

    private lateinit var vault: PasswordVault
    private lateinit var prefs: AppPrefs

    /** Re-lock whenever the app leaves the foreground. */
    private val reLockObserver = object : DefaultLifecycleObserver {
        override fun onStop(owner: LifecycleOwner) {
            if (vault.count() > 0) prefs.locked = true
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        vault = PasswordVault(applicationContext)
        prefs = AppPrefs(applicationContext)
        lifecycle.addObserver(reLockObserver)

        setContent {
            MultiPassTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    var locked by remember { mutableStateOf(prefs.locked) }
                    var previewLock by remember { mutableStateOf(false) }

                    val showLock = (locked && vault.count() > 0) || previewLock

                    if (showLock) {
                        LockScreen(
                            vault = vault,
                            prefs = prefs,
                            onUnlocked = { locked = false; previewLock = false }
                        )
                    } else {
                        SetupScreen(
                            vault = vault,
                            prefs = prefs,
                            onUnlockRequest = { previewLock = true },
                            onLockNow = { locked = true; prefs.locked = true }
                        )
                    }
                }
            }
        }
    }

    /** Back gesture while unlocked → lock again instead of exiting. */
    override fun onBackPressed() {
        if (prefs.locked || vault.count() == 0) {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        } else {
            prefs.locked = true
            recreate() // rebuilds UI with locked = prefs.locked == true
        }
    }
}
