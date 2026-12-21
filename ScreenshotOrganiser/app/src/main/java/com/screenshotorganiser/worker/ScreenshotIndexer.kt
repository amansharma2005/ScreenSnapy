package com.screenshotorganiser.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.screenshotorganiser.ai.DuplicateDetector
import com.screenshotorganiser.ai.OcrEngine
import com.screenshotorganiser.ai.ScreenshotIntelligence
import com.screenshotorganiser.data.DatabaseProvider
import com.screenshotorganiser.data.PreferencesStore
import com.screenshotorganiser.data.ScreenshotScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

data class IndexProgress(val totalFound: Int, val newlyProcessed: Int)

object ScreenshotIndexer {
    suspend fun scanAndIndex(
        context: Context,
        onStatus: (String) -> Unit = {}
    ): IndexProgress = withContext(Dispatchers.IO) {
        val db = DatabaseProvider.get(context)
        val dao = db.screenshotDao()
        val prefs = PreferencesStore(context)

        onStatus("Scanning device screenshots…")
        val found = ScreenshotScanner(context).scan()
        dao.insertIgnoreAll(found)
        if (found.isNotEmpty()) {
            dao.pruneMissing(found.map { it.uri })
        }

        val pending = dao.getPendingOcr()
        if (pending.isEmpty()) {
            onStatus("${found.size} screenshots indexed")
            return@withContext IndexProgress(found.size, 0)
        }

        val ocrEngine = OcrEngine(context)
        var processed = 0
        for (item in pending) {
            onStatus("Analysing ${processed + 1}/${pending.size}…")
            val text = ocrEngine.extractText(item.uri, includeHindi = prefs.hindiOcrEnabled)
            val analysis = ScreenshotIntelligence.analyze(text, item.displayName)
            val hashes = DuplicateDetector.computeHashes(context, item.uri)
            dao.updateAnalysis(
                uri = item.uri,
                ocrText = text,
                category = analysis.category,
                tags = analysis.tags,
                description = analysis.description,
                extractedInfo = analysis.extractedInfo,
                sha256 = hashes.sha256,
                pHash = hashes.pHash
            )
            processed++
        }

        onStatus("${found.size} screenshots indexed ($processed new)")
        IndexProgress(found.size, processed)
    }

    fun schedulePeriodic(context: Context, enabled: Boolean) {
        val wm = WorkManager.getInstance(context.applicationContext)
        if (enabled) {
            val req = PeriodicWorkRequestBuilder<ScreenshotIndexWorker>(30, TimeUnit.MINUTES).build()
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
        ScreenshotIndexer.scanAndIndex(applicationContext)
        Result.success()
    }.getOrElse { Result.retry() }
}

