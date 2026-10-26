package com.multipass.lockscreen

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.core.app.ActivityCompat
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.multipass.lockscreen.data.AppPrefs
import com.multipass.lockscreen.data.PasswordVault
import com.multipass.lockscreen.data.loadStagePlan
import com.multipass.lockscreen.personal.GreetingStore
import com.multipass.lockscreen.security.QuestionVault
import com.multipass.lockscreen.ui.lock.StageLockScreen
import com.multipass.lockscreen.ui.setup.SetupHub
import com.multipass.lockscreen.ui.theme.MultiPassTheme
import com.multipass.lockscreen.voice.VoiceVault
import com.multipass.lockscreen.wallpaper.WallpaperStore

class MainActivity : FragmentActivity() {

    private lateinit var vault: PasswordVault
    private lateinit var voiceVault: VoiceVault
    private lateinit var questionVault: QuestionVault
    private lateinit var prefs: AppPrefs
    private lateinit var wallpapers: WallpaperStore
    private lateinit var greeting: GreetingStore

    /** Re-lock whenever the app leaves the foreground. */
    private val reLockObserver = object : DefaultLifecycleObserver {
        override fun onStop(owner: LifecycleOwner) {
            if (vault.count() > 0) prefs.locked = true
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        vault = PasswordVault(applicationContext)
        voiceVault = VoiceVault(applicationContext)
        questionVault = QuestionVault(applicationContext)
        prefs = AppPrefs(applicationContext)
        wallpapers = WallpaperStore(applicationContext)
        greeting = GreetingStore(applicationContext)
        lifecycle.addObserver(reLockObserver)

        // Ask for the runtime permissions the stages need up front (mic + camera).
        listOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA).forEach { p ->
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, arrayOf(p), 100)
            }
        }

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
                        StageLockScreen(
                            vault = vault,
                            voiceVault = voiceVault,
                            questionVault = questionVault,
                            prefs = prefs,
                            wallpapers = wallpapers,
                            greeting = greeting,
                            plan = remember(previewLock) { prefs.loadStagePlan() },
                            onUnlocked = { locked = false; previewLock = false },
                            onCancelPreview = if (previewLock && !locked) {
                                { previewLock = false }
                            } else null,
                        )
                    } else {
                        SetupHub(
                            vault = vault,
                            voiceVault = voiceVault,
                            questionVault = questionVault,
                            prefs = prefs,
                            wallpapers = wallpapers,
                            greeting = greeting,
                            onPreviewLock = { previewLock = true },
                            onLockNow = { locked = true; prefs.locked = true },
                        )
                    }
                }
            }
        }
    }

    /** Back gesture while unlocked → lock again instead of exiting. */
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (prefs.locked || vault.count() == 0) {
            super.onBackPressed()
        } else {
            prefs.locked = true
            recreate() // rebuilds UI with locked = prefs.locked == true
        }
    }
}
