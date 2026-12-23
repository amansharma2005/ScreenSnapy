package com.screenshotorganiser.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

data class UpdateInfo(
    val versionName: String,
    val releaseNotes: String,
    val apkUrl: String,
    val apkSizeBytes: Long
)

object AppUpdater {
    private val repoRegex = Regex("""^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$""")
    private const val MAX_APK_BYTES = 200L * 1024L * 1024L // 200 MB cap
    private val allowedApkHosts = setOf(
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com"
    )

    fun isAllowedApkUrl(rawUrl: String): Boolean {
        val parsed = runCatching { URL(rawUrl) }.getOrNull() ?: return false
        if (!parsed.protocol.equals("https", ignoreCase = true)) return false
        val host = parsed.host.lowercase()
        return host in allowedApkHosts
    }

    fun isNewerVersion(remoteTag: String, currentVersion: String): Boolean {
        val remote = parseSemver(remoteTag) ?: return false
        val current = parseSemver(currentVersion) ?: return false
        for (i in 0 until 3) {
            if (remote[i] != current[i]) return remote[i] > current[i]
        }
        return false
    }

    internal fun parseSemver(raw: String): List<Int>? {
        val clean = raw.trim().removePrefix("v").removePrefix("V").substringBefore('-')
        val parts = clean.split('.')
        if (parts.isEmpty() || parts.size > 3) return null
        val nums = parts.map { it.toIntOrNull() ?: return null }
        return listOf(nums.getOrElse(0) { 0 }, nums.getOrElse(1) { 0 }, nums.getOrElse(2) { 0 })
    }

    suspend fun checkForUpdate(repo: String, currentVersionName: String): Result<UpdateInfo?> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleanRepo = repo.trim().removePrefix("https://github.com/").trim('/')
                require(repoRegex.matches(cleanRepo)) { "Set GitHub repo as owner/repo in Settings" }

                val url = URL("https://api.github.com/repos/$cleanRepo/releases/latest")
                val conn = (url.openConnection() as HttpsURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = false
                    connectTimeout = 6000
                    readTimeout = 8000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "ScreenSnapy-Android")
                }
                try {
                    if (conn.responseCode == 404) return@runCatching null
                    if (conn.responseCode !in 200..299) error("GitHub API HTTP ${conn.responseCode}")
                    val json = JSONObject(conn.inputStream.bufferedReader().readText())
                    val tag = json.optString("tag_name", "")
                    if (!isNewerVersion(tag, currentVersionName)) return@runCatching null

                    val assets = json.optJSONArray("assets") ?: return@runCatching null
                    var apkUrl = ""
                    var apkSize = 0L
                    for (i in 0 until assets.length()) {
                        val asset = assets.getJSONObject(i)
                        val name = asset.optString("name", "")
                        val dl = asset.optString("browser_download_url", "")
                        if (name.endsWith(".apk", ignoreCase = true) && isAllowedApkUrl(dl)) {
                            apkUrl = dl
                            apkSize = asset.optLong("size", 0L)
                            break
                        }
                    }
                    if (apkUrl.isEmpty() || apkSize > MAX_APK_BYTES) return@runCatching null

                    UpdateInfo(
                        versionName = tag.removePrefix("v").removePrefix("V"),
                        releaseNotes = json.optString("body", "").ifBlank { "New update available." }.take(600),
                        apkUrl = apkUrl,
                        apkSizeBytes = apkSize
                    )
                } finally {
                    conn.disconnect()
                }
            }
        }

    suspend fun downloadApk(
        context: Context,
        apkUrl: String,
        onProgress: (Float) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(isAllowedApkUrl(apkUrl)) { "Untrusted or non-HTTPS APK download URL" }
            val dir = File(context.cacheDir, "updates").apply { mkdirs() }
            val outFile = File(dir, "ScreenSnapy-update.apk")
            if (outFile.exists()) outFile.delete()

            val conn = openVerifiedHttpsDownload(apkUrl)
            try {
                if (conn.responseCode !in 200..299) error("Download failed (HTTP ${conn.responseCode})")
                val total = conn.contentLengthLong
                if (total > MAX_APK_BYTES) error("APK exceeds safe size limit")
                var downloaded = 0L
                conn.inputStream.use { input ->
                    outFile.outputStream().use { output ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            downloaded += read
                            if (downloaded > MAX_APK_BYTES) {
                                outFile.delete()
                                error("APK exceeds safe size limit")
                            }
                            output.write(buf, 0, read)
                            if (total > 0) onProgress((downloaded.toFloat() / total).coerceIn(0f, 1f))
                        }
                    }
                }
                // Cryptographically verify package name & signing certificate before installing
                if (!verifyDownloadedApk(context, outFile)) {
                    outFile.delete()
                    error("APK signature verification failed — update rejected for your safety")
                }
                onProgress(1f)
                outFile
            } finally {
                conn.disconnect()
            }
        }
    }

    /**
     * Follows up to 3 HTTPS-only redirects across trusted GitHub CDN hosts so a redirect
     * can never downgrade to HTTP or bounce to an untrusted domain.
     */
    private fun openVerifiedHttpsDownload(initialUrl: String): HttpsURLConnection {
        var current = initialUrl
        repeat(4) {
            require(isAllowedApkUrl(current)) { "Redirected to untrusted host" }
            val conn = (URL(current).openConnection() as HttpsURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 10000
                readTimeout = 30000
                setRequestProperty("User-Agent", "ScreenSnapy-Android")
            }
            val code = conn.responseCode
            if (code in 300..399) {
                val loc = conn.getHeaderField("Location").orEmpty()
                conn.disconnect()
                require(loc.isNotBlank()) { "Invalid redirect" }
                current = loc
            } else {
                return conn
            }
        }
        error("Too many redirects")
    }

    /**
     * Verifies the downloaded APK has the exact same applicationId AND signing certificate SHA-256
     * digest as the currently installed ScreenSnapy binary (OWASP MASVS-CODE).
     */
    @Suppress("DEPRECATION")
    private fun verifyDownloadedApk(context: Context, apkFile: File): Boolean = runCatching {
        val pm = context.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val installedInfo = pm.getPackageInfo(context.packageName, flags)
        val archiveInfo = pm.getPackageArchiveInfo(apkFile.absolutePath, flags) ?: return false
        if (archiveInfo.packageName != context.packageName) return false

        val installedDigests = signingCertSha256Digests(installedInfo)
        val archiveDigests = signingCertSha256Digests(archiveInfo)
        installedDigests.isNotEmpty() && installedDigests == archiveDigests
    }.getOrDefault(false)

    private fun signingCertSha256Digests(pkgInfo: android.content.pm.PackageInfo): Set<String> {
        val signingInfo = pkgInfo.signingInfo ?: return emptySet()
        val sigs = if (signingInfo.hasMultipleSigners()) {
            signingInfo.apkContentsSigners
        } else {
            signingInfo.signingCertificateHistory
        } ?: return emptySet()
        val md = MessageDigest.getInstance("SHA-256")
        return sigs.map { sig ->
            md.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
        }.toSet()
    }

    /**
     * Returns true if the installer was launched, or false if the user was sent to
     * "Install unknown apps" permission settings first.
     */
    fun installApk(context: Context, apkFile: File): Boolean {
        if (!verifyDownloadedApk(context, apkFile)) {
            apkFile.delete()
            return false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(permIntent)
            return false
        }

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
        return true
    }
}
