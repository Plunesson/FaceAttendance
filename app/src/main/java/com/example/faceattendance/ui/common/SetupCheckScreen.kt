package com.example.faceattendance.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class SetupCheckViewModel @Inject constructor(
    auth: FirebaseAuth,
    firestore: FirebaseFirestore
) : ViewModel() {
    val firebaseProject: String = firestore.app.options.projectId ?: "unknown"
    val signedInAs: String = auth.currentUser?.email ?: "not signed in"
}

/**
 * Temporary landing screen that proves Compose, Hilt and Firebase are wired.
 * Replaced by the login flow in Batch 2.
 */
@Composable
fun SetupCheckScreen(viewModel: SetupCheckViewModel = hiltViewModel()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Face Attendance", style = MaterialTheme.typography.headlineMedium)
        Text("Batch 1 skeleton is running", style = MaterialTheme.typography.bodyLarge)
        Text("Firebase project: ${viewModel.firebaseProject}")
        Text("Auth: ${viewModel.signedInAs}")
    }
}
