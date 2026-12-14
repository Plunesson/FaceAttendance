package com.example.faceattendance.ml

import android.content.Context
import android.graphics.Bitmap
import dagger.hilt.android.qualifiers.ApplicationContext
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import javax.inject.Inject
import javax.inject.Singleton

/**
 * MobileFaceNet (TFLite): 112x112 RGB float input normalized to [-1, 1], 192-d output,
 * L2-normalized. The interpreter is created lazily so a missing model file doesn't crash startup.
 */
@Singleton
class FaceEmbedder @Inject constructor(
    @ApplicationContext private val context: Context
) {
    companion object {
        const val MODEL_ASSET = "MobileFaceNet.tflite"
        const val INPUT_SIZE = 112
        const val EMBEDDING_DIM = 192
    }

    private val lock = Any()
    private var interpreter: Interpreter? = null
    private var outputDim = EMBEDDING_DIM
    private val inputBuffer: ByteBuffer =
        ByteBuffer.allocateDirect(1 * INPUT_SIZE * INPUT_SIZE * 3 * 4).order(ByteOrder.nativeOrder())
    private val pixels = IntArray(INPUT_SIZE * INPUT_SIZE)

    fun isModelAvailable(): Boolean =
        context.assets.list("")?.contains(MODEL_ASSET) == true

    /** Returns an L2-normalized embedding for an aligned-ish face crop. Thread-safe (serialized). */
    fun embed(face: Bitmap): FloatArray = synchronized(lock) {
        val itp = ensureInterpreter()
        val input = if (face.width == INPUT_SIZE && face.height == INPUT_SIZE) {
            face
        } else {
            Bitmap.createScaledBitmap(face, INPUT_SIZE, INPUT_SIZE, true)
        }

        input.getPixels(pixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)
        inputBuffer.rewind()
        for (p in pixels) {
            // ARGB_8888 -> RGB, scaled to [-1, 1]
            inputBuffer.putFloat((((p shr 16) and 0xFF) - 127.5f) / 127.5f)
            inputBuffer.putFloat((((p shr 8) and 0xFF) - 127.5f) / 127.5f)
            inputBuffer.putFloat(((p and 0xFF) - 127.5f) / 127.5f)
        }
        if (input !== face) input.recycle()

        inputBuffer.rewind()
        val output = Array(1) { FloatArray(outputDim) }
        itp.run(inputBuffer, output)
        FaceMatcher.l2Normalize(output[0])
    }

    private fun ensureInterpreter(): Interpreter {
        interpreter?.let { return it }
        if (!isModelAvailable()) {
            throw IllegalStateException(
                "Model file missing: put $MODEL_ASSET in app/src/main/assets/ and rebuild."
            )
        }
        val fd = context.assets.openFd(MODEL_ASSET)
        val mapped = fd.use {
            FileInputStream(it.fileDescriptor).channel.use { ch ->
                ch.map(FileChannel.MapMode.READ_ONLY, it.startOffset, it.declaredLength)
            }
        }
        val itp = Interpreter(mapped, Interpreter.Options().setNumThreads(2))

        val inShape = itp.getInputTensor(0).shape()
        check(inShape.size == 4 && inShape[1] == INPUT_SIZE && inShape[2] == INPUT_SIZE && inShape[3] == 3) {
            "Unexpected model input shape ${inShape.contentToString()}; expected [1,112,112,3]."
        }
        val outShape = itp.getOutputTensor(0).shape()
        check(outShape.size == 2 && outShape[0] == 1) {
            "Unexpected model output shape ${outShape.contentToString()}; expected [1,N]."
        }
        check(outShape[1] == EMBEDDING_DIM) {
            "Model outputs ${outShape[1]}-d embeddings; this app expects $EMBEDDING_DIM-d MobileFaceNet."
        }
        outputDim = outShape[1]
        interpreter = itp
        return itp
    }
}
