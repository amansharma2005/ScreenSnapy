package com.screenshotorganiser.ai

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await

/**
 * Lightweight offline Latin OCR fallback when the device is offline or Cloud Analysis is disabled.
 * Multilingual text & visual understanding is handled by Gemini Cloud when enabled.
 */
class OcrEngine(private val context: Context) {
    private val latinRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    suspend fun extractText(uriString: String): String {
        val image = runCatching {
            InputImage.fromFilePath(context, Uri.parse(uriString))
        }.getOrNull() ?: return ""
        return runCatching { latinRecognizer.process(image).await().text.trim() }.getOrDefault("")
    }
}
