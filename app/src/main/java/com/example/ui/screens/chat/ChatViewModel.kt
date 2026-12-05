package com.example.ui.screens.chat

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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(
    initialConversationId: Long?,
    private val conversationRepository: ConversationRepository,
    private val messageRepository: MessageRepository,
    private val geminiAiService: GeminiAiService,
    private val voiceAssistantService: VoiceAssistantService,
    private val preferencesDataStore: UserPreferencesDataStore
) : ViewModel() {

    private val _currentConversationId = MutableStateFlow(initialConversationId?.takeIf { it > 0L })
    val currentConversationId: StateFlow<Long?> = _currentConversationId.asStateFlow()

    val conversationTitle: StateFlow<String> = _currentConversationId
        .flatMapLatest { id ->
            if (id == null) flowOf("NOVA AI")
            else conversationRepository.observeConversation(id).map { it?.title ?: "NOVA AI" }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), "NOVA AI")

    val messages: StateFlow<List<ChatMessage>> = _currentConversationId
        .flatMapLatest { id ->
            if (id == null) flowOf(emptyList())
            else messageRepository.observeMessages(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val preferences: StateFlow<UserPreferences> = preferencesDataStore.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UserPreferences())

    val speechState: StateFlow<SpeechRecognitionState> = voiceAssistantService.speechState
    val ttsState: StateFlow<TtsPlaybackState> = voiceAssistantService.ttsState

    private val _inputText = MutableStateFlow("")
    val inputText: StateFlow<String> = _inputText.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _streamingText = MutableStateFlow<String?>(null)
    val streamingText: StateFlow<String?> = _streamingText.asStateFlow()

    private val _errorBanner = MutableStateFlow<String?>(null)
    val errorBanner: StateFlow<String?> = _errorBanner.asStateFlow()

    private val _speakingMessageId = MutableStateFlow<Long?>(null)
    val speakingMessageId: StateFlow<Long?> = _speakingMessageId.asStateFlow()

    private var activeGenerationJob: Job? = null

    init {
        viewModelScope.launch {
            preferencesDataStore.preferencesFlow.collect { prefs ->
                voiceAssistantService.setSpeechSpeed(prefs.speechSpeed)
            }
        }
        viewModelScope.launch {
            voiceAssistantService.speechState.collect { state ->
                when (state) {
                    is SpeechRecognitionState.Result -> {
                        val existing = _inputText.value.trim()
                        _inputText.value = if (existing.isEmpty()) {
                            state.text
                        } else {
                            "$existing ${state.text}"
                        }
                        voiceAssistantService.resetSpeechState()
                    }
                    is SpeechRecognitionState.Error -> {
                        _errorBanner.value = state.message
                    }
                    else -> Unit
                }
            }
        }
        viewModelScope.launch {
            voiceAssistantService.ttsState.collect { state ->
                if (state !is TtsPlaybackState.Speaking) {
                    _speakingMessageId.value = null
                }
                if (state is TtsPlaybackState.Error) {
                    _errorBanner.value = state.message
                }
            }
        }
    }

    fun openConversation(conversationId: Long) {
        if (conversationId > 0L && conversationId != _currentConversationId.value) {
            activeGenerationJob?.cancel()
            voiceAssistantService.stopSpeaking()
            _isLoading.value = false
            _streamingText.value = null
            _errorBanner.value = null
            _currentConversationId.value = conversationId
        }
    }

    fun startNewChat() {
        activeGenerationJob?.cancel()
        voiceAssistantService.stopSpeaking()
        _isLoading.value = false
        _streamingText.value = null
        _errorBanner.value = null
        _currentConversationId.value = null
    }

    fun updateInputText(text: String) {
        _inputText.value = text
        if (_errorBanner.value != null && text.isNotBlank()) {
            _errorBanner.value = null
        }
    }

    fun dismissErrorBanner() {
        _errorBanner.value = null
    }

    fun sendPrompt(overridePrompt: String? = null) {
        val prompt = (overridePrompt ?: _inputText.value).trim()
        if (prompt.isEmpty()) {
            _errorBanner.value = "Please type a message or use voice input first."
            return
        }
        if (_isLoading.value) return

        _errorBanner.value = null
        if (overridePrompt == null) {
            _inputText.value = ""
        }
        voiceAssistantService.stopSpeaking()

        activeGenerationJob = viewModelScope.launch {
            _isLoading.value = true
            _streamingText.value = null
            var convId = _currentConversationId.value

            try {
                if (convId == null) {
                    val title = prompt.replace('\n', ' ').trim().take(48)
                    convId = conversationRepository.createConversation(
                        title = title,
                        preview = prompt
                    )
                    _currentConversationId.value = convId
                }

                val existingHistory = messageRepository.getMessagesOnce(convId)

                messageRepository.insertMessage(
                    ChatMessage(
                        conversationId = convId,
                        role = MessageRole.USER,
                        content = prompt
                    )
                )
                conversationRepository.updatePreview(convId, prompt)

                streamAndPersistReply(
                    conversationId = convId,
                    history = existingHistory,
                    userPrompt = prompt
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _errorBanner.value = e.localizedMessage ?: "Failed to save or send message."
            } finally {
                _isLoading.value = false
                _streamingText.value = null
            }
        }
    }

    fun retryMessage(failedModelMessage: ChatMessage) {
        if (_isLoading.value) return
        val convId = failedModelMessage.conversationId

        activeGenerationJob = viewModelScope.launch {
            _isLoading.value = true
            _streamingText.value = null
            _errorBanner.value = null

            try {
                val allMessages = messageRepository.getMessagesOnce(convId)
                val failedIndex = allMessages.indexOfFirst { it.id == failedModelMessage.id }
                val userPromptMessage = if (failedIndex > 0) {
                    allMessages.subList(0, failedIndex).lastOrNull { it.role == MessageRole.USER }
                } else {
                    allMessages.lastOrNull { it.role == MessageRole.USER }
                }

                if (userPromptMessage == null) {
                    _errorBanner.value = "Could not find the original prompt to retry."
                    return@launch
                }

                messageRepository.deleteMessagesFrom(convId, failedModelMessage.id)
                val historyBeforePrompt = allMessages.filter {
                    it.id < userPromptMessage.id && !it.isError
                }

                streamAndPersistReply(
                    conversationId = convId,
                    history = historyBeforePrompt,
                    userPrompt = userPromptMessage.content
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _errorBanner.value = e.localizedMessage ?: "Retry failed."
            } finally {
                _isLoading.value = false
                _streamingText.value = null
            }
        }
    }

    fun regenerateResponse(modelMessage: ChatMessage) {
        if (_isLoading.value) return
        val convId = modelMessage.conversationId

        activeGenerationJob = viewModelScope.launch {
            _isLoading.value = true
            _streamingText.value = null
            _errorBanner.value = null
            voiceAssistantService.stopSpeaking()

            try {
                val allMessages = messageRepository.getMessagesOnce(convId)
                val targetIndex = allMessages.indexOfFirst { it.id == modelMessage.id }
                val userPromptMessage = if (targetIndex > 0) {
                    allMessages.subList(0, targetIndex).lastOrNull { it.role == MessageRole.USER }
                } else {
                    null
                }

                if (userPromptMessage == null) {
                    _errorBanner.value = "No user message found to regenerate from."
                    return@launch
                }

                messageRepository.deleteMessagesFrom(convId, modelMessage.id)
                val historyBeforePrompt = allMessages.filter {
                    it.id < userPromptMessage.id && !it.isError
                }

                streamAndPersistReply(
                    conversationId = convId,
                    history = historyBeforePrompt,
                    userPrompt = userPromptMessage.content
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _errorBanner.value = e.localizedMessage ?: "Failed to regenerate response."
            } finally {
                _isLoading.value = false
                _streamingText.value = null
            }
        }
    }

    private suspend fun streamAndPersistReply(
        conversationId: Long,
        history: List<ChatMessage>,
        userPrompt: String
    ) {
        try {
            var finalReply = ""
            geminiAiService.streamChatReply(
                historyMessages = history,
                userPrompt = userPrompt
            ).collect { event ->
                when (event) {
                    AiStreamEvent.Thinking -> {
                        _streamingText.value = null
                    }
                    is AiStreamEvent.Streaming -> {
                        _streamingText.value = event.accumulatedText
                    }
                    is AiStreamEvent.Completed -> {
                        finalReply = event.fullText
                    }
                }
            }

            if (finalReply.isNotBlank()) {
                val savedId = messageRepository.insertMessage(
                    ChatMessage(
                        conversationId = conversationId,
                        role = MessageRole.MODEL,
                        content = finalReply
                    )
                )
                conversationRepository.updatePreview(conversationId, finalReply)

                if (preferences.value.voiceResponseEnabled) {
                    val lang = VoiceLanguage.fromTag(preferences.value.preferredVoiceLanguage)
                    _speakingMessageId.value = savedId
                    voiceAssistantService.speak(finalReply, lang)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: AiServiceException) {
            messageRepository.insertMessage(
                ChatMessage(
                    conversationId = conversationId,
                    role = MessageRole.MODEL,
                    content = e.message ?: "Unable to get response from NOVA.",
                    isError = true,
                    errorMessage = e.message
                )
            )
        } catch (e: Exception) {
            messageRepository.insertMessage(
                ChatMessage(
                    conversationId = conversationId,
                    role = MessageRole.MODEL,
                    content = e.localizedMessage ?: "Unexpected error occurred.",
                    isError = true,
                    errorMessage = e.localizedMessage
                )
            )
        }
    }

    fun startVoiceInput() {
        val lang = VoiceLanguage.fromTag(preferences.value.preferredVoiceLanguage)
        voiceAssistantService.startListening(lang)
    }

    fun stopVoiceInput() {
        voiceAssistantService.stopListening()
    }

    fun cancelVoiceInput() {
        voiceAssistantService.cancelListening()
    }

    fun toggleSpeakMessage(message: ChatMessage) {
        if (_speakingMessageId.value == message.id && ttsState.value is TtsPlaybackState.Speaking) {
            voiceAssistantService.stopSpeaking()
            _speakingMessageId.value = null
        } else {
            val lang = VoiceLanguage.fromTag(preferences.value.preferredVoiceLanguage)
            _speakingMessageId.value = message.id
            voiceAssistantService.speak(message.content, lang)
        }
    }

    fun stopSpeaking() {
        voiceAssistantService.stopSpeaking()
        _speakingMessageId.value = null
    }

    fun selectVoiceLanguage(language: VoiceLanguage) {
        viewModelScope.launch {
            preferencesDataStore.setPreferredVoiceLanguage(language.tag)
        }
    }
}
