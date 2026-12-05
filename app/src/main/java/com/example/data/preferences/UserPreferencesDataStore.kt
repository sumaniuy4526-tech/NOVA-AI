package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "nova_preferences")

data class UserPreferences(
    val darkTheme: Boolean = true,
    val voiceResponseEnabled: Boolean = true,
    val speechSpeed: Float = 1.0f,
    val onboardingCompleted: Boolean = false,
    val preferredVoiceLanguage: String = "en-US"
)

class UserPreferencesDataStore(context: Context) {
    private val dataStore = context.applicationContext.dataStore

    private object Keys {
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val VOICE_RESPONSE_ENABLED = booleanPreferencesKey("voice_response_enabled")
        val SPEECH_SPEED = floatPreferencesKey("speech_speed")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val PREFERRED_VOICE_LANGUAGE = stringPreferencesKey("preferred_voice_language")
    }

    val preferencesFlow: Flow<UserPreferences> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            UserPreferences(
                darkTheme = prefs[Keys.DARK_THEME] ?: true,
                voiceResponseEnabled = prefs[Keys.VOICE_RESPONSE_ENABLED] ?: true,
                speechSpeed = (prefs[Keys.SPEECH_SPEED] ?: 1.0f).coerceIn(0.5f, 2.0f),
                onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
                preferredVoiceLanguage = prefs[Keys.PREFERRED_VOICE_LANGUAGE] ?: "en-US"
            )
        }

    suspend fun setDarkTheme(enabled: Boolean) {
        dataStore.edit { it[Keys.DARK_THEME] = enabled }
    }

    suspend fun setVoiceResponseEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.VOICE_RESPONSE_ENABLED] = enabled }
    }

    suspend fun setSpeechSpeed(speed: Float) {
        dataStore.edit { it[Keys.SPEECH_SPEED] = speed.coerceIn(0.5f, 2.0f) }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        dataStore.edit { it[Keys.ONBOARDING_COMPLETED] = completed }
    }

    suspend fun setPreferredVoiceLanguage(languageTag: String) {
        dataStore.edit { it[Keys.PREFERRED_VOICE_LANGUAGE] = languageTag }
    }
}
