package com.screenshotorganiser.ai

import com.screenshotorganiser.data.ScreenshotEntity

data class VisualMatch(
    val item: ScreenshotEntity,
    val similarity: Float
)

/**
 * Lightweight on-device visual similarity using SHA-256 (exact match) and
 * 64-bit perceptual dHash Hamming distance (resized, compressed, or slightly altered copies).
 * Zero ML runtime or RAM overhead on budget Android phones.
 */
object VisualSimilarityEngine {
    fun findSimilar(
        target: ScreenshotEntity,
        candidates: List<ScreenshotEntity>,
        maxHammingDistance: Int = 14,
        maxResults: Int = 20
    ): List<VisualMatch> {
        val targetHash = target.pHash
        return candidates.asSequence()
            .filter { it.uri != target.uri }
            .mapNotNull { cand ->
                val isExact = target.sha256.isNotEmpty() && target.sha256 == cand.sha256
                if (isExact) {
                    VisualMatch(cand, 1.0f)
                } else if (targetHash != null && cand.pHash != null) {
                    val dist = DuplicateDetector.hammingDistance(targetHash, cand.pHash)
                    if (dist <= maxHammingDistance) {
                        val score = (1f - dist / 64f).coerceIn(0f, 1f)
                        VisualMatch(cand, score)
                    } else null
                } else null
            }
            .sortedByDescending { it.similarity }
            .take(maxResults)
            .toList()
    }
}
