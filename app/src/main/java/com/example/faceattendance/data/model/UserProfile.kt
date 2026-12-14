package com.example.faceattendance.data.model

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot

enum class Role(val value: String) {
    ADMIN("admin"),
    TEACHER("teacher"),
    STUDENT("student");

    companion object {
        fun from(value: String?): Role? = values().firstOrNull { it.value == value }
    }
}

/** Parsed `users/{uid}` document. Parsed by hand (no reflection) so it is R8-safe. */
data class UserProfile(
    val uid: String,
    val role: Role,
    val name: String,
    val rollNo: String?,
    val mustChangePassword: Boolean,
    val createdAt: Timestamp?
) {
    companion object {
        fun fromSnapshot(doc: DocumentSnapshot): UserProfile? {
            if (!doc.exists()) return null
            val role = Role.from(doc.getString("role")) ?: return null
            return UserProfile(
                uid = doc.id,
                role = role,
                name = doc.getString("name").orEmpty(),
                rollNo = doc.getString("rollNo"),
                mustChangePassword = doc.getBoolean("mustChangePassword") ?: false,
                createdAt = doc.getTimestamp("createdAt")
            )
        }
    }
}
