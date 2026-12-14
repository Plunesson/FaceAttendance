package com.example.faceattendance.ui.admin

import android.graphics.Bitmap
import android.graphics.RectF
import android.os.SystemClock
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.faceattendance.data.model.Role
import com.example.faceattendance.data.repository.AccountProvisioner
import com.example.faceattendance.data.repository.FaceTemplateRepository
import com.example.faceattendance.data.repository.UserRepository
import com.example.faceattendance.ml.FaceCropper
import com.example.faceattendance.ml.FaceDetectorService
import com.example.faceattendance.ml.FaceEmbedder
import com.example.faceattendance.ml.FaceMatcher
import com.example.faceattendance.ml.FaceQuality
import com.example.faceattendance.util.CredentialGenerator
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.mlkit.vision.face.Face
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import kotlin.math.hypot
import kotlin.math.min

enum class ScanMode { NEW, UPDATE }

data class Credentials(val email: String, val password: String)

data class ScanResult(val message: String, val credentials: Credentials?)

sealed interface ScanPhase {
    data object Idle : ScanPhase
    data object Scanning : ScanPhase
    data object Saving : ScanPhase
    data class Success(val result: ScanResult) : ScanPhase
    data class Failed(val message: String) : ScanPhase
    data object ModelMissing : ScanPhase
}

data class ScanUiState(
    val phase: ScanPhase = ScanPhase.Idle,
    val progress: Float = 0f,
    val accepted: Int = 0,
    val hint: String = "Position your face in the frame",
    val box: RectF? = null,
    val boxOk: Boolean = false,
    val frameWidth: Int = 0,
    val frameHeight: Int = 0
)

/**
 * Live enrolment scan used for both "register new student" and "update face".
 *
 * Timing: capture runs for [SCAN_MS]; if fewer than [MIN_SAMPLES] good frames were collected it keeps
 * going until enough are collected, with a hard stop at [HARD_CAP_MS] (then the scan fails).
 * Every frame: detect -> quality gates (size/center/cut-off/pose) -> crop 112x112 -> blur gate
 * (variance of Laplacian) -> embed. The best [KEEP_BEST] embeddings (sharpest, most centered) are
 * L2-normalized, averaged and re-normalized into ONE template.
 */
@HiltViewModel
class ScanViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val detector: FaceDetectorService,
    private val embedder: FaceEmbedder,
    private val faceTemplates: FaceTemplateRepository,
    private val users: UserRepository,
    private val provisioner: AccountProvisioner
) : ViewModel() {

    companion object {
        const val SCAN_MS = 3_000L
        const val HARD_CAP_MS = 10_000L
        const val MIN_SAMPLES = 5
        const val KEEP_BEST = 10
    }

    val mode: ScanMode = if (savedStateHandle.get<String>("mode") == "update") ScanMode.UPDATE else ScanMode.NEW
    val personName: String = savedStateHandle.get<String>("name").orEmpty()
    private val rollNo: String = savedStateHandle.get<String>("rollNo").orEmpty()
    private val targetUid: String = savedStateHandle.get<String>("uid").orEmpty()

    private class Candidate(val score: Float, val embedding: FloatArray)

    private val candidates = ArrayList<Candidate>()
    private val acceptedTotal = AtomicInteger(0)
    private val finishing = AtomicBoolean(false)
    @Volatile private var scanStartMs = 0L

    private val _state = MutableStateFlow(
        ScanUiState(phase = if (embedder.isModelAvailable()) ScanPhase.Idle else ScanPhase.ModelMissing)
    )
    val state: StateFlow<ScanUiState> = _state.asStateFlow()

    // ---- user actions -------------------------------------------------------------------------

    fun start() {
        if (_state.value.phase != ScanPhase.Idle) return
        synchronized(candidates) { candidates.clear() }
        acceptedTotal.set(0)
        finishing.set(false)
        scanStartMs = SystemClock.elapsedRealtime()
        _state.update { it.copy(phase = ScanPhase.Scanning, progress = 0f, accepted = 0, hint = "Hold still…") }
    }

    fun cancelScan() {
        if (_state.value.phase == ScanPhase.Scanning) {
            finishing.set(true)
            _state.update { it.copy(phase = ScanPhase.Idle, progress = 0f, accepted = 0, hint = "Scan cancelled") }
        }
    }

    fun retry() {
        synchronized(candidates) { candidates.clear() }
        acceptedTotal.set(0)
        finishing.set(false)
        _state.update { it.copy(phase = ScanPhase.Idle, progress = 0f, accepted = 0, hint = "Position your face in the frame") }
    }

    // ---- frame processing (called on the CameraX analysis thread) -----------------------------

    fun onFrame(bitmap: Bitmap) {
        val phase = _state.value.phase
        if (phase != ScanPhase.Idle && phase != ScanPhase.Scanning) return
        val scanning = phase == ScanPhase.Scanning
        val w = bitmap.width
        val h = bitmap.height

        var hint = ""
        var ok = false
        var box: RectF? = null
        try {
            val face = detector.detectBlocking(bitmap)
                .maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }
            if (face == null) {
                hint = "No face detected"
            } else {
                box = RectF(face.boundingBox)
                val issue = FaceQuality.assess(face, w, h)
                if (issue != null) {
                    hint = issue.message
                } else {
                    val crop = FaceCropper.crop(bitmap, face.boundingBox)
                    val sharpness = FaceCropper.laplacianVariance(crop)
                    if (sharpness < FaceQuality.BLUR_THRESHOLD) {
                        hint = "Hold still, image is blurry"
                        crop.recycle()
                    } else {
                        ok = true
                        hint = if (scanning) "Hold still…" else "Looks good. Tap Start."
                        if (scanning) addCandidate(crop, face, sharpness, w, h) else crop.recycle()
                    }
                }
            }
        } catch (e: Exception) {
            fail("Face processing failed: ${e.message ?: e.javaClass.simpleName}")
            return
        }

        var progress = 0f
        var accepted = acceptedTotal.get()
        var elapsed = 0L
        if (scanning) {
            elapsed = SystemClock.elapsedRealtime() - scanStartMs
            progress = min(min(elapsed.toFloat() / SCAN_MS, 1f), min(accepted.toFloat() / MIN_SAMPLES, 1f))
            if (elapsed >= SCAN_MS && accepted < MIN_SAMPLES) hint = "Collecting clear frames… $hint"
        }

        val newHint = hint
        val newBox = box
        val newOk = ok
        val newProgress = progress
        val newAccepted = accepted
        _state.update {
            if (it.phase == ScanPhase.Idle || it.phase == ScanPhase.Scanning) {
                it.copy(
                    hint = newHint, box = newBox, boxOk = newOk, frameWidth = w, frameHeight = h,
                    progress = if (scanning) newProgress else it.progress,
                    accepted = if (scanning) newAccepted else it.accepted
                )
            } else it
        }

        if (scanning) {
            val enough = accepted >= MIN_SAMPLES
            val done = (elapsed >= SCAN_MS && enough) || elapsed >= HARD_CAP_MS
            if (done && finishing.compareAndSet(false, true)) {
                if (enough) save() else {
                    fail("Couldn't capture enough clear frames. Improve lighting, hold still and face the camera, then retry.")
                }
            }
        }
    }

    private fun addCandidate(crop: Bitmap, face: Face, sharpness: Double, frameW: Int, frameH: Int) {
        val embedding = embedder.embed(crop)
        crop.recycle()
        val b = face.boundingBox
        val offset = hypot(
            (b.exactCenterX() - frameW / 2f) / frameW,
            (b.exactCenterY() - frameH / 2f) / frameH
        ) * 2f
        val score = sharpness.toFloat() * (1f - 0.5f * offset.coerceIn(0f, 1f))
        synchronized(candidates) {
            candidates.add(Candidate(score, embedding))
            candidates.sortByDescending { it.score }
            while (candidates.size > KEEP_BEST) candidates.removeAt(candidates.size - 1)
        }
        acceptedTotal.incrementAndGet()
    }

    // ---- saving --------------------------------------------------------------------------------

    private fun save() {
        val template = synchronized(candidates) { FaceMatcher.averageTemplate(candidates.map { it.embedding }) }
        _state.update { it.copy(phase = ScanPhase.Saving, progress = 1f, hint = "Saving…") }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val result = when (mode) {
                    ScanMode.NEW -> registerNewStudent(template)
                    ScanMode.UPDATE -> {
                        check(targetUid.isNotEmpty()) { "No student selected." }
                        faceTemplates.save(targetUid, template)
                        ScanResult("Face updated for $personName.", null)
                    }
                }
                _state.update { it.copy(phase = ScanPhase.Success(result)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fail(friendly(e))
            }
        }
    }

    /**
     * Order: scan (done) -> Auth user (secondary app) -> users/{uid} doc -> Room template.
     * Any later failure rolls back the earlier steps so nothing half-created is left behind.
     */
    private suspend fun registerNewStudent(template: FloatArray): ScanResult {
        val email = CredentialGenerator.emailForRollNo(rollNo)
        val password = CredentialGenerator.temporaryPassword()
        provisioner.withNewAuthUser(email, password) { uid ->
            users.createProfile(uid, Role.STUDENT, personName, rollNo.trim())
            try {
                faceTemplates.save(uid, template)
            } catch (e: Exception) {
                runCatching { users.deleteProfile(uid) }
                throw e
            }
        }
        return ScanResult(
            "Account created for $personName (roll no ${rollNo.trim()}).",
            Credentials(email, password)
        )
    }

    private fun fail(message: String) {
        finishing.set(true)
        _state.update { it.copy(phase = ScanPhase.Failed(message), hint = message) }
    }

    private fun friendly(e: Exception): String = when (e) {
        is FirebaseAuthUserCollisionException -> "That roll number already has an account."
        is FirebaseNetworkException -> "No internet connection. Nothing was saved; retry the scan."
        is FirebaseFirestoreException ->
            if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                "Permission denied. Are you signed in as an admin with the latest rules published?"
            } else "Database error: ${e.message}"
        else -> e.message ?: "Something went wrong."
    }
}
