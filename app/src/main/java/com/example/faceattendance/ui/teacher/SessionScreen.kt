package com.example.faceattendance.ui.teacher

import androidx.activity.compose.BackHandler
import androidx.camera.core.CameraSelector
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FlipCameraAndroid
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.faceattendance.ui.camera.CameraAnalysisView
import com.example.faceattendance.ui.camera.CameraPermissionGate
import com.example.faceattendance.ui.camera.FaceOverlay
import com.example.faceattendance.ui.camera.OverlayBox
import com.example.faceattendance.ui.common.ErrorView
import com.example.faceattendance.ui.theme.RecognizedGreen
import com.example.faceattendance.ui.theme.RecognizingRed

/**
 * Fullscreen live attendance.
 * 1) spinner while the roster and the face templates download from the cloud,
 * 2) then the camera + green/red boxes + counter bar,
 * with the manual mark button and End session always available.
 */
@Composable
fun SessionScreen(
    onClose: () -> Unit,
    viewModel: SessionViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var lens by rememberSaveable { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    var cameraError by rememberSaveable { mutableStateOf<String?>(null) }
    var showEndDialog by rememberSaveable { mutableStateOf(false) }
    var showManual by rememberSaveable { mutableStateOf(false) }

    // Keep the screen on while taking attendance.
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    LaunchedEffect(state.ended) {
        if (state.ended) onClose()
    }
    BackHandler { showEndDialog = true }

    val notLoggedCount = state.roster.count { it.uid !in state.loggedSet }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        if (state.error != null) {
            ErrorView(
                message = state.error ?: "",
                modifier = Modifier.safeDrawingPadding(),
                onRetry = viewModel::load,
                secondaryLabel = "Leave",
                onSecondary = onClose
            )
            return@Box
        }

        when {
            // 1) downloading roster + face templates
            state.loading -> Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                CircularProgressIndicator(color = Color.White)
                Text("Loading faces\u2026", color = Color.White, style = MaterialTheme.typography.titleMedium)
            }

            // 2a) no model file: camera is useless, manual marking only
            state.modelMissing -> Text(
                "The face model file is missing, so recognition is off.\nUse Manual mark below.",
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(32.dp)
            )

            // 2b) templates could not be downloaded: retry or mark manually
            state.templateError != null -> Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    state.templateError ?: "",
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                Button(onClick = viewModel::load) { Text("Retry") }
                Text(
                    "Or use Manual mark below.",
                    color = Color.White.copy(alpha = 0.8f),
                    style = MaterialTheme.typography.bodySmall
                )
            }

            // 3) templates are in memory: start the camera and the recognition loop
            else -> CameraPermissionGate {
                CameraAnalysisView(
                    lensFacing = lens,
                    onFrame = { viewModel.onFrame(it) },
                    modifier = Modifier.fillMaxSize(),
                    onCameraError = { cameraError = it }
                )

                FaceOverlay(
                    boxes = state.boxes.map { b ->
                        OverlayBox(
                            rect = b.rect,
                            color = if (b.matched) RecognizedGreen else RecognizingRed,
                            label = b.label,
                            thicknessDp = if (b.matched) 5f else 3f
                        )
                    },
                    frameWidth = state.frameWidth,
                    frameHeight = state.frameHeight,
                    mirror = lens == CameraSelector.LENS_FACING_FRONT
                )
            }
        }

        // Top: counter bar (outside the permission gate so it is always visible)
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .safeDrawingPadding(),
            color = Color.Black.copy(alpha = 0.6f)
        ) {
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (state.loading) "Loading class\u2026"
                        else "Recognized: ${state.recognized} \u00B7 Unknown: ${state.unknown}",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White
                    )
                    val problem = cameraError
                        ?: if (state.modelMissing) "Face model missing: manual marking only"
                        else if (state.templateError != null) "Faces not loaded: manual marking only"
                        else null
                    val info = problem ?: if (state.loading) "" else {
                        "${state.className} \u00B7 Logged ${state.logged} of ${state.totalStudents}" +
                            if (state.withoutTemplate > 0) " \u00B7 ${state.withoutTemplate} without a registered face" else ""
                    }
                    Text(
                        info,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (problem != null) {
                            MaterialTheme.colorScheme.error
                        } else {
                            Color.White.copy(alpha = 0.85f)
                        }
                    )
                }
                IconButton(
                    onClick = {
                        cameraError = null
                        lens = if (lens == CameraSelector.LENS_FACING_BACK) {
                            CameraSelector.LENS_FACING_FRONT
                        } else CameraSelector.LENS_FACING_BACK
                    }
                ) {
                    Icon(Icons.Filled.FlipCameraAndroid, contentDescription = "Switch camera", tint = Color.White)
                }
            }
        }

        // Bottom: manual mark + end session
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .safeDrawingPadding()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FilledTonalButton(
                onClick = { showManual = true },
                enabled = !state.loading,
                modifier = Modifier.weight(1f)
            ) { Text("Manual mark ($notLoggedCount)") }
            Button(
                onClick = { showEndDialog = true },
                enabled = !state.ending,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.weight(1f)
            ) {
                if (state.ending) {
                    CircularProgressIndicator(Modifier.padding(2.dp), strokeWidth = 2.dp, color = Color.White)
                } else {
                    Text("End session")
                }
            }
        }
    }

    if (showManual) {
        ManualMarkSheet(
            state = state,
            onMark = viewModel::markManual,
            onDismissMessage = viewModel::dismissManualMessage,
            onDismiss = { showManual = false }
        )
    }

    if (showEndDialog) {
        AlertDialog(
            onDismissRequest = { showEndDialog = false },
            title = { Text("End this session?") },
            text = {
                Text(
                    "${state.logged} of ${state.totalStudents} students are logged. " +
                        "Ending stops recognition and records the end time."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showEndDialog = false
                    viewModel.endSession()
                }) { Text("End session") }
            },
            dismissButton = { TextButton(onClick = { showEndDialog = false }) { Text("Keep scanning") } }
        )
    }

    state.endError?.let { msg ->
        AlertDialog(
            onDismissRequest = viewModel::dismissEndError,
            title = { Text("Couldn't end the session") },
            text = { Text(msg) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.dismissEndError()
                    viewModel.endSession()
                }) { Text("Retry") }
            },
            dismissButton = { TextButton(onClick = viewModel::dismissEndError) { Text("Cancel") } }
        )
    }
}

/**
 * Expandable bottom sheet listing enrolled students NOT yet logged in this session.
 * Ticking a checkbox writes their attendance with markedBy = "manual"; they then disappear from the list.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ManualMarkSheet(
    state: SessionUiState,
    onMark: (String) -> Unit,
    onDismissMessage: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    val notLogged = state.roster.filter { it.uid !in state.loggedSet }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            Text(
                "Mark present manually",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            Text(
                if (notLogged.isEmpty()) "Everyone in this class is logged."
                else "${notLogged.size} not logged yet. Tick a student to mark them present.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
            state.manualMessage?.let {
                Text(
                    it,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .clickable(onClick = onDismissMessage)
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }
            HorizontalDivider()
            LazyColumn(Modifier.fillMaxWidth()) {
                items(notLogged, key = { it.uid }) { student ->
                    val pending = student.uid in state.manualPending
                    ListItem(
                        modifier = Modifier.clickable(enabled = !pending) { onMark(student.uid) },
                        leadingContent = {
                            Checkbox(
                                checked = pending,
                                onCheckedChange = { checked -> if (checked) onMark(student.uid) },
                                enabled = !pending
                            )
                        },
                        headlineContent = { Text(student.name) },
                        supportingContent = { Text("Roll ${student.rollNo ?: "\u2014"}") }
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}
