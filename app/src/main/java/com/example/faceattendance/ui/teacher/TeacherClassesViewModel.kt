package com.example.faceattendance.ui.teacher

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.faceattendance.data.model.Classroom
import com.example.faceattendance.data.repository.ClassroomRepository
import com.google.firebase.auth.FirebaseAuth
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ClassesUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val classes: List<Classroom> = emptyList(),
    val busy: Boolean = false,
    val message: String? = null
)

@HiltViewModel
class TeacherClassesViewModel @Inject constructor(
    private val classrooms: ClassroomRepository,
    private val auth: FirebaseAuth
) : ViewModel() {

    private val _state = MutableStateFlow(ClassesUiState())
    val state: StateFlow<ClassesUiState> = _state.asStateFlow()

    /** Reloads the list. Shows the full-screen spinner only while there is nothing to show yet. */
    fun refresh() {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            _state.update { it.copy(loading = false, error = "You are signed out.") }
            return
        }
        _state.update { it.copy(loading = it.classes.isEmpty(), error = null) }
        viewModelScope.launch {
            try {
                val list = classrooms.listForTeacher(uid)
                _state.update { it.copy(loading = false, classes = list, error = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.message ?: "Could not load classrooms.") }
            }
        }
    }

    fun create(name: String) {
        val uid = auth.currentUser?.uid ?: return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            try {
                classrooms.create(uid, name.trim())
                _state.update { it.copy(busy = false, message = "Classroom created.") }
                refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(busy = false, message = "Could not create classroom: ${e.message}") }
            }
        }
    }

    fun delete(classroom: Classroom) {
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            try {
                classrooms.delete(classroom.id)
                _state.update { it.copy(busy = false, message = "Deleted ${classroom.name}.") }
                refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(busy = false, message = "Could not delete: ${e.message}") }
            }
        }
    }

    fun consumeMessage() = _state.update { it.copy(message = null) }
}
