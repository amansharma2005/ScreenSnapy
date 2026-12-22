package com.screenshotorganiser.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Evidence-based image type & original capture-date helper for SnapClean.
 * Uses MediaStore path, filename, MIME type, and known source-app/category signals without inventing sources.
 */
object ImageTypeClassifier {
    private val displayDateFmt = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())

    // Strictly screenshots only — Camera, WhatsApp, Instagram, Telegram, Downloads, Documents, and Other images stay local
    val CLOUD_ELIGIBLE_TYPES = setOf("Screenshot", "WhatsApp Screenshot")

    fun classify(
        relativePath: String?,
        displayName: String,
        mimeType: String? = null,
        sourceApp: String = "",
        category: String = ""
    ): String {
        val path = (relativePath ?: "").lowercase()
        val name = displayName.lowercase()
        val src = sourceApp.lowercase()

        val isScreenshotFile = path.contains("screenshot") ||
            name.startsWith("screenshot") ||
            name.contains("_screenshot") ||
            name.startsWith("screen_")

        // Distinguish WhatsApp Screenshot from normal WhatsApp Image
        val hasWhatsAppEvidence = path.contains("whatsapp images") ||
            path.contains("whatsapp/media/whatsapp images") ||
            Regex("""^img-\d{8}-wa\d+""").containsMatchIn(name)

        if (isScreenshotFile && (src == "whatsapp" || name.contains("whatsapp"))) {
            return "WhatsApp Screenshot"
        }
        if (isScreenshotFile) {
            return "Screenshot"
        }
        if (hasWhatsAppEvidence) {
            return "WhatsApp Image"
        }
        if (path.contains("instagram") || name.startsWith("instagram_") || (src == "instagram" && !isScreenshotFile)) {
            return "Instagram Image"
        }
        if (path.contains("telegram") || name.startsWith("telegram_")) {
            return "Telegram Image"
        }
        if (category.equals("Documents", ignoreCase = true) ||
            path.contains("camscanner") ||
            path.contains("adobe scan") ||
            path.contains("documents/")
        ) {
            return "Document Image"
        }
        if (path.contains("download")) {
            return "Downloaded Image"
        }
        if (path.contains("dcim/camera") ||
            path.contains("dcim/opencamera") ||
            (path.startsWith("dcim/") && (name.startsWith("pxl_") || name.startsWith("img_") || name.startsWith("dsc"))) ||
            ((path.isEmpty() || path == "pictures/" || path.startsWith("dcim/")) &&
                Regex("""^(img|pxl)_\d{8}_\d{6}""").containsMatchIn(name))
        ) {
            return "Camera Photo"
        }
        return "Other Image"
    }

    /**
     * Picks the most reliable original image timestamp:
     * 1. MediaStore DATE_TAKEN (epoch millis)
     * 2. MediaStore DATE_MODIFIED (epoch seconds -> millis)
     * 3. MediaStore DATE_ADDED (epoch seconds -> millis)
     * Never invents a date or uses AI analysis / view dates.
     */
    fun resolveCaptureTimestampMillis(
        dateTakenMillis: Long,
        dateModifiedSeconds: Long,
        dateAddedSeconds: Long
    ): Long = when {
        dateTakenMillis > 946_684_800_000L -> dateTakenMillis // after year 2000
        dateModifiedSeconds > 946_684_800L -> dateModifiedSeconds * 1000L
        dateAddedSeconds > 946_684_800L -> dateAddedSeconds * 1000L
        else -> 0L
    }

    fun formatCaptureDate(dateTakenMillis: Long, fallbackDateAddedSeconds: Long = 0L): String {
        val effective = when {
            dateTakenMillis > 946_684_800_000L -> dateTakenMillis
            fallbackDateAddedSeconds > 946_684_800L -> fallbackDateAddedSeconds * 1000L
            else -> 0L
        }
        return if (effective > 0L) displayDateFmt.format(Date(effective)) else "Date unavailable"
    }

    fun formatStorageSize(bytes: Long): String {
        if (bytes <= 0L) return "0 KB"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        val gb = mb / 1024.0
        return when {
            gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
            mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
            else -> String.format(Locale.US, "%.0f KB", kb.coerceAtLeast(1.0))
        }
    }
}

