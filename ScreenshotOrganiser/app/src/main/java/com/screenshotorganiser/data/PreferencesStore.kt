package com.screenshotorganiser.data

import android.content.Context

class PreferencesStore(context: Context) {
    val appContext: Context = context.applicationContext
    private val prefs = appContext.getSharedPreferences("screenshot_organiser_prefs", Context.MODE_PRIVATE)

    var cloudAiEnabled: Boolean
        get() = prefs.getBoolean("cloud_ai_enabled", false)
        set(value) = prefs.edit().putBoolean("cloud_ai_enabled", value).apply()

    var cloudServerUrl: String
        get() = prefs.getString("cloud_server_url", "http://10.0.2.2:8000") ?: "http://10.0.2.2:8000"
        set(value) = prefs.edit().putString("cloud_server_url", value.trim().trimEnd('/')).apply()

    var hindiOcrEnabled: Boolean
        get() = prefs.getBoolean("hindi_ocr_enabled", true)
        set(value) = prefs.edit().putBoolean("hindi_ocr_enabled", value).apply()

    var autoScanEnabled: Boolean
        get() = prefs.getBoolean("auto_scan_enabled", true)
        set(value) = prefs.edit().putBoolean("auto_scan_enabled", value).apply()

    var githubRepo: String
        get() = prefs.getString("github_repo", com.screenshotorganiser.BuildConfig.GITHUB_REPO)
            ?: com.screenshotorganiser.BuildConfig.GITHUB_REPO
        set(value) = prefs.edit().putString("github_repo", value.trim().removePrefix("https://github.com/").trim('/')).apply()

    var visualSimilarityThreshold: Float
        get() = prefs.getFloat("visual_similarity_threshold", 0.62f).coerceIn(0.45f, 0.95f)
        set(value) = prefs.edit().putFloat("visual_similarity_threshold", value.coerceIn(0.45f, 0.95f)).apply()

    var pHashDuplicateThreshold: Int
        get() = prefs.getInt("phash_duplicate_threshold", 8).coerceIn(2, 16)
        set(value) = prefs.edit().putInt("phash_duplicate_threshold", value.coerceIn(2, 16)).apply()

    var indexingPaused: Boolean
        get() = prefs.getBoolean("indexing_paused", false)
        set(value) = prefs.edit().putBoolean("indexing_paused", value).apply()

    var wifiOnlyCloud: Boolean
        get() = prefs.getBoolean("wifi_only_cloud", true)
        set(value) = prefs.edit().putBoolean("wifi_only_cloud", value).apply()

    // Stored locally on-device only (never hardcoded in APK or committed to git)
    var geminiApiKey: String
        get() = prefs.getString("gemini_api_key", "") ?: ""
        set(value) = prefs.edit().putString("gemini_api_key", value.trim()).apply()

    var geminiModel: String
        get() = prefs.getString("gemini_model", "gemini-3.5-flash-lite") ?: "gemini-3.5-flash-lite"
        set(value) = prefs.edit().putString("gemini_model", value.trim().ifBlank { "gemini-3.5-flash-lite" }).apply()

    // Timestamp (epoch millis) when automatic cloud syncing may resume after a 429 limit
    var cloudCooldownUntilMillis: Long
        get() = prefs.getLong("cloud_cooldown_until_millis", 0L)
        set(value) = prefs.edit().putLong("cloud_cooldown_until_millis", value).apply()
}

