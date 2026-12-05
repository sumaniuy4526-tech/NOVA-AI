package com.example.data.repository

import com.example.data.local.dao.MessageDao
import com.example.data.local.entity.ChatMessage
import kotlinx.coroutines.flow.Flow

class MessageRepository(
    private val messageDao: MessageDao
) {
    fun observeMessages(conversationId: Long): Flow<List<ChatMessage>> =
        messageDao.getMessagesForConversation(conversationId)

    suspend fun getMessagesOnce(conversationId: Long): List<ChatMessage> =
        messageDao.getMessagesForConversationOnce(conversationId)

    suspend fun insertMessage(message: ChatMessage): Long =
        messageDao.insertMessage(message)

    suspend fun updateMessage(message: ChatMessage) {
        messageDao.updateMessage(message)
    }

    suspend fun deleteMessageById(id: Long) {
        messageDao.deleteMessageById(id)
    }

    suspend fun deleteMessagesFrom(conversationId: Long, fromMessageId: Long) {
        messageDao.deleteMessagesFrom(conversationId, fromMessageId)
    }
}
