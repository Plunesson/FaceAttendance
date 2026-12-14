package com.example.faceattendance.ui.teacher

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.faceattendance.ui.common.ErrorView
import com.example.faceattendance.ui.common.LoadingView
import com.example.faceattendance.ui.theme.RecognizedGreen
import com.example.faceattendance.util.DateFormatter

/** Present / absent list for one past session, with "Mark present" for absent students. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionDetailScreen(
    onBack: () -> Unit,
    viewModel: SessionDetailViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(state.className.ifBlank { "Session" }) },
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
        val session = state.session
        when {
            state.loading -> LoadingView(body)
            state.error != null -> ErrorView(state.error ?: "", body, onRetry = viewModel::refresh)
            session == null -> ErrorView("Session not found.", body)
            else -> Column(body) {
                Card(
                    Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "${state.presentCount} of ${state.rows.size} present",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text("Started ${DateFormatter.dateTime(session.startedAt)}")
                        Text(
                            if (session.endedAt != null) "Ended ${DateFormatter.dateTime(session.endedAt)}"
                            else "Not ended"
                        )
                    }
                }
                LazyColumn(Modifier.fillMaxSize()) {
                    items(state.rows, key = { it.uid }) { row ->
                        ListItem(
                            leadingContent = {
                                if (row.present) {
                                    Icon(Icons.Filled.CheckCircle, contentDescription = "Present", tint = RecognizedGreen)
                                } else {
                                    Icon(Icons.Filled.Cancel, contentDescription = "Absent", tint = MaterialTheme.colorScheme.error)
                                }
                            },
                            headlineContent = { Text(row.name) },
                            supportingContent = {
                                val how = when (row.markedBy) {
                                    "auto" -> "Face recognition · ${DateFormatter.time(row.time)}"
                                    "manual" -> "Marked manually · ${DateFormatter.time(row.time)}"
                                    else -> "Absent"
                                }
                                Text("Roll ${row.rollNo ?: "—"} · $how")
                            },
                            trailingContent = {
                                if (!row.present) {
                                    if (state.busyUid == row.uid) {
                                        CircularProgressIndicator(Modifier.padding(4.dp), strokeWidth = 2.dp)
                                    } else {
                                        TextButton(
                                            onClick = { viewModel.markPresent(row.uid) },
                                            enabled = state.busyUid == null
                                        ) { Text("Mark present") }
                                    }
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
