package com.example.faceattendance.data.repository

import android.util.Log
import com.example.faceattendance.data.local.FaceTemplateDao
import com.example.faceattendance.data.local.FaceTemplateEntity
import com.example.faceattendance.data.local.FloatCodec
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Face templates.
 *
 * - Firestore `face_templates/{studentUid}` = { embedding: [192 doubles], dim, updatedAt } is the ONLY
 *   source used for recognition. [fetchFromCloud] reads from the SERVER (never from any local cache),
 *   so a phone can never match against an outdated face.
 * - Room is only a BACKUP on the admin's phone: [save] writes there too, and the admin screens use it
 *   for their "enrolled on this device" labels. Nothing in the teacher flow reads Room.
 *
 * Every cloud failure is rethrown as an IOException whose message contains the exact Firestore error
 * code (UNAVAILABLE, PERMISSION_DENIED, DEADLINE_EXCEEDED, ...), and is also logged (tag FaceTemplates).
 */
@Singleton
class FaceTemplateRepository @Inject constructor(
    private val dao: FaceTemplateDao,
    private val db: FirebaseFirestore
) {
    companion object {
        const val COLLECTION = "face_templates"
        private const val TAG = "FaceTemplates"
        /** First connection on a slow or filtered network can take longer than 10 seconds. */
        private const val CLOUD_TIMEOUT_MS = 20_000L
        private const val CLOUD_TIMEOUT_S = CLOUD_TIMEOUT_MS / 1000
        /** Firestore allows at most 30 values in a whereIn filter. */
        private const val IN_QUERY_LIMIT = 30
    }

    private val cloud get() = db.collection(COLLECTION)

    /** "UNAVAILABLE: <message>" for Firestore errors, "ClassName: <message>" for anything else. */
    private fun describe(e: Exception): String =
        if (e is FirebaseFirestoreException) "${e.code.name}: ${e.message}"
        else "${e.javaClass.simpleName}: ${e.message}"

    // ---- admin writes -------------------------------------------------------------------------

    /**
     * Admin registered or updated a face: upload to Firestore FIRST, then keep a backup in Room.
     * If the upload fails (offline, rules not published) this throws and Room is not touched, so the
     * caller's existing error handling / rollback runs exactly as for any failed registration.
     */
    suspend fun save(uid: String, embedding: FloatArray) {
        uploadToCloud(uid, embedding)
        dao.upsert(FaceTemplateEntity(uid, FloatCodec.toBytes(embedding), System.currentTimeMillis()))
    }

    private suspend fun uploadToCloud(uid: String, embedding: FloatArray) {
        val data = hashMapOf<String, Any>(
            "embedding" to embedding.map { it.toDouble() },
            "dim" to embedding.size,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        // Firestore queues writes while offline and set().await() would then wait forever.
        val finished = try {
            withTimeoutOrNull(CLOUD_TIMEOUT_MS) {
                cloud.document(uid).set(data).await()
                true
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "upload of $uid failed", e)
            throw IOException("Upload failed [${describe(e)}]", e)
        }
        if (finished == null) {
            Log.e(TAG, "upload of $uid timed out after ${CLOUD_TIMEOUT_S}s")
            throw IOException("Upload failed [TIMEOUT: no answer from Firestore within ${CLOUD_TIMEOUT_S} s]")
        }
    }

    /** Removes the template from this device's backup and (best effort, admin only) from the cloud. */
    suspend fun delete(uid: String) {
        dao.delete(uid)
        try {
            withTimeoutOrNull(CLOUD_TIMEOUT_MS) { cloud.document(uid).delete().await() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Not an admin, or offline: the local backup is already gone.
            Log.w(TAG, "cloud delete of $uid failed: ${describe(e)}")
        }
    }

    /**
     * One-way, admin only: uploads faces that exist ONLY in this phone's Room (students registered
     * before cloud storage existed). Faces already in the cloud are left alone. Never downloads.
     * @return how many faces were uploaded
     */
    suspend fun uploadLocalOnlyFacesToCloud(): Int {
        val localUids = dao.observeUids().first()
        if (localUids.isEmpty()) return 0
        val inCloud = queryCloud(localUids).map { it.id }.toSet()
        val missing = localUids.filter { it !in inCloud }
        if (missing.isEmpty()) return 0
        val local = getForUids(missing)
        for ((uid, embedding) in local) uploadToCloud(uid, embedding)
        return local.size
    }

    // ---- teacher read: cloud only ---------------------------------------------------------------

    /**
     * Downloads the templates of [uids] straight from the Firestore server (one query per 30 ids).
     * Students without a template are simply absent from the result.
     * Throws an IOException whose message contains the Firestore error code when the server fails.
     */
    suspend fun fetchFromCloud(uids: Collection<String>): Map<String, FloatArray> {
        val out = HashMap<String, FloatArray>()
        for (doc in queryCloud(uids)) {
            parseEmbedding(doc)?.let { out[doc.id] = it }
        }
        return out
    }

    private suspend fun queryCloud(uids: Collection<String>): List<DocumentSnapshot> {
        val docs = ArrayList<DocumentSnapshot>()
        for (chunk in uids.distinct().chunked(IN_QUERY_LIMIT)) {
            val snapshot = try {
                withTimeoutOrNull(CLOUD_TIMEOUT_MS) {
                    cloud.whereIn(FieldPath.documentId(), chunk).get(Source.SERVER).await()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "download of ${chunk.size} templates failed", e)
                throw IOException("Download failed [${describe(e)}]", e)
            }
            if (snapshot == null) {
                Log.e(TAG, "download of ${chunk.size} templates timed out after ${CLOUD_TIMEOUT_S}s")
                throw IOException("Download failed [TIMEOUT: no answer from Firestore within ${CLOUD_TIMEOUT_S} s]")
            }
            docs.addAll(snapshot.documents)
        }
        return docs
    }

    /** Null for a malformed document (missing or empty embedding, non-numeric entries). */
    private fun parseEmbedding(doc: DocumentSnapshot): FloatArray? {
        val raw = doc.get("embedding") as? List<*> ?: return null
        if (raw.isEmpty()) return null
        val values = FloatArray(raw.size)
        for (i in raw.indices) {
            val number = raw[i] as? Number ?: return null
            values[i] = number.toFloat()
        }
        return values
    }

    // ---- Room (admin backup / admin labels only) ------------------------------------------------

    suspend fun get(uid: String): FloatArray? = dao.get(uid)?.let { FloatCodec.fromBytes(it.embedding) }

    suspend fun getForUids(uids: Collection<String>): Map<String, FloatArray> {
        if (uids.isEmpty()) return emptyMap()
        val out = HashMap<String, FloatArray>()
        uids.toList().chunked(500).forEach { chunk ->
            dao.getByUids(chunk).forEach { out[it.studentUid] = FloatCodec.fromBytes(it.embedding) }
        }
        return out
    }

    fun observeEnrolledUids(): Flow<Set<String>> = dao.observeUids().map { it.toSet() }
}
