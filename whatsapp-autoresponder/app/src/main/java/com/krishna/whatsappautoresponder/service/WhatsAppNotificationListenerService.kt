package com.krishna.whatsappautoresponder.service

import android.app.Notification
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

    // WhatsApp package names
    companion object {
        val WHATSAPP_PACKAGES = setOf(
            "com.whatsapp",
            "com.whatsapp.w4b"       // WhatsApp Business
        )
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        if (sbn.packageName !in WHATSAPP_PACKAGES) return

        scope.launch {
            val settings = settingsRepository.settingsFlow.first()
            if (!settings.isEnabled) return@launch

            val notification = sbn.notification ?: return@launch
            val extras: Bundle = notification.extras ?: return@launch

            // Extract sender and message text
            val sender = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: return@launch
            val message = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: return@launch

            // Skip group chats (they contain ':' in the title like "Group: Person: msg")
            // and skip our own replies (notification tag contains "reply")
            if (message.isBlank() || sender.isBlank()) return@launch
            if (sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return@launch

            Log.d(TAG, "New WA message from $sender: $message")

            // Get the reply action from the notification
            val replyAction = notification.actions?.firstOrNull { action ->
                action.remoteInputs != null && action.remoteInputs.isNotEmpty()
            }

            autoReplyEngine.onMessageReceived(
                sender = sender,
                message = message,
                packageName = sbn.packageName,
                replyCallback = { _, reply ->
                    // Send reply via RemoteInput
                    replyAction?.let { action ->
                        sendReplyViaRemoteInput(action, reply)
                    }
                }
            )
        }
    }

    /**
     * Sends the reply text through the notification's RemoteInput action.
     * This is how WhatsApp auto-reply works without accessibility service.
     */
    private fun sendReplyViaRemoteInput(
        action: Notification.Action,
        replyText: String
    ) {
        try {
            val remoteInput = action.remoteInputs?.firstOrNull() ?: return
            val resultData = android.content.Intent()
            val bundle = Bundle()
            bundle.putCharSequence(remoteInput.resultKey, replyText)
            android.app.RemoteInput.addResultsToIntent(action.remoteInputs, resultData, bundle)
            action.actionIntent.send(this, 0, resultData)
            Log.d(TAG, "Reply sent via RemoteInput")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to send reply: ${e.message}")
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }
}
