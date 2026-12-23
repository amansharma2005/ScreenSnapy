package com.screenshotorganiser.worker

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.screenshotorganiser.ai.CloudAiClient
import com.screenshotorganiser.ai.OcrEngine
import com.screenshotorganiser.ai.QuotaExceededException
import com.screenshotorganiser.ai.ScreenshotIntelligence
import com.screenshotorganiser.data.DatabaseProvider
import com.screenshotorganiser.data.ImageTypeClassifier
import com.screenshotorganiser.data.PreferencesStore
import com.screenshotorganiser.data.ScreenshotScanner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

data class SyncProgressState(
    val isRunning: Boolean = false,
    val current: Int = 0,
    val total: Int = 0,
    val statusText: String = "Ready",
    val isQuotaPaused: Boolean = false,
    val resumeAtMillis: Long = 0L,
    val newlyAddedCount: Int = 0
)

object ScreenshotIndexer {
    private val timeFmt = SimpleDateFormat("h:mm a", Locale.getDefault())
    private val scanMutex = Mutex()
    private val rescanRequested = AtomicBoolean(false)
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _progress = MutableStateFlow(SyncProgressState())
    val progress: StateFlow<SyncProgressState> = _progress.asStateFlow()

    /**
     * Launches indexing on a process-level scope (survives UI recomposition / backgrounding)
     * and guarantees only one scan runs at a time.
     */
    fun triggerScanAsync(context: Context, ignoreCooldown: Boolean = false) {
        val appCtx = context.applicationContext
        appScope.launch {
            scanAndIndex(appCtx, ignoreCooldown = ignoreCooldown)
        }
    }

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

    private fun computeSha256(context: Context, uriString: String): String = try {
        context.contentResolver.openInputStream(Uri.parse(uriString))?.use { stream ->
            val md = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(8192)
            while (true) {
                val read = stream.read(buf)
                if (read <= 0) break
                md.update(buf, 0, read)
            }
            md.digest().joinToString("") { "%02x".format(it) }
        } ?: ""
    } catch (_: Throwable) {
        ""
    }

    fun formatResumeTime(epochMillis: Long): String =
        if (epochMillis > 0L) timeFmt.format(Date(epochMillis)) else ""

    suspend fun scanAndIndex(
        context: Context,
        ignoreCooldown: Boolean = false,
        nudgeMediaStore: Boolean = false
    ): SyncProgressState = withContext(Dispatchers.IO) {
        if (!scanMutex.tryLock()) {
            // Another scan is active — remember to do one follow-up pass so new screenshots are never missed
            rescanRequested.set(true)
            return@withContext _progress.value
        }

        try {
            if (nudgeMediaStore) {
                ScreenshotScanner.nudgeScreenshotFolders(context)
                delay(300L)
            }
            var finalResult: SyncProgressState
            var firstPass = true
            do {
                rescanRequested.set(false)
                finalResult = runScanPass(context, ignoreCooldown = ignoreCooldown && firstPass)
                firstPass = false
            } while (rescanRequested.getAndSet(false))
            finalResult
        } finally {
            scanMutex.unlock()
        }
    }

    private suspend fun runScanPass(
        context: Context,
        ignoreCooldown: Boolean
    ): SyncProgressState {
        val prefs = PreferencesStore(context)
        if (prefs.indexingPaused) {
            val state = SyncProgressState(isRunning = false, statusText = "Scanning paused")
            _progress.value = state
            return state
        }

        if (ignoreCooldown) {
            prefs.cloudCooldownUntilMillis = 0L
        }

        val db = DatabaseProvider.get(context)
        val dao = db.screenshotDao()

        _progress.value = SyncProgressState(isRunning = true, statusText = "Scanning screenshots…")
        val enabledBuckets = prefs.enabledGalleryBuckets
        val found = ScreenshotScanner(context).scan(enabledExtraBucketIds = enabledBuckets)
        val existingByUri = dao.getAllOnce().associateBy { it.uri }
        val newlyAdded = found.count { it.uri !in existingByUri }
        if (found.isNotEmpty()) {
            found.chunked(400).forEach { dao.insertIgnoreAll(it) }
            // Backfill capture date, file size, MIME type & refined imageType on existing rows
            for (item in found) {
                val prev = existingByUri[item.uri]
                if (prev != null && (
                        prev.dateTakenMillis <= 0L ||
                        prev.fileSizeBytes <= 0L ||
                        prev.mimeType.isBlank() ||
                        (prev.imageType == "Other Image" && item.imageType != "Other Image")
                    )
                ) {
                    dao.updateMediaMetadata(
                        uri = item.uri,
                        imageType = item.imageType,
                        dateTakenMillis = item.dateTakenMillis,
                        fileSizeBytes = item.fileSizeBytes,
                        mimeType = item.mimeType
                    )
                }
            }
        }
        // Safe chunked prune — also removes photos from albums the user disabled in Settings
        // (never deletes any file on the phone; only removes app index rows)
        val foundSet = found.mapTo(HashSet(found.size)) { it.uri }
        val missing = existingByUri.keys.filter { it !in foundSet }
        missing.chunked(400).forEach { dao.deleteByUris(it) }

            val totalLibrary = found.size
            val now = System.currentTimeMillis()
            val cooldownUntil = prefs.cloudCooldownUntilMillis
            val inCooldown = cooldownUntil > now

            val cloudEnabledAndConnected = prefs.cloudAiEnabled &&
                prefs.geminiApiKey.isNotBlank() &&
                canUseCloudNetwork(context, prefs.wifiOnlyCloud)

            val cloudAllowedNow = cloudEnabledAndConnected && !inCooldown

            val pending = dao.getPendingAnalysis(cloudEnabled = cloudEnabledAndConnected)
            if (pending.isEmpty()) {
                prefs.cloudCooldownUntilMillis = 0L
                val done = SyncProgressState(
                    isRunning = false,
                    total = totalLibrary,
                    statusText = "$totalLibrary images ready",
                    newlyAddedCount = newlyAdded
                )
                _progress.value = done
                return done
            }

            // Resume cleanly from exact overall progress (e.g., 91 of 518 instead of 1 of 428)
            val alreadyCompleted = (totalLibrary - pending.size).coerceAtLeast(0)
            var processedInBatch = 0
            var stoppedEarly = false
            var quotaPaused = inCooldown
            var resumeAt = if (inCooldown) cooldownUntil else 0L

            OcrEngine(context).use { ocrEngine ->
            for (item in pending) {
                if (prefs.indexingPaused) {
                    stoppedEarly = true
                    _progress.value = SyncProgressState(
                        isRunning = false,
                        current = alreadyCompleted + processedInBatch,
                        total = totalLibrary,
                        statusText = "Scanning paused"
                    )
                    break
                }
                if (isDeviceLowMemory(context)) {
                    stoppedEarly = true
                    _progress.value = SyncProgressState(
                        isRunning = false,
                        current = alreadyCompleted + processedInBatch,
                        total = totalLibrary,
                        statusText = "Paused to save memory"
                    )
                    break
                }

                val isCloudEligible = item.imageType in ImageTypeClassifier.CLOUD_ELIGIBLE_TYPES

                // Double-check DB before uploading: NEVER upload an already-uploaded photo again
                if (isCloudEligible && cloudAllowedNow && dao.isCloudEnriched(item.uri) == true) {
                    processedInBatch++
                    continue
                }

                // If limit reached, keep remaining already-offline-indexed screenshots queued without calling Gemini
                if (isCloudEligible && quotaPaused && item.processingStatus == "DONE") {
                    continue
                }

                val displayStep = (alreadyCompleted + processedInBatch + 1).coerceAtMost(totalLibrary.coerceAtLeast(1))

                val ok = runCatching {
                    // Non-screenshot gallery photos (Camera, WhatsApp Image, Instagram, etc.) stay fast & local
                    // with zero bitmap decoding or cloud uploads
                    if (!isCloudEligible) {
                        val inferredSource = when (item.imageType) {
                            "WhatsApp Image" -> "WhatsApp"
                            "Instagram Image" -> "Instagram"
                            "Telegram Image" -> "Telegram"
                            else -> ""
                        }
                        val localCategory = when (item.imageType) {
                            "Camera Photo" -> "Personal"
                            else -> "Uncategorised"
                        }
                        dao.updateAnalysis(
                            uri = item.uri,
                            ocrText = "",
                            modelVersion = "gallery_local_v1",
                            category = localCategory,
                            tags = item.imageType,
                            description = "",
                            extractedInfo = "",
                            sourceApp = inferredSource,
                            contentType = item.imageType,
                            confidence = 0.85f,
                            needsReview = false,
                            sha256 = "",
                            pHash = null,
                            cloudEnriched = false,
                            analyzedAtMillis = System.currentTimeMillis(),
                            searchKeywords = "${item.imageType}, ${item.displayName}",
                            imageType = item.imageType
                        )
                        return@runCatching
                    }

                    // Lightweight SHA-256 only to avoid paying twice for identical screenshot files on Gemini Cloud
                    val sha256 = if (cloudAllowedNow && !quotaPaused) computeSha256(context, item.uri) else ""
                    val existingAnalyzed = if (sha256.isNotEmpty()) {
                        dao.findAnalyzedBySha256(sha256, item.uri)
                    } else null

                    if (existingAnalyzed != null) {
                        val refinedType = ImageTypeClassifier.classify(
                            item.relativePath,
                            item.displayName,
                            item.mimeType,
                            existingAnalyzed.sourceApp,
                            existingAnalyzed.category
                        )
                        dao.updateAnalysis(
                            uri = item.uri,
                            ocrText = existingAnalyzed.ocrText,
                            modelVersion = existingAnalyzed.modelVersion,
                            category = existingAnalyzed.category,
                            tags = existingAnalyzed.tags,
                            description = existingAnalyzed.description,
                            extractedInfo = existingAnalyzed.extractedInfo,
                            sourceApp = existingAnalyzed.sourceApp,
                            contentType = existingAnalyzed.contentType,
                            confidence = existingAnalyzed.confidence,
                            needsReview = existingAnalyzed.needsReview,
                            sha256 = sha256,
                            pHash = null,
                            cloudEnriched = true,
                            analyzedAtMillis = System.currentTimeMillis(),
                            searchKeywords = existingAnalyzed.searchKeywords,
                            imageType = refinedType
                        )
                    } else if (cloudAllowedNow && !quotaPaused) {
                        _progress.value = SyncProgressState(
                            isRunning = true,
                            current = displayStep,
                            total = totalLibrary,
                            statusText = "Organising $displayStep of $totalLibrary…"
                        )
                        val quickOcr = if (item.ocrDone && item.ocrText.isNotEmpty()) item.ocrText else ocrEngine.extractText(item.uri)
                        val cloudRes = CloudAiClient.analyzeImage(
                            context = context,
                            apiKey = prefs.geminiApiKey,
                            model = prefs.geminiModel,
                            uriString = item.uri,
                            displayName = item.displayName,
                            ocrHint = quickOcr
                        )
                        cloudRes.fold(
                            onSuccess = { g ->
                                prefs.cloudCooldownUntilMillis = 0L
                                val refinedType = ImageTypeClassifier.classify(
                                    item.relativePath,
                                    item.displayName,
                                    item.mimeType,
                                    g.sourceApp,
                                    g.category
                                )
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
                                    sha256 = sha256,
                                    pHash = null,
                                    cloudEnriched = true,
                                    analyzedAtMillis = System.currentTimeMillis(),
                                    searchKeywords = g.searchKeywords,
                                    imageType = refinedType
                                )
                            },
                            onFailure = { err ->
                                if (err is QuotaExceededException) {
                                    quotaPaused = true
                                    val delaySec = (err.retryAfterSeconds ?: (15L * 60L)).coerceIn(60L, 6L * 3600L)
                                    resumeAt = System.currentTimeMillis() + delaySec * 1000L
                                    prefs.cloudCooldownUntilMillis = resumeAt
                                    scheduleQuotaAutoResume(context, delaySec)
                                }
                                // Keep screenshot usable offline while leaving cloudEnriched = false in queue
                                val local = ScreenshotIntelligence.analyze(quickOcr, item.displayName, item.relativePath)
                                val refinedType = ImageTypeClassifier.classify(
                                    item.relativePath,
                                    item.displayName,
                                    item.mimeType,
                                    local.sourceApp,
                                    local.category
                                )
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
                                    sha256 = sha256,
                                    pHash = null,
                                    cloudEnriched = false,
                                    analyzedAtMillis = System.currentTimeMillis(),
                                    searchKeywords = local.tags,
                                    imageType = refinedType
                                )
                            }
                        )
                    } else {
                        _progress.value = SyncProgressState(
                            isRunning = true,
                            current = displayStep,
                            total = totalLibrary,
                            statusText = "Organising $displayStep of $totalLibrary…"
                        )
                        val ocrText = if (item.ocrDone && item.ocrText.isNotEmpty()) item.ocrText else ocrEngine.extractText(item.uri)
                        val local = ScreenshotIntelligence.analyze(ocrText, item.displayName, item.relativePath)
                        val refinedType = ImageTypeClassifier.classify(
                            item.relativePath,
                            item.displayName,
                            item.mimeType,
                            local.sourceApp,
                            local.category
                        )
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
                            sha256 = sha256,
                            pHash = null,
                            cloudEnriched = false,
                            analyzedAtMillis = System.currentTimeMillis(),
                            searchKeywords = local.tags,
                            imageType = refinedType
                        )
                    }
                }.isSuccess

                if (!ok) dao.markFailed(item.uri)
                processedInBatch++
                // Short breather keeps UI smooth and CPU/RAM cool during large scans
                delay(15L)
            }
            }

            val finalState = when {
                stoppedEarly -> SyncProgressState(isRunning = false, statusText = "Scanning paused")
                quotaPaused -> SyncProgressState(
                    isRunning = false,
                    current = alreadyCompleted + processedInBatch,
                    total = totalLibrary,
                    statusText = "Limit reached • Resumes around ${formatResumeTime(resumeAt)}",
                    isQuotaPaused = true,
                    resumeAtMillis = resumeAt
                )
                else -> SyncProgressState(
                    isRunning = false,
                    total = totalLibrary,
                    statusText = "$totalLibrary images ready",
                    newlyAddedCount = newlyAdded
                )
            }
            _progress.value = finalState
            return finalState
    }

    /**
     * Automatically wakes up and resumes syncing queued screenshots once the quota cooldown expires.
     */
    fun scheduleQuotaAutoResume(context: Context, delaySeconds: Long) {
        val prefs = PreferencesStore(context)
        val netType = if (prefs.wifiOnlyCloud) NetworkType.UNMETERED else NetworkType.CONNECTED
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(netType)
            .setRequiresBatteryNotLow(true)
            .build()
        val req = OneTimeWorkRequestBuilder<ScreenshotIndexWorker>()
            .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork("screenshot_quota_resume", ExistingWorkPolicy.REPLACE, req)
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
