package com.example.faceattendance.ui.admin

import androidx.camera.core.CameraSelector
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlipCameraAndroid
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.faceattendance.ui.camera.CameraAnalysisView
import com.example.faceattendance.ui.camera.CameraPermissionGate
import com.example.faceattendance.ui.camera.FaceOverlay
import com.example.faceattendance.ui.camera.OverlayBox
import com.example.faceattendance.ui.common.ErrorView
import com.example.faceattendance.ml.FaceEmbedder
import com.example.faceattendance.ui.theme.RecognizedGreen
import com.example.faceattendance.ui.theme.RecognizingRed

/** Fullscreen live scan: camera + overlay box + progress. Used for new registration and face update. */
@Composable
fun ScanScreen(
    onClose: () -> Unit,
    viewModel: ScanViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var lens by rememberSaveable { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    var cameraError by rememberSaveable { mutableStateOf<String?>(null) }
    val phase = state.phase

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        if (phase == ScanPhase.ModelMissing) {
            ErrorView(
                message = "Face model not found.\nCopy ${FaceEmbedder.MODEL_ASSET} (MobileFaceNet, 112x112 → 192-d) " +
                    "to app/src/main/assets/ and rebuild.",
                modifier = Modifier.safeDrawingPadding(),
                secondaryLabel = "Close",
                onSecondary = onClose
            )
            return@Box
        }

        CameraPermissionGate {
            CameraAnalysisView(
                lensFacing = lens,
                onFrame = { viewModel.onFrame(it) },
                modifier = Modifier.fillMaxSize(),
                onCameraError = { cameraError = it }
            )

            val box = state.box
            FaceOverlay(
                boxes = if (box != null) {
                    listOf(
                        OverlayBox(
                            rect = box,
                            color = if (state.boxOk) RecognizedGreen else RecognizingRed,
                            thicknessDp = if (phase == ScanPhase.Scanning) 5f else 3f
                        )
                    )
                } else emptyList(),
                frameWidth = state.frameWidth,
                frameHeight = state.frameHeight,
                mirror = lens == CameraSelector.LENS_FACING_FRONT
            )

            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .safeDrawingPadding()
                    .padding(8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(shape = MaterialTheme.shapes.extraLarge, color = Color.Black.copy(alpha = 0.5f)) {
                    IconButton(onClick = onClose) {
                        Icon(Icons.Filled.Close, contentDescription = "Close", tint = Color.White)
                    }
                }
                Surface(shape = MaterialTheme.shapes.extraLarge, color = Color.Black.copy(alpha = 0.5f)) {
                    Text(
                        if (viewModel.mode == ScanMode.NEW) "Register ${viewModel.personName}"
                        else "Update face: ${viewModel.personName}",
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
                Surface(shape = MaterialTheme.shapes.extraLarge, color = Color.Black.copy(alpha = 0.5f)) {
                    IconButton(
                        onClick = {
                            cameraError = null
                            lens = if (lens == CameraSelector.LENS_FACING_BACK) {
                                CameraSelector.LENS_FACING_FRONT
                            } else CameraSelector.LENS_FACING_BACK
                        },
                        enabled = phase == ScanPhase.Idle
                    ) {
                        Icon(Icons.Filled.FlipCameraAndroid, contentDescription = "Switch camera", tint = Color.White)
                    }
                }
            }

            // Bottom panel
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .safeDrawingPadding()
                        .padding(12.dp),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val message = cameraError ?: state.hint
                        Text(
                            message,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (cameraError != null) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurface
                        )
                        when (phase) {
                            ScanPhase.Idle -> Button(
                                onClick = viewModel::start,
                                enabled = cameraError == null,
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Start 3-second scan") }

                            ScanPhase.Scanning -> {
                                LinearProgressIndicator(
                                    progress = { state.progress },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text(
                                    "Good frames: ${state.accepted}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                OutlinedButton(onClick = viewModel::cancelScan, modifier = Modifier.fillMaxWidth()) {
                                    Text("Cancel")
                                }
                            }

                            ScanPhase.Saving -> {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }

                            is ScanPhase.Failed -> Button(onClick = viewModel::retry, modifier = Modifier.fillMaxWidth()) {
                                Text("Try again")
                            }

                            else -> Unit
                        }
                    }
                }
            }
        }

        // Success overlay (credentials for a new account)
        if (phase is ScanPhase.Success) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                Column(
                    modifier = Modifier
                        .safeDrawingPadding()
                        .padding(24.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = RecognizedGreen,
                        modifier = Modifier.size(64.dp)
                    )
                    Text(
                        phase.result.message,
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center
                    )
                    phase.result.credentials?.let { CredentialsCard(it) }
                    Button(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("Done") }
                }
            }
        }

        if (phase == ScanPhase.Saving) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
    }
}
