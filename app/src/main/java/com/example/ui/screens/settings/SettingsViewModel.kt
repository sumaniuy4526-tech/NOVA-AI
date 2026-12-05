package com.example.ui.screens.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.preferences.UserPreferences
import com.example.data.preferences.UserPreferencesDataStore
import com.example.data.repository.AuthRepository
import com.example.data.repository.AuthResult
import com.example.data.repository.ConversationRepository
import com.example.domain.model.AuthUser
import com.example.domain.model.VoiceLanguage
import com.example.voice.TtsPlaybackState
import com.example.voice.VoiceAssistantService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val preferencesDataStore: UserPreferencesDataStore,
    private val conversationRepository: ConversationRepository,
    private val authRepository: AuthRepository,
    private val voiceAssistantService: VoiceAssistantService
) : ViewModel() {

    val preferences: StateFlow<UserPreferences> = preferencesDataStore.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UserPreferences())

    val currentUser: StateFlow<AuthUser?> = authRepository.currentUser
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val ttsState: StateFlow<TtsPlaybackState> = voiceAssistantService.ttsState

    private val _isAuthLoading = MutableStateFlow(false)
    val isAuthLoading: StateFlow<Boolean> = _isAuthLoading.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    fun setDarkTheme(enabled: Boolean) {
        viewModelScope.launch {
            preferencesDataStore.setDarkTheme(enabled)
        }
    }

    fun setVoiceResponseEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesDataStore.setVoiceResponseEnabled(enabled)
            if (!enabled) {
                voiceAssistantService.stopSpeaking()
            }
        }
    }

    fun setSpeechSpeed(speed: Float) {
        viewModelScope.launch {
            preferencesDataStore.setSpeechSpeed(speed)
            voiceAssistantService.setSpeechSpeed(speed)
        }
    }

    fun testVoicePreview() {
        val lang = VoiceLanguage.fromTag(preferences.value.preferredVoiceLanguage)
        voiceAssistantService.setSpeechSpeed(preferences.value.speechSpeed)
        voiceAssistantService.speak(
            "Hello, I am NOVA, your intelligent AI companion.",
            lang
        )
    }

    fun stopVoicePreview() {
        voiceAssistantService.stopSpeaking()
    }

    fun clearAllChatHistory() {
        viewModelScope.launch {
            try {
                conversationRepository.clearAllConversations()
                _statusMessage.value = "All chat history has been cleared."
            } catch (e: Exception) {
                _statusMessage.value = e.localizedMessage ?: "Failed to clear chat history."
            }
        }
    }

    fun signInWithGoogle(activityContext: Context) {
        if (_isAuthLoading.value) return
        viewModelScope.launch {
            _isAuthLoading.value = true
            when (val result = authRepository.signInWithGoogle(activityContext)) {
                is AuthResult.Success -> {
                    _isAuthLoading.value = false
                    _statusMessage.value = "Signed in as ${result.user.email ?: result.user.displayName ?: "Google User"}"
                }
                is AuthResult.Cancelled -> {
                    _isAuthLoading.value = false
                }
                is AuthResult.Error -> {
                    _isAuthLoading.value = false
                    _statusMessage.value = result.message
                }
            }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            authRepository.signOut()
            _statusMessage.value = "Signed out safely."
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }
}
