package com.screenshotorganiser.ai

import com.screenshotorganiser.data.ScreenshotEntity
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class VisualMatch(
    val item: ScreenshotEntity,
    val similarity: Float
)

/**
 * Compact binary visual embedding storage & cosine similarity retrieval.
 * Mean-centers ReLU feature vectors before L2-normalization (Pearson correlation) so
 * unrelated screenshots score near 0 instead of falsely clustering around 0.75-0.85,
 * and cross-checks perceptual hash distance to prevent matching visually different images.
 */
object VisualSimilarityEngine {
    fun quantizeUnitVector(raw: FloatArray): ByteArray {
        if (raw.isEmpty()) return ByteArray(0)

        var mean = 0.0
        for (v in raw) mean += v
        mean /= raw.size

        var sumSq = 0.0
        val centered = FloatArray(raw.size) { i ->
            val c = (raw[i] - mean).toFloat()
            sumSq += c * c
            c
        }
        val norm = sqrt(sumSq).toFloat()
        if (norm <= 1e-8f) return ByteArray(raw.size)

        var maxAbs = 0f
        for (c in centered) {
            val a = abs(c / norm)
            if (a > maxAbs) maxAbs = a
        }
        val scale = if (maxAbs > 1e-8f) 127f / maxAbs else 127f

        return ByteArray(centered.size) { i ->
            ((centered[i] / norm) * scale).roundToInt().coerceIn(-127, 127).toByte()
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
     * Combines centered MobileNetV4 cosine similarity with perceptual dHash layout verification.
     */
    fun findSimilar(
        target: ScreenshotEntity,
        candidates: List<ScreenshotEntity>,
        minSimilarity: Float = 0.62f,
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
                val exactCopy = target.sha256.isNotEmpty() && target.sha256 == cand.sha256
                val pHashDist = if (target.pHash != null && cand.pHash != null) {
                    DuplicateDetector.hammingDistance(target.pHash, cand.pHash)
                } else null

                // Require strong visual match; if pHash is very far (> 22 bits), require very high embedding similarity (>= 0.80)
                val passesLayoutGuard = exactCopy || pHashDist == null || pHashDist <= 22 || sim >= 0.80f
                val effectiveScore = when {
                    exactCopy -> 1.0f
                    pHashDist != null && pHashDist <= 10 -> maxOf(sim, 0.90f)
                    else -> sim
                }
                if (effectiveScore >= minSimilarity && passesLayoutGuard) {
                    VisualMatch(cand, effectiveScore)
                } else null
            }
            .sortedByDescending { it.similarity }
            .take(maxResults)
            .toList()
    }
}
