package com.Osei.browser.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        BookmarkEntity::class,
        HistoryEntity::class,
        DownloadEntity::class,
        SitePermissionEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class OseiDatabase : RoomDatabase() {
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun historyDao(): HistoryDao
    abstract fun downloadDao(): DownloadDao
    abstract fun sitePermissionDao(): SitePermissionDao

    companion object {
        @Volatile
        private var instance: OseiDatabase? = null

        fun getInstance(context: Context): OseiDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    OseiDatabase::class.java,
                    "osei_browser.db"
                ).build().also { instance = it }
            }
        }
    }
}
