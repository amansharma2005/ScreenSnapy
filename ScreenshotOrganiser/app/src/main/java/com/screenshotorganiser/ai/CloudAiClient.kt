package com.screenshotorganiser.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class CloudEnrichResult(
    val category: String,
    val tags: String,
    val description: String,
    val extractedInfo: String,
    val provider: String
)

object CloudAiClient {
    suspend fun smartSearch(
        baseUrl: String,
        query: String,
        candidates: List<Pair<String, String>>
    ): Result<List<Pair<String, Double>>> = withContext(Dispatchers.IO) {
        runCatching {
            val itemsJson = JSONArray()
            candidates.take(60).forEach { (uri, text) ->
                itemsJson.put(JSONObject().apply {
                    put("uri", uri)
                    put("text", text.take(400))
                })
            }
            val payload = JSONObject().apply {
                put("query", query)
                put("items", itemsJson)
            }.toString()

            val conn = (URL("${baseUrl.trimEnd('/')}/semantic-search").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 5000
                readTimeout = 12000
                setRequestProperty("Content-Type", "application/json")
            }
            try {
                conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                if (conn.responseCode !in 200..299) error("HTTP ${conn.responseCode}")
                val json = JSONObject(conn.inputStream.bufferedReader().readText())
                val arr = json.optJSONArray("results") ?: JSONArray()
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        add(obj.getString("uri") to obj.optDouble("score", 0.5))
                    }
                }
            } finally {
                conn.disconnect()
            }
        }
    }
    suspend fun checkHealth(baseUrl: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL("${baseUrl.trimEnd('/')}/health").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 4000
                readTimeout = 4000
            }
            try {
                if (conn.responseCode !in 200..299) error("HTTP ${conn.responseCode}")
                val body = conn.inputStream.bufferedReader().readText()
                JSONObject(body).optString("provider", "connected")
            } finally {
                conn.disconnect()
            }
        }
    }

    /**
     * Privacy-first: sends ONLY extracted OCR text and filename — never raw images.
     */
    suspend fun enrich(baseUrl: String, ocrText: String, displayName: String): Result<CloudEnrichResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject().apply {
                    put("ocr_text", ocrText)
                    put("display_name", displayName)
                }.toString()

                val conn = (URL("${baseUrl.trimEnd('/')}/enrich").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 8000
                    readTimeout = 15000
                    setRequestProperty("Content-Type", "application/json")
                }
                try {
                    conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                    if (conn.responseCode !in 200..299) error("HTTP ${conn.responseCode}")
                    val json = JSONObject(conn.inputStream.bufferedReader().readText())
                    CloudEnrichResult(
                        category = json.optString("category", "Uncategorised"),
                        tags = json.optString("tags", ""),
                        description = json.optString("description", ""),
                        extractedInfo = json.optString("extracted_info", ""),
                        provider = json.optString("provider", "cloud")
                    )
                } finally {
                    conn.disconnect()
                }
            }
        }
}

