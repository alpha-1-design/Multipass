package com.multipass.lockscreen.service

import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.content.ContextCompat
import com.multipass.lockscreen.MainActivity
import com.multipass.lockscreen.data.FocusProfile

/**
 * DNS-only Web fence. The tunnel carries no app traffic; it simply points the
 * device resolver at Cloudflare Family (1.1.1.3). That resolver blocks known
 * adult domains by category instead of by looking at the domain name.
 *
 * Private DNS / DoH can bypass this. The Settings row says so plainly.
 */
class WebFenceVpnService : VpnService() {

    private var tunnel: ParcelFileDescriptor? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            FocusProfile(applicationContext).webFenceEnabled = false
            stopSelf()
            return START_NOT_STICKY
        }
        if (tunnel != null) return START_STICKY

        val builder = Builder()
            .setSession("MultiPass Web fence")
            .setBlocking(true)
            .addAddress("10.23.0.1", 32)
            .addRoute("10.23.0.0", 24)
            .addDnsServer(FAMILY_DNS_V4)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            try {
                builder.addAddress("fd00:4d50:0000::1", 128)
                builder.addDnsServer(FAMILY_DNS_V6)
            } catch (_: Exception) {
                // IPv6 is optional. IPv4 filtering still works.
            }
        }

        tunnel = try {
            builder.establish()
        } catch (_: Exception) {
            null
        }

        if (tunnel == null) {
            FocusProfile(applicationContext).webFenceEnabled = false
            stopSelf()
            return START_NOT_STICKY
        }

        startForeground(NOTIFICATION_ID, notification())
        FocusProfile(applicationContext).webFenceEnabled = true
        return START_STICKY
    }

    override fun onDestroy() {
        tunnel?.close()
        tunnel = null
        super.onDestroy()
    }

    private fun notification(): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Web fence",
                NotificationManager.IMPORTANCE_LOW,
            )
            getSystemService(NotificationManager::class.java)
                ?.createNotificationChannel(channel)
        }
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("Web fence is on")
            .setContentText("DNS is using a family filter.")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val ACTION_START = "multipass.webfence.start"
        private const val ACTION_STOP = "multipass.webfence.stop"
        private const val CHANNEL_ID = "multipass_web_fence"
        private const val NOTIFICATION_ID = 3102
        private const val FAMILY_DNS_V4 = "1.1.1.3"
        private const val FAMILY_DNS_V6 = "2606:4700:4700::1113"

        fun start(context: Context) {
            val intent = Intent(context, WebFenceVpnService::class.java).setAction(ACTION_START)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, WebFenceVpnService::class.java).setAction(ACTION_STOP)
            context.startService(intent)
        }

        fun isRunning(context: Context): Boolean {
            val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                ?: return false
            return manager.getRunningServices(Int.MAX_VALUE).any {
                it.service.className == WebFenceVpnService::class.java.name
            }
        }
    }
}
