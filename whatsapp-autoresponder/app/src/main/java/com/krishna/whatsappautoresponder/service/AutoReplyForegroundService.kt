package com.krishna.whatsappautoresponder.service

import android.app.Notification
import android.app.Service
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.krishna.whatsappautoresponder.R
import com.krishna.whatsappautoresponder.WhatsAppAutoResponderApp
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class AutoReplyForegroundService : Service() {

    companion object {
        const val ACTION_START = "START"
        const val ACTION_STOP  = "STOP"
        const val NOTIFICATION_ID = 1001
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startForeground(NOTIFICATION_ID, buildNotification())
            ACTION_STOP  -> stopSelf()
        }
        return START_STICKY
    }

    private fun buildNotification(): Notification {
        return NotificationCompat.Builder(this, WhatsAppAutoResponderApp.CHANNEL_SERVICE)
            .setSmallIcon(R.drawable.ic_auto_reply)
            .setContentTitle("Auto Responder Active")
            .setContentText("Monitoring WhatsApp messages...")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
