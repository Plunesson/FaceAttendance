package com.example.faceattendance.data.repository

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Creates Firebase Auth users WITHOUT touching the admin's own session.
 * createUserWithEmailAndPassword signs the new user in on whichever FirebaseAuth instance calls it,
 * so we call it on a secondary FirebaseApp instance and sign that instance out afterwards.
 */
@Singleton
class AccountProvisioner @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val secondaryAuth: FirebaseAuth by lazy {
        val name = "provisioner"
        val app = try {
            FirebaseApp.getInstance(name)
        } catch (e: IllegalStateException) {
            FirebaseApp.initializeApp(context, FirebaseApp.getInstance().options, name)
        }
        FirebaseAuth.getInstance(app)
    }

    /**
     * Creates the Auth user, runs [block] with its uid, and returns the result. If [block] throws,
     * the just-created Auth user is deleted again (rollback) and the exception is rethrown.
     */
    suspend fun <T> withNewAuthUser(email: String, password: String, block: suspend (uid: String) -> T): T {
        val user = secondaryAuth.createUserWithEmailAndPassword(email, password).await().user
            ?: throw IllegalStateException("Account creation returned no user.")
        try {
            return block(user.uid)
        } catch (e: Throwable) {
            withContext(NonCancellable) { runCatching { user.delete().await() } }
            throw e
        } finally {
            secondaryAuth.signOut()
        }
    }
}
