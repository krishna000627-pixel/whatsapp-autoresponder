package com.krishna.whatsappautoresponder.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.krishna.whatsappautoresponder.data.model.AppSettings
import com.krishna.whatsappautoresponder.data.model.ReplyLog
import com.krishna.whatsappautoresponder.data.repository.GroqApiService
import com.krishna.whatsappautoresponder.data.repository.ReplyLogDao
import com.krishna.whatsappautoresponder.data.repository.SettingsRepository
import com.krishna.whatsappautoresponder.service.AutoReplyForegroundService
import com.krishna.whatsappautoresponder.service.WhatsAppNotificationListenerService
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MainViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val replyLogDao: ReplyLogDao,
    private val groqApiService: GroqApiService
) : ViewModel() {

    val settings: StateFlow<AppSettings> = settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    val logs: StateFlow<List<ReplyLog>> = replyLogDao.getAllLogs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val repliedCount: StateFlow<Int> = replyLogDao.getRepliedCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val skippedCount: StateFlow<Int> = replyLogDao.getSkippedCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    // ── Groq test state ──────────────────────────────────────────────────────
    private val _testResult = MutableStateFlow<TestResult?>(null)
    val testResult: StateFlow<TestResult?> = _testResult.asStateFlow()

    sealed class TestResult {
        object Loading : TestResult()
        data class Success(val reply: String) : TestResult()
        data class Error(val message: String) : TestResult()
    }

    fun testGroq(apiKey: String, model: String, prompt: String) {
        viewModelScope.launch {
            _testResult.value = TestResult.Loading
            try {
                val reply = groqApiService.getReply(
                    apiKey = apiKey,
                    model = model,
                    systemPrompt = prompt,
                    senderName = "TestUser",
                    incomingMessage = "Hello! This is a test message. Please reply briefly."
                )
                _testResult.value = TestResult.Success(reply ?: "Groq returned SKIP (working correctly)")
            } catch (e: Exception) {
                _testResult.value = TestResult.Error(e.message ?: "Unknown error")
            }
        }
    }

    fun clearTestResult() { _testResult.value = null }

    // ── Settings ─────────────────────────────────────────────────────────────
    fun saveSettings(settings: AppSettings) {
        viewModelScope.launch {
            settingsRepository.saveSettings(settings)
            // Re-toggle the service so new settings apply instantly — no restart needed
            WhatsAppNotificationListenerService.toggleServiceEnabled(
                context.packageManager, context.packageName, false
            )
            Thread.sleep(300)
            WhatsAppNotificationListenerService.toggleServiceEnabled(
                context.packageManager, context.packageName, true
            )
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
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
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
            context.contentResolver, "enabled_notification_listeners"
        )
        return flat?.contains(context.packageName) == true
    }

    fun openNotificationListenerSettings(context: Context) {
        context.startActivity(
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    fun isBatteryOptimizationIgnored(): Boolean {
        val pm = context.getSystemService(PowerManager::class.java)
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun requestIgnoreBatteryOptimization(context: Context) {
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    val availableModels = listOf(
        "llama3-8b-8192",
        "llama3-70b-8192",
        "mixtral-8x7b-32768",
        "gemma2-9b-it"
    )
}
