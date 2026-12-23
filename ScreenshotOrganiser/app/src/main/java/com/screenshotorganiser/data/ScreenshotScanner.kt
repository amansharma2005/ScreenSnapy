package com.screenshotorganiser.data

import android.content.ContentUris
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

data class GalleryAlbum(
    val bucketId: String,
    val name: String,
    val photoCount: Int,
    val isScreenshotAlbum: Boolean
)

/**
 * Unified MediaStore scanner for ScreenSnapy & SnapClean.
 * By default, ONLY screenshots are included. Any other gallery folder/album (Camera, WhatsApp,
 * Instagram, Downloads, etc.) is included ONLY when explicitly enabled by the user in Settings.
 */
class ScreenshotScanner(private val context: Context) {

    /**
     * Auto-discovers all image albums/collections present in the user's phone gallery
     * (metadata-only query; decodes zero bitmaps).
     */
    fun listGalleryAlbums(): List<GalleryAlbum> {
        val counts = LinkedHashMap<String, Triple<String, Int, Boolean>>()
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val projection = buildList {
            add(MediaStore.Images.Media.BUCKET_ID)
            add(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
            add(MediaStore.Images.Media.RELATIVE_PATH)
            add(MediaStore.Images.Media.DISPLAY_NAME)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Images.Media.IS_PENDING)
            }
        }.toTypedArray()

        runCatching {
            context.contentResolver.query(collection, projection, null, null, null)?.use { cursor ->
                val bucketIdCol = cursor.getColumnIndex(MediaStore.Images.Media.BUCKET_ID)
                val bucketNameCol = cursor.getColumnIndex(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
                val pathCol = cursor.getColumnIndex(MediaStore.Images.Media.RELATIVE_PATH)
                val nameCol = cursor.getColumnIndex(MediaStore.Images.Media.DISPLAY_NAME)
                val pendingCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Images.Media.IS_PENDING)
                } else -1

                while (cursor.moveToNext()) {
                    if (pendingCol >= 0 && cursor.getInt(pendingCol) == 1) continue
                    val bucketId = if (bucketIdCol >= 0) cursor.getString(bucketIdCol) ?: "" else ""
                    val relPath = if (pathCol >= 0) cursor.getString(pathCol) ?: "" else ""
                    val fileName = if (nameCol >= 0) cursor.getString(nameCol) ?: "" else ""
                    if (relPath.contains("/.trash", ignoreCase = true) || fileName.startsWith(".")) continue

                    val rawBucketName = if (bucketNameCol >= 0) cursor.getString(bucketNameCol) ?: "" else ""
                    val (albumKey, albumLabel, isScreenshotAlbum) = resolveAlbum(
                        relativePath = relPath,
                        displayName = fileName,
                        bucketId = bucketId,
                        bucketName = rawBucketName
                    )
                    if (albumKey.isBlank()) continue

                    val prev = counts[albumKey]
                    if (prev == null) {
                        counts[albumKey] = Triple(albumLabel, 1, isScreenshotAlbum)
                    } else {
                        counts[albumKey] = Triple(prev.first, prev.second + 1, prev.third || isScreenshotAlbum)
                    }
                }
            }
        }

        return counts.entries
            .map { (id, info) ->
                GalleryAlbum(
                    bucketId = id,
                    name = info.first,
                    photoCount = info.second,
                    isScreenshotAlbum = info.third
                )
            }
            .sortedWith(compareByDescending<GalleryAlbum> { it.isScreenshotAlbum }.thenByDescending { it.photoCount })
    }

    /**
     * Scans screenshots (always included) plus any extra gallery buckets explicitly enabled
     * by the user in Settings.
     */
    fun scan(enabledExtraBucketIds: Set<String> = emptySet()): List<ScreenshotEntity> {
        val results = mutableListOf<ScreenshotEntity>()
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val projection = buildList {
            add(MediaStore.Images.Media._ID)
            add(MediaStore.Images.Media.DISPLAY_NAME)
            add(MediaStore.Images.Media.DATE_TAKEN)
            add(MediaStore.Images.Media.DATE_MODIFIED)
            add(MediaStore.Images.Media.DATE_ADDED)
            add(MediaStore.Images.Media.RELATIVE_PATH)
            add(MediaStore.Images.Media.BUCKET_ID)
            add(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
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
        runCatching {
            context.contentResolver.query(collection, projection, null, null, sortOrder)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                val takenCol = cursor.getColumnIndex(MediaStore.Images.Media.DATE_TAKEN)
                val modCol = cursor.getColumnIndex(MediaStore.Images.Media.DATE_MODIFIED)
                val addedCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
                val pathCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.RELATIVE_PATH)
                val bucketIdCol = cursor.getColumnIndex(MediaStore.Images.Media.BUCKET_ID)
                val bucketNameCol = cursor.getColumnIndex(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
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
                    val bucketId = if (bucketIdCol >= 0) cursor.getString(bucketIdCol) ?: "" else ""
                    val bucketName = if (bucketNameCol >= 0) cursor.getString(bucketNameCol) ?: "" else ""

                    // Skip hidden/trashed/cache entries
                    if ((relPath ?: "").contains("/.trash", ignoreCase = true) || name.startsWith(".")) continue

                    val mime = if (mimeCol >= 0) cursor.getString(mimeCol) ?: "" else ""
                    // Strictly screenshots by default; other albums ONLY when explicitly enabled in Settings
                    val (albumKey, _, isScreenshotAlbum) = resolveAlbum(
                        relativePath = relPath,
                        displayName = name,
                        bucketId = bucketId,
                        bucketName = bucketName,
                        mimeType = mime
                    )
                    if (!isScreenshotAlbum && albumKey !in enabledExtraBucketIds && bucketId !in enabledExtraBucketIds) continue

                    val dateTaken = if (takenCol >= 0 && !cursor.isNull(takenCol)) cursor.getLong(takenCol) else 0L
                    val dateMod = if (modCol >= 0 && !cursor.isNull(modCol)) cursor.getLong(modCol) else 0L
                    val dateAdded = cursor.getLong(addedCol)
                    val fileSize = if (sizeCol >= 0 && !cursor.isNull(sizeCol)) cursor.getLong(sizeCol) else 0L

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
        }
        return results.sortedByDescending { if (it.dateTakenMillis > 0L) it.dateTakenMillis else it.dateAddedSeconds * 1000L }
    }

    companion object {
        const val ALBUM_SCREENSHOTS = "album:screenshots"
        const val ALBUM_CAMERA = "album:camera"

        /**
         * Single source of truth mapping any MediaStore image to its user-facing gallery album.
         * Ensures Camera photos saved to either DCIM/Camera/ or AOSP Pictures/IMG_* appear together
         * under "Camera" and stay 100% consistent between Settings counts and SnapClean syncing.
         */
        fun resolveAlbum(
            relativePath: String?,
            displayName: String,
            bucketId: String,
            bucketName: String,
            mimeType: String? = null
        ): Triple<String, String, Boolean> {
            val path = (relativePath ?: "").lowercase()
            val bucket = bucketName.lowercase()
            if (path.contains("screenshot") || bucket.contains("screenshot") || isScreenshotEntry(relativePath, displayName, bucketName)) {
                return Triple(ALBUM_SCREENSHOTS, "Screenshots", true)
            }
            val imgType = ImageTypeClassifier.classify(relativePath, displayName, mimeType)
            if (imgType == "Camera Photo" || bucket == "camera") {
                return Triple(ALBUM_CAMERA, "Camera", false)
            }
            val cleanName = bucketName.takeIf { it.isNotBlank() }
                ?: (relativePath ?: "").trim('/').substringAfterLast('/').ifBlank { "Other" }
            return Triple(bucketId, cleanName, false)
        }

        /**
         * Nudges Android's MediaScanner on standard Screenshots directories during manual Refresh
         * so any recently written files not yet registered in MediaStore appear right away.
         */
        fun nudgeScreenshotFolders(context: Context) {
            runCatching {
                val dirs = listOf(
                    File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Screenshots"),
                    File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM), "Screenshots")
                )
                val paths = dirs.flatMap { dir ->
                    dir.listFiles()
                        ?.filter { it.isFile && !it.name.startsWith(".") }
                        ?.sortedByDescending { it.lastModified() }
                        ?.take(25)
                        ?.map { it.absolutePath }
                        .orEmpty()
                }
                if (paths.isNotEmpty()) {
                    MediaScannerConnection.scanFile(context.applicationContext, paths.toTypedArray(), null, null)
                }
            }
        }

        fun isScreenshotEntry(relativePath: String?, displayName: String, bucketName: String = ""): Boolean {
            val path = (relativePath ?: "").lowercase()
            val name = displayName.lowercase()
            val bucket = bucketName.lowercase()
            return path.contains("screenshot") ||
                bucket.contains("screenshot") ||
                name.startsWith("screenshot") ||
                name.contains("_screenshot") ||
                name.startsWith("screen_")
        }
    }
}
