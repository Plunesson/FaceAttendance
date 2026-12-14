package com.example.faceattendance.ui.teacher

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Class
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.faceattendance.data.model.Classroom
import com.example.faceattendance.ui.common.EmptyView
import com.example.faceattendance.ui.common.ErrorView
import com.example.faceattendance.ui.common.LoadingView

/** Content of the two teacher bottom-nav tabs. [index] 0 = Classes, 1 = History. */
@Composable
fun TeacherTabContent(
    index: Int,
    modifier: Modifier,
    onOpenClass: (classId: String) -> Unit,
    onOpenSession: (sessionId: String) -> Unit
) {
    if (index == 0) {
        ClassesTab(onOpenClass, modifier)
    } else {
        HistoryTab(onOpenSession, modifier)
    }
}

@Composable
private fun ClassesTab(
    onOpenClass: (String) -> Unit,
    modifier: Modifier,
    viewModel: TeacherClassesViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var pendingDelete by remember { mutableStateOf<Classroom?>(null) }
    var showCreate by rememberSaveable { mutableStateOf(false) }

    // Reload whenever this screen becomes visible again (e.g. back from class detail).
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refresh()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }

    Box(modifier) {
        when {
            state.loading -> LoadingView()
            state.error != null -> ErrorView(state.error ?: "", onRetry = viewModel::refresh)
            state.classes.isEmpty() -> EmptyView(
                icon = Icons.Filled.Class,
                title = "No classrooms yet",
                subtitle = "Tap \"New class\" to create your first one."
            )
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 88.dp)) {
                items(state.classes, key = { it.id }) { classroom ->
                    ListItem(
                        modifier = Modifier.clickable { onOpenClass(classroom.id) },
                        headlineContent = { Text(classroom.name.ifBlank { "(unnamed)" }) },
                        supportingContent = {
                            val n = classroom.studentIds.size
                            Text(if (n == 1) "1 student" else "$n students")
                        },
                        trailingContent = {
                            IconButton(onClick = { pendingDelete = classroom }, enabled = !state.busy) {
                                Icon(Icons.Filled.Delete, contentDescription = "Delete classroom")
                            }
                        }
                    )
                    HorizontalDivider()
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = { showCreate = true },
            icon = { Icon(Icons.Filled.Add, contentDescription = null) },
            text = { Text("New class") },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
        )
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }

    pendingDelete?.let { c ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete ${c.name}?") },
            text = {
                Text("The classroom and its student list are removed. Past sessions and attendance records are kept.")
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.delete(c)
                    pendingDelete = null
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } }
        )
    }

    if (showCreate) {
        var name by rememberSaveable { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text("New classroom") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Class name") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.create(name)
                        showCreate = false
                        name = ""
                    },
                    enabled = name.isNotBlank()
                ) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreate = false }) { Text("Cancel") } }
        )
    }
}
