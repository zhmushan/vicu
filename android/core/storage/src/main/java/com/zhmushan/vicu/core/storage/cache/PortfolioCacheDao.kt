package com.zhmushan.vicu.core.storage.cache

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction

@Dao
interface PortfolioCacheDao {
    @Query("SELECT * FROM account_snapshots WHERE cacheScopeId = :scopeId LIMIT 1")
    suspend fun getAccount(scopeId: String): AccountSnapshotEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAccount(entity: AccountSnapshotEntity)

    @Query("DELETE FROM account_snapshots WHERE cacheScopeId = :scopeId")
    suspend fun deleteAccount(scopeId: String)

    @Query("SELECT * FROM position_snapshots WHERE cacheScopeId = :scopeId ORDER BY symbol ASC")
    suspend fun getPositions(scopeId: String): List<PositionSnapshotEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPositions(entities: List<PositionSnapshotEntity>)

    @Query("DELETE FROM position_snapshots WHERE cacheScopeId = :scopeId")
    suspend fun deletePositionsForScope(scopeId: String)

    @Transaction
    suspend fun replacePositions(scopeId: String, entities: List<PositionSnapshotEntity>) {
        deletePositionsForScope(scopeId)
        if (entities.isNotEmpty()) {
            insertPositions(entities)
        }
    }

    @Query("SELECT * FROM page_cache WHERE cacheKey = :cacheKey LIMIT 1")
    suspend fun getPageCache(cacheKey: String): PageCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPageCache(entity: PageCacheEntity)

    @Query("DELETE FROM page_cache WHERE cacheScopeId = :scopeId")
    suspend fun deletePageCacheForScope(scopeId: String)

    @Query("DELETE FROM account_snapshots")
    suspend fun clearAllAccounts()

    @Query("DELETE FROM position_snapshots")
    suspend fun clearAllPositions()

    @Query("DELETE FROM page_cache")
    suspend fun clearAllPages()

    @Transaction
    suspend fun clearAll() {
        clearAllAccounts()
        clearAllPositions()
        clearAllPages()
    }
}
