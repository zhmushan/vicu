package com.zhmushan.vicu.core.storage.cache

import android.content.Context
import com.zhmushan.vicu.core.model.CloudMarketPulse
import com.zhmushan.vicu.core.model.CloudMarketTemperature
import com.zhmushan.vicu.core.model.InvestmentTheme
import com.zhmushan.vicu.core.model.InvestmentThemeDetail
import com.zhmushan.vicu.core.model.MarketOverview
import com.zhmushan.vicu.core.storage.DefaultStorageJson
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.concurrent.ConcurrentHashMap

/**
 * Bundled Room WAL cache stores sharing one single [VicuCacheDatabase] instance,
 * shielding `:app` from needing RoomDatabase on its direct classpath.
 */
class VicuCacheStores private constructor(
    val portfolio: PortfolioCacheStore,
    val market: MarketCacheStore,
    val watchlists: WatchlistCacheStore,
    val options: OptionDataCacheStore,
) {
    companion object {
        fun create(context: Context): VicuCacheStores {
            val db = VicuCacheDatabase.create(context)
            val portfolioStore = RoomPortfolioCacheStore(db.portfolioCacheDao())
            return VicuCacheStores(
                portfolio = portfolioStore,
                market = RoomMarketCacheStore(db.marketAndWatchlistDao()),
                watchlists = RoomWatchlistCacheStore(db.marketAndWatchlistDao()),
                options = HybridOptionDataCache(portfolioStore),
            )
        }
    }
}

data class CachedMarketSnapshot(
    val overview: MarketOverview? = null,
    val temperature: CloudMarketTemperature? = null,
    val pulse: CloudMarketPulse? = null,
    val updatedAtEpochMs: Long = 0L,
)

data class CachedThemeCatalog(
    val themes: List<InvestmentTheme>,
    val quotesVersion: Long,
    val updatedAtEpochMs: Long,
)

data class CachedThemeDetail(
    val detail: InvestmentThemeDetail,
    val quotesVersion: Long,
    val updatedAtEpochMs: Long,
)

interface MarketCacheStore {
    suspend fun loadMarketSnapshot(scopeId: String): CachedMarketSnapshot?
    suspend fun saveMarketSnapshot(
        scopeId: String,
        overview: MarketOverview? = null,
        temperature: CloudMarketTemperature? = null,
        pulse: CloudMarketPulse? = null,
        updatedAtEpochMs: Long = System.currentTimeMillis(),
    )

    suspend fun loadThemeCatalog(scopeId: String): CachedThemeCatalog?
    suspend fun saveThemeCatalog(
        scopeId: String,
        themes: List<InvestmentTheme>,
        quotesVersion: Long,
        updatedAtEpochMs: Long = System.currentTimeMillis(),
    )

    suspend fun loadThemeDetail(scopeId: String, slug: String): CachedThemeDetail?
    suspend fun saveThemeDetail(
        scopeId: String,
        slug: String,
        detail: InvestmentThemeDetail,
        quotesVersion: Long,
        updatedAtEpochMs: Long = System.currentTimeMillis(),
    )

    suspend fun clearScope(scopeId: String)
    suspend fun clearAll()
}

class RoomMarketCacheStore(
    private val dao: MarketAndWatchlistDao,
    private val json: Json = DefaultStorageJson,
) : MarketCacheStore {
    override suspend fun loadMarketSnapshot(scopeId: String): CachedMarketSnapshot? {
        val row = dao.getMarketSnapshot(scopeId) ?: return null
        return CachedMarketSnapshot(
            overview = row.overviewJson?.let { runCatching { json.decodeFromString<MarketOverview>(it) }.getOrNull() },
            temperature = row.temperatureJson?.let { runCatching { json.decodeFromString<CloudMarketTemperature>(it) }.getOrNull() },
            pulse = row.pulseJson?.let { runCatching { json.decodeFromString<CloudMarketPulse>(it) }.getOrNull() },
            updatedAtEpochMs = row.updatedAtEpochMs,
        )
    }

    override suspend fun saveMarketSnapshot(
        scopeId: String,
        overview: MarketOverview?,
        temperature: CloudMarketTemperature?,
        pulse: CloudMarketPulse?,
        updatedAtEpochMs: Long,
    ) {
        val existing = dao.getMarketSnapshot(scopeId)
        val entity = MarketSnapshotEntity(
            cacheScopeId = scopeId,
            overviewJson = overview?.let { json.encodeToString(it) } ?: existing?.overviewJson,
            temperatureJson = temperature?.let { json.encodeToString(it) } ?: existing?.temperatureJson,
            pulseJson = pulse?.let { json.encodeToString(it) } ?: existing?.pulseJson,
            updatedAtEpochMs = updatedAtEpochMs,
        )
        dao.upsertMarketSnapshot(entity)
    }

    override suspend fun loadThemeCatalog(scopeId: String): CachedThemeCatalog? {
        val row = dao.getThemeCatalog(scopeId) ?: return null
        val themes = runCatching { json.decodeFromString<List<InvestmentTheme>>(row.themesJson) }.getOrNull()
            ?: return null
        return CachedThemeCatalog(
            themes = themes,
            quotesVersion = row.quotesVersion,
            updatedAtEpochMs = row.updatedAtEpochMs,
        )
    }

    override suspend fun saveThemeCatalog(
        scopeId: String,
        themes: List<InvestmentTheme>,
        quotesVersion: Long,
        updatedAtEpochMs: Long,
    ) {
        dao.upsertThemeCatalog(
            ThemeCatalogCacheEntity(
                cacheScopeId = scopeId,
                themesJson = json.encodeToString(themes),
                quotesVersion = quotesVersion,
                updatedAtEpochMs = updatedAtEpochMs,
            ),
        )
    }

    override suspend fun loadThemeDetail(scopeId: String, slug: String): CachedThemeDetail? {
        val row = dao.getThemeDetail(scopeId, slug) ?: return null
        val detail = runCatching { json.decodeFromString<InvestmentThemeDetail>(row.detailJson) }.getOrNull()
            ?: return null
        return CachedThemeDetail(
            detail = detail,
            quotesVersion = row.quotesVersion,
            updatedAtEpochMs = row.updatedAtEpochMs,
        )
    }

    override suspend fun saveThemeDetail(
        scopeId: String,
        slug: String,
        detail: InvestmentThemeDetail,
        quotesVersion: Long,
        updatedAtEpochMs: Long,
    ) {
        dao.upsertThemeDetail(
            ThemeDetailCacheEntity(
                compositeId = "$scopeId::$slug",
                cacheScopeId = scopeId,
                slug = slug,
                detailJson = json.encodeToString(detail),
                quotesVersion = quotesVersion,
                updatedAtEpochMs = updatedAtEpochMs,
            ),
        )
    }

    override suspend fun clearScope(scopeId: String) {
        dao.deleteMarketSnapshot(scopeId)
        dao.deleteThemeCatalog(scopeId)
        dao.deleteThemeDetailsForScope(scopeId)
    }

    override suspend fun clearAll() {
        dao.clearAllMarketSnapshots()
        dao.clearAllThemeCatalogs()
        dao.clearAllThemeDetails()
    }
}

class InMemoryMarketCacheStore : MarketCacheStore {
    private val snapshots = ConcurrentHashMap<String, CachedMarketSnapshot>()
    private val catalogs = ConcurrentHashMap<String, CachedThemeCatalog>()
    private val details = ConcurrentHashMap<String, CachedThemeDetail>()

    override suspend fun loadMarketSnapshot(scopeId: String): CachedMarketSnapshot? = snapshots[scopeId]

    override suspend fun saveMarketSnapshot(
        scopeId: String,
        overview: MarketOverview?,
        temperature: CloudMarketTemperature?,
        pulse: CloudMarketPulse?,
        updatedAtEpochMs: Long,
    ) {
        val prev = snapshots[scopeId]
        snapshots[scopeId] = CachedMarketSnapshot(
            overview = overview ?: prev?.overview,
            temperature = temperature ?: prev?.temperature,
            pulse = pulse ?: prev?.pulse,
            updatedAtEpochMs = updatedAtEpochMs,
        )
    }

    override suspend fun loadThemeCatalog(scopeId: String): CachedThemeCatalog? = catalogs[scopeId]

    override suspend fun saveThemeCatalog(
        scopeId: String,
        themes: List<InvestmentTheme>,
        quotesVersion: Long,
        updatedAtEpochMs: Long,
    ) {
        catalogs[scopeId] = CachedThemeCatalog(
            themes = themes,
            quotesVersion = quotesVersion,
            updatedAtEpochMs = updatedAtEpochMs,
        )
    }

    override suspend fun loadThemeDetail(scopeId: String, slug: String): CachedThemeDetail? =
        details["$scopeId::$slug"]

    override suspend fun saveThemeDetail(
        scopeId: String,
        slug: String,
        detail: InvestmentThemeDetail,
        quotesVersion: Long,
        updatedAtEpochMs: Long,
    ) {
        details["$scopeId::$slug"] = CachedThemeDetail(
            detail = detail,
            quotesVersion = quotesVersion,
            updatedAtEpochMs = updatedAtEpochMs,
        )
    }

    override suspend fun clearScope(scopeId: String) {
        snapshots.remove(scopeId)
        catalogs.remove(scopeId)
        details.keys.removeIf { it.startsWith("$scopeId::") }
    }

    override suspend fun clearAll() {
        snapshots.clear()
        catalogs.clear()
        details.clear()
    }
}
