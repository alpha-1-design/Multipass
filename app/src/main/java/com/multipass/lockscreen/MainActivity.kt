package com.multipass.lockscreen

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.core.app.ActivityCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.multipass.lockscreen.applock.AppLockStore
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
    private lateinit var appLock: AppLockStore

    /** Package we are gating (from Accessibility); null = normal in-app lock. */
    private var gatePackage: String? = null

    private val reLockObserver = object : DefaultLifecycleObserver {
        override fun onStop(owner: LifecycleOwner) {
            if (gatePackage == null && vault.count() > 0) prefs.locked = true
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
        appLock = AppLockStore(applicationContext)
        lifecycle.addObserver(reLockObserver)

        gatePackage = intent?.getStringExtra(EXTRA_GATE_PACKAGE)

        listOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA).forEach { p ->
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, arrayOf(p), 100)
            }
        }

        render()
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        gatePackage = intent.getStringExtra(EXTRA_GATE_PACKAGE)
        render()
    }

    private fun render() {
        setContent {
            MultiPassTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    var locked by remember(gatePackage) {
                        mutableStateOf(prefs.locked || gatePackage != null)
                    }
                    var previewLock by remember { mutableStateOf(false) }

                    val showLock =
                        gatePackage != null ||
                            (locked && vault.count() > 0) ||
                            previewLock

                    if (showLock) {
                        StageLockScreen(
                            vault = vault,
                            voiceVault = voiceVault,
                            questionVault = questionVault,
                            prefs = prefs,
                            wallpapers = wallpapers,
                            greeting = greeting,
                            plan = remember { prefs.loadStagePlan() },
                            onUnlocked = {
                                val gated = gatePackage
                                if (gated != null) {
                                    appLock.grantSession(gated)
                                    gatePackage = null
                                    moveTaskToBack(true)
                                    finish()
                                } else {
                                    locked = false
                                    previewLock = false
                                    prefs.locked = false
                                }
                            },
                            onCancelPreview = if (previewLock && gatePackage == null && !locked) {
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
                            appLock = appLock,
                            onLockNow = { locked = true; prefs.locked = true },
                            onPreviewLock = { previewLock = true },
                        )
                    }
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (gatePackage != null) {
            moveTaskToBack(true)
            return
        }
        if (prefs.locked || vault.count() == 0) {
            super.onBackPressed()
        } else {
            prefs.locked = true
            recreate()
        }
    }

    companion object {
        const val EXTRA_GATE_PACKAGE = "gate_package"
    }
}
