package com.example.faceattendance.ml

import kotlin.math.sqrt

/** Vector math + matching for L2-normalized face embeddings. */
object FaceMatcher {

    /** Cosine similarity at or above this counts as a match (spec: 0.70). */
    const val MATCH_THRESHOLD = 0.70f

    data class Match(val uid: String, val score: Float) {
        val isMatch: Boolean get() = score >= MATCH_THRESHOLD
    }

    fun l2Normalize(v: FloatArray): FloatArray {
        var sum = 0.0
        for (x in v) sum += x.toDouble() * x
        val norm = sqrt(sum).toFloat()
        if (norm < 1e-12f) return v.copyOf()
        return FloatArray(v.size) { v[it] / norm }
    }

    /** L2-normalizes each embedding, averages them, then L2-normalizes the mean -> ONE template. */
    fun averageTemplate(embeddings: List<FloatArray>): FloatArray {
        require(embeddings.isNotEmpty()) { "No embeddings to average" }
        val dim = embeddings[0].size
        val acc = FloatArray(dim)
        for (e in embeddings) {
            require(e.size == dim) { "Embedding size mismatch" }
            val n = l2Normalize(e)
            for (i in 0 until dim) acc[i] += n[i]
        }
        for (i in 0 until dim) acc[i] /= embeddings.size.toFloat()
        return l2Normalize(acc)
    }

    /** Cosine similarity; robust to non-normalized inputs. */
    fun cosine(a: FloatArray, b: FloatArray): Float {
        require(a.size == b.size) { "Embedding size mismatch: ${a.size} vs ${b.size}" }
        var dot = 0.0
        var na = 0.0
        var nb = 0.0
        for (i in a.indices) {
            dot += a[i].toDouble() * b[i]
            na += a[i].toDouble() * a[i]
            nb += b[i].toDouble() * b[i]
        }
        val denom = sqrt(na) * sqrt(nb)
        return if (denom < 1e-12) 0f else (dot / denom).toFloat()
    }

    /** Best-scoring template (even if below threshold; check [Match.isMatch]). Null if no templates. */
    fun bestMatch(query: FloatArray, templates: Map<String, FloatArray>): Match? {
        var best: Match? = null
        for ((uid, t) in templates) {
            val s = cosine(query, t)
            if (best == null || s > best.score) best = Match(uid, s)
        }
        return best
    }
}
