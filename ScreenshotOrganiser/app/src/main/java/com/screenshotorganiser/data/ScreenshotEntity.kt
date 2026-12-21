package com.screenshotorganiser.data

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
    val cloudEnriched: Boolean = false
)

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
    val notes: String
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
