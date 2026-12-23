package com.screenshotorganiser.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URL
import javax.net.ssl.HttpsURLConnection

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

class QuotaExceededException(
    message: String,
    val retryAfterSeconds: Long? = null
) : Exception(message)

/**
 * Calls the official Google Gemini Interactions API (v1/interactions) directly from Android
 * using the user's locally stored API key (zero server required, works anywhere on Wi-Fi or 5G).
 * Sets store=false on every call for user privacy.
 */
object CloudAiClient {
    private const val INTERACTIONS_URL = "https://generativelanguage.googleapis.com/v1/interactions"
    private val ALLOWED_CATEGORIES = ScreenshotIntelligence.ALL_CATEGORIES

    suspend fun testApiKey(apiKey: String, model: String = "gemini-3.5-flash-lite"): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(apiKey.isNotBlank()) { "Enter your Gemini API key first" }
                val payload = JSONObject().apply {
                    put("model", model)
                    put("input", "Reply with only JSON: {\"ok\": true}")
                    put("store", false)
                }
                callInteractions(apiKey, payload)
                "Connected"
            }
        }

    /**
     * Resizes the screenshot to <= 1024px JPEG (~70-120 KB) and sends it directly to Gemini
     * for structured image understanding, classification, and multilingual search keywords.
     */
    suspend fun analyzeImage(
        context: Context,
        apiKey: String,
        model: String,
        uriString: String,
        displayName: String,
        ocrHint: String = ""
    ): Result<GeminiAnalysisResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(apiKey.isNotBlank()) { "Gemini API key not set" }
            val b64 = encodeResizedJpegBase64(context, uriString, maxDim = 1024, quality = 80)
                ?: error("Could not read image")

            val prompt = buildString {
                appendLine("Analyze this smartphone screenshot and return ONLY valid JSON (no markdown) with these exact keys:")
                appendLine("{")
                appendLine("  \"category\": one of [${ALLOWED_CATEGORIES.joinToString(", ") { "\"$it\"" }}],")
                appendLine("  \"source_app\": string (e.g. Amazon, Instagram, WhatsApp, GPay, IRCTC, or \"\"),")
                appendLine("  \"content_type\": string (Product Listing, Educational Post, Advertisement, Receipt, Ticket, Code Snippet, Chat, Document, General),")
                appendLine("  \"confidence\": number 0.0 to 1.0,")
                appendLine("  \"needs_review\": boolean,")
                appendLine("  \"description\": short 1-sentence plain description,")
                appendLine("  \"tags\": array of up to 6 strings,")
                appendLine("  \"extracted_info\": concise key facts visible (product, brand, price, discount, amount, date, ref ID, destination, error) — NEVER invent missing info,")
                appendLine("  \"ocr_text\": key readable text visible,")
                appendLine("  \"search_keywords\": array of up to 12 multilingual keywords (English + Hindi/Hinglish equivalents + visual details like colors/objects)")
                appendLine("}")
                appendLine("Classify by ACTUAL PURPOSE, not just app (e.g. educational Instagram post = Education, Instagram shopping ad = Shopping). If uncertain, set category=\"Uncategorised\" and needs_review=true.")
                appendLine("Filename: $displayName")
                if (ocrHint.isNotBlank()) appendLine("Text hint: ${ocrHint.take(400)}")
            }

            val inputArray = JSONArray().apply {
                put(JSONObject().apply {
                    put("type", "text")
                    put("text", prompt)
                })
                put(JSONObject().apply {
                    put("type", "image")
                    put("data", b64)
                    put("mime_type", "image/jpeg")
                })
            }

            val payload = JSONObject().apply {
                put("model", model)
                put("input", inputArray)
                put("store", false)
            }

            val text = callInteractions(apiKey, payload)
            val json = parseJsonObject(text)
            val rawCat = json.optString("category", "Uncategorised")
            val category = if (rawCat in ALLOWED_CATEGORIES) rawCat else "Uncategorised"
            val confidence = json.optDouble("confidence", 0.6).toFloat().coerceIn(0f, 1f)
            val needsReview = json.optBoolean("needs_review", false) || category == "Uncategorised" || confidence < 0.45f

            GeminiAnalysisResult(
                category = category,
                sourceApp = json.optString("source_app", "").trim(),
                contentType = json.optString("content_type", "General").trim(),
                confidence = confidence,
                needsReview = needsReview,
                description = json.optString("description", "").trim(),
                tags = jsonArrayToCsv(json.optJSONArray("tags"), 6),
                extractedInfo = json.optString("extracted_info", "").trim(),
                ocrText = json.optString("ocr_text", "").trim().ifBlank { ocrHint },
                searchKeywords = jsonArrayToCsv(json.optJSONArray("search_keywords"), 12),
                modelVersion = model,
                provider = "gemini-direct"
            )
        }
    }

    /**
     * Converts an English/Hindi/Hinglish natural-language query into structured local Room filters.
     * NEVER uploads screenshots during search.
     */
    suspend fun parseQuery(apiKey: String, model: String, query: String): Result<ParsedQueryFilters> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(apiKey.isNotBlank()) { "Gemini API key not set" }
                val prompt = buildString {
                    appendLine("Convert this user screenshot search query (may be English, Hindi, Hinglish, or any language) into ONLY valid JSON (no markdown):")
                    appendLine("{")
                    appendLine("  \"categories\": array of matching categories from [${ALLOWED_CATEGORIES.joinToString(", ") { "\"$it\"" }}],")
                    appendLine("  \"keywords\": array of English + original keywords, visual attributes (e.g. blue, laptop), brands, topics,")
                    appendLine("  \"source_app\": string or null,")
                    appendLine("  \"max_price\": number or null,")
                    appendLine("  \"min_price\": number or null,")
                    appendLine("  \"date_range_days\": integer (today=1, yesterday=2, last week=7, this month=30) or null")
                    appendLine("}")
                    appendLine("Query: $query")
                }

                val payload = JSONObject().apply {
                    put("model", model)
                    put("input", prompt)
                    put("store", false)
                }

                val text = callInteractions(apiKey, payload)
                val json = parseJsonObject(text)
                val cats = buildList {
                    val arr = json.optJSONArray("categories")
                    if (arr != null) for (i in 0 until arr.length()) {
                        val c = arr.optString(i, "")
                        if (c in ALLOWED_CATEGORIES) add(c)
                    }
                }
                val kws = buildList {
                    val arr = json.optJSONArray("keywords")
                    if (arr != null) for (i in 0 until arr.length()) {
                        val k = arr.optString(i, "").trim()
                        if (k.isNotEmpty()) add(k)
                    }
                }
                ParsedQueryFilters(
                    categories = cats,
                    keywords = kws.take(15),
                    sourceApp = if (json.isNull("source_app")) null else json.optString("source_app", "").ifBlank { null },
                    maxPrice = if (json.isNull("max_price")) null else json.optDouble("max_price"),
                    minPrice = if (json.isNull("min_price")) null else json.optDouble("min_price"),
                    dateRangeDays = if (json.isNull("date_range_days")) null else json.optInt("date_range_days")
                )
            }
        }

    private fun callInteractions(apiKey: String, payload: JSONObject): String {
        val conn = (URL(INTERACTIONS_URL).openConnection() as HttpsURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            instanceFollowRedirects = false // Never forward x-goog-api-key header across redirects
            connectTimeout = 8000
            readTimeout = 25000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("x-goog-api-key", apiKey)
        }
        try {
            conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            if (code == 429) {
                val errBody = runCatching { conn.errorStream?.bufferedReader()?.readText() }.getOrNull().orEmpty()
                val headerRetry = conn.getHeaderField("Retry-After")?.trim()?.toLongOrNull()
                val defaultCooldownSec = if (errBody.contains("day", ignoreCase = true) || errBody.contains("daily", ignoreCase = true)) {
                    3600L // Check again in 1 hour for daily quota reset
                } else {
                    15L * 60L // Wait 15 minutes for per-minute/burst rate limits
                }
                throw QuotaExceededException("Limit reached", retryAfterSeconds = headerRetry ?: defaultCooldownSec)
            }
            if (code !in 200..299) {
                val errBody = runCatching { conn.errorStream?.bufferedReader()?.readText() }.getOrNull().orEmpty()
                error("HTTP $code ${errBody.take(120)}")
            }
            val body = conn.inputStream.bufferedReader().readText()
            val root = JSONObject(body)
            val steps = root.optJSONArray("steps") ?: error("Empty response")
            val sb = StringBuilder()
            for (i in 0 until steps.length()) {
                val step = steps.getJSONObject(i)
                if (step.optString("type") == "model_output") {
                    val content = step.optJSONArray("content") ?: continue
                    for (j in 0 until content.length()) {
                        val part = content.getJSONObject(j)
                        if (part.optString("type") == "text") {
                            sb.append(part.optString("text", ""))
                        }
                    }
                }
            }
            return sb.toString().trim()
        } finally {
            conn.disconnect()
        }
    }

    private fun parseJsonObject(raw: String): JSONObject {
        val cleaned = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        val slice = if (start >= 0 && end > start) cleaned.substring(start, end + 1) else cleaned
        return JSONObject(slice)
    }

    private fun jsonArrayToCsv(arr: JSONArray?, limit: Int): String {
        if (arr == null) return ""
        return buildList {
            for (i in 0 until minOf(arr.length(), limit)) {
                val s = arr.optString(i, "").trim()
                if (s.isNotEmpty()) add(s)
            }
        }.joinToString(", ")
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
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            }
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
