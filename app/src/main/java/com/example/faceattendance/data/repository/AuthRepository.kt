package com.example.faceattendance.data.repository

import com.example.faceattendance.data.model.Role
import com.example.faceattendance.data.model.UserProfile
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

/** Error whose message is safe to show directly to the user. */
class AuthException(message: String, cause: Throwable? = null) : Exception(message, cause)

object AuthConstants {
    /** Seed admin from the README. Auth user is created in the console; profile doc is bootstrapped on first login. */
    const val SEED_ADMIN_EMAIL = "admin@demo.app"
    const val SEED_ADMIN_NAME = "Demo Admin"
}

@Singleton
class AuthRepository @Inject constructor(
    private val auth: FirebaseAuth,
    private val db: FirebaseFirestore
) {
    private val users get() = db.collection("users")

    val isSignedIn: Boolean get() = auth.currentUser != null
    val currentEmail: String? get() = auth.currentUser?.email

    /** Sign in, then resolve the user's role document. Signs out again if no valid profile exists. */
    suspend fun signIn(email: String, password: String): Result<UserProfile> {
        val cleanEmail = email.trim()
        return try {
            val user = auth.signInWithEmailAndPassword(cleanEmail, password).await().user
                ?: throw AuthException("Sign-in failed. Please try again.")
            var profile = fetchProfile(user.uid)
            if (profile == null && cleanEmail.equals(AuthConstants.SEED_ADMIN_EMAIL, ignoreCase = true)) {
                profile = bootstrapAdmin(user.uid)
            }
            if (profile == null) {
                auth.signOut()
                Result.failure(
                    AuthException("This account has no profile. Ask an administrator to set it up.")
                )
            } else {
                Result.success(profile)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (auth.currentUser != null) auth.signOut()
            Result.failure(e.toAuthException(wrongCredentials = "Incorrect email or password."))
        }
    }

    /**
     * Profile of the signed-in user. Success(null) means nobody is signed in, or the account
     * has no usable profile (in which case the session is signed out).
     */
    suspend fun currentProfile(): Result<UserProfile?> {
        val user = auth.currentUser ?: return Result.success(null)
        return try {
            val profile = fetchProfile(user.uid)
            if (profile == null) auth.signOut()
            Result.success(profile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e.toAuthException(wrongCredentials = "Authentication failed."))
        }
    }

    /**
     * Re-authenticates with the current password, updates it in Firebase Auth, then clears
     * `mustChangePassword` in Firestore. Returns the refreshed profile.
     *
     * If the Firestore write fails after the password changed, the user simply sees the
     * change-password screen again next login and enters the NEW password as "current".
     */
    suspend fun changePassword(currentPassword: String, newPassword: String): Result<UserProfile> {
        val user = auth.currentUser
        val email = user?.email
        if (user == null || email == null) {
            return Result.failure(AuthException("You are signed out. Please log in again."))
        }
        return try {
            user.reauthenticate(EmailAuthProvider.getCredential(email, currentPassword)).await()
            user.updatePassword(newPassword).await()
            users.document(user.uid).update("mustChangePassword", false).await()
            val profile = fetchProfile(user.uid)
                ?: throw AuthException("Password changed, but your profile could not be loaded.")
            Result.success(profile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e.toAuthException(wrongCredentials = "Current password is incorrect."))
        }
    }

    fun signOut() = auth.signOut()

    private suspend fun fetchProfile(uid: String): UserProfile? =
        UserProfile.fromSnapshot(users.document(uid).get().await())

    /** One-time seed: creates users/{uid} for the seed admin email (see firestore.rules bootstrap rule). */
    private suspend fun bootstrapAdmin(uid: String): UserProfile? {
        users.document(uid).set(
            mapOf(
                "role" to Role.ADMIN.value,
                "name" to AuthConstants.SEED_ADMIN_NAME,
                "mustChangePassword" to false,
                "createdAt" to FieldValue.serverTimestamp()
            )
        ).await()
        return fetchProfile(uid)
    }

    private fun Exception.toAuthException(wrongCredentials: String): AuthException {
        if (this is AuthException) return this
        val text = when (this) {
            is FirebaseAuthWeakPasswordException -> "That password is too weak. Choose a stronger one."
            is FirebaseAuthInvalidUserException -> "No active account found for that email."
            is FirebaseAuthInvalidCredentialsException -> wrongCredentials
            is FirebaseNetworkException -> "No internet connection. Check your network and retry."
            is FirebaseTooManyRequestsException -> "Too many attempts. Please wait a few minutes and try again."
            is FirebaseAuthRecentLoginRequiredException -> "Please sign in again and retry."
            is FirebaseFirestoreException ->
                if (code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    "Permission denied by the server rules."
                } else {
                    "Database error: ${message ?: code.name}"
                }
            else -> message ?: "Something went wrong."
        }
        return AuthException(text, this)
    }
}
