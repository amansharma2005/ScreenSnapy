package com.screenshotorganiser.data

import android.content.ContentUris
import android.content.Context
import android.os.Build
import android.provider.MediaStore

/**
 * Unified MediaStore image scanner for ScreenSnapy & SnapClean.
 * Scans device gallery images (Screenshots, WhatsApp, Instagram, Telegram, Downloads, Camera, etc.)
 * into one single database without creating duplicate records or a second pipeline.
 */
class ScreenshotScanner(private val context: Context) {
    fun scan(): List<ScreenshotEntity> {
        val results = mutableListOf<ScreenshotEntity>()
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val projection = buildList {
            add(MediaStore.Images.Media._ID)
            add(MediaStore.Images.Media.DISPLAY_NAME)
            add(MediaStore.Images.Media.DATE_TAKEN)
            add(MediaStore.Images.Media.DATE_MODIFIED)
            add(MediaStore.Images.Media.DATE_ADDED)
            add(MediaStore.Images.Media.RELATIVE_PATH)
            add(MediaStore.Images.Media.WIDTH)
            add(MediaStore.Images.Media.HEIGHT)
            add(MediaStore.Images.Media.SIZE)
            add(MediaStore.Images.Media.MIME_TYPE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Images.Media.IS_PENDING)
            }
        }.toTypedArray()
        // Plain column sortOrder is safe across all Android OEM MediaStore SQL validators
        val sortOrder = "${MediaStore.Images.Media.DATE_ADDED} DESC"
        context.contentResolver.query(collection, projection, null, null, sortOrder)?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
            val takenCol = cursor.getColumnIndex(MediaStore.Images.Media.DATE_TAKEN)
            val modCol = cursor.getColumnIndex(MediaStore.Images.Media.DATE_MODIFIED)
            val addedCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
            val pathCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.RELATIVE_PATH)
            val widthCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.WIDTH)
            val heightCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.HEIGHT)
            val sizeCol = cursor.getColumnIndex(MediaStore.Images.Media.SIZE)
            val mimeCol = cursor.getColumnIndex(MediaStore.Images.Media.MIME_TYPE)
            val pendingCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(MediaStore.Images.Media.IS_PENDING)
            } else -1

            while (cursor.moveToNext()) {
                if (pendingCol >= 0 && cursor.getInt(pendingCol) == 1) continue
                val id = cursor.getLong(idCol)
                val name = cursor.getString(nameCol) ?: "Image"
                val relPath = cursor.getString(pathCol)
                val dateTaken = if (takenCol >= 0 && !cursor.isNull(takenCol)) cursor.getLong(takenCol) else 0L
                val dateMod = if (modCol >= 0 && !cursor.isNull(modCol)) cursor.getLong(modCol) else 0L
                val dateAdded = cursor.getLong(addedCol)
                val fileSize = if (sizeCol >= 0 && !cursor.isNull(sizeCol)) cursor.getLong(sizeCol) else 0L
                val mime = if (mimeCol >= 0) cursor.getString(mimeCol) ?: "" else ""

                // Skip hidden/trashed/cache entries
                if ((relPath ?: "").contains("/.trash", ignoreCase = true) || name.startsWith(".")) continue

                val resolvedTaken = ImageTypeClassifier.resolveCaptureTimestampMillis(dateTaken, dateMod, dateAdded)
                val imageType = ImageTypeClassifier.classify(relPath, name, mime)

                results += ScreenshotEntity(
                    uri = ContentUris.withAppendedId(collection, id).toString(),
                    displayName = name,
                    dateAddedSeconds = dateAdded,
                    relativePath = relPath,
                    width = cursor.getInt(widthCol),
                    height = cursor.getInt(heightCol),
                    imageType = imageType,
                    dateTakenMillis = resolvedTaken,
                    fileSizeBytes = fileSize,
                    mimeType = mime
                )
            }
        }
        return results.sortedByDescending { if (it.dateTakenMillis > 0L) it.dateTakenMillis else it.dateAddedSeconds * 1000L }
    }
}
