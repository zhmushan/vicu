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
