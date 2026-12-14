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

data class ChangePasswordUiState(
    val current: String = "",
    val newPassword: String = "",
    val confirm: String = "",
    val loading: Boolean = false,
    val error: String? = null
)

object PasswordRules {
    const val MIN_LENGTH = 8

    /** Returns an error message, or null if the new password is acceptable. */
    fun validate(current: String, new: String, confirm: String): String? = when {
        current.isEmpty() -> "Enter your current password."
        new.length < MIN_LENGTH -> "New password must be at least $MIN_LENGTH characters."
        !new.any { it.isLetter() } || !new.any { it.isDigit() } ->
            "Use at least one letter and one number."
        new == current -> "New password must differ from the current one."
        new != confirm -> "Passwords do not match."
        else -> null
    }
}

@HiltViewModel
class ChangePasswordViewModel @Inject constructor(
    private val repository: AuthRepository
) : ViewModel() {

    private val _state = MutableStateFlow(ChangePasswordUiState())
    val state: StateFlow<ChangePasswordUiState> = _state.asStateFlow()

    private val _done = Channel<UserProfile>(Channel.BUFFERED)
    /** One-shot event: emitted with the refreshed profile after a successful change. */
    val done = _done.receiveAsFlow()

    fun onCurrentChange(v: String) = _state.update { it.copy(current = v, error = null) }
    fun onNewChange(v: String) = _state.update { it.copy(newPassword = v, error = null) }
    fun onConfirmChange(v: String) = _state.update { it.copy(confirm = v, error = null) }

    fun submit() {
        val s = _state.value
        if (s.loading) return
        PasswordRules.validate(s.current, s.newPassword, s.confirm)?.let { msg ->
            _state.update { it.copy(error = msg) }
            return
        }
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            repository.changePassword(s.current, s.newPassword).fold(
                onSuccess = { profile ->
                    _state.update { ChangePasswordUiState() }
                    _done.send(profile)
                },
                onFailure = { e ->
                    _state.update { it.copy(loading = false, error = e.message ?: "Could not change password.") }
                }
            )
        }
    }

    fun signOut() = repository.signOut()
}
