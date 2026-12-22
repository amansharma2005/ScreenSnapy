package com.screenshotorganiser.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "screenshots")
data class ScreenshotEntity(
    @PrimaryKey val uri: String,
    val displayName: String,
    val dateAddedSeconds: Long,
    val relativePath: String?,
    val width: Int,
    val height: Int,
    val ocrText: String = "",
    val ocrDone: Boolean = false,
    val category: String = "Uncategorised",
    val tags: String = "",
    val description: String = "",
    val extractedInfo: String = "",
    val notes: String = "",
    val sha256: String = "",
    val pHash: Long? = null,
    val isFavourite: Boolean = false,
    val isPinned: Boolean = false,
    val userCorrected: Boolean = false,
    val cloudEnriched: Boolean = false,
    val processingStatus: String = "PENDING", // PENDING, DONE, FAILED
    val modelVersion: String = "",
    val sourceApp: String = "",
    val contentType: String = "",
    val confidence: Float = 0f,
    val needsReview: Boolean = false,
    @ColumnInfo(typeAffinity = ColumnInfo.BLOB)
    val visualEmbedding: ByteArray? = null,
    val analyzedAtMillis: Long = 0L,
    val searchKeywords: String = "",
    val imageType: String = "Screenshot",
    val dateTakenMillis: Long = 0L,
    val fileSizeBytes: Long = 0L,
    val mimeType: String = "",
    val cleanStatus: String = "UNREVIEWED" // UNREVIEWED, KEPT, PENDING_DELETE
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ScreenshotEntity) return false
        return uri == other.uri &&
            displayName == other.displayName &&
            dateAddedSeconds == other.dateAddedSeconds &&
            relativePath == other.relativePath &&
            width == other.width &&
            height == other.height &&
            ocrText == other.ocrText &&
            ocrDone == other.ocrDone &&
            category == other.category &&
            tags == other.tags &&
            description == other.description &&
            extractedInfo == other.extractedInfo &&
            notes == other.notes &&
            sha256 == other.sha256 &&
            pHash == other.pHash &&
            isFavourite == other.isFavourite &&
            isPinned == other.isPinned &&
            userCorrected == other.userCorrected &&
            cloudEnriched == other.cloudEnriched &&
            processingStatus == other.processingStatus &&
            modelVersion == other.modelVersion &&
            sourceApp == other.sourceApp &&
            contentType == other.contentType &&
            confidence == other.confidence &&
            needsReview == other.needsReview &&
            visualEmbedding.contentEquals(other.visualEmbedding) &&
            analyzedAtMillis == other.analyzedAtMillis &&
            searchKeywords == other.searchKeywords &&
            imageType == other.imageType &&
            dateTakenMillis == other.dateTakenMillis &&
            fileSizeBytes == other.fileSizeBytes &&
            mimeType == other.mimeType &&
            cleanStatus == other.cleanStatus
    }

    override fun hashCode(): Int {
        var result = uri.hashCode()
        result = 31 * result + displayName.hashCode()
        result = 31 * result + processingStatus.hashCode()
        result = 31 * result + modelVersion.hashCode()
        result = 31 * result + category.hashCode()
        result = 31 * result + sourceApp.hashCode()
        result = 31 * result + contentType.hashCode()
        result = 31 * result + (visualEmbedding?.contentHashCode() ?: 0)
        return result
    }
}

// shortcut: Room natively supports @Fts4 with auto-sync triggers; upgrade to custom FTS5 SQLite triggers if BM25 ranking is needed.
@Fts4(contentEntity = ScreenshotEntity::class)
@Entity(tableName = "screenshots_fts")
data class ScreenshotFtsEntity(
    val displayName: String,
    val ocrText: String,
    val category: String,
    val tags: String,
    val description: String,
    val extractedInfo: String,
    val notes: String,
    val sourceApp: String,
    val contentType: String,
    val searchKeywords: String
)

@Entity(tableName = "collections")
data class CollectionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "collection_items",
    primaryKeys = ["collectionId", "screenshotUri"],
    foreignKeys = [
        ForeignKey(
            entity = CollectionEntity::class,
            parentColumns = ["id"],
            childColumns = ["collectionId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ScreenshotEntity::class,
            parentColumns = ["uri"],
            childColumns = ["screenshotUri"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("screenshotUri")]
)
data class CollectionItemCrossRef(
    val collectionId: Long,
    val screenshotUri: String
)

@Entity(tableName = "search_history")
data class SearchHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val query: String,
    val timestamp: Long = System.currentTimeMillis()
)
