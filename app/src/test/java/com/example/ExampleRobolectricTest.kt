package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.NovaDatabase
import com.example.data.local.entity.ChatMessage
import com.example.data.local.entity.MessageRole
import com.example.data.preferences.UserPreferencesDataStore
import com.example.data.repository.ConversationRepository
import com.example.data.repository.MessageRepository
import com.example.domain.model.VoiceLanguage
import com.example.ui.screens.history.HistoryScreen
import com.example.ui.screens.history.HistoryViewModel
import com.example.ui.theme.NovaTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var database: NovaDatabase
    private lateinit var conversationRepository: ConversationRepository
    private lateinit var messageRepository: MessageRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, NovaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        conversationRepository = ConversationRepository(database.conversationDao())
        messageRepository = MessageRepository(database.messageDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `app name matches NOVA AI`() {
        val appName = context.getString(R.string.app_name)
        assertEquals("NOVA AI", appName)
    }

    @Test
    fun `room conversation and message repositories persist search rename and delete`() = runTest {
        val convId = conversationRepository.createConversation(
            title = "Kotlin Coroutines",
            preview = "How do flows work?"
        )
        messageRepository.insertMessage(
            ChatMessage(
                conversationId = convId,
                role = MessageRole.USER,
                content = "Explain StateFlow vs SharedFlow"
            )
        )
        messageRepository.insertMessage(
            ChatMessage(
                conversationId = convId,
                role = MessageRole.MODEL,
                content = "StateFlow holds state; SharedFlow broadcasts events."
            )
        )

        val messages = messageRepository.getMessagesOnce(convId)
        assertEquals(2, messages.size)

        val searchedByMessage = conversationRepository.searchConversations("SharedFlow").first()
        assertEquals(1, searchedByMessage.size)
        assertEquals(convId, searchedByMessage.first().id)

        conversationRepository.renameConversation(convId, "Android Flow Guide")
        val renamed = conversationRepository.getConversation(convId)
        assertEquals("Android Flow Guide", renamed?.title)

        conversationRepository.deleteConversation(convId)
        val remainingConversations = conversationRepository.getAllConversations().first()
        val remainingMessages = messageRepository.getMessagesOnce(convId)
        assertTrue(remainingConversations.isEmpty())
        assertTrue(remainingMessages.isEmpty())
    }

    @Test
    fun `preferences datastore updates and persists settings`() = runTest {
        val prefsStore = UserPreferencesDataStore(context)
        prefsStore.setDarkTheme(false)
        prefsStore.setVoiceResponseEnabled(false)
        prefsStore.setSpeechSpeed(1.5f)
        prefsStore.setPreferredVoiceLanguage(VoiceLanguage.BENGALI.tag)

        val prefs = prefsStore.preferencesFlow.first()
        assertEquals(false, prefs.darkTheme)
        assertEquals(false, prefs.voiceResponseEnabled)
        assertEquals(1.5f, prefs.speechSpeed, 0.01f)
        assertEquals(VoiceLanguage.BENGALI.tag, prefs.preferredVoiceLanguage)
    }

    @Test
    fun `history screen displays saved conversations`() = runTest {
        val convId = conversationRepository.createConversation(
            title = "Space Exploration",
            preview = "Tell me about Mars"
        )
        val viewModel = HistoryViewModel(conversationRepository)

        composeTestRule.setContent {
            NovaTheme(darkTheme = true) {
                HistoryScreen(
                    viewModel = viewModel,
                    onNavigateBack = {},
                    onOpenConversation = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("history_search_field").assertIsDisplayed()
        composeTestRule.onNodeWithTag("history_item_$convId").assertIsDisplayed()
        composeTestRule.onNodeWithText("Space Exploration").assertIsDisplayed()
    }
}
