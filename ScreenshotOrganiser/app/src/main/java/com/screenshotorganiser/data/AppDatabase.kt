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
    version = 3,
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

                // Rebuild FTS4 virtual table to include sourceApp and contentType while preserving all rows
                db.execSQL("DROP TABLE IF EXISTS screenshots_fts")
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
                        `contentType` TEXT NOT NULL,
                        content=`screenshots`
                    )
                    """.trimIndent()
                )
                db.execSQL("INSERT INTO screenshots_fts(screenshots_fts) VALUES('rebuild')")
            }
        }
    }
}
