package com.example.ui.screens.splash

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.preferences.UserPreferencesDataStore
import com.example.data.repository.AuthRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

enum class SplashNextDestination {
    LOADING,
    ONBOARDING,
    CHAT
}

class SplashViewModel(
    private val preferencesDataStore: UserPreferencesDataStore,
    private val authRepository: AuthRepository
) : ViewModel() {

    private val _destination = MutableStateFlow(SplashNextDestination.LOADING)
    val destination: StateFlow<SplashNextDestination> = _destination.asStateFlow()

    init {
        viewModelScope.launch {
            val prefs = preferencesDataStore.preferencesFlow.first()
            // Optional silent Google Sign-In attempt if user previously authorized
            authRepository.attemptSilentSignIn()
            delay(1300L)
            _destination.value = if (prefs.onboardingCompleted) {
                SplashNextDestination.CHAT
            } else {
                SplashNextDestination.ONBOARDING
            }
        }
    }
}
