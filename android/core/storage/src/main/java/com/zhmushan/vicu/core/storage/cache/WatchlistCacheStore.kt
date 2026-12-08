package com.zhmushan.vicu.core.storage.cache

import com.zhmushan.vicu.core.model.AlpacaWatchlist
import com.zhmushan.vicu.core.storage.DefaultStorageJson
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.concurrent.ConcurrentHashMap

data class CachedWatchlistsSnapshot(
    val watchlists: List<AlpacaWatchlist>,
    val isLocalFallback: Boolean,
    val updatedAtEpochMs: Long,
)

interface WatchlistCacheStore {
    suspend fun loadWatchlists(scopeId: String, isLocalFallback: Boolean = false): CachedWatchlistsSnapshot?
    suspend fun saveWatchlists(
        scopeId: String,
        watchlists: List<AlpacaWatchlist>,
        isLocalFallback: Boolean = false,
        updatedAtEpochMs: Long = System.currentTimeMillis(),
    )

    suspend fun clearScope(scopeId: String)
    suspend fun clearAll()
}

class RoomWatchlistCacheStore(
    private val dao: MarketAndWatchlistDao,
    private val json: Json = DefaultStorageJson,
) : WatchlistCacheStore {
    override suspend fun loadWatchlists(
        scopeId: String,
        isLocalFallback: Boolean,
    ): CachedWatchlistsSnapshot? {
        val rows = dao.getWatchlists(scopeId).filter { it.isLocalFallback == isLocalFallback }
        if (rows.isEmpty()) return null
        val watchlists = rows.mapNotNull { row ->
            runCatching { json.decodeFromString<AlpacaWatchlist>(row.watchlistJson) }.getOrNull()
        }
        if (watchlists.isEmpty()) return null
        val updatedAt = rows.maxOf { it.updatedAtEpochMs }
        return CachedWatchlistsSnapshot(
            watchlists = watchlists,
            isLocalFallback = isLocalFallback,
            updatedAtEpochMs = updatedAt,
        )
    }

    override suspend fun saveWatchlists(
        scopeId: String,
        watchlists: List<AlpacaWatchlist>,
        isLocalFallback: Boolean,
        updatedAtEpochMs: Long,
    ) {
        dao.deleteWatchlistsForScope(scopeId, isLocalFallback)
        if (watchlists.isEmpty()) return
        val entities = watchlists.mapIndexed { idx, watchlist ->
            WatchlistCacheEntity(
                compositeId = "$scopeId::${if (isLocalFallback) "fallback" else "remote"}::${watchlist.id}",
                cacheScopeId = scopeId,
                watchlistId = watchlist.id,
                displayOrder = idx,
                name = watchlist.name,
                watchlistJson = json.encodeToString(watchlist),
                isLocalFallback = isLocalFallback,
                updatedAtEpochMs = updatedAtEpochMs,
            )
        }
        dao.insertWatchlists(entities)
    }

    override suspend fun clearScope(scopeId: String) {
        dao.deleteAllWatchlistsForScope(scopeId)
    }

    override suspend fun clearAll() {
        dao.clearAllWatchlists()
    }
}

class InMemoryWatchlistCacheStore : WatchlistCacheStore {
    private val map = ConcurrentHashMap<String, CachedWatchlistsSnapshot>()

    private fun key(scopeId: String, isLocalFallback: Boolean): String =
        "$scopeId::${if (isLocalFallback) "fallback" else "remote"}"

    override suspend fun loadWatchlists(
        scopeId: String,
        isLocalFallback: Boolean,
    ): CachedWatchlistsSnapshot? = map[key(scopeId, isLocalFallback)]

    override suspend fun saveWatchlists(
        scopeId: String,
        watchlists: List<AlpacaWatchlist>,
        isLocalFallback: Boolean,
        updatedAtEpochMs: Long,
    ) {
        map[key(scopeId, isLocalFallback)] = CachedWatchlistsSnapshot(
            watchlists = watchlists,
            isLocalFallback = isLocalFallback,
            updatedAtEpochMs = updatedAtEpochMs,
        )
    }

    override suspend fun clearScope(scopeId: String) {
        map.remove(key(scopeId, false))
        map.remove(key(scopeId, true))
    }

    override suspend fun clearAll() {
        map.clear()
    }
}
