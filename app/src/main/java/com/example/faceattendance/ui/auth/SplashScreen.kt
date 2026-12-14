package com.example.faceattendance.ui.auth

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.faceattendance.data.model.UserProfile
import com.example.faceattendance.data.repository.AuthRepository
import com.example.faceattendance.ui.common.ErrorView
import com.example.faceattendance.ui.common.LoadingView
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface SessionState {
    data object Loading : SessionState
    data class Error(val message: String) : SessionState
    data object SignedOut : SessionState
    data class SignedIn(val profile: UserProfile) : SessionState
}

/** Resolves "is someone already signed in, and as which role?" at app start. */
@HiltViewModel
class SessionViewModel @Inject constructor(
    private val repository: AuthRepository
) : ViewModel() {

    private val _state = MutableStateFlow<SessionState>(SessionState.Loading)
    val state: StateFlow<SessionState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.value = SessionState.Loading
        viewModelScope.launch {
            repository.currentProfile().fold(
                onSuccess = { profile ->
                    _state.value = if (profile == null) SessionState.SignedOut else SessionState.SignedIn(profile)
                },
                onFailure = { e ->
                    _state.value = SessionState.Error(e.message ?: "Could not restore your session.")
                }
            )
        }
    }

    fun signOut() {
        repository.signOut()
        _state.value = SessionState.SignedOut
    }
}

@Composable
fun SplashScreen(
    onSignedOut: () -> Unit,
    onSignedIn: (UserProfile) -> Unit,
    viewModel: SessionViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(state) {
        when (val s = state) {
            SessionState.SignedOut -> onSignedOut()
            is SessionState.SignedIn -> onSignedIn(s.profile)
            else -> Unit
        }
    }

    when (val s = state) {
        is SessionState.Error -> ErrorView(
            message = s.message,
            onRetry = viewModel::load,
            secondaryLabel = "Sign out",
            onSecondary = viewModel::signOut
        )
        else -> LoadingView()
    }
}
