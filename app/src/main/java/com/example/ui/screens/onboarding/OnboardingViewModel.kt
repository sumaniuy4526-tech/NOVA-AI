package com.example.ui.screens.onboarding

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.preferences.UserPreferencesDataStore
import com.example.data.repository.AuthRepository
import com.example.data.repository.AuthResult
import com.example.domain.model.AuthUser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class OnboardingViewModel(
    private val preferencesDataStore: UserPreferencesDataStore,
    private val authRepository: AuthRepository
) : ViewModel() {

    val currentUser: StateFlow<AuthUser?> = authRepository.currentUser
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    private val _isSigningIn = MutableStateFlow(false)
    val isSigningIn: StateFlow<Boolean> = _isSigningIn.asStateFlow()

    private val _authError = MutableStateFlow<String?>(null)
    val authError: StateFlow<String?> = _authError.asStateFlow()

    fun signInWithGoogle(activityContext: Context, onSuccess: () -> Unit = {}) {
        if (_isSigningIn.value) return
        viewModelScope.launch {
            _isSigningIn.value = true
            _authError.value = null
            when (val result = authRepository.signInWithGoogle(activityContext)) {
                is AuthResult.Success -> {
                    _isSigningIn.value = false
                    onSuccess()
                }
                is AuthResult.Cancelled -> {
                    _isSigningIn.value = false
                }
                is AuthResult.Error -> {
                    _isSigningIn.value = false
                    _authError.value = result.message
                }
            }
        }
    }

    fun dismissError() {
        _authError.value = null
    }

    fun completeOnboarding(onCompleted: () -> Unit) {
        viewModelScope.launch {
            preferencesDataStore.setOnboardingCompleted(true)
            onCompleted()
        }
    }
}
