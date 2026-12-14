package com.example.faceattendance.ml

import com.google.mlkit.vision.face.Face
import kotlin.math.abs
import kotlin.math.min

/** Frame-rejection rules for enrolment: face too small / not centered / cut off / turned. (Blur: see FaceCropper.) */
object FaceQuality {

    /** Shorter side of the face box must be at least this fraction of the frame's shorter side. */
    const val MIN_FACE_FRACTION = 0.25f

    /** Face center may be at most this fraction of the frame width/height away from the frame center. */
    const val CENTER_TOLERANCE = 0.20f

    const val MAX_YAW_DEGREES = 20f
    const val MAX_ROLL_DEGREES = 20f

    /** Variance-of-Laplacian floor on the 112x112 crop. Lower it if good lighting still gets "blurry". */
    const val BLUR_THRESHOLD = 45.0

    enum class Issue(val message: String) {
        CUT_OFF("Keep your whole face inside the frame"),
        TOO_SMALL("Move closer"),
        NOT_CENTERED("Center your face in the frame"),
        TURNED("Look straight at the camera")
    }

    /** Returns the first problem found, or null if the face is acceptable. */
    fun assess(face: Face, frameWidth: Int, frameHeight: Int): Issue? {
        val b = face.boundingBox
        if (b.left < 0 || b.top < 0 || b.right > frameWidth || b.bottom > frameHeight) return Issue.CUT_OFF

        val faceSide = min(b.width(), b.height()).toFloat()
        if (faceSide / min(frameWidth, frameHeight) < MIN_FACE_FRACTION) return Issue.TOO_SMALL

        val dx = abs(b.exactCenterX() - frameWidth / 2f) / frameWidth
        val dy = abs(b.exactCenterY() - frameHeight / 2f) / frameHeight
        if (dx > CENTER_TOLERANCE || dy > CENTER_TOLERANCE) return Issue.NOT_CENTERED

        if (abs(face.headEulerAngleY) > MAX_YAW_DEGREES || abs(face.headEulerAngleZ) > MAX_ROLL_DEGREES) {
            return Issue.TURNED
        }
        return null
    }
}
