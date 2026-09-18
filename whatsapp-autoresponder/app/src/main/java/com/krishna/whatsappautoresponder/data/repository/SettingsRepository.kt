package com.krishna.whatsappautoresponder.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.krishna.whatsappautoresponder.data.model.AppSettings
import com.krishna.whatsappautoresponder.data.model.DEFAULT_SYSTEM_PROMPT
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "app_settings")

@Singleton
class SettingsRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private object Keys {
        val IS_ENABLED       = booleanPreferencesKey("is_enabled")
        val GROQ_API_KEY     = stringPreferencesKey("groq_api_key")
        val GROQ_MODEL       = stringPreferencesKey("groq_model")
        val SYSTEM_PROMPT    = stringPreferencesKey("system_prompt")
        val DELAY_SECONDS    = intPreferencesKey("delay_seconds")
        val MAX_RETRIGGERS   = intPreferencesKey("max_retriggers")
        val REPLY_WHEN_BUSY  = booleanPreferencesKey("reply_when_busy")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            isEnabled      = prefs[Keys.IS_ENABLED] ?: false,
            groqApiKey     = prefs[Keys.GROQ_API_KEY] ?: "",
            groqModel      = prefs[Keys.GROQ_MODEL] ?: "llama3-8b-8192",
            systemPrompt   = prefs[Keys.SYSTEM_PROMPT] ?: DEFAULT_SYSTEM_PROMPT,
            delaySeconds   = prefs[Keys.DELAY_SECONDS] ?: 10,
            maxRetriggers  = prefs[Keys.MAX_RETRIGGERS] ?: 3,
            replyOnlyWhenBusy = prefs[Keys.REPLY_WHEN_BUSY] ?: false
        )
    }

    suspend fun saveSettings(settings: AppSettings) {
        context.dataStore.edit { prefs ->
            prefs[Keys.IS_ENABLED]      = settings.isEnabled
            prefs[Keys.GROQ_API_KEY]    = settings.groqApiKey
            prefs[Keys.GROQ_MODEL]      = settings.groqModel
            prefs[Keys.SYSTEM_PROMPT]   = settings.systemPrompt
            prefs[Keys.DELAY_SECONDS]   = settings.delaySeconds
            prefs[Keys.MAX_RETRIGGERS]  = settings.maxRetriggers
            prefs[Keys.REPLY_WHEN_BUSY] = settings.replyOnlyWhenBusy
        }
    }
}
