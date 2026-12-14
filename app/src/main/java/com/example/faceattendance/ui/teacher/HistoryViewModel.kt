package com.example.faceattendance.ui.teacher

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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

/** One line in the teacher's history list. [total] is null when the class no longer exists. */
data class HistoryRow(
    val session: SessionInfo,
    val className: String,
    val present: Int,
    val total: Int?
)

data class HistoryUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val rows: List<HistoryRow> = emptyList()
)

@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val classrooms: ClassroomRepository,
    private val sessions: SessionRepository,
    private val auth: FirebaseAuth
) : ViewModel() {

    private val _state = MutableStateFlow(HistoryUiState())
    val state: StateFlow<HistoryUiState> = _state.asStateFlow()

    /** Reloads. The full-screen spinner only shows while there is nothing to display yet. */
    fun refresh() {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            _state.update { it.copy(loading = false, error = "You are signed out.") }
            return
        }
        _state.update { it.copy(loading = it.rows.isEmpty(), error = null) }
        viewModelScope.launch {
            try {
                val classList = classrooms.listForTeacher(uid)
                val classById = classList.associateBy { it.id }
                val sessionList = sessions.sessionsForTeacher(uid)

                // present count per session: one attendance query per class that has sessions
                val presentBySession = HashMap<String, Int>()
                for (classId in sessionList.map { it.classId }.distinct()) {
                    sessions.recordsForClass(classId)
                        .groupBy { it.sessionId }
                        .forEach { (sessionId, records) ->
                            presentBySession[sessionId] = records.map { it.studentUid }.distinct().size
                        }
                }

                val rows = sessionList.map { s ->
                    val c = classById[s.classId]
                    HistoryRow(
                        session = s,
                        className = c?.name?.ifBlank { null } ?: "(deleted class)",
                        present = presentBySession[s.id] ?: 0,
                        total = c?.studentIds?.size
                    )
                }
                _state.update { it.copy(loading = false, rows = rows, error = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.message ?: "Could not load history.") }
            }
        }
    }
}
