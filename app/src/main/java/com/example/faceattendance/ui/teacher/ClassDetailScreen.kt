package com.example.faceattendance.ui.teacher

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.faceattendance.ui.common.EmptyView
import com.example.faceattendance.ui.common.ErrorView
import com.example.faceattendance.ui.common.LoadingView

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClassDetailScreen(
    onBack: () -> Unit,
    onStartSession: (sessionId: String) -> Unit,
    viewModel: ClassDetailViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var showAdd by rememberSaveable { mutableStateOf(false) }
    var pendingRemove by remember { mutableStateOf<MemberRow?>(null) }

    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refresh()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(Unit) {
        viewModel.sessionStarted.collect { onStartSession(it) }
    }
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(state.classroom?.name ?: "Classroom") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        val body = Modifier
            .fillMaxSize()
            .padding(padding)
        when {
            state.loading -> LoadingView(body)
            state.error != null -> ErrorView(state.error ?: "", body, onRetry = viewModel::refresh)
            else -> Column(body) {
                Column(
                    Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = viewModel::startSession,
                        enabled = !state.startingSession && state.members.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (state.startingSession) {
                            CircularProgressIndicator(Modifier.padding(2.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Filled.CameraAlt, contentDescription = null)
                            Text("  Start attendance session")
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                    ) {
                        Text("Students (${state.members.size})", style = MaterialTheme.typography.titleMedium)
                        OutlinedButton(onClick = { showAdd = true }, enabled = !state.busy) {
                            Icon(Icons.Filled.PersonAdd, contentDescription = null)
                            Text("  Add student")
                        }
                    }
                }
                HorizontalDivider()
                if (state.members.isEmpty()) {
                    EmptyView(
                        icon = Icons.Filled.Group,
                        title = "No students in this class",
                        subtitle = "Add students by roll number or name."
                    )
                } else {
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(state.members, key = { it.uid }) { m ->
                            // Faces are fetched from the cloud when a session starts, so there is no per-device badge here.
                            ListItem(
                                headlineContent = { Text(m.name) },
                                supportingContent = {
                                    Text(
                                        "Roll ${m.rollNo ?: "—"} · " +
                                            "face loads at session start"
                                    )
                                },
                                trailingContent = {
                                    IconButton(onClick = { pendingRemove = m }, enabled = !state.busy) {
                                        Icon(Icons.Filled.PersonRemove, contentDescription = "Remove from class")
                                    }
                                }
                            )
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }

    pendingRemove?.let { m ->
        AlertDialog(
            onDismissRequest = { pendingRemove = null },
            title = { Text("Remove ${m.name}?") },
            text = { Text("They are removed from this class. Their past attendance records are kept.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.removeStudent(m.uid)
                    pendingRemove = null
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { pendingRemove = null }) { Text("Cancel") } }
        )
    }

    if (showAdd) {
        var query by rememberSaveable { mutableStateOf("") }
        val inClass = state.classroom?.studentIds.orEmpty().toSet()
        val candidates = remember(query, state.allStudents, inClass) {
            val q = query.trim()
            state.allStudents
                .filter { it.uid !in inClass }
                .filter {
                    q.isEmpty() ||
                        it.name.contains(q, ignoreCase = true) ||
                        (it.rollNo?.contains(q, ignoreCase = true) == true)
                }
        }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("Add student") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text("Search by roll no or name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (candidates.isEmpty()) {
                        Text(
                            if (state.allStudents.isEmpty()) "No student accounts exist yet."
                            else "No matching students outside this class.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        LazyColumn(Modifier.heightIn(max = 320.dp)) {
                            items(candidates, key = { it.uid }) { s ->
                                ListItem(
                                    modifier = Modifier.clickable {
                                        viewModel.addStudent(s)
                                    },
                                    headlineContent = { Text(s.name.ifBlank { "(no name)" }) },
                                    supportingContent = { Text("Roll ${s.rollNo ?: "—"}") },
                                    trailingContent = {
                                        Icon(Icons.Filled.PersonAdd, contentDescription = "Add ${s.name}")
                                    }
                                )
                                HorizontalDivider()
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showAdd = false }) { Text("Done") } }
        )
    }
}
