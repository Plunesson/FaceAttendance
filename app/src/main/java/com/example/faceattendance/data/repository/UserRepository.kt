package com.example.faceattendance.data.repository

import com.example.faceattendance.data.model.Role
import com.example.faceattendance.data.model.UserProfile
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

/** users/{uid} documents (account metadata only). */
@Singleton
class UserRepository @Inject constructor(
    db: FirebaseFirestore
) {
    private val users = db.collection("users")

    /** New accounts always start with mustChangePassword = true. */
    suspend fun createProfile(uid: String, role: Role, name: String, rollNo: String?) {
        val data = hashMapOf<String, Any>(
            "role" to role.value,
            "name" to name,
            "mustChangePassword" to true,
            "createdAt" to FieldValue.serverTimestamp()
        )
        if (rollNo != null) data["rollNo"] = rollNo
        users.document(uid).set(data).await()
    }

    suspend fun rollNoExists(rollNo: String): Boolean =
        !users.whereEqualTo("rollNo", rollNo).limit(1).get().await().isEmpty

    suspend fun listByRole(role: Role): List<UserProfile> =
        users.whereEqualTo("role", role.value).get().await().documents
            .mapNotNull { UserProfile.fromSnapshot(it) }
            .sortedBy { it.name.lowercase() }

    suspend fun deleteProfile(uid: String) {
        users.document(uid).delete().await()
    }
}
