package com.example.faceattendance.ui.teacher

import android.graphics.Bitmap
import android.graphics.RectF
import android.os.SystemClock
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.faceattendance.data.model.Role
import com.example.faceattendance.data.repository.ClassroomRepository
import com.example.faceattendance.data.repository.FaceTemplateRepository
import com.example.faceattendance.data.repository.SessionRepository
import com.example.faceattendance.data.repository.UserRepository
import com.example.faceattendance.ml.FaceCropper
import com.example.faceattendance.ml.FaceDetectorService
import com.example.faceattendance.ml.FaceEmbedder
import com.example.faceattendance.ml.FaceMatcher
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import kotlin.math.min
import kotlin.math.roundToInt

/** One face box on screen. [rect] is in analysis-bitmap coordinates. */
data class SessionBox(val rect: RectF, val matched: Boolean, val label: String)

/** A student enrolled in the class (for the manual mark sheet). */
data class RosterEntry(val uid: String, val name: String, val rollNo: String?)

data class SessionUiState(
    /** true while the roster AND the face templates are being downloaded: the screen shows a spinner */
    val loading: Boolean = true,
    val error: String? = null,
    /** true = no model file: recognition is off, manual marking still works */
    val modelMissing: Boolean = false,
    /** set when the face templates could not be downloaded: recognition is off, manual marking still works */
    val templateError: String? = null,
    val className: String = "",
    val totalStudents: Int = 0,
    /** students of this class that have no face template in the cloud (never registered) */
    val withoutTemplate: Int = 0,
    /** distinct students recognized by face this run */
    val recognized: Int = 0,
    /** students with a confirmed attendance record (auto or manual) */
    val logged: Int = 0,
    /** faces currently visible that are not (yet) matched */
    val unknown: Int = 0,
    val boxes: List<SessionBox> = emptyList(),
    val frameWidth: Int = 0,
    val frameHeight: Int = 0,
    val roster: List<RosterEntry> = emptyList(),
    val loggedSet: Set<String> = emptySet(),
    /** students whose manual mark is being written */
    val manualPending: Set<String> = emptySet(),
    val manualMessage: String? = null,
    val ending: Boolean = false,
    val ended: Boolean = false,
    val endError: String? = null
)

/**
 * Live attendance session (cloud-only templates).
 *
 * load(): roster -> face templates downloaded from Firestore (server, never a cache) for exactly the
 * students of this class -> held in memory in [templates]. Room is NOT used. While this runs
 * [SessionUiState.loading] is true and the screen shows a spinner; the camera starts only after.
 * If the download fails, [SessionUiState.templateError] is set, the camera stays off and manual
 * marking still works; Retry calls load() again.
 *
 * Per frame (analysis thread): ML Kit boxes -> for each face (max [MAX_FACES]) whose tracking ID is
 * not yet matched, embed (at most every [RECOGNIZE_RETRY_MS]) and compare by cosine similarity against
 * the in-memory templates. score >= 0.70 -> the track turns green and the attendance record is written
 * once (doc id = sessionId_studentUid, plus an exists-check).
 *
 * Manual marking ([markManual]) writes the same document with markedBy = "manual".
 */
@HiltViewModel
class SessionViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val classrooms: ClassroomRepository,
    private val users: UserRepository,
    private val sessions: SessionRepository,
    private val faceTemplates: FaceTemplateRepository,
    private val detector: FaceDetectorService,
    private val embedder: FaceEmbedder
) : ViewModel() {

    companion object {
        const val MAX_FACES = 4
        const val RECOGNIZE_RETRY_MS = 500L
        const val LOG_RETRY_MS = 3_000L
        const val MIN_FACE_FRACTION = 0.12f
        const val END_TIMEOUT_MS = 8_000L
    }

    private class Track {
        var matchedUid: String? = null
        var score: Float = 0f
        var lastAttemptMs: Long = 0L
    }

    private val classId: String = savedStateHandle.get<String>("classId").orEmpty()
    private val sessionId: String = savedStateHandle.get<String>("sessionId").orEmpty()

    // Set before `ready` flips to true, read on the analysis thread afterwards.
    @Volatile private var ready = false
    @Volatile private var templates: Map<String, FloatArray> = emptyMap()
    @Volatile private var names: Map<String, String> = emptyMap()

    private val tracks = HashMap<Int, Track>() // analysis thread only
    private val recognizedUids = HashSet<String>() // analysis thread only
    private val loggedUids: MutableSet<String> = ConcurrentHashMap.newKeySet<String>()
    private val pendingUids: MutableSet<String> = ConcurrentHashMap.newKeySet<String>()
    private val logFailedAtMs = ConcurrentHashMap<String, Long>()

    private val _state = MutableStateFlow(SessionUiState())
    val state: StateFlow<SessionUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        ready = false
        tracks.clear()
        _state.update { it.copy(loading = true, error = null, templateError = null) }
        viewModelScope.launch {
            try {
                if (classId.isEmpty() || sessionId.isEmpty()) error("Missing class or session.")
                val recognitionEnabled = embedder.isModelAvailable()
                val classroom = classrooms.get(classId) ?: error("This classroom no longer exists.")
                val ids = classroom.studentIds.toSet()
                val profiles = users.listByRole(Role.STUDENT).filter { it.uid in ids }
                val byUid = profiles.associateBy { it.uid }
                val nameMap = profiles.associate { it.uid to it.name.ifBlank { "Student" } }
                val rosterList = classroom.studentIds.map { id ->
                    val p = byUid[id]
                    RosterEntry(id, p?.name?.ifBlank { null } ?: "(removed student)", p?.rollNo)
                }.sortedBy { it.name.lowercase() }
                val already = sessions.loggedStudentUids(sessionId)

                // Face templates: straight from Firestore, held in memory only.
                var templateMap: Map<String, FloatArray> = emptyMap()
                var templateError: String? = null
                if (recognitionEnabled) {
                    try {
                        templateMap = withContext(Dispatchers.IO) { faceTemplates.fetchFromCloud(ids) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        templateError = "Could not download the faces from the cloud: " +
                            (e.message ?: "unknown error")
                    }
                }

                names = nameMap
                templates = templateMap
                loggedUids.addAll(already)
                ready = recognitionEnabled && templateError == null

                _state.update {
                    it.copy(
                        loading = false,
                        modelMissing = !recognitionEnabled,
                        templateError = templateError,
                        className = classroom.name,
                        totalStudents = ids.size,
                        withoutTemplate = ids.count { id -> id !in templateMap },
                        roster = rosterList,
                        logged = loggedUids.size,
                        loggedSet = loggedUids.toSet()
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.message ?: "Could not start the session.") }
            }
        }
    }

    // ---- frame loop (CameraX analysis thread) -------------------------------------------------

    fun onFrame(bitmap: Bitmap) {
        val current = _state.value
        if (!ready || current.ending || current.ended) return

        val w = bitmap.width
        val h = bitmap.height
        val detected = try {
            detector.detectBlocking(bitmap)
        } catch (e: Exception) {
            return
        }
        val faces = detected
            .sortedByDescending { it.boundingBox.width() * it.boundingBox.height() }
            .take(MAX_FACES)

        val now = SystemClock.elapsedRealtime()
        val seen = HashSet<Int>()
        val boxes = ArrayList<SessionBox>(faces.size)
        var unknown = 0
        val activeTemplates = templates

        for (face in faces) {
            val trackingId = face.trackingId
            val track = if (trackingId != null) {
                seen.add(trackingId)
                tracks.getOrPut(trackingId) { Track() }
            } else {
                Track() // no tracking id: never cache a match for this face
            }
            val b = face.boundingBox

            val bigEnough = min(b.width(), b.height()).toFloat() / min(w, h) >= MIN_FACE_FRACTION
            if (track.matchedUid == null && activeTemplates.isNotEmpty() && bigEnough &&
                now - track.lastAttemptMs >= RECOGNIZE_RETRY_MS
            ) {
                track.lastAttemptMs = now
                try {
                    val crop = FaceCropper.crop(bitmap, b)
                    val embedding = embedder.embed(crop)
                    crop.recycle()
                    val match = FaceMatcher.bestMatch(embedding, activeTemplates)
                    if (match != null && match.isMatch) {
                        track.matchedUid = match.uid
                        track.score = match.score
                    }
                } catch (e: Exception) {
                    // Skip this attempt; the next one retries.
                }
            }

            val uid = track.matchedUid
            if (uid != null) {
                recognizedUids.add(uid)
                ensureLogged(uid, now)
                val name = names[uid] ?: "Student"
                val label = if (uid in loggedUids) {
                    "\u2713 $name logged"
                } else {
                    val pct = (track.score * 100f).roundToInt().coerceIn(0, 100)
                    "$name $pct%"
                }
                boxes.add(SessionBox(RectF(b), true, label))
            } else {
                unknown++
                boxes.add(SessionBox(RectF(b), false, "Recognizing\u2026"))
            }
        }
        tracks.keys.retainAll(seen)

        val recognizedCount = recognizedUids.size
        val loggedCount = loggedUids.size
        _state.update {
            it.copy(
                boxes = boxes,
                frameWidth = w,
                frameHeight = h,
                recognized = recognizedCount,
                logged = loggedCount,
                loggedSet = if (it.loggedSet.size == loggedCount) it.loggedSet else loggedUids.toSet(),
                unknown = unknown
            )
        }
    }

    /** Writes the attendance record once per student; retries (every few seconds) after a failure. */
    private fun ensureLogged(uid: String, now: Long) {
        if (uid in loggedUids || uid in pendingUids) return
        val failedAt = logFailedAtMs[uid]
        if (failedAt != null && now - failedAt < LOG_RETRY_MS) return
        pendingUids.add(uid)
        viewModelScope.launch(Dispatchers.IO) {
            try {
                sessions.logAttendance(sessionId, classId, uid, "auto")
                loggedUids.add(uid) // also covers "record already existed"
                logFailedAtMs.remove(uid)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logFailedAtMs[uid] = SystemClock.elapsedRealtime()
            } finally {
                pendingUids.remove(uid)
            }
        }
    }

    // ---- manual marking -----------------------------------------------------------------------

    /** Teacher ticks a student in the manual sheet: writes attendance with markedBy = "manual". */
    fun markManual(uid: String) {
        if (uid in loggedUids || uid in _state.value.manualPending) return
        _state.update { it.copy(manualPending = it.manualPending + uid, manualMessage = null) }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { sessions.logAttendance(sessionId, classId, uid, "manual") }
                loggedUids.add(uid) // also covers "record already existed"
                _state.update {
                    it.copy(
                        manualPending = it.manualPending - uid,
                        logged = loggedUids.size,
                        loggedSet = loggedUids.toSet()
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        manualPending = it.manualPending - uid,
                        manualMessage = "Could not mark attendance: ${e.message ?: "unknown error"}"
                    )
                }
            }
        }
    }

    fun dismissManualMessage() = _state.update { it.copy(manualMessage = null) }

    // ---- ending -------------------------------------------------------------------------------

    /**
     * Writes endedAt. If the network is down the write stays queued in Firestore's offline cache,
     * so after [END_TIMEOUT_MS] the session is treated as ended locally.
     */
    fun endSession() {
        if (_state.value.ending) return
        _state.update { it.copy(ending = true, endError = null) }
        viewModelScope.launch {
            try {
                withTimeoutOrNull(END_TIMEOUT_MS) { sessions.endSession(sessionId) }
                _state.update { it.copy(ending = false, ended = true) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(ending = false, endError = "Could not end the session: ${e.message}") }
            }
        }
    }

    fun dismissEndError() = _state.update { it.copy(endError = null) }
}
