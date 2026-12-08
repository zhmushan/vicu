package com.zhmushan.vicu.core.storage.cache

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "account_snapshots")
data class AccountSnapshotEntity(
    @PrimaryKey val cacheScopeId: String,
    val environment: String,
    val accountJson: String,
    val updatedAtEpochMs: Long,
)

@Entity(
    tableName = "position_snapshots",
    indices = [Index(value = ["cacheScopeId"])],
)
data class PositionSnapshotEntity(
    @PrimaryKey val compositeId: String,
    val cacheScopeId: String,
    val symbol: String,
    val positionJson: String,
    val updatedAtEpochMs: Long,
)

@Entity(
    tableName = "page_cache",
    indices = [Index(value = ["cacheScopeId"])],
)
data class PageCacheEntity(
    @PrimaryKey val cacheKey: String,
    val cacheScopeId: String,
    val payloadJson: String,
    val updatedAtEpochMs: Long,
    val ttlSeconds: Long,
)

@Entity(tableName = "market_snapshots")
data class MarketSnapshotEntity(
    @PrimaryKey val cacheScopeId: String,
    val overviewJson: String? = null,
    val temperatureJson: String? = null,
    val pulseJson: String? = null,
    val updatedAtEpochMs: Long,
)

@Entity(tableName = "theme_catalog_cache")
data class ThemeCatalogCacheEntity(
    @PrimaryKey val cacheScopeId: String,
    val themesJson: String,
    val quotesVersion: Long,
    val updatedAtEpochMs: Long,
)

@Entity(
    tableName = "theme_detail_cache",
    indices = [Index(value = ["cacheScopeId"])],
)
data class ThemeDetailCacheEntity(
    @PrimaryKey val compositeId: String,
    val cacheScopeId: String,
    val slug: String,
    val detailJson: String,
    val quotesVersion: Long,
    val updatedAtEpochMs: Long,
)

@Entity(
    tableName = "watchlist_cache",
    indices = [Index(value = ["cacheScopeId"])],
)
data class WatchlistCacheEntity(
    @PrimaryKey val compositeId: String,
    val cacheScopeId: String,
    val watchlistId: String,
    val displayOrder: Int,
    val name: String,
    val watchlistJson: String,
    val isLocalFallback: Boolean,
    val updatedAtEpochMs: Long,
)
