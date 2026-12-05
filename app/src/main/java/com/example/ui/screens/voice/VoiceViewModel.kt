package com.example.ui.screens.voice

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AiServiceException
import com.example.data.ai.GeminiAiService
import com.example.data.local.entity.ChatMessage
import com.example.data.local.entity.MessageRole
import com.example.data.preferences.UserPreferences
import com.example.data.preferences.UserPreferencesDataStore
import com.example.data.repository.ConversationRepository
import com.example.data.repository.MessageRepository
import com.example.domain.model.AiStreamEvent
import com.example.domain.model.VoiceLanguage
import com.example.voice.SpeechRecognitionState
import com.example.voice.TtsPlaybackState
import com.example.voice.VoiceAssistantService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class VoiceViewModel(
    private val conversationRepository: ConversationRepository,
    private val messageRepository: MessageRepository,
    private val geminiAiService: GeminiAiService,
    private val voiceAssistantService: VoiceAssistantService,
    private val preferencesDataStore: UserPreferencesDataStore
) : ViewModel() {

    val speechState: StateFlow<SpeechRecognitionState> = voiceAssistantService.speechState
    val ttsState: StateFlow<TtsPlaybackState> = voiceAssistantService.ttsState

    val preferences: StateFlow<UserPreferences> = preferencesDataStore.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UserPreferences())

    private val _recognizedText = MutableStateFlow("")
    val recognizedText: StateFlow<String> = _recognizedText.asStateFlow()

    private val _assistantReply = MutableStateFlow("")
    val assistantReply: StateFlow<String> = _assistantReply.asStateFlow()

    private val _isProcessing = MutableStateFlow(false)
    val isProcessing: StateFlow<Boolean> = _isProcessing.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private var voiceConversationId: Long? = null
    private var activeJob: Job? = null

    init {
        viewModelScope.launch {
            preferencesDataStore.preferencesFlow.collect { prefs ->
                voiceAssistantService.setSpeechSpeed(prefs.speechSpeed)
            }
        }
        viewModelScope.launch {
            voiceAssistantService.speechState.collect { state ->
                when (state) {
                    is SpeechRecognitionState.Listening -> {
                        if (state.partialText.isNotBlank()) {
                            _recognizedText.value = state.partialText
                        }
                    }
                    is SpeechRecognitionState.Result -> {
                        _recognizedText.value = state.text
                        _errorMessage.value = null
                        voiceAssistantService.resetSpeechState()
                    }
                    is SpeechRecognitionState.Error -> {
                        _errorMessage.value = state.message
                    }
                    SpeechRecognitionState.Idle -> Unit
                }
            }
        }
        viewModelScope.launch {
            voiceAssistantService.ttsState.collect { state ->
                if (state is TtsPlaybackState.Error) {
                    _errorMessage.value = state.message
                }
            }
        }
    }

    fun isSpeechAvailable(): Boolean = voiceAssistantService.isSpeechRecognitionAvailable()

    fun startListening() {
        _errorMessage.value = null
        voiceAssistantService.stopSpeaking()
        val lang = VoiceLanguage.fromTag(preferences.value.preferredVoiceLanguage)
        voiceAssistantService.startListening(lang)
    }

    fun stopListening() {
        voiceAssistantService.stopListening()
    }

    fun cancelListening() {
        voiceAssistantService.cancelListening()
    }

    fun updateRecognizedText(text: String) {
        _recognizedText.value = text
    }

    fun dismissError() {
        _errorMessage.value = null
    }

    fun selectLanguage(language: VoiceLanguage) {
        viewModelScope.launch {
            preferencesDataStore.setPreferredVoiceLanguage(language.tag)
        }
    }

    fun sendToGemini() {
        val prompt = _recognizedText.value.trim()
        if (prompt.isEmpty()) {
            _errorMessage.value = "Speak or type a prompt before sending to NOVA."
            return
        }
        if (_isProcessing.value) return

        voiceAssistantService.stopSpeaking()
        _errorMessage.value = null

        activeJob = viewModelScope.launch {
            _isProcessing.value = true
            _assistantReply.value = ""

            try {
                val convId = voiceConversationId ?: conversationRepository.createConversation(
                    title = "Voice: ${prompt.take(36)}",
                    preview = prompt
                ).also { voiceConversationId = it }

                val history = messageRepository.getMessagesOnce(convId)
                messageRepository.insertMessage(
                    ChatMessage(
                        conversationId = convId,
                        role = MessageRole.USER,
                        content = prompt
                    )
                )
                conversationRepository.updatePreview(convId, prompt)

                var finalReply = ""
                geminiAiService.streamChatReply(
                    historyMessages = history,
                    userPrompt = prompt
                ).collect { event ->
                    when (event) {
                        AiStreamEvent.Thinking -> Unit
                        is AiStreamEvent.Streaming -> {
                            _assistantReply.value = event.accumulatedText
                        }
                        is AiStreamEvent.Completed -> {
                            finalReply = event.fullText
                            _assistantReply.value = finalReply
                        }
                    }
                }

                if (finalReply.isNotBlank()) {
                    messageRepository.insertMessage(
                        ChatMessage(
                            conversationId = convId,
                            role = MessageRole.MODEL,
                            content = finalReply
                        )
                    )
                    conversationRepository.updatePreview(convId, finalReply)

                    val lang = VoiceLanguage.fromTag(preferences.value.preferredVoiceLanguage)
                    voiceAssistantService.speak(finalReply, lang)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: AiServiceException) {
                _errorMessage.value = e.message
            } catch (e: Exception) {
                _errorMessage.value = e.localizedMessage ?: "Failed to process voice query."
            } finally {
                _isProcessing.value = false
            }
        }
    }

    fun speakReply() {
        val text = _assistantReply.value.trim()
        if (text.isNotEmpty()) {
            val lang = VoiceLanguage.fromTag(preferences.value.preferredVoiceLanguage)
            voiceAssistantService.speak(text, lang)
        }
    }

    fun stopSpeaking() {
        voiceAssistantService.stopSpeaking()
    }

    override fun onCleared() {
        super.onCleared()
        activeJob?.cancel()
        voiceAssistantService.cancelListening()
        voiceAssistantService.stopSpeaking()
    }
}
