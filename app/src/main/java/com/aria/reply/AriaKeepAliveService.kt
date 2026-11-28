package com.aria.reply

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.content.ContextCompat
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

class AriaKeepAliveService : Service() {

    private var heartbeat: ScheduledExecutorService? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        ensureChannel()
        startHeartbeat()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notif = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_aria)
            .setContentTitle("Aria Reply Keep-Alive")
            .setContentText("Watching WhatsApp notifications in background")
            .setContentIntent(openIntent)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notif)
        }

        if (!AriaNotificationListener.isConnected) {
            AriaNotificationListener.rebind(applicationContext)
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        val store = AriaStore(applicationContext)
        if (!store.keepAlive) return
        // Schedule immediate restart & listener rebind when user swipes Aria from Recents
        val restartIntent = Intent(applicationContext, BootReceiver::class.java)
            .setAction(BootReceiver.ACTION_KEEP_ALIVE_RESTART)
        val pi = PendingIntent.getBroadcast(
            applicationContext, 991, restartIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val am = getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        runCatching {
            am?.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + 1500L, pi)
        }
        AriaNotificationListener.rebind(applicationContext)
    }

    override fun onDestroy() {
        isRunning = false
        heartbeat?.shutdownNow()
        heartbeat = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startHeartbeat() {
        heartbeat?.shutdownNow()
        heartbeat = Executors.newSingleThreadScheduledExecutor().also { exec ->
            exec.scheduleWithFixedDelay({
                runCatching {
                    if (!AriaNotificationListener.isConnected) {
                        AriaNotificationListener.rebind(applicationContext)
                    }
                }
            }, 2, 2, TimeUnit.MINUTES)
        }
    }

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val ch = NotificationChannel(CHANNEL_ID, "Aria Keep-Alive", NotificationManager.IMPORTANCE_MIN).apply {
                description = "Keeps Aria Reply active after removing the app from Recents"
                setShowBadge(false)
            }
            nm.createNotificationChannel(ch)
        }
    }

    companion object {
        const val CHANNEL_ID = "aria_keep_alive"
        private const val NOTIF_ID = 2399

        @Volatile
        var isRunning: Boolean = false

        fun sync(context: Context) {
            val store = AriaStore(context.applicationContext)
            if (store.keepAlive) start(context.applicationContext) else stop(context.applicationContext)
        }

        fun start(context: Context) {
            runCatching {
                ContextCompat.startForegroundService(context.applicationContext, Intent(context.applicationContext, AriaKeepAliveService::class.java))
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.applicationContext.stopService(Intent(context.applicationContext, AriaKeepAliveService::class.java))
            }
        }
    }
}
