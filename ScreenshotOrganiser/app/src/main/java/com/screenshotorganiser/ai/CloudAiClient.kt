package com.screenshotorganiser.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class GeminiAnalysisResult(
    val category: String,
    val sourceApp: String,
    val contentType: String,
    val confidence: Float,
    val needsReview: Boolean,
    val description: String,
    val tags: String,
    val extractedInfo: String,
    val ocrText: String,
    val searchKeywords: String,
    val modelVersion: String,
    val provider: String
)

data class ParsedQueryFilters(
    val categories: List<String>,
    val keywords: List<String>,
    val sourceApp: String?,
    val maxPrice: Double?,
    val minPrice: Double?,
    val dateRangeDays: Int?
)

class QuotaExceededException(message: String) : Exception(message)

object CloudAiClient {
    suspend fun checkHealth(baseUrl: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL("${baseUrl.trimEnd('/')}/health").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 4000
                readTimeout = 4000
            }
            try {
                if (conn.responseCode !in 200..299) error("HTTP ${conn.responseCode}")
                val json = JSONObject(conn.inputStream.bufferedReader().readText())
                val used = json.optInt("quota_used", 0)
                val limit = json.optInt("quota_limit", 500)
                "Connected ($used/$limit today)"
            } finally {
                conn.disconnect()
            }
        }
    }

    /**
     * Resizes the screenshot to <= 1024px JPEG (~70-120 KB) to save RAM & bandwidth on budget phones,
     * then sends it to the secure FastAPI Gemini gateway for structured image understanding.
     */
    suspend fun analyzeImage(
        context: Context,
        baseUrl: String,
        uriString: String,
        displayName: String,
        sha256: String,
        ocrHint: String = ""
    ): Result<GeminiAnalysisResult> = withContext(Dispatchers.IO) {
        runCatching {
            val b64 = encodeResizedJpegBase64(context, uriString, maxDim = 1024, quality = 80)
                ?: error("Could not read image")

            val payload = JSONObject().apply {
                put("image_base64", b64)
                put("mime_type", "image/jpeg")
                put("display_name", displayName)
                put("sha256", sha256)
                put("ocr_hint", ocrHint.take(500))
            }.toString()

            val conn = (URL("${baseUrl.trimEnd('/')}/analyze-image").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 8000
                readTimeout = 25000
                setRequestProperty("Content-Type", "application/json")
            }
            try {
                conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                if (conn.responseCode == 429) throw QuotaExceededException("Daily limit reached")
                if (conn.responseCode !in 200..299) error("HTTP ${conn.responseCode}")
                val json = JSONObject(conn.inputStream.bufferedReader().readText())
                GeminiAnalysisResult(
                    category = json.optString("category", "Uncategorised"),
                    sourceApp = json.optString("source_app", ""),
                    contentType = json.optString("content_type", "General"),
                    confidence = json.optDouble("confidence", 0.5).toFloat(),
                    needsReview = json.optBoolean("needs_review", false),
                    description = json.optString("description", ""),
                    tags = json.optString("tags", ""),
                    extractedInfo = json.optString("extracted_info", ""),
                    ocrText = json.optString("ocr_text", ocrHint),
                    searchKeywords = json.optString("search_keywords", ""),
                    modelVersion = json.optString("model_version", "gemini"),
                    provider = json.optString("provider", "gemini")
                )
            } finally {
                conn.disconnect()
            }
        }
    }

    /**
     * Converts a natural-language English/Hindi/Hinglish query into structured local Room filters.
     * NEVER uploads the user's screenshot library during search.
     */
    suspend fun parseQuery(baseUrl: String, query: String): Result<ParsedQueryFilters> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject().apply { put("query", query) }.toString()
                val conn = (URL("${baseUrl.trimEnd('/')}/parse-query").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 4000
                    readTimeout = 10000
                    setRequestProperty("Content-Type", "application/json")
                }
                try {
                    if (conn.responseCode == 429) throw QuotaExceededException("Daily limit reached")
                    conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                    if (conn.responseCode !in 200..299) error("HTTP ${conn.responseCode}")
                    val json = JSONObject(conn.inputStream.bufferedReader().readText())
                    val cats = buildList {
                        val arr = json.optJSONArray("categories")
                        if (arr != null) for (i in 0 until arr.length()) add(arr.getString(i))
                    }
                    val kws = buildList {
                        val arr = json.optJSONArray("keywords")
                        if (arr != null) for (i in 0 until arr.length()) add(arr.getString(i))
                    }
                    ParsedQueryFilters(
                        categories = cats,
                        keywords = kws,
                        sourceApp = json.optString("source_app", "").ifBlank { null },
                        maxPrice = if (json.isNull("max_price")) null else json.optDouble("max_price"),
                        minPrice = if (json.isNull("min_price")) null else json.optDouble("min_price"),
                        dateRangeDays = if (json.isNull("date_range_days")) null else json.optInt("date_range_days")
                    )
                } finally {
                    conn.disconnect()
                }
            }
        }

    private fun encodeResizedJpegBase64(context: Context, uriString: String, maxDim: Int, quality: Int): String? =
        runCatching {
            val uri = Uri.parse(uriString)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

            var sample = 1
            while (bounds.outWidth / (sample * 2) >= maxDim || bounds.outHeight / (sample * 2) >= maxDim) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val bmp = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                ?: return@runCatching null

            val ratio = maxDim.toFloat() / maxOf(bmp.width, bmp.height).coerceAtLeast(1)
            val finalBmp = if (ratio < 1f) {
                Bitmap.createScaledBitmap(
                    bmp,
                    (bmp.width * ratio).toInt().coerceAtLeast(1),
                    (bmp.height * ratio).toInt().coerceAtLeast(1),
                    true
                ).also { bmp.recycle() }
            } else bmp

            val baos = ByteArrayOutputStream()
            try {
                finalBmp.compress(Bitmap.CompressFormat.JPEG, quality, baos)
                Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
            } finally {
                if (!finalBmp.isRecycled) finalBmp.recycle()
            }
        }.getOrNull()
}
