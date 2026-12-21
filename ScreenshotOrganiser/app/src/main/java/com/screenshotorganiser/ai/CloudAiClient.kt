package com.screenshotorganiser.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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

