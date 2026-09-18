package com.krishna.whatsappautoresponder.ui

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.krishna.whatsappautoresponder.data.model.AppSettings
import com.krishna.whatsappautoresponder.data.model.ReplyLog
import com.krishna.whatsappautoresponder.data.repository.ReplyLogDao
import com.krishna.whatsappautoresponder.data.repository.SettingsRepository
import com.krishna.whatsappautoresponder.service.AutoReplyForegroundService
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MainViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val replyLogDao: ReplyLogDao
) : ViewModel() {

    val settings: StateFlow<AppSettings> = settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    val logs: StateFlow<List<ReplyLog>> = replyLogDao.getAllLogs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val repliedCount: StateFlow<Int> = replyLogDao.getRepliedCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val skippedCount: StateFlow<Int> = replyLogDao.getSkippedCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    fun saveSettings(settings: AppSettings) {
        viewModelScope.launch {
            settingsRepository.saveSettings(settings)
        }
    }

    fun toggleEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val current = settingsRepository.settingsFlow.first()
            settingsRepository.saveSettings(current.copy(isEnabled = enabled))

            val intent = Intent(context, AutoReplyForegroundService::class.java).apply {
                action = if (enabled) AutoReplyForegroundService.ACTION_START
                         else AutoReplyForegroundService.ACTION_STOP
            }
            if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }

    fun clearLogs() {
        viewModelScope.launch { replyLogDao.clearAll() }
    }

    fun hasNotificationListenerPermission(): Boolean {
        val flat = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        )
        return flat?.contains(context.packageName) == true
    }

    fun openNotificationListenerSettings(context: Context) {
        context.startActivity(
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    val availableModels = listOf(
        "llama3-8b-8192",
        "llama3-70b-8192",
        "mixtral-8x7b-32768",
        "gemma-7b-it"
    )
}
