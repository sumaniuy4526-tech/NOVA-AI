package com.example.ui.navigation

import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.AppContainer
import com.example.ui.screens.chat.ChatScreen
import com.example.ui.screens.chat.ChatViewModel
import com.example.ui.screens.history.HistoryScreen
import com.example.ui.screens.history.HistoryViewModel
import com.example.ui.screens.onboarding.OnboardingScreen
import com.example.ui.screens.onboarding.OnboardingViewModel
import com.example.ui.screens.settings.SettingsScreen
import com.example.ui.screens.settings.SettingsViewModel
import com.example.ui.screens.splash.SplashScreen
import com.example.ui.screens.splash.SplashViewModel
import com.example.ui.screens.voice.VoiceScreen
import com.example.ui.screens.voice.VoiceViewModel
import kotlinx.serialization.Serializable

@Serializable
data object SplashRoute

@Serializable
data object OnboardingRoute

@Serializable
data class ChatRoute(val conversationId: Long? = null)

@Serializable
data object VoiceRoute

@Serializable
data object HistoryRoute

@Serializable
data object SettingsRoute

@Composable
fun NovaNavHost(
    appContainer: AppContainer,
    navController: NavHostController = rememberNavController()
) {
    NavHost(
        navController = navController,
        startDestination = SplashRoute
    ) {
        composable<SplashRoute> {
            val splashViewModel: SplashViewModel = viewModel(
                factory = viewModelFactory {
                    initializer {
                        SplashViewModel(
                            preferencesDataStore = appContainer.preferencesDataStore,
                            authRepository = appContainer.authRepository
                        )
                    }
                }
            )
            SplashScreen(
                viewModel = splashViewModel,
                onNavigateToOnboarding = {
                    navController.navigate(OnboardingRoute) {
                        popUpTo(SplashRoute) { inclusive = true }
                    }
                },
                onNavigateToChat = {
                    navController.navigate(ChatRoute()) {
                        popUpTo(SplashRoute) { inclusive = true }
                    }
                }
            )
        }

        composable<OnboardingRoute> {
            val onboardingViewModel: OnboardingViewModel = viewModel(
                factory = viewModelFactory {
                    initializer {
                        OnboardingViewModel(
                            preferencesDataStore = appContainer.preferencesDataStore,
                            authRepository = appContainer.authRepository
                        )
                    }
                }
            )
            OnboardingScreen(
                viewModel = onboardingViewModel,
                onContinueToChat = {
                    navController.navigate(ChatRoute()) {
                        popUpTo(OnboardingRoute) { inclusive = true }
                    }
                }
            )
        }

        composable<ChatRoute> { backStackEntry ->
            val route: ChatRoute = backStackEntry.toRoute()
            val chatViewModel: ChatViewModel = viewModel(
                key = "chat_${route.conversationId ?: "default"}",
                factory = viewModelFactory {
                    initializer {
                        ChatViewModel(
                            initialConversationId = route.conversationId,
                            conversationRepository = appContainer.conversationRepository,
                            messageRepository = appContainer.messageRepository,
                            geminiAiService = appContainer.geminiAiService,
                            voiceAssistantService = appContainer.voiceAssistantService,
                            preferencesDataStore = appContainer.preferencesDataStore
                        )
                    }
                }
            )
            ChatScreen(
                viewModel = chatViewModel,
                onNavigateToVoice = { navController.navigate(VoiceRoute) },
                onNavigateToHistory = { navController.navigate(HistoryRoute) },
                onNavigateToSettings = { navController.navigate(SettingsRoute) }
            )
        }

        composable<VoiceRoute> {
            val voiceViewModel: VoiceViewModel = viewModel(
                factory = viewModelFactory {
                    initializer {
                        VoiceViewModel(
                            conversationRepository = appContainer.conversationRepository,
                            messageRepository = appContainer.messageRepository,
                            geminiAiService = appContainer.geminiAiService,
                            voiceAssistantService = appContainer.voiceAssistantService,
                            preferencesDataStore = appContainer.preferencesDataStore
                        )
                    }
                }
            )
            VoiceScreen(
                viewModel = voiceViewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable<HistoryRoute> {
            val historyViewModel: HistoryViewModel = viewModel(
                factory = viewModelFactory {
                    initializer {
                        HistoryViewModel(
                            conversationRepository = appContainer.conversationRepository
                        )
                    }
                }
            )
            HistoryScreen(
                viewModel = historyViewModel,
                onNavigateBack = { navController.popBackStack() },
                onOpenConversation = { conversationId ->
                    navController.navigate(ChatRoute(conversationId = conversationId)) {
                        popUpTo(ChatRoute()) { inclusive = true }
                    }
                }
            )
        }

        composable<SettingsRoute> {
            val settingsViewModel: SettingsViewModel = viewModel(
                factory = viewModelFactory {
                    initializer {
                        SettingsViewModel(
                            preferencesDataStore = appContainer.preferencesDataStore,
                            conversationRepository = appContainer.conversationRepository,
                            authRepository = appContainer.authRepository,
                            voiceAssistantService = appContainer.voiceAssistantService
                        )
                    }
                }
            )
            SettingsScreen(
                viewModel = settingsViewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }
    }
}
