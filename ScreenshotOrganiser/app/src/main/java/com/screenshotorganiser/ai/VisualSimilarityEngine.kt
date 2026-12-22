package com.screenshotorganiser.ai

import com.screenshotorganiser.data.ScreenshotEntity
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class VisualMatch(
    val item: ScreenshotEntity,
    val similarity: Float
)

/**
 * Compact binary visual embedding storage & cosine similarity retrieval.
 * Stores L2-normalized feature vectors as signed INT8 ByteArray (~1.25 KB for 1280-dim MobileNetV4)
 * instead of verbose strings, keeping Room & RAM usage tiny on 2 GB devices.
 */
object VisualSimilarityEngine {
    fun quantizeUnitVector(raw: FloatArray): ByteArray {
        if (raw.isEmpty()) return ByteArray(0)
        var sumSq = 0.0
        for (v in raw) sumSq += v * v
        val norm = sqrt(sumSq).toFloat()
        if (norm <= 1e-8f) return ByteArray(raw.size)

        // Find max abs of normalized vector to maximize INT8 dynamic range; cosine similarity is scale-invariant
        var maxAbs = 0f
        for (v in raw) {
            val a = kotlin.math.abs(v / norm)
            if (a > maxAbs) maxAbs = a
        }
        val scale = if (maxAbs > 1e-8f) 127f / maxAbs else 127f

        return ByteArray(raw.size) { i ->
            ((raw[i] / norm) * scale).roundToInt().coerceIn(-127, 127).toByte()
        }
    }

    fun cosineSimilarity(a: ByteArray, b: ByteArray): Float {
        if (a.isEmpty() || a.size != b.size) return 0f
        var dot = 0L
        var normA = 0L
        var normB = 0L
        for (i in a.indices) {
            val ai = a[i].toInt()
            val bi = b[i].toInt()
            dot += ai * bi
            normA += ai * ai
            normB += bi * bi
        }
        if (normA == 0L || normB == 0L) return 0f
        return (dot.toDouble() / (sqrt(normA.toDouble()) * sqrt(normB.toDouble()))).toFloat()
            .coerceIn(-1f, 1f)
    }

    /**
     * Ranks visually similar screenshots strictly within the same embedding model version.
     */
    fun findSimilar(
        target: ScreenshotEntity,
        candidates: List<ScreenshotEntity>,
        minSimilarity: Float = 0.78f,
        maxResults: Int = 20
    ): List<VisualMatch> {
        val targetVec = target.visualEmbedding ?: return emptyList()
        if (targetVec.isEmpty() || target.modelVersion.isBlank()) return emptyList()

        return candidates.asSequence()
            .filter { it.uri != target.uri }
            .filter { it.modelVersion == target.modelVersion }
            .mapNotNull { cand ->
                val vec = cand.visualEmbedding ?: return@mapNotNull null
                val sim = cosineSimilarity(targetVec, vec)
                if (sim >= minSimilarity) VisualMatch(cand, sim) else null
            }
            .sortedByDescending { it.similarity }
            .take(maxResults)
            .toList()
    }
}

