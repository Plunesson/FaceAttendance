package com.example.faceattendance.ui.teacher

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.faceattendance.data.model.Role
import com.example.faceattendance.data.model.SessionInfo
import com.example.faceattendance.data.repository.ClassroomRepository
import com.example.faceattendance.data.repository.SessionRepository
import com.example.faceattendance.data.repository.UserRepository
import com.google.firebase.Timestamp
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** One student in a past session. [markedBy] is null when the student has no record (absent). */
data class DetailRow(
    val uid: String,
    val name: String,
    val rollNo: String?,
    val markedBy: String?,
    val time: Timestamp?
) {
    val present: Boolean get() = markedBy != null
}

data class SessionDetailUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val session: SessionInfo? = null,
    val className: String = "",
    val rows: List<DetailRow> = emptyList(),
    val busyUid: String? = null,
    val message: String? = null
) {
    val presentCount: Int get() = rows.count { it.present }
}

@HiltViewModel
class SessionDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val sessions: SessionRepository,
    private val classrooms: ClassroomRepository,
    private val users: UserRepository
) : ViewModel() {

    private val sessionId: String = savedStateHandle.get<String>("sessionId").orEmpty()

    private val _state = MutableStateFlow(SessionDetailUiState())
    val state: StateFlow<SessionDetailUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        _state.update { it.copy(loading = it.session == null, error = null) }
        viewModelScope.launch {
            try {
                val session = sessions.getSession(sessionId) ?: error("This session no longer exists.")
                val classroom = classrooms.get(session.classId)
                val records = sessions.recordsForSession(sessionId).associateBy { it.studentUid }
                val profiles = users.listByRole(Role.STUDENT).associateBy { it.uid }

                // everyone currently enrolled, plus anyone who has a record but was removed later
                val allUids = (classroom?.studentIds.orEmpty() + records.keys).distinct()
                val rows = allUids.map { uid ->
                    val p = profiles[uid]
                    val r = records[uid]
                    DetailRow(
                        uid = uid,
                        name = p?.name?.ifBlank { null } ?: "(removed student)",
                        rollNo = p?.rollNo,
                        markedBy = r?.markedBy,
                        time = r?.timestamp
                    )
                }.sortedWith(compareBy<DetailRow> { it.present }.thenBy { it.name.lowercase() })

                _state.update {
                    it.copy(
                        loading = false,
                        session = session,
                        className = classroom?.name?.ifBlank { null } ?: "(deleted class)",
                        rows = rows,
                        busyUid = null
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.message ?: "Could not load the session.") }
            }
        }
    }

    /** Marks an absent student present after the fact (markedBy = "manual"). */
    fun markPresent(uid: String) {
        val session = _state.value.session ?: return
        if (_state.value.busyUid != null) return
        _state.update { it.copy(busyUid = uid) }
        viewModelScope.launch {
            try {
                sessions.logAttendance(sessionId, session.classId, uid, "manual")
                _state.update { it.copy(message = "Marked present.") }
                refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(busyUid = null, message = "Could not mark: ${e.message}") }
            }
        }
    }

    fun consumeMessage() = _state.update { it.copy(message = null) }
}
