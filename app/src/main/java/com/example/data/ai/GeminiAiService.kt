package com.example.data.ai

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.example.data.local.entity.ChatMessage
import com.example.data.local.entity.MessageRole
import com.example.domain.model.AiStreamEvent
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseStoppedException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout

private const val TAG = "GeminiAiService"
private const val PRIMARY_MODEL_NAME = "gemini-4-hydrogen"
private const val FALLBACK_MODEL_NAME = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val NOVA_SYSTEM_INSTRUCTION = content {
    text(
        "You are NOVA, a friendly, intelligent, helpful AI assistant. " +
            "Answer clearly and accurately. Support English, Bengali, and Hindi. " +
            "Respond in the language used by the user whenever possible. " +
            "Be conversational, respectful, and concise. " +
            "Never pretend to have performed an action you have not performed."
    )
}

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

class AiServiceException(
    message: String,
    val isRetryable: Boolean = true,
    cause: Throwable? = null
) : Exception(message, cause)

class GeminiAiService(
    private val context: Context
) {
    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = NOVA_SYSTEM_INSTRUCTION
        )

    private val primaryModel: GenerativeModel by lazy {
        createModel(modelName = PRIMARY_MODEL_NAME, level = ThinkingLevel.LOW)
    }

    private val fallbackModel: GenerativeModel by lazy {
        createModel(modelName = FALLBACK_MODEL_NAME, level = ThinkingLevel.MINIMAL)
    }

    fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val network = cm.activeNetwork ?: return false
        val capabilities = cm.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    fun streamChatReply(
        historyMessages: List<ChatMessage>,
        userPrompt: String
    ): Flow<AiStreamEvent> = flow {
        val trimmedPrompt = userPrompt.trim()
        if (trimmedPrompt.isEmpty()) {
            throw AiServiceException("Please enter a message before sending.", isRetryable = false)
        }
        if (!isNetworkAvailable()) {
            throw AiServiceException(
                "No internet connection detected. Check your network and try again.",
                isRetryable = true
            )
        }

        val mappedHistory: List<Content> = historyMessages
            .filter { !it.isError && it.content.isNotBlank() }
            .takeLast(24)
            .map { msg ->
                val role = if (msg.role == MessageRole.USER) "user" else "model"
                content(role) { text(msg.content) }
            }

        emit(AiStreamEvent.Thinking)

        val fullText = try {
            runWithFallback(
                primaryBlock = { model ->
                    val chat = model.startChat(history = mappedHistory)
                    val buffer = StringBuilder()
                    chat.sendMessageStream(trimmedPrompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            buffer.append(delta)
                            emit(AiStreamEvent.Streaming(buffer.toString()))
                        }
                    }
                    buffer.toString()
                },
                fallbackBlock = { model ->
                    val chat = model.startChat(history = mappedHistory)
                    val buffer = StringBuilder()
                    chat.sendMessageStream(trimmedPrompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            buffer.append(delta)
                            emit(AiStreamEvent.Streaming(buffer.toString()))
                        }
                    }
                    buffer.toString()
                }
            )
        } catch (e: CancellationException) {
            if (e is TimeoutCancellationException) {
                Log.e(TAG, "Gemini request timed out after fallback", e)
                throw AiServiceException(
                    "NOVA took too long to respond. Please tap Retry.",
                    isRetryable = true,
                    cause = e
                )
            }
            throw e
        } catch (e: AiServiceException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Gemini chat stream failed", e)
            throw mapException(e)
        }

        if (fullText.isBlank()) {
            throw AiServiceException(
                "NOVA returned an empty response. Please try again.",
                isRetryable = true
            )
        }

        emit(AiStreamEvent.Completed(fullText))
    }

    private suspend fun <T> runWithFallback(
        primaryBlock: suspend (GenerativeModel) -> T,
        fallbackBlock: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { primaryBlock(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; switching to fallback", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; switching to fallback", e)
        }

        return withTimeout(FALLBACK_TIMEOUT_MS) { fallbackBlock(fallbackModel) }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private fun mapException(e: Exception): AiServiceException {
        val rawMessage = e.message.orEmpty()
        val lower = rawMessage.lowercase()

        return when {
            e is QuotaExceededException || "429" in lower || "quota" in lower || "rate limit" in lower ->
                AiServiceException(
                    "Rate limit reached. Please wait a few seconds and tap Retry.",
                    isRetryable = true,
                    cause = e
                )

            e is RequestTimeoutException || "timeout" in lower || "deadline exceeded" in lower ->
                AiServiceException(
                    "Request timed out. Please check your connection and try again.",
                    isRetryable = true,
                    cause = e
                )

            e is ResponseStoppedException ->
                AiServiceException(
                    "Response was stopped early by safety or token limits. Try rephrasing your prompt.",
                    isRetryable = true,
                    cause = e
                )

            "app check" in lower || "403" in lower ->
                AiServiceException(
                    "Firebase App Check verification failed (HTTP 403). Please relaunch the app or verify Firebase configuration.",
                    isRetryable = false,
                    cause = e
                )

            "unable to resolve host" in lower || "network" in lower || "socket" in lower || "connect" in lower ->
                AiServiceException(
                    "Network error while contacting NOVA. Please check your internet connection.",
                    isRetryable = true,
                    cause = e
                )

            else ->
                AiServiceException(
                    e.localizedMessage?.takeIf { it.isNotBlank() }
                        ?: "Something went wrong while generating a response.",
                    isRetryable = true,
                    cause = e
                )
        }
    }
}
