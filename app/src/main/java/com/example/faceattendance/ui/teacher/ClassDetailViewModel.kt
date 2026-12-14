package com.example.faceattendance.ui.teacher

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.faceattendance.data.model.Classroom
import com.example.faceattendance.data.model.Role
import com.example.faceattendance.data.model.UserProfile
import com.example.faceattendance.data.repository.ClassroomRepository
import com.example.faceattendance.data.repository.SessionRepository
import com.example.faceattendance.data.repository.UserRepository
import com.google.firebase.auth.FirebaseAuth
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class MemberRow(val uid: String, val name: String, val rollNo: String?)

data class ClassDetailUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val classroom: Classroom? = null,
    val members: List<MemberRow> = emptyList(),
    /** every student account (used by the add-student search) */
    val allStudents: List<UserProfile> = emptyList(),
    val busy: Boolean = false,
    val startingSession: Boolean = false,
    val message: String? = null
)

@HiltViewModel
class ClassDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val classrooms: ClassroomRepository,
    private val users: UserRepository,
    private val sessions: SessionRepository,
    private val auth: FirebaseAuth
) : ViewModel() {

    private val classId: String = savedStateHandle.get<String>("classId").orEmpty()

    private val _state = MutableStateFlow(ClassDetailUiState())
    val state: StateFlow<ClassDetailUiState> = _state.asStateFlow()

    private val _sessionStarted = Channel<String>(Channel.BUFFERED)
    /** One-shot: emits the new sessionId after the session document was created. */
    val sessionStarted = _sessionStarted.receiveAsFlow()

    fun refresh() {
        _state.update { it.copy(loading = it.classroom == null, error = null) }
        viewModelScope.launch {
            try {
                val classroom = classrooms.get(classId)
                if (classroom == null) {
                    _state.update { it.copy(loading = false, error = "This classroom no longer exists.") }
                    return@launch
                }
                val students = users.listByRole(Role.STUDENT)
                _state.update {
                    it.copy(
                        loading = false,
                        classroom = classroom,
                        allStudents = students,
                        members = buildMembers(classroom.studentIds, students)
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.message ?: "Could not load the classroom.") }
            }
        }
    }

    fun addStudent(student: UserProfile) {
        val current = _state.value.classroom ?: return
        if (student.uid in current.studentIds) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            try {
                classrooms.addStudent(classId, student.uid)
                _state.update { s ->
                    val updated = current.copy(studentIds = current.studentIds + student.uid)
                    s.copy(
                        busy = false,
                        classroom = updated,
                        members = buildMembers(updated.studentIds, s.allStudents),
                        message = "${student.name} added."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(busy = false, message = "Could not add student: ${e.message}") }
            }
        }
    }

    fun removeStudent(uid: String) {
        val current = _state.value.classroom ?: return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            try {
                classrooms.removeStudent(classId, uid)
                _state.update { s ->
                    val updated = current.copy(studentIds = current.studentIds - uid)
                    s.copy(
                        busy = false,
                        classroom = updated,
                        members = buildMembers(updated.studentIds, s.allStudents),
                        message = "Student removed."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(busy = false, message = "Could not remove student: ${e.message}") }
            }
        }
    }

    fun startSession() {
        val teacherUid = auth.currentUser?.uid
        val classroom = _state.value.classroom
        if (teacherUid == null || classroom == null) return
        if (classroom.studentIds.isEmpty()) {
            _state.update { it.copy(message = "Add at least one student first.") }
            return
        }
        if (_state.value.startingSession) return
        _state.update { it.copy(startingSession = true) }
        viewModelScope.launch {
            try {
                val sessionId = sessions.startSession(classId, teacherUid)
                _state.update { it.copy(startingSession = false) }
                _sessionStarted.send(sessionId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(startingSession = false, message = "Could not start session: ${e.message}") }
            }
        }
    }

    fun consumeMessage() = _state.update { it.copy(message = null) }

    private fun buildMembers(ids: List<String>, students: List<UserProfile>): List<MemberRow> {
        val byUid = students.associateBy { it.uid }
        return ids.map { id ->
            val p = byUid[id]
            MemberRow(id, p?.name?.ifBlank { null } ?: "(removed student)", p?.rollNo)
        }.sortedBy { it.name.lowercase() }
    }
}
