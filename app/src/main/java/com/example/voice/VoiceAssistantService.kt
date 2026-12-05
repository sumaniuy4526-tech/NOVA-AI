package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.domain.model.VoiceLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

private const val TAG = "VoiceAssistantService"

sealed interface SpeechRecognitionState {
    data object Idle : SpeechRecognitionState
    data class Listening(
        val partialText: String = "",
        val rmsLevel: Float = 0f
    ) : SpeechRecognitionState
    data class Result(val text: String) : SpeechRecognitionState
    data class Error(val message: String) : SpeechRecognitionState
}

sealed interface TtsPlaybackState {
    data object Initializing : TtsPlaybackState
    data object Ready : TtsPlaybackState
    data class Speaking(val utteranceId: String, val notice: String? = null) : TtsPlaybackState
    data class Error(val message: String) : TtsPlaybackState
}

class VoiceAssistantService(
    private val context: Context
) {
    private val appContext = context.applicationContext

    private val _speechState = MutableStateFlow<SpeechRecognitionState>(SpeechRecognitionState.Idle)
    val speechState: StateFlow<SpeechRecognitionState> = _speechState.asStateFlow()

    private val _ttsState = MutableStateFlow<TtsPlaybackState>(TtsPlaybackState.Initializing)
    val ttsState: StateFlow<TtsPlaybackState> = _ttsState.asStateFlow()

    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var isTtsInitialized = false
    private var currentSpeechSpeed = 1.0f

    init {
        initTextToSpeech()
    }

    fun isSpeechRecognitionAvailable(): Boolean {
        return SpeechRecognizer.isRecognitionAvailable(appContext)
    }

    fun startListening(language: VoiceLanguage) {
        if (!isSpeechRecognitionAvailable()) {
            _speechState.value = SpeechRecognitionState.Error(
                "Speech recognition service is unavailable on this device. Ensure Google Speech Services are installed."
            )
            return
        }

        try {
            destroyRecognizer()
            val recognizer = SpeechRecognizer.createSpeechRecognizer(appContext)
            speechRecognizer = recognizer

            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    _speechState.value = SpeechRecognitionState.Listening(partialText = "", rmsLevel = 0.1f)
                }

                override fun onBeginningOfSpeech() {
                    val current = _speechState.value as? SpeechRecognitionState.Listening
                    _speechState.value = SpeechRecognitionState.Listening(
                        partialText = current?.partialText.orEmpty(),
                        rmsLevel = 0.25f
                    )
                }

                override fun onRmsChanged(rmsdB: Float) {
                    val normalized = ((rmsdB + 2f) / 12f).coerceIn(0.05f, 1f)
                    val current = _speechState.value
                    if (current is SpeechRecognitionState.Listening) {
                        _speechState.value = current.copy(rmsLevel = normalized)
                    }
                }

                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() {
                    val current = _speechState.value
                    if (current is SpeechRecognitionState.Listening) {
                        _speechState.value = current.copy(rmsLevel = 0.05f)
                    }
                }

                override fun onError(error: Int) {
                    val msg = mapSpeechError(error)
                    Log.w(TAG, "SpeechRecognizer error ($error): $msg")
                    _speechState.value = SpeechRecognitionState.Error(msg)
                }

                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val text = matches?.firstOrNull()?.trim().orEmpty()
                    if (text.isNotEmpty()) {
                        _speechState.value = SpeechRecognitionState.Result(text)
                    } else {
                        _speechState.value = SpeechRecognitionState.Error(
                            "No speech was recognized. Please speak clearly and try again."
                        )
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val partial = matches?.firstOrNull()?.trim().orEmpty()
                    val current = _speechState.value
                    if (partial.isNotEmpty() && current is SpeechRecognitionState.Listening) {
                        _speechState.value = current.copy(partialText = partial)
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.tag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language.tag)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            }

            _speechState.value = SpeechRecognitionState.Listening()
            recognizer.startListening(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start SpeechRecognizer", e)
            _speechState.value = SpeechRecognitionState.Error(
                e.localizedMessage ?: "Unable to start microphone listening."
            )
        }
    }

    fun stopListening() {
        try {
            speechRecognizer?.stopListening()
        } catch (e: Exception) {
            Log.w(TAG, "Error stopping speech recognizer", e)
        }
    }

    fun cancelListening() {
        try {
            speechRecognizer?.cancel()
        } catch (e: Exception) {
            Log.w(TAG, "Error cancelling speech recognizer", e)
        } finally {
            _speechState.value = SpeechRecognitionState.Idle
        }
    }

    fun resetSpeechState() {
        _speechState.value = SpeechRecognitionState.Idle
    }

    fun setSpeechSpeed(speed: Float) {
        currentSpeechSpeed = speed.coerceIn(0.5f, 2.0f)
        if (isTtsInitialized) {
            textToSpeech?.setSpeechRate(currentSpeechSpeed)
        }
    }

    fun speak(text: String, preferredLanguage: VoiceLanguage = VoiceLanguage.ENGLISH) {
        val cleanText = cleanMarkdownForSpeech(text)
        if (cleanText.isBlank()) return

        val tts = textToSpeech
        if (tts == null || !isTtsInitialized) {
            _ttsState.value = TtsPlaybackState.Error(
                "Text-to-Speech engine is unavailable or still initializing."
            )
            initTextToSpeech()
            return
        }

        val targetLocale = detectLocaleForText(cleanText, preferredLanguage)
        val langResult = tts.setLanguage(targetLocale)
        var notice: String? = null

        if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
            Log.w(TAG, "TTS voice missing for locale $targetLocale, falling back to English/default")
            val fallbackResult = tts.setLanguage(Locale.US)
            if (fallbackResult == TextToSpeech.LANG_MISSING_DATA ||
                fallbackResult == TextToSpeech.LANG_NOT_SUPPORTED
            ) {
                _ttsState.value = TtsPlaybackState.Error(
                    "No voice data is installed for ${targetLocale.displayLanguage}. Install a TTS voice in Android Settings."
                )
                return
            }
            notice = "Voice pack for ${targetLocale.displayLanguage} isn't installed; using default voice."
        }

        tts.setSpeechRate(currentSpeechSpeed)
        val utteranceId = UUID.randomUUID().toString()
        _ttsState.value = TtsPlaybackState.Speaking(utteranceId, notice)

        val speakChunks = splitIntoSpeakableChunks(cleanText)
        speakChunks.forEachIndexed { index, chunk ->
            val queueMode = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            val chunkId = if (index == speakChunks.lastIndex) utteranceId else "${utteranceId}_$index"
            val result = tts.speak(chunk, queueMode, null, chunkId)
            if (result == TextToSpeech.ERROR) {
                _ttsState.value = TtsPlaybackState.Error("Failed to start speech playback.")
                return
            }
        }
    }

    fun stopSpeaking() {
        try {
            textToSpeech?.stop()
        } catch (e: Exception) {
            Log.w(TAG, "Error stopping TTS", e)
        } finally {
            if (isTtsInitialized) {
                _ttsState.value = TtsPlaybackState.Ready
            }
        }
    }

    fun release() {
        destroyRecognizer()
        try {
            textToSpeech?.stop()
            textToSpeech?.shutdown()
        } catch (e: Exception) {
            Log.w(TAG, "Error shutting down TTS", e)
        }
        textToSpeech = null
        isTtsInitialized = false
    }

    private fun initTextToSpeech() {
        _ttsState.value = TtsPlaybackState.Initializing
        try {
            textToSpeech?.shutdown()
            textToSpeech = TextToSpeech(appContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    isTtsInitialized = true
                    textToSpeech?.setSpeechRate(currentSpeechSpeed)
                    textToSpeech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) = Unit

                        override fun onDone(utteranceId: String?) {
                            val current = _ttsState.value
                            if (current is TtsPlaybackState.Speaking &&
                                (utteranceId == null || utteranceId == current.utteranceId)
                            ) {
                                _ttsState.value = TtsPlaybackState.Ready
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            _ttsState.value = TtsPlaybackState.Error("Voice playback encountered an error.")
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            _ttsState.value = TtsPlaybackState.Error("Voice playback error (code $errorCode).")
                        }
                    })
                    _ttsState.value = TtsPlaybackState.Ready
                } else {
                    isTtsInitialized = false
                    _ttsState.value = TtsPlaybackState.Error(
                        "Text-to-Speech initialization failed. Check system TTS settings."
                    )
                }
            }
        } catch (e: Exception) {
            isTtsInitialized = false
            Log.e(TAG, "Failed to initialize TextToSpeech", e)
            _ttsState.value = TtsPlaybackState.Error(
                e.localizedMessage ?: "Text-to-Speech unavailable on this device."
            )
        }
    }

    private fun destroyRecognizer() {
        try {
            speechRecognizer?.destroy()
        } catch (e: Exception) {
            Log.w(TAG, "Error destroying SpeechRecognizer", e)
        }
        speechRecognizer = null
    }

    private fun detectLocaleForText(text: String, preferred: VoiceLanguage): Locale {
        val hasBengali = text.any { it in '\u0980'..'\u09FF' }
        if (hasBengali) return Locale.forLanguageTag("bn-BD")

        val hasHindi = text.any { it in '\u0900'..'\u097F' }
        if (hasHindi) return Locale.forLanguageTag("hi-IN")

        return Locale.forLanguageTag(preferred.tag)
    }

    private fun cleanMarkdownForSpeech(raw: String): String {
        return raw
            .replace(Regex("```[\\s\\S]*?```"), " Code snippet omitted. ")
            .replace(Regex("`([^`]+)`"), "$1")
            .replace(Regex("\\*\\*([^*]+)\\*\\*"), "$1")
            .replace(Regex("\\*([^*]+)\\*"), "$1")
            .replace(Regex("^#{1,6}\\s*", RegexOption.MULTILINE), "")
            .replace(Regex("^[-*+]\\s+", RegexOption.MULTILINE), "")
            .replace(Regex("^>\\s*", RegexOption.MULTILINE), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun splitIntoSpeakableChunks(text: String, maxLen: Int = 3500): List<String> {
        if (text.length <= maxLen) return listOf(text)
        val chunks = mutableListOf<String>()
        var start = 0
        while (start < text.length) {
            var end = (start + maxLen).coerceAtMost(text.length)
            if (end < text.length) {
                val lastPeriod = text.lastIndexOf('.', end)
                if (lastPeriod > start + maxLen / 2) {
                    end = lastPeriod + 1
                }
            }
            chunks.add(text.substring(start, end).trim())
            start = end
        }
        return chunks
    }

    private fun mapSpeechError(errorCode: Int): String = when (errorCode) {
        SpeechRecognizer.ERROR_AUDIO -> "Microphone audio recording error."
        SpeechRecognizer.ERROR_CLIENT -> "Speech recognizer client error."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
            "Microphone permission is required for voice input."
        SpeechRecognizer.ERROR_NETWORK,
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            "Network error during speech recognition. Check your connection."
        SpeechRecognizer.ERROR_NO_MATCH ->
            "Didn't catch that. Tap the mic and speak clearly."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
            "Voice recognizer is busy. Please wait a moment and try again."
        SpeechRecognizer.ERROR_SERVER ->
            "Speech recognition server error. Try again shortly."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
            "No speech detected. Tap the mic to try again."
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
            "Selected voice language is not supported offline/online on this device."
        else -> "Speech recognition failed (code $errorCode). Please try again."
    }
}
