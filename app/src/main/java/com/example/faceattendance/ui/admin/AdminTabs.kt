package com.example.faceattendance.ui.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.faceattendance.data.model.Role
import com.example.faceattendance.data.model.UserProfile
import com.example.faceattendance.ui.common.EmptyView
import com.example.faceattendance.ui.common.ErrorView
import com.example.faceattendance.ui.common.LoadingView

/** Content of the two admin bottom-nav tabs. [index] 0 = Register, 1 = Accounts. */
@Composable
fun AdminTabContent(
    index: Int,
    modifier: Modifier,
    onScanNew: (name: String, rollNo: String) -> Unit,
    onUpdateFace: (uid: String, name: String) -> Unit
) {
    if (index == 0) {
        AdminRegisterTab(onScanNew, modifier)
    } else {
        AdminAccountsTab(onUpdateFace, modifier)
    }
}

@Composable
private fun AdminRegisterTab(
    onScanNew: (String, String) -> Unit,
    modifier: Modifier,
    viewModel: AdminRegisterViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Register a student", style = MaterialTheme.typography.titleLarge)
        Text(
            "Enter the student's details, then scan their face live (about 3 seconds). " +
                "A login (rollno@school.demo) and temporary password are generated afterwards.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (state.modelMissing) {
            Text(
                "Face model missing: add MobileFaceNet.tflite to app/src/main/assets/ and rebuild.",
                color = MaterialTheme.colorScheme.error
            )
        }
        OutlinedTextField(
            value = state.name,
            onValueChange = viewModel::onName,
            label = { Text("Full name") },
            singleLine = true,
            enabled = !state.checking,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = state.rollNo,
            onValueChange = viewModel::onRollNo,
            label = { Text("Roll number") },
            singleLine = true,
            enabled = !state.checking,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
            modifier = Modifier.fillMaxWidth()
        )
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(
            onClick = {
                viewModel.proceed { name, rollNo ->
                    onScanNew(name, rollNo)
                    viewModel.reset()
                }
            },
            enabled = !state.checking && !state.modelMissing,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (state.checking) {
                CircularProgressIndicator(Modifier.padding(2.dp), strokeWidth = 2.dp)
            } else {
                Icon(Icons.Filled.Face, contentDescription = null)
                Text("  Scan face")
            }
        }
    }
}

@Composable
private fun AdminAccountsTab(
    onUpdateFace: (String, String) -> Unit,
    modifier: Modifier,
    viewModel: AdminAccountsViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var pendingDelete by remember { mutableStateOf<UserProfile?>(null) }
    var showTeacherDialog by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }

    Box(modifier) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = state.showing == Role.STUDENT,
                    onClick = { viewModel.show(Role.STUDENT) },
                    label = { Text("Students (${state.students.size})") }
                )
                FilterChip(
                    selected = state.showing == Role.TEACHER,
                    onClick = { viewModel.show(Role.TEACHER) },
                    label = { Text("Teachers (${state.teachers.size})") }
                )
                Box(Modifier.weight(1f))
                IconButton(onClick = viewModel::refresh, enabled = !state.loading) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Refresh")
                }
            }
            if (state.showing == Role.TEACHER) {
                OutlinedButton(
                    onClick = { showTeacherDialog = true },
                    enabled = !state.busy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) { Text("Add teacher account") }
            }

            val list = if (state.showing == Role.STUDENT) state.students else state.teachers
            when {
                state.loading -> LoadingView()
                state.error != null -> ErrorView(state.error!!, onRetry = viewModel::refresh)
                list.isEmpty() -> EmptyView(
                    icon = Icons.Filled.Group,
                    title = if (state.showing == Role.STUDENT) "No students yet" else "No teachers yet",
                    subtitle = if (state.showing == Role.STUDENT) "Use the Register tab to add the first student." else null
                )
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    items(list, key = { it.uid }) { profile ->
                        val hasFace = profile.uid in state.enrolled
                        ListItem(
                            headlineContent = { Text(profile.name.ifBlank { "(no name)" }) },
                            supportingContent = {
                                if (profile.role == Role.STUDENT) {
                                    Text(
                                        "Roll ${profile.rollNo ?: "—"} · " +
                                            if (hasFace) "face enrolled on this device" else "no face on this device"
                                    )
                                } else Text("Teacher")
                            },
                            trailingContent = {
                                Row {
                                    if (profile.role == Role.STUDENT) {
                                        IconButton(onClick = { onUpdateFace(profile.uid, profile.name) }) {
                                            Icon(Icons.Filled.Face, contentDescription = "Update face")
                                        }
                                    }
                                    IconButton(onClick = { pendingDelete = profile }, enabled = !state.busy) {
                                        Icon(Icons.Filled.Delete, contentDescription = "Delete account")
                                    }
                                }
                            }
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }

    pendingDelete?.let { p ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete ${p.name}?") },
            text = {
                Text(
                    "This removes the profile and the face template stored on this device, and blocks " +
                        "this login from the app. The login email stays reserved in Firebase Auth."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteAccount(p)
                    pendingDelete = null
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } }
        )
    }

    if (showTeacherDialog) {
        var name by rememberSaveable { mutableStateOf("") }
        var email by rememberSaveable { mutableStateOf("") }
        var error by rememberSaveable { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showTeacherDialog = false },
            title = { Text("New teacher account") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name, onValueChange = { name = it; error = null },
                        label = { Text("Name") }, singleLine = true
                    )
                    OutlinedTextField(
                        value = email, onValueChange = { email = it; error = null },
                        label = { Text("Email (login)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
                    )
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    when {
                        name.isBlank() -> error = "Enter a name."
                        !email.contains("@") -> error = "Enter a valid email."
                        else -> {
                            viewModel.createTeacher(name, email)
                            showTeacherDialog = false
                            name = ""
                            email = ""
                        }
                    }
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showTeacherDialog = false }) { Text("Cancel") } }
        )
    }

    state.credentials?.let {
        CredentialsDialog(state.credentialsTitle, it, onDismiss = viewModel::dismissCredentials)
    }
}
