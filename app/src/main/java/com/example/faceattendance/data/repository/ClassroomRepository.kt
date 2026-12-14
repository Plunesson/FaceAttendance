package com.example.faceattendance.data.repository

import com.example.faceattendance.data.model.Classroom
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

/** classrooms/{classId} documents. */
@Singleton
class ClassroomRepository @Inject constructor(
    db: FirebaseFirestore
) {
    private val classes = db.collection("classrooms")

    suspend fun listForTeacher(teacherUid: String): List<Classroom> =
        classes.whereEqualTo("teacherUid", teacherUid).get().await().documents
            .mapNotNull { Classroom.fromSnapshot(it) }
            .sortedBy { it.name.lowercase() }

    /** Classes this student is enrolled in. */
    suspend fun listForStudent(studentUid: String): List<Classroom> =
        classes.whereArrayContains("studentIds", studentUid).get().await().documents
            .mapNotNull { Classroom.fromSnapshot(it) }
            .sortedBy { it.name.lowercase() }

    suspend fun get(classId: String): Classroom? =
        Classroom.fromSnapshot(classes.document(classId).get().await())

    suspend fun create(teacherUid: String, name: String): String {
        val ref = classes.document()
        val data = hashMapOf<String, Any>(
            "teacherUid" to teacherUid,
            "name" to name,
            "studentIds" to emptyList<String>(),
            "createdAt" to FieldValue.serverTimestamp()
        )
        ref.set(data).await()
        return ref.id
    }

    suspend fun delete(classId: String) {
        classes.document(classId).delete().await()
    }

    suspend fun addStudent(classId: String, studentUid: String) {
        classes.document(classId).update("studentIds", FieldValue.arrayUnion(studentUid)).await()
    }

    suspend fun removeStudent(classId: String, studentUid: String) {
        classes.document(classId).update("studentIds", FieldValue.arrayRemove(studentUid)).await()
    }
}
