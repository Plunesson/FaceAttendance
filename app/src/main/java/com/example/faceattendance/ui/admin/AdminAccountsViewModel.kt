package com.example.faceattendance.ui.admin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.faceattendance.data.model.Role
import com.example.faceattendance.data.model.UserProfile
import com.example.faceattendance.data.repository.AccountProvisioner
import com.example.faceattendance.data.repository.FaceTemplateRepository
import com.example.faceattendance.data.repository.UserRepository
import com.example.faceattendance.util.CredentialGenerator
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AccountsUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val showing: Role = Role.STUDENT,
    val students: List<UserProfile> = emptyList(),
    val teachers: List<UserProfile> = emptyList(),
    /** uids that have a face backup in this phone's Room */
    val enrolled: Set<String> = emptySet(),
    val busy: Boolean = false,
    val message: String? = null,
    val credentials: Credentials? = null,
    val credentialsTitle: String = ""
)

@HiltViewModel
class AdminAccountsViewModel @Inject constructor(
    private val users: UserRepository,
    private val faceTemplates: FaceTemplateRepository,
    private val provisioner: AccountProvisioner
) : ViewModel() {

    private val _state = MutableStateFlow(AccountsUiState())
    val state: StateFlow<AccountsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            faceTemplates.observeEnrolledUids().collect { uids -> _state.update { it.copy(enrolled = uids) } }
        }
        uploadLegacyFacesInBackground()
        refresh()
    }

    /**
     * One-way migration: faces registered on this phone before cloud storage existed are uploaded to
     * Firestore (faces already in the cloud are skipped). Teachers read ONLY from the cloud, so
     * without this those students would never be recognized. Nothing is downloaded into Room.
     * Failures (offline) are ignored and retried the next time this screen opens.
     */
    private fun uploadLegacyFacesInBackground() {
        viewModelScope.launch {
            try {
                faceTemplates.uploadLocalOnlyFacesToCloud()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // background only
            }
        }
    }

    fun refresh() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val students = users.listByRole(Role.STUDENT)
                val teachers = users.listByRole(Role.TEACHER)
                _state.update { it.copy(loading = false, students = students, teachers = teachers) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.message ?: "Could not load accounts.") }
            }
        }
    }

    fun show(role: Role) = _state.update { it.copy(showing = role) }

    fun createTeacher(name: String, email: String) {
        val cleanEmail = email.trim()
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            try {
                val password = CredentialGenerator.temporaryPassword()
                provisioner.withNewAuthUser(cleanEmail, password) { uid ->
                    users.createProfile(uid, Role.TEACHER, name.trim(), null)
                }
                _state.update {
                    it.copy(
                        busy = false,
                        credentials = Credentials(cleanEmail, password),
                        credentialsTitle = "Teacher account created"
                    )
                }
                refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (e: FirebaseAuthUserCollisionException) {
                _state.update { it.copy(busy = false, message = "That email already has an account.") }
            } catch (e: Exception) {
                _state.update { it.copy(busy = false, message = "Could not create teacher: ${e.message}") }
            }
        }
    }

    /**
     * Removes the Firestore profile and the face template (this phone's backup and the cloud copy).
     * The Firebase Auth login itself cannot be deleted from a client app; without a profile it can
     * no longer sign in to this app.
     */
    fun deleteAccount(profile: UserProfile) {
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            try {
                users.deleteProfile(profile.uid)
                faceTemplates.delete(profile.uid)
                _state.update { it.copy(busy = false, message = "${profile.name} removed.") }
                refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(busy = false, message = "Could not delete: ${e.message}") }
            }
        }
    }

    fun consumeMessage() = _state.update { it.copy(message = null) }
    fun dismissCredentials() = _state.update { it.copy(credentials = null) }
}
