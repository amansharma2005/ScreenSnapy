package com.screenshotorganiser.data

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        ScreenshotEntity::class,
        ScreenshotFtsEntity::class,
        CollectionEntity::class,
        CollectionItemCrossRef::class,
        SearchHistoryEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun screenshotDao(): ScreenshotDao
    abstract fun collectionDao(): CollectionDao
    abstract fun searchHistoryDao(): SearchHistoryDao
}
