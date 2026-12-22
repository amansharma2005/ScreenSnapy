package com.screenshotorganiser.worker

import android.app.ActivityManager
import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.screenshotorganiser.ai.DuplicateDetector
import com.screenshotorganiser.ai.MobileNetV4Engine
import com.screenshotorganiser.ai.OcrEngine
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

    suspend fun scanAndIndex(
        context: Context,
        onStatus: (String) -> Unit = {}
    ): IndexProgress = withContext(Dispatchers.IO) {
        val prefs = PreferencesStore(context)
        if (prefs.indexingPaused) {
            onStatus("Indexing paused in Settings")
            return@withContext IndexProgress(0, 0, pausedOrLowMem = true)
        }

        val db = DatabaseProvider.get(context)
        val dao = db.screenshotDao()

        onStatus("Verifying MobileNetV4 model…")
        MobileNetV4Engine.ensureInitialized(context)
        val targetModelVersion = MobileNetV4Engine.activeModelVersion(context)

        onStatus("Scanning device screenshots…")
        val found = ScreenshotScanner(context).scan()
        dao.insertIgnoreAll(found)
        if (found.isNotEmpty()) {
            dao.pruneMissing(found.map { it.uri })
        }

        val pending = dao.getPendingAnalysis(targetModelVersion)
        if (pending.isEmpty()) {
            onStatus("${found.size} screenshots indexed")
            return@withContext IndexProgress(found.size, 0)
        }

        val ocrEngine = OcrEngine(context)
        var processed = 0
        var stoppedEarly = false

        try {
            // Sequential one-image-at-a-time processing for 2 GB RAM safety
            for (item in pending) {
                if (!currentCoroutineContext().isActive || prefs.indexingPaused) {
                    stoppedEarly = true
                    onStatus("Paused (${processed}/${pending.size} analysed)")
                    break
                }
                if (isDeviceLowMemory(context)) {
                    stoppedEarly = true
                    onStatus("Paused due to low memory (${processed}/${pending.size})")
                    break
                }

                onStatus("Analysing ${processed + 1}/${pending.size}…")
                val ok = runCatching {
                    val hashes = DuplicateDetector.computeHashes(context, item.uri)
                    val ocrText = if (item.ocrDone && item.ocrText.isNotEmpty()) {
                        item.ocrText
                    } else {
                        ocrEngine.extractText(item.uri, includeHindi = prefs.hindiOcrEnabled)
                    }
                    val visual = MobileNetV4Engine.extractFeatures(context, item.uri)
                    val analysis = ScreenshotIntelligence.analyze(
                        ocrText = ocrText,
                        displayName = item.displayName,
                        relativePath = item.relativePath,
                        visualSignals = visual?.signals
                    )
                    dao.updateAnalysis(
                        uri = item.uri,
                        ocrText = ocrText,
                        modelVersion = visual?.modelVersion ?: targetModelVersion,
                        category = analysis.category,
                        tags = analysis.tags,
                        description = analysis.description,
                        extractedInfo = analysis.extractedInfo,
                        sourceApp = analysis.sourceApp,
                        contentType = analysis.contentType,
                        confidence = analysis.confidence,
                        needsReview = analysis.needsReview,
                        sha256 = hashes.sha256,
                        pHash = hashes.pHash,
                        visualEmbedding = visual?.embedding
                    )
                }.isSuccess

                if (!ok) {
                    dao.markFailed(item.uri)
                }
                processed++
            }
        } finally {
            // Free native ONNX buffers after batch completes to keep RAM low on 2 GB devices
            MobileNetV4Engine.releaseSession()
        }

        if (!stoppedEarly) {
            onStatus("${found.size} screenshots indexed ($processed new)")
        }
        IndexProgress(found.size, processed, pausedOrLowMem = stoppedEarly)
    }

    fun schedulePeriodic(context: Context, enabled: Boolean) {
        val wm = WorkManager.getInstance(context.applicationContext)
        if (enabled) {
            val constraints = Constraints.Builder()
                .setRequiresBatteryNotLow(true)
                .setRequiresStorageNotLow(true)
                .build()
            val req = PeriodicWorkRequestBuilder<ScreenshotIndexWorker>(30, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            wm.enqueueUniquePeriodicWork("screenshot_auto_index", ExistingPeriodicWorkPolicy.KEEP, req)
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
