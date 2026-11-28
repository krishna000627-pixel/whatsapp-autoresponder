package com.aria.reply

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val store = AriaStore(context)
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                if (store.pendingFollowUps().isNotEmpty()) {
                    store.logEvent("Restoring follow-up notification", null)
                    FollowUpNotifier.refresh(context)
                }
                AriaKeepAliveService.sync(context)
                AriaNotificationListener.rebind(context)
            }
            ACTION_WATCHDOG, ACTION_KEEP_ALIVE_RESTART -> {
                AriaKeepAliveService.sync(context)
                AriaNotificationListener.rebind(context)
            }
        }
    }

    companion object {
        const val ACTION_WATCHDOG = "com.aria.reply.WATCHDOG"
        const val ACTION_KEEP_ALIVE_RESTART = "com.aria.reply.KEEP_ALIVE_RESTART"
    }
}
