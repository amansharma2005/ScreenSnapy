package com.screenshotorganiser.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import com.screenshotorganiser.data.ScreenshotEntity
import java.security.MessageDigest

data class ImageHashes(val sha256: String, val pHash: Long?)

data class DuplicateGroup(
    val reason: String, // "Exact duplicate" or "Visually similar"
    val items: List<ScreenshotEntity>
)

object DuplicateDetector {
    fun computeHashes(context: Context, uriString: String): ImageHashes {
        val uri = Uri.parse(uriString)
        val sha256 = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val md = MessageDigest.getInstance("SHA-256")
                val buf = ByteArray(8192)
                while (true) {
                    val read = stream.read(buf)
                    if (read <= 0) break
                    md.update(buf, 0, read)
                }
                md.digest().joinToString("") { "%02x".format(it) }
            } ?: ""
        }.getOrDefault("")

        val pHash = runCatching {
            val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val bmp = BitmapFactory.decodeStream(stream, null, opts) ?: return@use null
                val scaled = Bitmap.createScaledBitmap(bmp, 9, 8, true)
                val hash = computeDHash(scaled)
                scaled.recycle()
                bmp.recycle()
                hash
            }
        }.getOrNull()

        return ImageHashes(sha256, pHash)
    }

    private fun computeDHash(bmp9x8: Bitmap): Long {
        var hash = 0L
        var bit = 0
        for (y in 0 until 8) {
            for (x in 0 until 8) {
                val left = luminance(bmp9x8.getPixel(x, y))
                val right = luminance(bmp9x8.getPixel(x + 1, y))
                if (left > right) hash = hash or (1L shl bit)
                bit++
            }
        }
        return hash
    }

    private fun luminance(pixel: Int): Int =
        (Color.red(pixel) * 299 + Color.green(pixel) * 587 + Color.blue(pixel) * 114) / 1000

    fun hammingDistance(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

    fun findDuplicateGroups(items: List<ScreenshotEntity>, similarityThreshold: Int = 8): List<DuplicateGroup> {
        val groups = mutableListOf<DuplicateGroup>()
        val grouped = mutableSetOf<String>()

        // 1. Exact SHA-256 duplicates
        items.filter { it.sha256.isNotEmpty() }
            .groupBy { it.sha256 }
            .values
            .filter { it.size > 1 }
            .forEach { dupes ->
                groups += DuplicateGroup("Exact duplicate", dupes)
                dupes.forEach { grouped += it.uri }
            }

        // 2. Perceptually similar screenshots via 64-bit dHash
        val remaining = items.filter { it.uri !in grouped && it.pHash != null }
        val visited = mutableSetOf<String>()
        for (i in remaining.indices) {
            val anchor = remaining[i]
            if (anchor.uri in visited) continue
            val anchorHash = anchor.pHash ?: continue
            val cluster = mutableListOf(anchor)
            for (j in i + 1 until remaining.size) {
                val cand = remaining[j]
                if (cand.uri in visited) continue
                val candHash = cand.pHash ?: continue
                if (hammingDistance(anchorHash, candHash) <= similarityThreshold) {
                    cluster += cand
                    visited += cand.uri
                }
            }
            if (cluster.size > 1) {
                visited += anchor.uri
                groups += DuplicateGroup("Visually similar", cluster)
            }
        }

        return groups
    }
}

