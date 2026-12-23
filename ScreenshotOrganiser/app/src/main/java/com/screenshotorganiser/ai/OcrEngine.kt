package com.screenshotorganiser.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await
import java.io.Closeable

/**
 * Low-RAM offline Latin OCR fallback.
 * Downsamples large images to <= 1280px before OCR and recycles bitmaps immediately
 * to prevent OutOfMemoryError crashes on budget devices.
 */
class OcrEngine(private val context: Context) : Closeable {
    private var recognizer: TextRecognizer? = null

    private fun getRecognizer(): TextRecognizer =
        recognizer ?: TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).also { recognizer = it }

    suspend fun extractText(uriString: String): String {
        val bmp = decodeBoundedBitmap(uriString, maxDim = 1280) ?: return ""
        return try {
            val image = InputImage.fromBitmap(bmp, 0)
            getRecognizer().process(image).await().text.trim()
        } catch (_: Throwable) {
            ""
        } finally {
            bmp.recycle()
        }
    }

    private fun decodeBoundedBitmap(uriString: String, maxDim: Int): Bitmap? = try {
        val uri = Uri.parse(uriString)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val largest = maxOf(bounds.outWidth, bounds.outHeight)
        if (largest <= 0) null
        else {
            var sample = 1
            while (largest / sample > maxDim) sample *= 2
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        }
    } catch (_: Throwable) {
        null
    }

    override fun close() {
        runCatching { recognizer?.close() }
        recognizer = null
    }
}
