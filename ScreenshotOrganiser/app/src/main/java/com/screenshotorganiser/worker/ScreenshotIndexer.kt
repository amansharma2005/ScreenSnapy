package com.screenshotorganiser.worker

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.screenshotorganiser.ai.CloudAiClient
import com.screenshotorganiser.ai.DuplicateDetector
import com.screenshotorganiser.ai.OcrEngine
import com.screenshotorganiser.ai.QuotaExceededException
import com.screenshotorganiser.ai.ScreenshotIntelligence
import com.screenshotorganiser.data.DatabaseProvider
import com.screenshotorganiser.data.PreferencesStore
import com.screenshotorganiser.data.ScreenshotScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

data class IndexProgress(val totalFound: Int, val newlyProcessed: Int, val pausedOrLowMem: Boolean = false)

object ScreenshotIndexer {
    private fun isDeviceLowMemory(context: Context): Boolean = runCatching {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        info.lowMemory
    }.getOrDefault(false)

    private fun canUseCloudNetwork(context: Context, wifiOnly: Boolean): Boolean = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        if (!hasInternet) return false
        if (wifiOnly) caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) else true
    }.getOrDefault(false)

    suspend fun scanAndIndex(
        context: Context,
        onStatus: (String) -> Unit = {}
    ): IndexProgress = withContext(Dispatchers.IO) {
        val prefs = PreferencesStore(context)
        if (prefs.indexingPaused) {
            onStatus("Scanning paused")
            return@withContext IndexProgress(0, 0, pausedOrLowMem = true)
        }

        val db = DatabaseProvider.get(context)
        val dao = db.screenshotDao()

        onStatus("Scanning screenshots…")
        val found = ScreenshotScanner(context).scan()
        dao.insertIgnoreAll(found)
        if (found.isNotEmpty()) {
            dao.pruneMissing(found.map { it.uri })
        }

        val cloudAllowedNow = prefs.cloudAiEnabled &&
            prefs.cloudServerUrl.isNotBlank() &&
            canUseCloudNetwork(context, prefs.wifiOnlyCloud)

        val pending = dao.getPendingAnalysis(cloudEnabled = cloudAllowedNow)
        if (pending.isEmpty()) {
            onStatus("${found.size} screenshots ready")
            return@withContext IndexProgress(found.size, 0)
        }

        val ocrEngine = OcrEngine(context)
        var processed = 0
        var stoppedEarly = false
        var quotaHit = false

        // Sequential one-image-at-a-time processing for low-RAM devices
        for (item in pending) {
            if (!currentCoroutineContext().isActive || prefs.indexingPaused) {
                stoppedEarly = true
                onStatus("Paused (${processed}/${pending.size})")
                break
            }
            if (isDeviceLowMemory(context)) {
                stoppedEarly = true
                onStatus("Paused to save memory")
                break
            }

            val ok = runCatching {
                val hashes = DuplicateDetector.computeHashes(context, item.uri)

                // Deduplication: reuse existing Gemini analysis for exact duplicates without re-uploading
                val existingDupe = if (hashes.sha256.isNotEmpty()) {
                    dao.findAnalyzedBySha256(hashes.sha256, item.uri)
                } else null

                if (existingDupe != null) {
                    dao.updateAnalysis(
                        uri = item.uri,
                        ocrText = existingDupe.ocrText,
                        modelVersion = existingDupe.modelVersion,
                        category = existingDupe.category,
                        tags = existingDupe.tags,
                        description = existingDupe.description,
                        extractedInfo = existingDupe.extractedInfo,
                        sourceApp = existingDupe.sourceApp,
                        contentType = existingDupe.contentType,
                        confidence = existingDupe.confidence,
                        needsReview = existingDupe.needsReview,
                        sha256 = hashes.sha256,
                        pHash = hashes.pHash,
                        cloudEnriched = true,
                        analyzedAtMillis = System.currentTimeMillis(),
                        searchKeywords = existingDupe.searchKeywords
                    )
                } else if (cloudAllowedNow && !quotaHit) {
                    onStatus("Uploading ${processed + 1}/${pending.size}…")
                    val quickOcr = if (item.ocrDone && item.ocrText.isNotEmpty()) item.ocrText else ocrEngine.extractText(item.uri)
                    val cloudRes = CloudAiClient.analyzeImage(
                        context = context,
                        baseUrl = prefs.cloudServerUrl,
                        uriString = item.uri,
                        displayName = item.displayName,
                        sha256 = hashes.sha256,
                        ocrHint = quickOcr
                    )
                    cloudRes.fold(
                        onSuccess = { g ->
                            dao.updateAnalysis(
                                uri = item.uri,
                                ocrText = g.ocrText,
                                modelVersion = g.modelVersion,
                                category = g.category,
                                tags = g.tags,
                                description = g.description,
                                extractedInfo = g.extractedInfo,
                                sourceApp = g.sourceApp,
                                contentType = g.contentType,
                                confidence = g.confidence,
                                needsReview = g.needsReview,
                                sha256 = hashes.sha256,
                                pHash = hashes.pHash,
                                cloudEnriched = true,
                                analyzedAtMillis = System.currentTimeMillis(),
                                searchKeywords = g.searchKeywords
                            )
                        },
                        onFailure = { err ->
                            if (err is QuotaExceededException) quotaHit = true
                            // Graceful offline/local fallback so the app stays usable
                            val local = ScreenshotIntelligence.analyze(quickOcr, item.displayName, item.relativePath)
                            dao.updateAnalysis(
                                uri = item.uri,
                                ocrText = quickOcr,
                                modelVersion = "offline_v1",
                                category = local.category,
                                tags = local.tags,
                                description = local.description,
                                extractedInfo = local.extractedInfo,
                                sourceApp = local.sourceApp,
                                contentType = local.contentType,
                                confidence = local.confidence,
                                needsReview = local.needsReview,
                                sha256 = hashes.sha256,
                                pHash = hashes.pHash,
                                cloudEnriched = false,
                                analyzedAtMillis = System.currentTimeMillis(),
                                searchKeywords = local.tags
                            )
                        }
                    )
                } else {
                    onStatus("Organising ${processed + 1}/${pending.size}…")
                    val ocrText = if (item.ocrDone && item.ocrText.isNotEmpty()) item.ocrText else ocrEngine.extractText(item.uri)
                    val local = ScreenshotIntelligence.analyze(ocrText, item.displayName, item.relativePath)
                    dao.updateAnalysis(
                        uri = item.uri,
                        ocrText = ocrText,
                        modelVersion = "offline_v1",
                        category = local.category,
                        tags = local.tags,
                        description = local.description,
                        extractedInfo = local.extractedInfo,
                        sourceApp = local.sourceApp,
                        contentType = local.contentType,
                        confidence = local.confidence,
                        needsReview = local.needsReview,
                        sha256 = hashes.sha256,
                        pHash = hashes.pHash,
                        cloudEnriched = false,
                        analyzedAtMillis = System.currentTimeMillis(),
                        searchKeywords = local.tags
                    )
                }
            }.isSuccess

            if (!ok) dao.markFailed(item.uri)
            processed++
        }

        if (!stoppedEarly) {
            onStatus(if (quotaHit) "Daily cloud limit reached" else "${found.size} screenshots ready")
        }
        IndexProgress(found.size, processed, pausedOrLowMem = stoppedEarly)
    }

    fun schedulePeriodic(context: Context, enabled: Boolean) {
        val wm = WorkManager.getInstance(context.applicationContext)
        if (enabled) {
            val prefs = PreferencesStore(context)
            val netType = when {
                !prefs.cloudAiEnabled -> NetworkType.NOT_REQUIRED
                prefs.wifiOnlyCloud -> NetworkType.UNMETERED
                else -> NetworkType.CONNECTED
            }
            val constraints = Constraints.Builder()
                .setRequiresBatteryNotLow(true)
                .setRequiresStorageNotLow(true)
                .setRequiredNetworkType(netType)
                .build()
            val req = PeriodicWorkRequestBuilder<ScreenshotIndexWorker>(30, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            wm.enqueueUniquePeriodicWork("screenshot_auto_index", ExistingPeriodicWorkPolicy.UPDATE, req)
        } else {
            wm.cancelUniqueWork("screenshot_auto_index")
        }
    }
}

class ScreenshotIndexWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = runCatching {
        if (PreferencesStore(applicationContext).indexingPaused) return Result.success()
        ScreenshotIndexer.scanAndIndex(applicationContext)
        Result.success()
    }.getOrElse { Result.retry() }
}
