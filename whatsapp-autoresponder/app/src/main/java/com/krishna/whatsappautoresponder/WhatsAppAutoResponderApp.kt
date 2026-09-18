package com.krishna.whatsappautoresponder

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class WhatsAppAutoResponderApp : Application() {

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)

            // Foreground service channel
            NotificationChannel(
                CHANNEL_SERVICE,
                "Auto Responder Service",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps the auto responder running in background"
                manager.createNotificationChannel(this)
            }

            // Reply sent channel
            NotificationChannel(
                CHANNEL_REPLY,
                "Reply Notifications",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Notifies when a reply is sent or skipped"
                manager.createNotificationChannel(this)
            }
        }
    }

    companion object {
        const val CHANNEL_SERVICE = "service_channel"
        const val CHANNEL_REPLY = "reply_channel"
    }
}
