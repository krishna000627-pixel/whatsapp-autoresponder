package com.krishna.whatsappautoresponder.service

import android.app.Notification
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.krishna.whatsappautoresponder.data.repository.SettingsRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class WhatsAppNotificationListenerService : NotificationListenerService() {

    private val TAG = "WAListener"
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    @Inject lateinit var autoReplyEngine: AutoReplyEngine
    @Inject lateinit var settingsRepository: SettingsRepository

    companion object {
        val WHATSAPP_PACKAGES = setOf("com.whatsapp", "com.whatsapp.w4b")

        /**
         * Toggle the NotificationListenerService on/off so settings changes
         * take effect immediately without needing an app restart.
         */
        fun toggleServiceEnabled(pm: PackageManager, packageName: String, enable: Boolean) {
            val component = ComponentName(packageName,
                "$packageName.service.WhatsAppNotificationListenerService")
            val state = if (enable)
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            else
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            pm.setComponentEnabledSetting(component, state, PackageManager.DONT_KILL_APP)
            Log.d("WAListener", "Service toggled: $enable")
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        if (sbn.packageName !in WHATSAPP_PACKAGES) return

        scope.launch {
            val settings = settingsRepository.settingsFlow.first()
            if (!settings.isEnabled) return@launch

            val notification = sbn.notification ?: return@launch
            val extras: Bundle = notification.extras ?: return@launch

            val sender  = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: return@launch
            val message = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()  ?: return@launch

            if (message.isBlank() || sender.isBlank()) return@launch
            // Skip group summary notifications
            if (sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return@launch
            // Skip notifications from ourselves
            if (sbn.notification.flags and Notification.FLAG_ONGOING_EVENT != 0) return@launch

            Log.d(TAG, "WA msg from $sender: $message")

            // Capture reply action NOW while notification is fresh
            val replyAction = notification.actions?.firstOrNull { action ->
                action.remoteInputs != null && action.remoteInputs.isNotEmpty()
            }

            if (replyAction == null) {
                Log.w(TAG, "No reply action found on notification — cannot auto-reply")
                return@launch
            }

            autoReplyEngine.onMessageReceived(
                sender = sender,
                message = message,
                packageName = sbn.packageName,
                replyCallback = { _, reply ->
                    sendReplyViaRemoteInput(replyAction, reply)
                }
            )
        }
    }

    private fun sendReplyViaRemoteInput(action: Notification.Action, replyText: String) {
        try {
            val remoteInput = action.remoteInputs?.firstOrNull() ?: return
            val resultData = Intent()
            val bundle = Bundle()
            bundle.putCharSequence(remoteInput.resultKey, replyText)
            android.app.RemoteInput.addResultsToIntent(action.remoteInputs, resultData, bundle)
            action.actionIntent.send(this, 0, resultData)
            Log.d(TAG, "Reply sent: $replyText")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to send reply: ${e.message}")
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }
}
