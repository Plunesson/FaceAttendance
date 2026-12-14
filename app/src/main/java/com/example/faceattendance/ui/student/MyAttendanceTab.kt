package com.example.faceattendance.ui.student

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.faceattendance.ui.common.EmptyView
import com.example.faceattendance.ui.common.ErrorView
import com.example.faceattendance.ui.common.LoadingView
import com.example.faceattendance.ui.theme.RecognizedGreen
import com.example.faceattendance.util.DateFormatter
import kotlin.math.roundToInt

/** Content of the student bottom-nav tab at [index]. Index 1 (Profile) is handled by the home screen. */
@Composable
fun StudentTabContent(index: Int, modifier: Modifier) {
    if (index == 0) {
        MyAttendanceTab(modifier)
    }
}

@Composable
private fun MyAttendanceTab(
    modifier: Modifier,
    viewModel: MyAttendanceViewModel = hiltViewModel()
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
            state.classes.isEmpty() -> EmptyView(
                icon = Icons.Filled.EventAvailable,
                title = "No classes yet",
                subtitle = "You will see your attendance here once a teacher adds you to a class."
            )
            else -> LazyColumn(Modifier.fillMaxSize()) {
                for (ca in state.classes) {
                    item(key = "header_${ca.classroom.id}") {
                        ClassHeader(ca)
                    }
                    if (ca.rows.isEmpty()) {
                        item(key = "empty_${ca.classroom.id}") {
                            Text(
                                "No sessions have been held for this class yet.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                    } else {
                        items(ca.rows, key = { "${ca.classroom.id}_${it.session.id}" }) { row ->
                            ListItem(
                                headlineContent = { Text(DateFormatter.dateTime(row.session.startedAt)) },
                                supportingContent = {
                                    Text(
                                        when {
                                            row.marked && row.markedBy == "manual" -> "Marked by your teacher"
                                            row.marked -> "Marked by face recognition"
                                            row.session.endedAt == null -> "No record (session not ended)"
                                            else -> "No record"
                                        }
                                    )
                                },
                                trailingContent = { StatusBadge(marked = row.marked) }
                            )
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ClassHeader(ca: ClassAttendance) {
    val percent = if (ca.total == 0) 0 else (ca.present * 100f / ca.total).roundToInt()
    Card(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(ca.classroom.name.ifBlank { "(unnamed class)" }, style = MaterialTheme.typography.titleMedium)
            Text(
                if (ca.total == 0) "No sessions yet"
                else "Marked ${ca.present} of ${ca.total} sessions · $percent%",
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

@Composable
private fun StatusBadge(marked: Boolean) {
    val color = if (marked) RecognizedGreen else MaterialTheme.colorScheme.error
    Surface(shape = MaterialTheme.shapes.small, color = color) {
        Text(
            if (marked) "MARKED" else "MISSED",
            color = Color.White,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}
