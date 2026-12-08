package com.zhmushan.vicu.core.storage.cache

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        AccountSnapshotEntity::class,
        PositionSnapshotEntity::class,
        PageCacheEntity::class,
        MarketSnapshotEntity::class,
        ThemeCatalogCacheEntity::class,
        ThemeDetailCacheEntity::class,
        WatchlistCacheEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class VicuCacheDatabase : RoomDatabase() {
    abstract fun portfolioCacheDao(): PortfolioCacheDao
    abstract fun marketAndWatchlistDao(): MarketAndWatchlistDao

    companion object {
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `market_snapshots` (
                        `cacheScopeId` TEXT NOT NULL,
                        `overviewJson` TEXT,
                        `temperatureJson` TEXT,
                        `pulseJson` TEXT,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`cacheScopeId`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `theme_catalog_cache` (
                        `cacheScopeId` TEXT NOT NULL,
                        `themesJson` TEXT NOT NULL,
                        `quotesVersion` INTEGER NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`cacheScopeId`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `theme_detail_cache` (
                        `compositeId` TEXT NOT NULL,
                        `cacheScopeId` TEXT NOT NULL,
                        `slug` TEXT NOT NULL,
                        `detailJson` TEXT NOT NULL,
                        `quotesVersion` INTEGER NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`compositeId`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_theme_detail_cache_cacheScopeId` ON `theme_detail_cache` (`cacheScopeId`)",
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `watchlist_cache` (
                        `compositeId` TEXT NOT NULL,
                        `cacheScopeId` TEXT NOT NULL,
                        `watchlistId` TEXT NOT NULL,
                        `displayOrder` INTEGER NOT NULL,
                        `name` TEXT NOT NULL,
                        `watchlistJson` TEXT NOT NULL,
                        `isLocalFallback` INTEGER NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`compositeId`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_watchlist_cache_cacheScopeId` ON `watchlist_cache` (`cacheScopeId`)",
                )
            }
        }

        fun create(context: Context): VicuCacheDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                VicuCacheDatabase::class.java,
                "vicu_cache.db",
            )
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .addMigrations(MIGRATION_1_2)
                .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
                .build()
    }
}
