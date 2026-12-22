package com.screenshotorganiser.ai

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.nio.FloatBuffer
import java.security.MessageDigest

data class ModelManifest(
    val modelVersion: String,
    val fileName: String,
    val sha256: String,
    val inputName: String,
    val outputName: String,
    val inputWidth: Int,
    val inputHeight: Int,
    val mean: FloatArray,
    val std: FloatArray
)

sealed class ModelStatus {
    data object Uninitialized : ModelStatus()
    data class Ready(val modelVersion: String, val sha256Short: String, val lastLatencyMs: Long) : ModelStatus()
    data class Fallback(val reason: String) : ModelStatus()
}

data class VisualSignals(
    val darkPixelRatio: Float,
    val colorfulPixelRatio: Float,
    val brightBackgroundRatio: Float
)

data class VisualExtractionResult(
    val embedding: ByteArray,
    val modelVersion: String,
    val signals: VisualSignals,
    val latencyMs: Long
)

/**
 * Pluggable head interface for fine-tuned MobileNetV4 screenshot category weights.
 * Standard ImageNet weights are NOT used for screenshot classification.
 */
interface ScreenshotClassifierHead {
    fun predict(embedding: FloatArray): Map<String, Float>?
}

object MobileNetV4Engine {
    const val FALLBACK_MODEL_VERSION = "visual_fallback_v1"
    private const val ASSET_DIR = "models"
    private const val MANIFEST_ASSET = "$ASSET_DIR/model_manifest.json"

    private val mutex = Mutex()
    private var env: OrtEnvironment? = null
    private var session: OrtSession? = null
    private var manifest: ModelManifest? = null

    @Volatile
    var status: ModelStatus = ModelStatus.Uninitialized
        private set

    // Plug in fine-tuned ScreenSnapy weights here once trained; null triggers explicit OCR+visual fallback classifier.
    @Volatile
    var customClassifierHead: ScreenshotClassifierHead? = null

    fun activeModelVersion(context: Context): String {
        val m = manifest ?: loadManifest(context)
        return if (status is ModelStatus.Fallback) FALLBACK_MODEL_VERSION else (m?.modelVersion ?: FALLBACK_MODEL_VERSION)
    }

    suspend fun ensureInitialized(context: Context, forceRetry: Boolean = false): ModelStatus =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                if (!forceRetry && session != null && status is ModelStatus.Ready) {
                    return@withLock status
                }
                if (forceRetry) releaseLocked()

                runCatching {
                    val m = loadManifest(context) ?: error("Missing model_manifest.json in assets")
                    manifest = m

                    val modelFile = prepareVerifiedModelFile(context, m)
                    val ortEnv = env ?: OrtEnvironment.getEnvironment().also { env = it }
                    val opts = OrtSession.SessionOptions().apply {
                        setIntraOpNumThreads(2)
                        setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT)
                        setMemoryPatternOptimization(false) // Keeps peak arena lower on 2 GB RAM devices
                    }
                    session = ortEnv.createSession(modelFile.absolutePath, opts)
                    opts.close()

                    val ready = ModelStatus.Ready(
                        modelVersion = m.modelVersion,
                        sha256Short = m.sha256.take(12),
                        lastLatencyMs = (status as? ModelStatus.Ready)?.lastLatencyMs ?: 0L
                    )
                    status = ready
                    ready
                }.getOrElse { err ->
                    releaseLocked()
                    val fb = ModelStatus.Fallback(err.message ?: "Model initialization failed")
                    status = fb
                    fb
                }
            }
        }

    suspend fun extractFeatures(context: Context, uriString: String): VisualExtractionResult? =
        withContext(Dispatchers.Default) {
            if (status is ModelStatus.Uninitialized) {
                ensureInitialized(context)
            }

            val m = manifest
            val targetW = m?.inputWidth ?: 224
            val targetH = m?.inputHeight ?: 224

            val bmp = decodeDownsampledBitmap(context, uriString, targetW, targetH) ?: return@withContext null
            val scaled = if (bmp.width == targetW && bmp.height == targetH) bmp
            else Bitmap.createScaledBitmap(bmp, targetW, targetH, true).also { bmp.recycle() }

            try {
                val signals = computeVisualSignals(scaled)
                val startMs = SystemClock.elapsedRealtime()

                val onnxEmbedding = mutex.withLock {
                    val s = session
                    val e = env
                    if (s != null && e != null && m != null) {
                        runOnnxInference(e, s, m, scaled)
                    } else null
                }

                val elapsed = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)

                if (onnxEmbedding != null && m != null) {
                    status = ModelStatus.Ready(m.modelVersion, m.sha256.take(12), elapsed)
                    VisualExtractionResult(
                        embedding = VisualSimilarityEngine.quantizeUnitVector(onnxEmbedding),
                        modelVersion = m.modelVersion,
                        signals = signals,
                        latencyMs = elapsed
                    )
                } else {
                    val fallbackVec = computeFallbackColorGrid(scaled)
                    VisualExtractionResult(
                        embedding = VisualSimilarityEngine.quantizeUnitVector(fallbackVec),
                        modelVersion = FALLBACK_MODEL_VERSION,
                        signals = signals,
                        latencyMs = elapsed
                    )
                }
            } finally {
                if (!scaled.isRecycled) scaled.recycle()
            }
        }

    suspend fun releaseSession() = withContext(Dispatchers.IO) {
        mutex.withLock { releaseLocked() }
    }

    private fun releaseLocked() {
        runCatching { session?.close() }
        session = null
    }

    private fun runOnnxInference(
        env: OrtEnvironment,
        session: OrtSession,
        m: ModelManifest,
        bmp: Bitmap
    ): FloatArray? = runCatching {
        val w = m.inputWidth
        val h = m.inputHeight
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)

        val plane = w * h
        val inputBuf = FloatBuffer.allocate(3 * plane)
        val meanR = m.mean[0]; val meanG = m.mean[1]; val meanB = m.mean[2]
        val stdR = m.std[0]; val stdG = m.std[1]; val stdB = m.std[2]

        // NCHW layout: R plane, G plane, B plane
        for (i in 0 until plane) {
            val px = pixels[i]
            inputBuf.put(i, (((px shr 16) and 0xFF) / 255f - meanR) / stdR)
            inputBuf.put(plane + i, (((px shr 8) and 0xFF) / 255f - meanG) / stdG)
            inputBuf.put(2 * plane + i, ((px and 0xFF) / 255f - meanB) / stdB)
        }
        inputBuf.rewind()

        val shape = longArrayOf(1L, 3L, h.toLong(), w.toLong())
        OnnxTensor.createTensor(env, inputBuf, shape).use { tensor ->
            session.run(mapOf(m.inputName to tensor)).use { results ->
                val outVal = results.get(m.outputName).orElse(results[0]).value
                when (outVal) {
                    is Array<*> -> (outVal.firstOrNull() as? FloatArray)?.copyOf()
                    is FloatArray -> outVal.copyOf()
                    else -> null
                }
            }
        }
    }.getOrNull()

    private fun decodeDownsampledBitmap(context: Context, uriString: String, reqW: Int, reqH: Int): Bitmap? =
        runCatching {
            val uri = Uri.parse(uriString)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

            var sample = 1
            while (bounds.outWidth / (sample * 2) >= reqW && bounds.outHeight / (sample * 2) >= reqH) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
        }.getOrNull()

    private fun computeVisualSignals(bmp: Bitmap): VisualSignals {
        val w = bmp.width
        val h = bmp.height
        val step = 4
        var total = 0
        var dark = 0
        var colorful = 0
        var bright = 0
        for (y in 0 until h step step) {
            for (x in 0 until w step step) {
                val px = bmp.getPixel(x, y)
                val r = Color.red(px)
                val g = Color.green(px)
                val b = Color.blue(px)
                val lum = (r * 299 + g * 587 + b * 114) / 1000
                val chroma = maxOf(r, g, b) - minOf(r, g, b)
                if (lum < 55) dark++
                if (lum > 225 && chroma < 25) bright++
                if (chroma > 65) colorful++
                total++
            }
        }
        val denom = total.coerceAtLeast(1).toFloat()
        return VisualSignals(
            darkPixelRatio = dark / denom,
            colorfulPixelRatio = colorful / denom,
            brightBackgroundRatio = bright / denom
        )
    }

    /** Deterministic 48-dim 4x4 RGB spatial descriptor used ONLY if ONNX model fails to initialize. */
    private fun computeFallbackColorGrid(bmp: Bitmap): FloatArray {
        val grid = 4
        val out = FloatArray(grid * grid * 3)
        val cellW = (bmp.width / grid).coerceAtLeast(1)
        val cellH = (bmp.height / grid).coerceAtLeast(1)
        var idx = 0
        for (gy in 0 until grid) {
            for (gx in 0 until grid) {
                var rSum = 0L; var gSum = 0L; var bSum = 0L; var count = 0
                for (y in gy * cellH until ((gy + 1) * cellH).coerceAtMost(bmp.height) step 4) {
                    for (x in gx * cellW until ((gx + 1) * cellW).coerceAtMost(bmp.width) step 4) {
                        val px = bmp.getPixel(x, y)
                        rSum += Color.red(px)
                        gSum += Color.green(px)
                        bSum += Color.blue(px)
                        count++
                    }
                }
                val d = (count.coerceAtLeast(1) * 255f)
                out[idx++] = rSum / d
                out[idx++] = gSum / d
                out[idx++] = bSum / d
            }
        }
        return out
    }

    private fun loadManifest(context: Context): ModelManifest? = runCatching {
        val text = context.assets.open(MANIFEST_ASSET).bufferedReader().use { it.readText() }
        val json = JSONObject(text)
        val meanArr = json.getJSONArray("mean")
        val stdArr = json.getJSONArray("std")
        ModelManifest(
            modelVersion = json.getString("model_version"),
            fileName = json.getString("file_name"),
            sha256 = json.getString("sha256").lowercase(),
            inputName = json.getString("input_name"),
            outputName = json.getString("output_name"),
            inputWidth = json.getInt("input_width"),
            inputHeight = json.getInt("input_height"),
            mean = floatArrayOf(meanArr.getDouble(0).toFloat(), meanArr.getDouble(1).toFloat(), meanArr.getDouble(2).toFloat()),
            std = floatArrayOf(stdArr.getDouble(0).toFloat(), stdArr.getDouble(1).toFloat(), stdArr.getDouble(2).toFloat())
        )
    }.getOrNull()

    private fun prepareVerifiedModelFile(context: Context, m: ModelManifest): File {
        val dir = File(context.filesDir, ASSET_DIR).apply { mkdirs() }
        val dst = File(dir, m.fileName)
        if (!dst.exists() || sha256File(dst) != m.sha256) {
            val tmp = File(dir, "${m.fileName}.tmp")
            context.assets.open("$ASSET_DIR/${m.fileName}").use { input ->
                tmp.outputStream().use { output -> input.copyTo(output) }
            }
            val actualHash = sha256File(tmp)
            if (actualHash != m.sha256) {
                tmp.delete()
                error("Model checksum mismatch (expected ${m.sha256.take(10)}, got ${actualHash.take(10)})")
            }
            if (dst.exists()) dst.delete()
            tmp.renameTo(dst)
        }
        return dst
    }

    private fun sha256File(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { stream ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val read = stream.read(buf)
                if (read <= 0) break
                md.update(buf, 0, read)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}

