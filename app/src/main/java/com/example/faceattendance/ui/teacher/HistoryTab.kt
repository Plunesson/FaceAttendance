package com.example.faceattendance.ui.teacher

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.faceattendance.ui.common.EmptyView
import com.example.faceattendance.ui.common.ErrorView
import com.example.faceattendance.ui.common.LoadingView
import com.example.faceattendance.util.DateFormatter

/** Teacher "History" tab: every session the teacher ran, newest first, with present counts. */
@Composable
fun HistoryTab(
    onOpenSession: (sessionId: String) -> Unit,
    modifier: Modifier,
    viewModel: HistoryViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refresh()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    Box(modifier) {
        when {
            state.loading -> LoadingView()
            state.error != null -> ErrorView(state.error ?: "", onRetry = viewModel::refresh)
            state.rows.isEmpty() -> EmptyView(
                icon = Icons.Filled.History,
                title = "No sessions yet",
                subtitle = "Sessions you run from a classroom appear here."
            )
            else -> LazyColumn(Modifier.fillMaxSize()) {
                items(state.rows, key = { it.session.id }) { row ->
                    ListItem(
                        modifier = Modifier.clickable { onOpenSession(row.session.id) },
                        headlineContent = { Text(row.className) },
                        supportingContent = {
                            Text(
                                DateFormatter.dateTime(row.session.startedAt) +
                                    if (row.session.endedAt == null) " · not ended" else ""
                            )
                        },
                        trailingContent = {
                            Text(
                                if (row.total != null) "${row.present}/${row.total}" else "${row.present} present",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}
