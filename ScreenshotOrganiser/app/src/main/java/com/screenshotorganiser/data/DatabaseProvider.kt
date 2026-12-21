package com.screenshotorganiser.data

import android.content.Context
import androidx.room.Room

object DatabaseProvider {
    @Volatile private var INSTANCE: AppDatabase? = null

    fun get(context: Context): AppDatabase =
        INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "screenshot-organiser.db"
            )
                // shortcut: destructive migration during early development; add explicit Migration(2, 3) before Play Store release.
                .fallbackToDestructiveMigration()
                .build()
                .also { INSTANCE = it }
        }
}
