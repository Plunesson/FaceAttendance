package com.example.faceattendance.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** face_templates(studentUid TEXT PRIMARY KEY, embedding BLOB, updatedAt LONG). Never synced anywhere. */
@Entity(tableName = "face_templates")
data class FaceTemplateEntity(
    @PrimaryKey val studentUid: String,
    val embedding: ByteArray,
    val updatedAt: Long
) {
    override fun equals(other: Any?): Boolean =
        other is FaceTemplateEntity &&
            studentUid == other.studentUid &&
            updatedAt == other.updatedAt &&
            embedding.contentEquals(other.embedding)

    override fun hashCode(): Int =
        31 * (31 * studentUid.hashCode() + updatedAt.hashCode()) + embedding.contentHashCode()
}

/** FloatArray <-> little-endian bytes for the BLOB column. */
object FloatCodec {
    fun toBytes(values: FloatArray): ByteArray {
        val buffer = ByteBuffer.allocate(values.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        buffer.asFloatBuffer().put(values)
        return buffer.array()
    }

    fun fromBytes(bytes: ByteArray): FloatArray {
        val out = FloatArray(bytes.size / 4)
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(out)
        return out
    }
}
