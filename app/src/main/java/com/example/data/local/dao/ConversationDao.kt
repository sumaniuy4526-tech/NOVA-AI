package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.local.entity.ChatConversation
import kotlinx.coroutines.flow.Flow

@Dao
interface ConversationDao {
    @Query("SELECT * FROM chat_conversations ORDER BY updatedAt DESC")
    fun getAllConversations(): Flow<List<ChatConversation>>

    @Query(
        """
        SELECT * FROM chat_conversations
        WHERE title LIKE '%' || :query || '%'
           OR lastMessagePreview LIKE '%' || :query || '%'
           OR id IN (
               SELECT DISTINCT conversationId FROM chat_messages
               WHERE content LIKE '%' || :query || '%'
           )
        ORDER BY updatedAt DESC
        """
    )
    fun searchConversations(query: String): Flow<List<ChatConversation>>

    @Query("SELECT * FROM chat_conversations WHERE id = :id LIMIT 1")
    fun observeConversationById(id: Long): Flow<ChatConversation?>

    @Query("SELECT * FROM chat_conversations WHERE id = :id LIMIT 1")
    suspend fun getConversationById(id: Long): ChatConversation?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertConversation(conversation: ChatConversation): Long

    @Update
    suspend fun updateConversation(conversation: ChatConversation)

    @Query("UPDATE chat_conversations SET title = :title, updatedAt = :updatedAt WHERE id = :id")
    suspend fun renameConversation(id: Long, title: String, updatedAt: Long = System.currentTimeMillis())

    @Query(
        "UPDATE chat_conversations SET lastMessagePreview = :preview, updatedAt = :updatedAt WHERE id = :id"
    )
    suspend fun updatePreview(id: Long, preview: String, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM chat_conversations WHERE id = :id")
    suspend fun deleteConversationById(id: Long)

    @Query("DELETE FROM chat_conversations")
    suspend fun deleteAllConversations()
}
