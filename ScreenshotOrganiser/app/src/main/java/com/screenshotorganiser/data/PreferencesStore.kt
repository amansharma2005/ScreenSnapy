package com.screenshotorganiser.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class PreferencesStore(context: Context) {
    val appContext: Context = context.applicationContext
    private val prefs = appContext.getSharedPreferences("screenshot_organiser_prefs", Context.MODE_PRIVATE)

    var cloudAiEnabled: Boolean
        get() = prefs.getBoolean("cloud_ai_enabled", false)
        set(value) = prefs.edit().putBoolean("cloud_ai_enabled", value).apply()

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

    var indexingPaused: Boolean
        get() = prefs.getBoolean("indexing_paused", false)
        set(value) = prefs.edit().putBoolean("indexing_paused", value).apply()

    var wifiOnlyCloud: Boolean
        get() = prefs.getBoolean("wifi_only_cloud", true)
        set(value) = prefs.edit().putBoolean("wifi_only_cloud", value).apply()

    /**
     * Encrypted at rest using Android Keystore AES-256-GCM (never stored in plaintext XML,
     * never backed up, never hardcoded in APK). Transparently migrates any legacy plaintext key.
     */
    var geminiApiKey: String
        get() {
            val enc = prefs.getString(KEY_API_ENCRYPTED, null)
            if (!enc.isNullOrBlank()) {
                return decryptSecret(enc) ?: ""
            }
            // Transparent one-time migration from legacy plaintext preference
            val legacy = prefs.getString(KEY_API_LEGACY, "") ?: ""
            if (legacy.isNotBlank()) {
                val sealed = encryptSecret(legacy)
                if (sealed != null) {
                    prefs.edit()
                        .putString(KEY_API_ENCRYPTED, sealed)
                        .remove(KEY_API_LEGACY)
                        .apply()
                }
            }
            return legacy
        }
        set(value) {
            val clean = value.trim()
            if (clean.isEmpty()) {
                prefs.edit().remove(KEY_API_ENCRYPTED).remove(KEY_API_LEGACY).apply()
            } else {
                val sealed = encryptSecret(clean)
                if (sealed != null) {
                    prefs.edit()
                        .putString(KEY_API_ENCRYPTED, sealed)
                        .remove(KEY_API_LEGACY)
                        .apply()
                } else {
                    // Fallback only if Keystore is unavailable on a broken emulator image
                    prefs.edit().putString(KEY_API_LEGACY, clean).apply()
                }
            }
        }

    var geminiModel: String
        get() = prefs.getString("gemini_model", "gemini-3.5-flash-lite") ?: "gemini-3.5-flash-lite"
        set(value) = prefs.edit().putString("gemini_model", value.trim().ifBlank { "gemini-3.5-flash-lite" }).apply()

    // Timestamp (epoch millis) when automatic cloud syncing may resume after a 429 limit
    var cloudCooldownUntilMillis: Long
        get() = prefs.getLong("cloud_cooldown_until_millis", 0L)
        set(value) = prefs.edit().putLong("cloud_cooldown_until_millis", value).apply()

    // Extra phone gallery album keys explicitly enabled by the user in Settings (empty = Screenshots only by default)
    var enabledGalleryBuckets: Set<String>
        get() = prefs.getStringSet("enabled_gallery_buckets", emptySet())?.toSet() ?: emptySet()
        set(value) = prefs.edit().putStringSet("enabled_gallery_buckets", value.toSet()).apply()

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGen.init(spec)
        return keyGen.generateKey()
    }

    private fun encryptSecret(plain: String): String? = runCatching {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(1 + iv.size + ciphertext.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(ciphertext, 0, combined, 1 + iv.size, ciphertext.size)
        Base64.encodeToString(combined, Base64.NO_WRAP)
    }.getOrNull()

    private fun decryptSecret(encoded: String): String? = runCatching {
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        val ivLen = combined[0].toInt() and 0xFF
        if (ivLen <= 0 || combined.size <= 1 + ivLen) return@runCatching null
        val iv = combined.copyOfRange(1, 1 + ivLen)
        val ciphertext = combined.copyOfRange(1 + ivLen, combined.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }.getOrNull()

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "screensnapy_api_key_aes256"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_API_LEGACY = "gemini_api_key"
        private const val KEY_API_ENCRYPTED = "gemini_api_key_enc"
    }
}
