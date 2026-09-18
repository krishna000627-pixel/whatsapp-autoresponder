package com.krishna.whatsappautoresponder.service

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.util.Log
import androidx.core.app.NotificationCompat
import com.krishna.whatsappautoresponder.R
import com.krishna.whatsappautoresponder.WhatsAppAutoResponderApp
import com.krishna.whatsappautoresponder.data.model.PendingMessage
import com.krishna.whatsappautoresponder.data.model.ReplyLog
import com.krishna.whatsappautoresponder.data.repository.GroqApiService
import com.krishna.whatsappautoresponder.data.repository.ReplyLogDao
import com.krishna.whatsappautoresponder.data.repository.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * AutoReplyEngine
 *
 * Flow:
 *  1. Message arrives → schedule a 10s delayed job
 *  2. After 10s, if NO new message from same sender → ask Groq
 *     a. Groq replies → send reply via notification action
 *     b. Groq says SKIP → wait another 10s, watch for new messages (re-trigger)
 *     c. If a new message arrived in that 10s → restart the 10s window
 *  3. Re-trigger repeats up to maxRetriggers times
 */
@Singleton
class AutoReplyEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val groqService: GroqApiService,
    private val settingsRepository: SettingsRepository,
    private val replyLogDao: ReplyLogDao
) {
    private val TAG = "AutoReplyEngine"
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    // conversationKey → latest message + job handle
    private val pendingMap = ConcurrentHashMap<String, PendingMessage>()
    private val jobMap = ConcurrentHashMap<String, Job>()

    /**
     * Called when a new WhatsApp message arrives.
     */
    fun onMessageReceived(
        sender: String,
        message: String,
        packageName: String,
        replyCallback: (String, String) -> Unit   // (sender, reply)
    ) {
        val key = "$packageName:$sender"

        // Update the pending message (resets the window)
        val pending = PendingMessage(
            sender = sender,
            conversationKey = key,
            lastMessage = message
        )
        pendingMap[key] = pending

        // Cancel any existing scheduled job for this conversation
        jobMap[key]?.cancel()

        // Schedule a new delayed check
        jobMap[key] = scope.launch {
            scheduleCheck(key, sender, message, replyCallback, retrigger = 0)
        }
    }

    private suspend fun scheduleCheck(
        key: String,
        sender: String,
        message: String,
        replyCallback: (String, String) -> Unit,
        retrigger: Int
    ) {
        val settings = settingsRepository.settingsFlow.first()

        if (!settings.isEnabled || settings.groqApiKey.isBlank()) return

        Log.d(TAG, "Waiting ${settings.delaySeconds}s before replying to $sender (retrigger=$retrigger)")
        delay(settings.delaySeconds * 1000L)

        // Check if a newer message arrived during the wait
        val current = pendingMap[key]
        if (current == null || current.lastMessage != message) {
            // Message changed — the new message's job will handle it
            Log.d(TAG, "New message arrived during wait for $sender — deferring")
            return
        }

        // Ask Groq
        try {
            Log.d(TAG, "Asking Groq about message from $sender")
            val reply = groqService.getReply(
                apiKey = settings.groqApiKey,
                model = settings.groqModel,
                systemPrompt = settings.systemPrompt,
                senderName = sender,
                incomingMessage = message
            )

            if (reply != null) {
                // Groq wants to reply
                Log.d(TAG, "Groq reply ready for $sender: $reply")
                replyCallback(sender, reply)
                logReply(sender, message, reply, skipped = false)
                pendingMap.remove(key)
                jobMap.remove(key)
                showReplyNotification(sender, reply)
            } else {
                // Groq said SKIP — wait another window if under max retriggers
                Log.d(TAG, "Groq skipped $sender (retrigger $retrigger/${settings.maxRetriggers})")
                if (retrigger < settings.maxRetriggers) {
                    // Wait another delay window watching for new msgs
                    delay(settings.delaySeconds * 1000L)
                    val stillCurrent = pendingMap[key]
                    if (stillCurrent != null && stillCurrent.lastMessage == message) {
                        // No new message arrived — try again
                        scheduleCheck(key, sender, message, replyCallback, retrigger + 1)
                    }
                    // else: new message arrived, it's handling itself
                } else {
                    // Max retriggers reached, log as skipped and clean up
                    logReply(sender, message, null, skipped = true)
                    pendingMap.remove(key)
                    jobMap.remove(key)
                    showSkippedNotification(sender)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Groq error for $sender: ${e.message}")
            // Retry once after delay on transient errors
            if (retrigger < 1) {
                delay(5000)
                scheduleCheck(key, sender, message, replyCallback, retrigger + 1)
            }
        }
    }

    private suspend fun logReply(
        sender: String,
        incoming: String,
        reply: String?,
        skipped: Boolean
    ) {
        replyLogDao.insert(
            ReplyLog(
                sender = sender,
                incomingMessage = incoming,
                outgoingReply = reply,
                skipped = skipped
            )
        )
    }

    private fun showReplyNotification(sender: String, reply: String) {
        val nm = context.getSystemService(NotificationManager::class.java)
        val n: Notification = NotificationCompat.Builder(context, WhatsAppAutoResponderApp.CHANNEL_REPLY)
            .setSmallIcon(R.drawable.ic_auto_reply)
            .setContentTitle("✅ Replied to $sender")
            .setContentText(reply)
            .setAutoCancel(true)
            .build()
        nm.notify(System.currentTimeMillis().toInt(), n)
    }

    private fun showSkippedNotification(sender: String) {
        val nm = context.getSystemService(NotificationManager::class.java)
        val n: Notification = NotificationCompat.Builder(context, WhatsAppAutoResponderApp.CHANNEL_REPLY)
            .setSmallIcon(R.drawable.ic_auto_reply)
            .setContentTitle("⏭ Skipped reply to $sender")
            .setContentText("Groq decided not to reply after all retriggers.")
            .setAutoCancel(true)
            .build()
        nm.notify(System.currentTimeMillis().toInt(), n)
    }

    fun shutdown() {
        scope.cancel()
    }
}
