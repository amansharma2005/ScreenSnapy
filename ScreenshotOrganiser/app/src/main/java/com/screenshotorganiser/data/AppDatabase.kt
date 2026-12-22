package com.screenshotorganiser.data

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ScreenshotEntity::class,
        ScreenshotFtsEntity::class,
        CollectionEntity::class,
        CollectionItemCrossRef::class,
        SearchHistoryEntity::class
    ],
    version = 5,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun screenshotDao(): ScreenshotDao
    abstract fun collectionDao(): CollectionDao
    abstract fun searchHistoryDao(): SearchHistoryDao

    companion object {
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE screenshots ADD COLUMN processingStatus TEXT NOT NULL DEFAULT 'PENDING'")
                db.execSQL("ALTER TABLE screenshots ADD COLUMN modelVersion TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE screenshots ADD COLUMN sourceApp TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE screenshots ADD COLUMN contentType TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE screenshots ADD COLUMN confidence REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE screenshots ADD COLUMN needsReview INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE screenshots ADD COLUMN visualEmbedding BLOB DEFAULT NULL")
                rebuildFts(db, includeSearchKeywords = false)
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE screenshots ADD COLUMN analyzedAtMillis INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE screenshots ADD COLUMN searchKeywords TEXT NOT NULL DEFAULT ''")
                rebuildFts(db, includeSearchKeywords = true)
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE screenshots ADD COLUMN imageType TEXT NOT NULL DEFAULT 'Screenshot'")
                db.execSQL("ALTER TABLE screenshots ADD COLUMN dateTakenMillis INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE screenshots ADD COLUMN fileSizeBytes INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE screenshots ADD COLUMN mimeType TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE screenshots ADD COLUMN cleanStatus TEXT NOT NULL DEFAULT 'UNREVIEWED'")
                // Backfill capture date from existing dateAddedSeconds for previously scanned records
                db.execSQL("UPDATE screenshots SET dateTakenMillis = dateAddedSeconds * 1000 WHERE dateTakenMillis = 0 AND dateAddedSeconds > 0")
            }
        }

        private fun rebuildFts(db: SupportSQLiteDatabase, includeSearchKeywords: Boolean) {
            db.execSQL("DROP TABLE IF EXISTS screenshots_fts")
            val kwCol = if (includeSearchKeywords) ", `searchKeywords` TEXT NOT NULL" else ""
            db.execSQL(
                """
                CREATE VIRTUAL TABLE IF NOT EXISTS `screenshots_fts` USING FTS4(
                    `displayName` TEXT NOT NULL,
                    `ocrText` TEXT NOT NULL,
                    `category` TEXT NOT NULL,
                    `tags` TEXT NOT NULL,
                    `description` TEXT NOT NULL,
                    `extractedInfo` TEXT NOT NULL,
                    `notes` TEXT NOT NULL,
                    `sourceApp` TEXT NOT NULL,
                    `contentType` TEXT NOT NULL$kwCol,
                    content=`screenshots`
                )
                """.trimIndent()
            )
            db.execSQL("INSERT INTO screenshots_fts(screenshots_fts) VALUES('rebuild')")
        }
    }
}
