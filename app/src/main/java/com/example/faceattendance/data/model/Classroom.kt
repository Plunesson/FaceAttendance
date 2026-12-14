package com.example.faceattendance.data.model

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot

/** classrooms/{classId} */
data class Classroom(
    val id: String,
    val teacherUid: String,
    val name: String,
    val studentIds: List<String>,
    val createdAt: Timestamp?
) {
    companion object {
        fun fromSnapshot(doc: DocumentSnapshot): Classroom? {
            if (!doc.exists()) return null
            val teacherUid = doc.getString("teacherUid") ?: return null
            val ids = (doc.get("studentIds") as? List<*>)?.filterIsInstance<String>().orEmpty()
            return Classroom(
                id = doc.id,
                teacherUid = teacherUid,
                name = doc.getString("name").orEmpty(),
                studentIds = ids,
                createdAt = doc.getTimestamp("createdAt")
            )
        }
    }
}
