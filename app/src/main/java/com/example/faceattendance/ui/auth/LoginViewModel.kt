package com.example.faceattendance.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.faceattendance.data.model.UserProfile
import com.example.faceattendance.data.repository.AuthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LoginUiState(
    val email: String = "",
    val password: String = "",
    val loading: Boolean = false,
    val error: String? = null
)

@HiltViewModel
class LoginViewModel @Inject constructor(
    private val repository: AuthRepository
) : ViewModel() {

    private val _state = MutableStateFlow(LoginUiState())
    val state: StateFlow<LoginUiState> = _state.asStateFlow()

    private val _loggedIn = Channel<UserProfile>(Channel.BUFFERED)
    /** One-shot event: emitted once with the profile after a successful login. */
    val loggedIn = _loggedIn.receiveAsFlow()

    fun onEmailChange(value: String) = _state.update { it.copy(email = value, error = null) }
    fun onPasswordChange(value: String) = _state.update { it.copy(password = value, error = null) }

    fun submit() {
        val current = _state.value
        if (current.loading) return
        val email = current.email.trim()
        when {
            email.isEmpty() -> return fail("Enter your email.")
            !email.contains("@") -> return fail("Enter a valid email address.")
            current.password.isEmpty() -> return fail("Enter your password.")
        }
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            repository.signIn(email, current.password).fold(
                onSuccess = { profile ->
                    _state.update { it.copy(loading = false, password = "") }
                    _loggedIn.send(profile)
                },
                onFailure = { e ->
                    _state.update { it.copy(loading = false, error = e.message ?: "Login failed.") }
                }
            )
        }
    }

    private fun fail(message: String) {
        _state.update { it.copy(error = message) }
    }
}
