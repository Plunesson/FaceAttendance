package com.example.faceattendance.ui.admin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.faceattendance.data.repository.UserRepository
import com.example.faceattendance.ml.FaceEmbedder
import com.example.faceattendance.util.CredentialGenerator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class RegisterFormState(
    val name: String = "",
    val rollNo: String = "",
    val checking: Boolean = false,
    val error: String? = null,
    val modelMissing: Boolean = false
)

@HiltViewModel
class AdminRegisterViewModel @Inject constructor(
    private val users: UserRepository,
    embedder: FaceEmbedder
) : ViewModel() {

    private val _state = MutableStateFlow(RegisterFormState(modelMissing = !embedder.isModelAvailable()))
    val state: StateFlow<RegisterFormState> = _state.asStateFlow()

    fun onName(v: String) = _state.update { it.copy(name = v, error = null) }
    fun onRollNo(v: String) = _state.update { it.copy(rollNo = v, error = null) }

    /** Validates the form and that the roll no is unused, then calls [onReady] to open the scanner. */
    fun proceed(onReady: (name: String, rollNo: String) -> Unit) {
        val s = _state.value
        if (s.checking) return
        val name = s.name.trim()
        val rollNo = s.rollNo.trim()
        when {
            name.isEmpty() -> return fail("Enter the student's name.")
            rollNo.isEmpty() -> return fail("Enter the roll number.")
            !CredentialGenerator.isValidRollNo(rollNo) ->
                return fail("Roll no may contain only letters, digits, '.', '_' and '-' (max 32).")
        }
        _state.update { it.copy(checking = true, error = null) }
        viewModelScope.launch {
            try {
                if (users.rollNoExists(rollNo)) {
                    _state.update { it.copy(checking = false, error = "Roll no $rollNo is already registered. Use Accounts → Update face instead.") }
                } else {
                    _state.update { it.copy(checking = false) }
                    onReady(name, rollNo)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(checking = false, error = "Could not check the roll number: ${e.message}") }
            }
        }
    }

    /** Clears the form after a completed registration. */
    fun reset() = _state.update { RegisterFormState(modelMissing = it.modelMissing) }

    private fun fail(msg: String) {
        _state.update { it.copy(error = msg) }
    }
}
