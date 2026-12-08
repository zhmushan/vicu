package com.zhmushan.vicu.core.storage.cache

import com.zhmushan.vicu.core.model.AlpacaOptionBarsPage
import com.zhmushan.vicu.core.model.AlpacaOptionChainPage
import com.zhmushan.vicu.core.model.AlpacaOptionContractType
import com.zhmushan.vicu.core.model.AlpacaOptionSnapshot
import com.zhmushan.vicu.core.model.AlpacaOptionTrade
import com.zhmushan.vicu.core.model.AlpacaOptionTradesPage
import com.zhmushan.vicu.core.model.AssetChartRange
import com.zhmushan.vicu.core.storage.DefaultStorageJson
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.concurrent.ConcurrentHashMap

object OptionDataCacheTtl {
    const val CHAIN_PAGE_SECONDS: Long = 20L
    const val EXPIRATIONS_SECONDS: Long = 300L
    const val SNAPSHOT_SECONDS: Long = 15L
    const val LATEST_TRADE_SECONDS: Long = 15L
    const val BARS_PAGE_SECONDS: Long = 45L
    const val TRADES_PAGE_SECONDS: Long = 30L
}

sealed interface OptionCacheLookup<out T> {
    data object Miss : OptionCacheLookup<Nothing>
    data class Hit<T>(val value: T) : OptionCacheLookup<T>
}

data class OptionChainPageCacheKey(
    val scopeId: String,
    val symbol: String,
    val type: AlpacaOptionContractType? = null,
    val expirationDate: String? = null,
    val limit: Int = 250,
    val pageToken: String? = null,
) {
    fun storageKey(): String =
        "opt:chain:$scopeId:${symbol.trim().uppercase()}:${type?.rawValue ?: "all"}:${expirationDate.orEmpty()}:$limit:${pageToken.orEmpty()}"
}

data class OptionExpirationCacheKey(
    val scopeId: String,
    val symbol: String,
    val startDate: String,
    val endDate: String,
) {
    fun storageKey(): String =
        "opt:exp:$scopeId:${symbol.trim().uppercase()}:$startDate:$endDate"
}

data class OptionSnapshotCacheKey(
    val scopeId: String,
    val symbol: String,
) {
    fun storageKey(): String = "opt:snap:$scopeId:${symbol.trim().uppercase()}"
}

data class OptionLatestTradeCacheKey(
    val scopeId: String,
    val symbol: String,
) {
    fun storageKey(): String = "opt:ltrade:$scopeId:${symbol.trim().uppercase()}"
}

data class OptionBarsPageCacheKey(
    val scopeId: String,
    val symbol: String,
    val range: AssetChartRange,
    val limit: Int = 10_000,
    val pageToken: String? = null,
) {
    fun storageKey(): String =
        "opt:bars:$scopeId:${symbol.trim().uppercase()}:${range.title}:$limit:${pageToken.orEmpty()}"
}

data class OptionTradesPageCacheKey(
    val scopeId: String,
    val symbol: String,
    val range: AssetChartRange,
    val limit: Int = 100,
    val pageToken: String? = null,
) {
    fun storageKey(): String =
        "opt:trades:$scopeId:${symbol.trim().uppercase()}:${range.title}:$limit:${pageToken.orEmpty()}"
}

interface OptionDataCacheStore {
    suspend fun getChainPage(key: OptionChainPageCacheKey): AlpacaOptionChainPage?
    suspend fun putChainPage(key: OptionChainPageCacheKey, page: AlpacaOptionChainPage)

    suspend fun getExpirations(key: OptionExpirationCacheKey): List<String>?
    suspend fun putExpirations(key: OptionExpirationCacheKey, expirations: List<String>)

    suspend fun getSnapshot(key: OptionSnapshotCacheKey): OptionCacheLookup<AlpacaOptionSnapshot?>
    suspend fun putSnapshot(key: OptionSnapshotCacheKey, snapshot: AlpacaOptionSnapshot?)

    suspend fun getLatestTrade(key: OptionLatestTradeCacheKey): OptionCacheLookup<AlpacaOptionTrade?>
    suspend fun putLatestTrade(key: OptionLatestTradeCacheKey, trade: AlpacaOptionTrade?)

    suspend fun getBarsPage(key: OptionBarsPageCacheKey): AlpacaOptionBarsPage?
    suspend fun putBarsPage(key: OptionBarsPageCacheKey, page: AlpacaOptionBarsPage)

    suspend fun getTradesPage(key: OptionTradesPageCacheKey): AlpacaOptionTradesPage?
    suspend fun putTradesPage(key: OptionTradesPageCacheKey, page: AlpacaOptionTradesPage)

    suspend fun clearScope(scopeId: String)
    suspend fun clearAll()
}

/**
 * Dual-layer (in-memory hot map + Room `page_cache` WAL persistence) TTL cache
 * mirroring upstream `Models/Caching/OptionDataCache.swift`.
 */
class HybridOptionDataCache(
    private val pageCacheStore: PortfolioCacheStore,
    private val json: Json = DefaultStorageJson,
    private val nowEpochMs: () -> Long = System::currentTimeMillis,
) : OptionDataCacheStore {

    private data class MemoryEntry(
        val scopeId: String,
        val payloadJson: String,
        val cachedAtEpochMs: Long,
        val ttlSeconds: Long,
    )

    @Serializable
    private data class NullableSnapshotBox(val snapshot: AlpacaOptionSnapshot? = null)

    @Serializable
    private data class NullableTradeBox(val trade: AlpacaOptionTrade? = null)

    private val memory = ConcurrentHashMap<String, MemoryEntry>()

    private fun isFresh(cachedAtEpochMs: Long, ttlSeconds: Long): Boolean {
        val elapsedMs = nowEpochMs() - cachedAtEpochMs
        return elapsedMs in 0L until (ttlSeconds * 1000L)
    }

    private suspend inline fun <reified T> readTyped(storageKey: String, ttlSeconds: Long): T? {
        val mem = memory[storageKey]
        if (mem != null) {
            if (isFresh(mem.cachedAtEpochMs, mem.ttlSeconds)) {
                return runCatching { json.decodeFromString<T>(mem.payloadJson) }.getOrNull()
            }
            memory.remove(storageKey)
        }
        val disk = pageCacheStore.loadPagePayload(storageKey) ?: return null
        if (!isFresh(disk.updatedAtEpochMs, minOf(disk.ttlSeconds, ttlSeconds))) {
            return null
        }
        memory[storageKey] = MemoryEntry(
            scopeId = disk.cacheScopeId,
            payloadJson = disk.payloadJson,
            cachedAtEpochMs = disk.updatedAtEpochMs,
            ttlSeconds = ttlSeconds,
        )
        return runCatching { json.decodeFromString<T>(disk.payloadJson) }.getOrNull()
    }

    private suspend inline fun <reified T> writeTyped(
        scopeId: String,
        storageKey: String,
        ttlSeconds: Long,
        value: T,
    ) {
        val encoded = json.encodeToString(value)
        val now = nowEpochMs()
        memory[storageKey] = MemoryEntry(
            scopeId = scopeId,
            payloadJson = encoded,
            cachedAtEpochMs = now,
            ttlSeconds = ttlSeconds,
        )
        runCatching {
            pageCacheStore.savePagePayload(
                scopeId = scopeId,
                cacheKey = storageKey,
                payloadJson = encoded,
                ttlSeconds = ttlSeconds,
                updatedAtEpochMs = now,
            )
        }
    }

    override suspend fun getChainPage(key: OptionChainPageCacheKey): AlpacaOptionChainPage? =
        readTyped(key.storageKey(), OptionDataCacheTtl.CHAIN_PAGE_SECONDS)

    override suspend fun putChainPage(key: OptionChainPageCacheKey, page: AlpacaOptionChainPage) {
        writeTyped(key.scopeId, key.storageKey(), OptionDataCacheTtl.CHAIN_PAGE_SECONDS, page)
    }

    override suspend fun getExpirations(key: OptionExpirationCacheKey): List<String>? =
        readTyped(key.storageKey(), OptionDataCacheTtl.EXPIRATIONS_SECONDS)

    override suspend fun putExpirations(key: OptionExpirationCacheKey, expirations: List<String>) {
        writeTyped(key.scopeId, key.storageKey(), OptionDataCacheTtl.EXPIRATIONS_SECONDS, expirations)
    }

    override suspend fun getSnapshot(key: OptionSnapshotCacheKey): OptionCacheLookup<AlpacaOptionSnapshot?> {
        val box = readTyped<NullableSnapshotBox>(key.storageKey(), OptionDataCacheTtl.SNAPSHOT_SECONDS)
            ?: return OptionCacheLookup.Miss
        return OptionCacheLookup.Hit(box.snapshot)
    }

    override suspend fun putSnapshot(key: OptionSnapshotCacheKey, snapshot: AlpacaOptionSnapshot?) {
        writeTyped(
            key.scopeId,
            key.storageKey(),
            OptionDataCacheTtl.SNAPSHOT_SECONDS,
            NullableSnapshotBox(snapshot),
        )
    }

    override suspend fun getLatestTrade(key: OptionLatestTradeCacheKey): OptionCacheLookup<AlpacaOptionTrade?> {
        val box = readTyped<NullableTradeBox>(key.storageKey(), OptionDataCacheTtl.LATEST_TRADE_SECONDS)
            ?: return OptionCacheLookup.Miss
        return OptionCacheLookup.Hit(box.trade)
    }

    override suspend fun putLatestTrade(key: OptionLatestTradeCacheKey, trade: AlpacaOptionTrade?) {
        writeTyped(
            key.scopeId,
            key.storageKey(),
            OptionDataCacheTtl.LATEST_TRADE_SECONDS,
            NullableTradeBox(trade),
        )
    }

    override suspend fun getBarsPage(key: OptionBarsPageCacheKey): AlpacaOptionBarsPage? =
        readTyped(key.storageKey(), OptionDataCacheTtl.BARS_PAGE_SECONDS)

    override suspend fun putBarsPage(key: OptionBarsPageCacheKey, page: AlpacaOptionBarsPage) {
        writeTyped(key.scopeId, key.storageKey(), OptionDataCacheTtl.BARS_PAGE_SECONDS, page)
    }

    override suspend fun getTradesPage(key: OptionTradesPageCacheKey): AlpacaOptionTradesPage? =
        readTyped(key.storageKey(), OptionDataCacheTtl.TRADES_PAGE_SECONDS)

    override suspend fun putTradesPage(key: OptionTradesPageCacheKey, page: AlpacaOptionTradesPage) {
        writeTyped(key.scopeId, key.storageKey(), OptionDataCacheTtl.TRADES_PAGE_SECONDS, page)
    }

    override suspend fun clearScope(scopeId: String) {
        memory.entries.removeIf { it.value.scopeId == scopeId }
        pageCacheStore.clearScope(scopeId)
    }

    override suspend fun clearAll() {
        memory.clear()
        pageCacheStore.clearAll()
    }
}

class InMemoryOptionDataCache(
    nowEpochMs: () -> Long = System::currentTimeMillis,
) : OptionDataCacheStore by HybridOptionDataCache(
    pageCacheStore = InMemoryPortfolioCacheStore(),
    nowEpochMs = nowEpochMs,
)
