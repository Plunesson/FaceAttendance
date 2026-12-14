package com.example.faceattendance.data.repository

import com.example.faceattendance.data.model.AttendanceRecord
import com.example.faceattendance.data.model.SessionInfo
import com.example.faceattendance.data.model.newestFirst
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

/** sessions/{sessionId} and attendance/{sessionId_studentUid} documents. */
@Singleton
class SessionRepository @Inject constructor(
    db: FirebaseFirestore
) {
    private val sessions = db.collection("sessions")
    private val attendance = db.collection("attendance")

    // ---- sessions -----------------------------------------------------------------------------

    /** Creates sessions/{id} with endedAt = null and returns the new id. */
    suspend fun startSession(classId: String, teacherUid: String): String {
        val ref = sessions.document()
        val data = hashMapOf<String, Any?>(
            "classId" to classId,
            "teacherUid" to teacherUid,
            "startedAt" to FieldValue.serverTimestamp(),
            "endedAt" to null
        )
        ref.set(data).await()
        return ref.id
    }

    suspend fun endSession(sessionId: String) {
        sessions.document(sessionId).update("endedAt", FieldValue.serverTimestamp()).await()
    }

    suspend fun getSession(sessionId: String): SessionInfo? =
        SessionInfo.fromSnapshot(sessions.document(sessionId).get().await())

    suspend fun sessionsForTeacher(teacherUid: String): List<SessionInfo> =
        sessions.whereEqualTo("teacherUid", teacherUid).get().await().documents
            .mapNotNull { SessionInfo.fromSnapshot(it) }
            .newestFirst()

    suspend fun sessionsForClass(classId: String): List<SessionInfo> =
        sessions.whereEqualTo("classId", classId).get().await().documents
            .mapNotNull { SessionInfo.fromSnapshot(it) }
            .newestFirst()

    // ---- attendance ---------------------------------------------------------------------------

    /** Students that already have an attendance record in this session. */
    suspend fun loggedStudentUids(sessionId: String): Set<String> =
        recordsForSession(sessionId).map { it.studentUid }.toSet()

    suspend fun recordsForSession(sessionId: String): List<AttendanceRecord> =
        attendance.whereEqualTo("sessionId", sessionId).get().await().documents
            .mapNotNull { AttendanceRecord.fromSnapshot(it) }

    suspend fun recordsForClass(classId: String): List<AttendanceRecord> =
        attendance.whereEqualTo("classId", classId).get().await().documents
            .mapNotNull { AttendanceRecord.fromSnapshot(it) }

    suspend fun recordsForStudent(studentUid: String): List<AttendanceRecord> =
        attendance.whereEqualTo("studentUid", studentUid).get().await().documents
            .mapNotNull { AttendanceRecord.fromSnapshot(it) }

    /**
     * Writes attendance/{sessionId}_{studentUid} unless it already exists (the doc id itself
     * guarantees one record per student per session; the security rules also forbid updates).
     * @param markedBy "auto" (face match) or "manual"
     * @return true if a new record was written, false if one already existed.
     */
    suspend fun logAttendance(
        sessionId: String,
        classId: String,
        studentUid: String,
        markedBy: String
    ): Boolean {
        val ref = attendance.document("${sessionId}_$studentUid")
        if (ref.get().await().exists()) return false
        val data = hashMapOf<String, Any>(
            "sessionId" to sessionId,
            "classId" to classId,
            "studentUid" to studentUid,
            "markedBy" to markedBy,
            "timestamp" to FieldValue.serverTimestamp()
        )
        ref.set(data).await()
        return true
    }
}
