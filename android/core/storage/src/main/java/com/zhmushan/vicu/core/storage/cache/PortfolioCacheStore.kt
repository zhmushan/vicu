package com.zhmushan.vicu.core.storage.cache

import android.content.Context
import com.zhmushan.vicu.core.model.AlpacaAccount
import com.zhmushan.vicu.core.model.AlpacaPosition
import com.zhmushan.vicu.core.model.TradeEnvironment
import com.zhmushan.vicu.core.storage.DefaultStorageJson
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.concurrent.ConcurrentHashMap

data class CachedPortfolioSnapshot(
    val account: AlpacaAccount?,
    val positions: List<AlpacaPosition>,
    val updatedAtEpochMs: Long?,
)

interface PortfolioCacheStore {
    suspend fun loadPortfolio(scopeId: String): CachedPortfolioSnapshot?
    suspend fun saveAccount(scopeId: String, environment: TradeEnvironment, account: AlpacaAccount, updatedAtEpochMs: Long = System.currentTimeMillis())
    suspend fun savePositions(scopeId: String, positions: List<AlpacaPosition>, updatedAtEpochMs: Long = System.currentTimeMillis())
    suspend fun savePagePayload(scopeId: String, cacheKey: String, payloadJson: String, ttlSeconds: Long, updatedAtEpochMs: Long = System.currentTimeMillis())
    suspend fun loadPagePayload(cacheKey: String): PageCacheEntity?
    suspend fun clearScope(scopeId: String)
    suspend fun clearAll()
}

class RoomPortfolioCacheStore(
    private val dao: PortfolioCacheDao,
    private val json: Json = DefaultStorageJson,
) : PortfolioCacheStore {

    override suspend fun loadPortfolio(scopeId: String): CachedPortfolioSnapshot? {
        val accountEntity = dao.getAccount(scopeId)
        val positionEntities = dao.getPositions(scopeId)
        if (accountEntity == null && positionEntities.isEmpty()) return null

        val account = accountEntity?.let { entity ->
            runCatching { json.decodeFromString<AlpacaAccount>(entity.accountJson) }.getOrNull()
        }
        val positions = positionEntities.mapNotNull { entity ->
            runCatching { json.decodeFromString<AlpacaPosition>(entity.positionJson) }.getOrNull()
        }
        val latestTimestamp = listOfNotNull(
            accountEntity?.updatedAtEpochMs,
            positionEntities.maxOfOrNull { it.updatedAtEpochMs },
        ).maxOrNull()

        return if (account == null && positions.isEmpty()) {
            null
        } else {
            CachedPortfolioSnapshot(
                account = account,
                positions = positions,
                updatedAtEpochMs = latestTimestamp,
            )
        }
    }

    override suspend fun saveAccount(
        scopeId: String,
        environment: TradeEnvironment,
        account: AlpacaAccount,
        updatedAtEpochMs: Long,
    ) {
        dao.upsertAccount(
            AccountSnapshotEntity(
                cacheScopeId = scopeId,
                environment = environment.rawValue,
                accountJson = json.encodeToString(account),
                updatedAtEpochMs = updatedAtEpochMs,
            ),
        )
    }

    override suspend fun savePositions(
        scopeId: String,
        positions: List<AlpacaPosition>,
        updatedAtEpochMs: Long,
    ) {
        val entities = positions.map { position ->
            PositionSnapshotEntity(
                compositeId = "$scopeId:${position.stableId}",
                cacheScopeId = scopeId,
                symbol = position.symbol.uppercase(),
                positionJson = json.encodeToString(position),
                updatedAtEpochMs = updatedAtEpochMs,
            )
        }
        dao.replacePositions(scopeId, entities)
    }

    override suspend fun savePagePayload(
        scopeId: String,
        cacheKey: String,
        payloadJson: String,
        ttlSeconds: Long,
        updatedAtEpochMs: Long,
    ) {
        dao.upsertPageCache(
            PageCacheEntity(
                cacheKey = cacheKey,
                cacheScopeId = scopeId,
                payloadJson = payloadJson,
                updatedAtEpochMs = updatedAtEpochMs,
                ttlSeconds = ttlSeconds,
            ),
        )
    }

    override suspend fun loadPagePayload(cacheKey: String): PageCacheEntity? = dao.getPageCache(cacheKey)

    override suspend fun clearScope(scopeId: String) {
        dao.deleteAccount(scopeId)
        dao.deletePositionsForScope(scopeId)
        dao.deletePageCacheForScope(scopeId)
    }

    override suspend fun clearAll() {
        dao.clearAll()
    }

    companion object {
        fun create(context: Context): PortfolioCacheStore {
            val db = VicuCacheDatabase.create(context)
            return RoomPortfolioCacheStore(db.portfolioCacheDao())
        }
    }
}

class InMemoryPortfolioCacheStore : PortfolioCacheStore {
    private val accounts = ConcurrentHashMap<String, Pair<AlpacaAccount, Long>>()
    private val positions = ConcurrentHashMap<String, Pair<List<AlpacaPosition>, Long>>()
    private val pages = ConcurrentHashMap<String, PageCacheEntity>()

    override suspend fun loadPortfolio(scopeId: String): CachedPortfolioSnapshot? {
        val acc = accounts[scopeId]
        val pos = positions[scopeId]
        if (acc == null && pos == null) return null
        val updatedAt = listOfNotNull(acc?.second, pos?.second).maxOrNull()
        return CachedPortfolioSnapshot(
            account = acc?.first,
            positions = pos?.first.orEmpty(),
            updatedAtEpochMs = updatedAt,
        )
    }

    override suspend fun saveAccount(
        scopeId: String,
        environment: TradeEnvironment,
        account: AlpacaAccount,
        updatedAtEpochMs: Long,
    ) {
        accounts[scopeId] = account to updatedAtEpochMs
    }

    override suspend fun savePositions(
        scopeId: String,
        positions: List<AlpacaPosition>,
        updatedAtEpochMs: Long,
    ) {
        this.positions[scopeId] = positions to updatedAtEpochMs
    }

    override suspend fun savePagePayload(
        scopeId: String,
        cacheKey: String,
        payloadJson: String,
        ttlSeconds: Long,
        updatedAtEpochMs: Long,
    ) {
        pages[cacheKey] = PageCacheEntity(
            cacheKey = cacheKey,
            cacheScopeId = scopeId,
            payloadJson = payloadJson,
            updatedAtEpochMs = updatedAtEpochMs,
            ttlSeconds = ttlSeconds,
        )
    }

    override suspend fun loadPagePayload(cacheKey: String): PageCacheEntity? = pages[cacheKey]

    override suspend fun clearScope(scopeId: String) {
        accounts.remove(scopeId)
        positions.remove(scopeId)
        pages.entries.removeIf { it.value.cacheScopeId == scopeId }
    }

    override suspend fun clearAll() {
        accounts.clear()
        positions.clear()
        pages.clear()
    }
}
