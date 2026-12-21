package com.screenshotorganiser.data

import android.content.Context

class PreferencesStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("screenshot_organiser_prefs", Context.MODE_PRIVATE)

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
}

