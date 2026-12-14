package com.multipass.lockscreen.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import com.multipass.lockscreen.MainActivity
import com.multipass.lockscreen.data.AppRule
import com.multipass.lockscreen.data.FocusProfile
import com.multipass.lockscreen.data.LockdownStore
import com.multipass.lockscreen.data.PasswordVault
import com.multipass.lockscreen.data.RuleStore
import com.multipass.lockscreen.data.Tier
import com.multipass.lockscreen.policy.BlockKind
import com.multipass.lockscreen.policy.Decision
import com.multipass.lockscreen.policy.PassState
import com.multipass.lockscreen.policy.PolicyEngine
import com.multipass.lockscreen.ui.block.BlockOverlay
import com.multipass.lockscreen.usage.UsageRepo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Watches the app in front and shows the block screen over a limited app.
 *
 * Android does not let an app stop another app from opening. We poll the usage
 * log, catch the app about one second after it opens, and cover it with an
 * overlay that takes all taps. Every consumer blocker works this way.
 *
 * During a lockdown there are no per-app rules at all: every app is covered,
 * no passes and no escapes — the user ends a lockdown early only from inside
 * MultiPass itself, behind the PIN gate and a hold-to-confirm.
 */
class GuardService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val main = Handler(Looper.getMainLooper())

    private lateinit var rules: RuleStore
    private lateinit var profile: FocusProfile
    private lateinit var lockdown: LockdownStore
    private var overlay: BlockOverlay? = null
    private var vault: PasswordVault? = null

    private var looping = false
    private var lastPkg: String? = null
    private var lastTick = 0L
    private var lastBlockedPkg: String? = null
    private var lastBlockAt = 0L

    override fun onCreate() {
        super.onCreate()
        rules = RuleStore(applicationContext)
        profile = FocusProfile(applicationContext)
        lockdown = LockdownStore(applicationContext)
        startAsForeground()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startLoop()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        scope.cancel()
        main.removeCallbacksAndMessages(null)
        main.post { overlay?.hide() }
        super.onDestroy()
    }

    private fun startAsForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, "Guard", NotificationManager.IMPORTANCE_LOW
            ).apply { description = "Keeps the focus guard awake." }
            nm.createNotificationChannel(channel)
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        // Deliberately NO "Stop" action here. The guard notification used to
        // carry a one-tap stop button that anyone could press without the PIN —
        // the only way to turn the guard off is inside the app, behind the PIN
        // gate on the Settings tab.
        val notification: Notification = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("MultiPass guard is on")
            .setContentText("Your limited apps stay closed.")
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentIntent(open)
            .setOngoing(true)
            .build()

        // The OS can refuse a foreground start (background restrictions,
        // revoked permissions, OEM battery managers). A bare exception here
        // crashes the process and the guard silently disappears.
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "foreground start refused", t)
            stopSelf()
        }
    }

    private fun startLoop() {
        if (looping) return
        looping = true
        scope.launch {
            while (isActive) {
                try {
                    tick()
                } catch (t: Throwable) {
                    Log.w(TAG, "tick failed", t)
                }
                delay(POLL_MS)
            }
        }
    }

    private fun tick() {
        if (!profile.guardEnabled || !UsageRepo.hasAccess(this)) {
            hide()
            return
        }
        val pm = getSystemService(PowerManager::class.java)
        if (pm?.isInteractive == false) {
            lastPkg = null
            hide()
            return
        }

        val now = System.currentTimeMillis()
        val fg = UsageRepo.foregroundPackage(this, lastPkg)

        val previous = lastPkg
        if (previous != null) profile.addForeground(previous, now - lastTick)
        lastPkg = fg
        lastTick = now

        if (fg == null || fg == packageName || fg.startsWith("com.android.systemui")) {
            hide()
            return
        }

        // A lockdown covers every app: no rules, no passes, no exits. The
        // reading room and the focus videos live inside our own package, so
        // they are reached from the overlay and stay open automatically.
        if (lockdown.active) {
            show(
                fg = fg,
                rule = AppRule(
                    pkg = fg,
                    label = appLabel(fg, fg),
                    tier = Tier.OTHER,
                    enabled = true,
                    createdAt = 0L,
                ),
                decision = Decision(
                    blocked = true,
                    kind = BlockKind.LOCKDOWN,
                    title = "Lockdown",
                    detail = lockdown.reason.ifBlank {
                        "The whole phone is resting. You set this on purpose."
                    },
                    nextOpenAt = lockdown.untilMillis,
                ),
                pass = PassState(
                    canUsePassword = false,
                    canUseEmergency = false,
                    sessionWithNoExit = false,
                ),
                now = now,
            )
            return
        }

        val rule = rules.get(fg)
        if (rule == null || !rule.enabled || rule.tier == Tier.ESSENTIAL) {
            hide()
            return
        }

        val used = profile.usedMinutes(fg, UsageRepo.minutesToday(this, fg))
        val weekUsed = maxOf(
            profile.weekMinutes(fg),
            UsageRepo.minutesInLastDays(this, fg, 7),
        )
        val decision = PolicyEngine.evaluate(
            rule = rule,
            usedMin = used,
            nowMillis = now,
            sessionApps = profile.sessionApps(),
            sessionEnd = profile.sessionEnd(),
            passUntil = profile.passUntil(fg),
            weekUsedMin = weekUsed,
        )
        if (!decision.blocked) {
            hide()
            return
        }

        show(
            fg = fg,
            rule = rule,
            decision = decision,
            pass = PolicyEngine.passState(rule, decision, profile.emergencyUsedToday(fg)),
            now = now,
        )
    }

    /** Draws or refreshes the block overlay for one app. */
    private fun show(
        fg: String,
        rule: AppRule,
        decision: Decision,
        pass: PassState,
        now: Long,
    ) {
        val info = BlockOverlay.Info(
            pkg = fg,
            label = appLabel(fg, rule.label),
            icon = appIcon(fg),
            rule = rule,
            decision = decision,
            pass = pass,
        )
        main.post {
            val view = overlay ?: createOverlay().also { overlay = it }
            if (fg == lastBlockedPkg && now - lastBlockAt < RE_SHOW_MS) {
                view.update(info)
                return@post
            }
            lastBlockedPkg = fg
            lastBlockAt = now
            view.show(info)
        }
    }

    private fun createOverlay(): BlockOverlay = BlockOverlay(
        context = this,
        checkPin = { pin ->
            val v = vault ?: PasswordVault(applicationContext).also { vault = it }
            v.verifyPin(pin)
        },
        onPassGranted = { pkg ->
            profile.grantPass(pkg, FocusProfile.PASS_MINUTES)
            overlay?.hide()
            lastBlockedPkg = null
            lastPkg = null
        },
        onEmergency = { pkg ->
            profile.markEmergency(pkg)
            profile.grantPass(pkg, 10)
            overlay?.hide()
            lastBlockedPkg = null
            lastPkg = null
        },
        onClose = {
            overlay?.hide()
            lastBlockedPkg = null
            lastPkg = null
        },
    )

    private fun hide() {
        lastBlockedPkg = null
        val view = overlay ?: return
        main.post { view.hide() }
    }

    private fun appLabel(pkg: String, fallback: String): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (_: Exception) {
        fallback
    }

    private fun appIcon(pkg: String): Drawable? = try {
        packageManager.getApplicationIcon(pkg)
    } catch (_: Exception) {
        null
    }

    companion object {
        private const val TAG = "GuardService"
        private const val CHANNEL_ID = "guard_channel"
        private const val NOTIFICATION_ID = 42
        private const val POLL_MS = 1_200L
        private const val RE_SHOW_MS = 2_500L

        fun start(context: Context) {
            val intent = Intent(context, GuardService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, GuardService::class.java))
        }
    }
}