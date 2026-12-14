package com.example.faceattendance.data.model

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot

/** sessions/{sessionId} */
data class SessionInfo(
    val id: String,
    val classId: String,
    val teacherUid: String,
    val startedAt: Timestamp?,
    val endedAt: Timestamp?
) {
    companion object {
        fun fromSnapshot(doc: DocumentSnapshot): SessionInfo? {
            if (!doc.exists()) return null
            val classId = doc.getString("classId") ?: return null
            val teacherUid = doc.getString("teacherUid") ?: return null
            return SessionInfo(
                id = doc.id,
                classId = classId,
                teacherUid = teacherUid,
                startedAt = doc.getTimestamp("startedAt"),
                endedAt = doc.getTimestamp("endedAt")
            )
        }
    }
}

/** attendance/{sessionId_studentUid} */
data class AttendanceRecord(
    val id: String,
    val sessionId: String,
    val classId: String,
    val studentUid: String,
    val markedBy: String,
    val timestamp: Timestamp?
) {
    companion object {
        fun fromSnapshot(doc: DocumentSnapshot): AttendanceRecord? {
            if (!doc.exists()) return null
            val sessionId = doc.getString("sessionId") ?: return null
            val studentUid = doc.getString("studentUid") ?: return null
            return AttendanceRecord(
                id = doc.id,
                sessionId = sessionId,
                classId = doc.getString("classId").orEmpty(),
                studentUid = studentUid,
                markedBy = doc.getString("markedBy") ?: "auto",
                timestamp = doc.getTimestamp("timestamp")
            )
        }
    }
}

/**
 * Newest first. A null startedAt means the server timestamp of a just-created session has not
 * been confirmed yet, so it counts as the newest.
 */
fun List<SessionInfo>.newestFirst(): List<SessionInfo> =
    sortedByDescending { it.startedAt?.seconds ?: Long.MAX_VALUE }
