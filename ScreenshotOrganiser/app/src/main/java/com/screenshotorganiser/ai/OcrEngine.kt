package com.screenshotorganiser.ai

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await

class OcrEngine(private val context: Context) {
    private val latinRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }
    private val devanagariRecognizer by lazy {
        TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
    }

    suspend fun extractText(uriString: String, includeHindi: Boolean = true): String {
        val image = runCatching {
            InputImage.fromFilePath(context, Uri.parse(uriString))
        }.getOrNull() ?: return ""

        val latinText = runCatching { latinRecognizer.process(image).await().text }.getOrDefault("")
        if (!includeHindi) return latinText.trim()

        val devText = runCatching { devanagariRecognizer.process(image).await().text }.getOrDefault("")
        val hasDevanagari = devText.any { it in '\u0900'..'\u097F' }
        return if (hasDevanagari) {
            listOf(latinText.trim(), devText.trim()).filter { it.isNotEmpty() }.distinct().joinToString("\n")
        } else {
            latinText.trim()
        }
    }
}

