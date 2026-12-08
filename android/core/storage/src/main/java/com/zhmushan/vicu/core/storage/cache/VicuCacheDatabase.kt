package com.zhmushan.vicu.core.storage.cache

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        AccountSnapshotEntity::class,
        PositionSnapshotEntity::class,
        PageCacheEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class VicuCacheDatabase : RoomDatabase() {
    abstract fun portfolioCacheDao(): PortfolioCacheDao

    companion object {
        fun create(context: Context): VicuCacheDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                VicuCacheDatabase::class.java,
                "vicu_cache.db",
            )
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
    }
}
