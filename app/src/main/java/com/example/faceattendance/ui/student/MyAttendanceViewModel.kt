package com.example.faceattendance.ui.student

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.faceattendance.data.model.Classroom
import com.example.faceattendance.data.model.SessionInfo
import com.example.faceattendance.data.repository.ClassroomRepository
import com.example.faceattendance.data.repository.SessionRepository
import com.google.firebase.auth.FirebaseAuth
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** One session of a class from the student's point of view. */
data class SessionStatus(
    val session: SessionInfo,
    val marked: Boolean,
    /** "auto" or "manual" when marked */
    val markedBy: String?
)

data class ClassAttendance(
    val classroom: Classroom,
    val rows: List<SessionStatus>
) {
    val present: Int get() = rows.count { it.marked }
    val total: Int get() = rows.size
}

data class MyAttendanceUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val classes: List<ClassAttendance> = emptyList()
)

@HiltViewModel
class MyAttendanceViewModel @Inject constructor(
    private val classrooms: ClassroomRepository,
    private val sessions: SessionRepository,
    private val auth: FirebaseAuth
) : ViewModel() {

    private val _state = MutableStateFlow(MyAttendanceUiState())
    val state: StateFlow<MyAttendanceUiState> = _state.asStateFlow()

    fun refresh() {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            _state.update { it.copy(loading = false, error = "You are signed out.") }
            return
        }
        _state.update { it.copy(loading = it.classes.isEmpty(), error = null) }
        viewModelScope.launch {
            try {
                val myClasses = classrooms.listForStudent(uid)
                val myRecords = sessions.recordsForStudent(uid).associateBy { it.sessionId }

                val result = myClasses.map { classroom ->
                    // MARKED = a record exists for that session; MISSED = session exists, no record
                    val rows = sessions.sessionsForClass(classroom.id).map { s ->
                        val record = myRecords[s.id]
                        SessionStatus(s, marked = record != null, markedBy = record?.markedBy)
                    }
                    ClassAttendance(classroom, rows)
                }
                _state.update { it.copy(loading = false, classes = result, error = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.message ?: "Could not load your attendance.") }
            }
        }
    }
}
