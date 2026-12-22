package com.screenshotorganiser.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class CategoryCount(val category: String, val count: Int)

@Dao
interface ScreenshotDao {
    @Query("SELECT * FROM screenshots ORDER BY isPinned DESC, dateAddedSeconds DESC")
    fun observeAll(): Flow<List<ScreenshotEntity>>

    @Query("SELECT * FROM screenshots WHERE isFavourite = 1 OR isPinned = 1 ORDER BY isPinned DESC, dateAddedSeconds DESC")
    fun observeFavourites(): Flow<List<ScreenshotEntity>>

    @Query("SELECT * FROM screenshots WHERE category = :category ORDER BY isPinned DESC, dateAddedSeconds DESC")
    fun observeByCategory(category: String): Flow<List<ScreenshotEntity>>

    @Query("SELECT category, COUNT(*) AS count FROM screenshots GROUP BY category ORDER BY count DESC")
    fun observeCategoryCounts(): Flow<List<CategoryCount>>

    @Query("SELECT * FROM screenshots ORDER BY dateAddedSeconds DESC")
    suspend fun getAllOnce(): List<ScreenshotEntity>

    @Query("SELECT uri FROM screenshots")
    suspend fun getAllUris(): List<String>

    @Query("SELECT cloudEnriched FROM screenshots WHERE uri = :uri LIMIT 1")
    suspend fun isCloudEnriched(uri: String): Boolean?

    @Query("SELECT * FROM screenshots WHERE cleanStatus = 'UNREVIEWED' ORDER BY dateTakenMillis DESC, dateAddedSeconds DESC")
    fun observeSnapCleanQueue(): Flow<List<ScreenshotEntity>>

    @Query("SELECT * FROM screenshots WHERE cleanStatus = 'PENDING_DELETE' ORDER BY dateTakenMillis DESC, dateAddedSeconds DESC")
    fun observePendingDeletion(): Flow<List<ScreenshotEntity>>

    @Query("UPDATE screenshots SET cleanStatus = :status WHERE uri = :uri")
    suspend fun setCleanStatus(uri: String, status: String)

    @Query("UPDATE screenshots SET cleanStatus = 'UNREVIEWED' WHERE cleanStatus = 'KEPT'")
    suspend fun resetKeptForReview()

    @Query("UPDATE screenshots SET imageType = :imageType, dateTakenMillis = CASE WHEN :dateTakenMillis > 0 THEN :dateTakenMillis ELSE dateTakenMillis END, fileSizeBytes = CASE WHEN :fileSizeBytes > 0 THEN :fileSizeBytes ELSE fileSizeBytes END, mimeType = :mimeType WHERE uri = :uri")
    suspend fun updateMediaMetadata(uri: String, imageType: String, dateTakenMillis: Long, fileSizeBytes: Long, mimeType: String)

    @Query("SELECT * FROM screenshots WHERE processingStatus != 'DONE' OR (:cloudEnabled = 1 AND cloudEnriched = 0 AND imageType IN ('Screenshot', 'WhatsApp Screenshot')) ORDER BY dateAddedSeconds DESC")
    suspend fun getPendingAnalysis(cloudEnabled: Boolean): List<ScreenshotEntity>

    @Query("SELECT * FROM screenshots WHERE sha256 = :sha256 AND cloudEnriched = 1 AND uri != :excludeUri LIMIT 1")
    suspend fun findAnalyzedBySha256(sha256: String, excludeUri: String): ScreenshotEntity?

    @Query("SELECT * FROM screenshots WHERE uri != :excludeUri")
    suspend fun getOtherScreenshots(excludeUri: String): List<ScreenshotEntity>

    @Query("""
        SELECT screenshots.* FROM screenshots
        JOIN screenshots_fts ON screenshots.rowid = screenshots_fts.rowid
        WHERE screenshots_fts MATCH :ftsQuery
        ORDER BY screenshots.isPinned DESC, screenshots.dateAddedSeconds DESC
    """)
    suspend fun searchFts(ftsQuery: String): List<ScreenshotEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnoreAll(items: List<ScreenshotEntity>)

    @Query("""
        UPDATE screenshots SET
            ocrText = :ocrText,
            ocrDone = 1,
            processingStatus = 'DONE',
            modelVersion = :modelVersion,
            category = CASE WHEN userCorrected = 1 THEN category ELSE :category END,
            tags = CASE WHEN userCorrected = 1 AND tags != '' THEN tags ELSE :tags END,
            description = :description,
            extractedInfo = :extractedInfo,
            sourceApp = :sourceApp,
            contentType = :contentType,
            confidence = CASE WHEN userCorrected = 1 THEN 1.0 ELSE :confidence END,
            needsReview = CASE WHEN userCorrected = 1 THEN 0 ELSE :needsReview END,
            sha256 = :sha256,
            pHash = :pHash,
            cloudEnriched = :cloudEnriched,
            analyzedAtMillis = :analyzedAtMillis,
            searchKeywords = :searchKeywords,
            imageType = :imageType
        WHERE uri = :uri
    """)
    suspend fun updateAnalysis(
        uri: String,
        ocrText: String,
        modelVersion: String,
        category: String,
        tags: String,
        description: String,
        extractedInfo: String,
        sourceApp: String,
        contentType: String,
        confidence: Float,
        needsReview: Boolean,
        sha256: String,
        pHash: Long?,
        cloudEnriched: Boolean,
        analyzedAtMillis: Long,
        searchKeywords: String,
        imageType: String
    )

    @Query("UPDATE screenshots SET processingStatus = 'FAILED' WHERE uri = :uri")
    suspend fun markFailed(uri: String)

    @Query("""
        UPDATE screenshots SET
            category = :category,
            tags = :tags,
            description = :description,
            extractedInfo = :extractedInfo,
            cloudEnriched = 1
        WHERE uri = :uri
    """)
    suspend fun updateCloudEnrichment(
        uri: String,
        category: String,
        tags: String,
        description: String,
        extractedInfo: String
    )

    @Query("UPDATE screenshots SET category = :category, userCorrected = 1, needsReview = 0, confidence = 1.0 WHERE uri = :uri")
    suspend fun updateCategoryManual(uri: String, category: String)

    @Query("UPDATE screenshots SET tags = :tags, notes = :notes WHERE uri = :uri")
    suspend fun updateTagsAndNotes(uri: String, tags: String, notes: String)

    @Query("UPDATE screenshots SET isFavourite = :fav WHERE uri = :uri")
    suspend fun setFavourite(uri: String, fav: Boolean)

    @Query("UPDATE screenshots SET isPinned = :pinned WHERE uri = :uri")
    suspend fun setPinned(uri: String, pinned: Boolean)

    @Query("DELETE FROM screenshots WHERE uri IN (:uris)")
    suspend fun deleteByUris(uris: List<String>)

    @Query("DELETE FROM screenshots WHERE uri NOT IN (:existingUris)")
    suspend fun pruneMissing(existingUris: List<String>)

    @Query("SELECT COUNT(*) FROM screenshots")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM screenshots WHERE cloudEnriched = 0 AND imageType IN ('Screenshot', 'WhatsApp Screenshot')")
    fun observeQueuedCloudCount(): Flow<Int>
}

@Dao
interface CollectionDao {
    @Query("SELECT * FROM collections ORDER BY createdAt DESC")
    fun observeCollections(): Flow<List<CollectionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun create(collection: CollectionEntity): Long

    @Query("DELETE FROM collections WHERE id = :id")
    suspend fun delete(id: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addItem(ref: CollectionItemCrossRef)

    @Query("DELETE FROM collection_items WHERE collectionId = :collectionId AND screenshotUri = :uri")
    suspend fun removeItem(collectionId: Long, uri: String)

    @Query("""
        SELECT s.* FROM screenshots s
        JOIN collection_items ci ON s.uri = ci.screenshotUri
        WHERE ci.collectionId = :collectionId
        ORDER BY s.isPinned DESC, s.dateAddedSeconds DESC
    """)
    fun observeScreenshotsInCollection(collectionId: Long): Flow<List<ScreenshotEntity>>

    @Query("SELECT collectionId FROM collection_items WHERE screenshotUri = :uri")
    suspend fun getCollectionIdsForScreenshot(uri: String): List<Long>

    @Query("SELECT * FROM collection_items")
    fun observeAllItems(): Flow<List<CollectionItemCrossRef>>
}

@Dao
interface SearchHistoryDao {
    @Query("SELECT * FROM search_history ORDER BY timestamp DESC LIMIT 10")
    fun observeRecent(): Flow<List<SearchHistoryEntity>>

    @Query("DELETE FROM search_history WHERE query = :query")
    suspend fun deleteByQuery(query: String)

    @Insert
    suspend fun insert(entry: SearchHistoryEntity)

    @Query("DELETE FROM search_history")
    suspend fun clearAll()
}
