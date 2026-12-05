package com.example.data.repository

import com.example.data.local.dao.ConversationDao
import com.example.data.local.entity.ChatConversation
import kotlinx.coroutines.flow.Flow

class ConversationRepository(
    private val conversationDao: ConversationDao
) {
    fun getAllConversations(): Flow<List<ChatConversation>> = conversationDao.getAllConversations()

    fun searchConversations(query: String): Flow<List<ChatConversation>> {
        val trimmed = query.trim()
        return if (trimmed.isEmpty()) {
            conversationDao.getAllConversations()
        } else {
            conversationDao.searchConversations(trimmed)
        }
    }

    fun observeConversation(id: Long): Flow<ChatConversation?> =
        conversationDao.observeConversationById(id)

    suspend fun getConversation(id: Long): ChatConversation? =
        conversationDao.getConversationById(id)

    suspend fun createConversation(title: String, preview: String = ""): Long {
        val now = System.currentTimeMillis()
        val safeTitle = title.trim().ifEmpty { "New Conversation" }.take(60)
        return conversationDao.insertConversation(
            ChatConversation(
                title = safeTitle,
                lastMessagePreview = preview.take(120),
                createdAt = now,
                updatedAt = now
            )
        )
    }

    suspend fun renameConversation(id: Long, newTitle: String) {
        val trimmed = newTitle.trim()
        if (trimmed.isNotEmpty()) {
            conversationDao.renameConversation(id, trimmed.take(80))
        }
    }

    suspend fun updatePreview(id: Long, preview: String) {
        conversationDao.updatePreview(id, preview.replace('\n', ' ').trim().take(120))
    }

    suspend fun deleteConversation(id: Long) {
        conversationDao.deleteConversationById(id)
    }

    suspend fun clearAllConversations() {
        conversationDao.deleteAllConversations()
    }
}
