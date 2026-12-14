package com.example.faceattendance.ml

import android.graphics.Bitmap
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import javax.inject.Inject
import javax.inject.Singleton

/** ML Kit on-device face detector (bundled model). Tracking IDs are enabled for the live session screen. */
@Singleton
class FaceDetectorService @Inject constructor() {

    private val detector by lazy {
        FaceDetection.getClient(
            FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_NONE)
                .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_NONE)
                .setContourMode(FaceDetectorOptions.CONTOUR_MODE_NONE)
                .setMinFaceSize(0.15f)
                .enableTracking()
                .build()
        )
    }

    /**
     * Blocks until detection finishes. MUST be called off the main thread (the CameraX analysis
     * executor). [bitmap] must already be upright (rotation applied).
     */
    fun detectBlocking(bitmap: Bitmap): List<Face> =
        Tasks.await(detector.process(InputImage.fromBitmap(bitmap, 0)))
}
