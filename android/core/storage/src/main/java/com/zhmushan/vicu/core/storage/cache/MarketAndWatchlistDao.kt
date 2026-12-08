package com.zhmushan.vicu.core.storage.cache

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface MarketAndWatchlistDao {
    @Query("SELECT * FROM market_snapshots WHERE cacheScopeId = :scopeId LIMIT 1")
    suspend fun getMarketSnapshot(scopeId: String): MarketSnapshotEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMarketSnapshot(entity: MarketSnapshotEntity)

    @Query("DELETE FROM market_snapshots WHERE cacheScopeId = :scopeId")
    suspend fun deleteMarketSnapshot(scopeId: String)

    @Query("SELECT * FROM theme_catalog_cache WHERE cacheScopeId = :scopeId LIMIT 1")
    suspend fun getThemeCatalog(scopeId: String): ThemeCatalogCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertThemeCatalog(entity: ThemeCatalogCacheEntity)

    @Query("DELETE FROM theme_catalog_cache WHERE cacheScopeId = :scopeId")
    suspend fun deleteThemeCatalog(scopeId: String)

    @Query("SELECT * FROM theme_detail_cache WHERE cacheScopeId = :scopeId AND slug = :slug LIMIT 1")
    suspend fun getThemeDetail(scopeId: String, slug: String): ThemeDetailCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertThemeDetail(entity: ThemeDetailCacheEntity)

    @Query("DELETE FROM theme_detail_cache WHERE cacheScopeId = :scopeId")
    suspend fun deleteThemeDetailsForScope(scopeId: String)

    @Query("SELECT * FROM watchlist_cache WHERE cacheScopeId = :scopeId ORDER BY displayOrder ASC")
    suspend fun getWatchlists(scopeId: String): List<WatchlistCacheEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWatchlists(items: List<WatchlistCacheEntity>)

    @Query("DELETE FROM watchlist_cache WHERE cacheScopeId = :scopeId AND isLocalFallback = :isLocalFallback")
    suspend fun deleteWatchlistsForScope(scopeId: String, isLocalFallback: Boolean)

    @Query("DELETE FROM watchlist_cache WHERE cacheScopeId = :scopeId")
    suspend fun deleteAllWatchlistsForScope(scopeId: String)

    @Query("DELETE FROM market_snapshots")
    suspend fun clearAllMarketSnapshots()

    @Query("DELETE FROM theme_catalog_cache")
    suspend fun clearAllThemeCatalogs()

    @Query("DELETE FROM theme_detail_cache")
    suspend fun clearAllThemeDetails()

    @Query("DELETE FROM watchlist_cache")
    suspend fun clearAllWatchlists()
}
