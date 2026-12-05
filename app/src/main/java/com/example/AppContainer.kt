package com.example

import android.content.Context
import com.example.data.ai.GeminiAiService
import com.example.data.local.NovaDatabase
import com.example.data.preferences.UserPreferencesDataStore
import com.example.data.repository.AuthRepository
import com.example.data.repository.ConversationRepository
import com.example.data.repository.MessageRepository
import com.example.voice.VoiceAssistantService

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    private val database: NovaDatabase by lazy { NovaDatabase.getInstance(appContext) }

    val preferencesDataStore: UserPreferencesDataStore by lazy {
        UserPreferencesDataStore(appContext)
    }

    val conversationRepository: ConversationRepository by lazy {
        ConversationRepository(database.conversationDao())
    }

    val messageRepository: MessageRepository by lazy {
        MessageRepository(database.messageDao())
    }

    val geminiAiService: GeminiAiService by lazy {
        GeminiAiService(appContext)
    }

    val voiceAssistantService: VoiceAssistantService by lazy {
        VoiceAssistantService(appContext)
    }

    val authRepository: AuthRepository by lazy {
        AuthRepository(appContext)
    }
}
