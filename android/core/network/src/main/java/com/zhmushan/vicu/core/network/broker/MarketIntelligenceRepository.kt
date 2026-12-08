package com.zhmushan.vicu.core.network.broker

import com.zhmushan.vicu.core.model.CloudMarketPulse
import com.zhmushan.vicu.core.model.CloudThemeBrief
import com.zhmushan.vicu.core.model.StockInsightFetch
import com.zhmushan.vicu.core.model.StockInsightRefreshPolicy
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * In-memory TTL & LRU repository for AI Market Pulse, Theme Briefs, and Stock Insights
 * aligned with upstream `Services/Intelligence/MarketIntelligenceService.swift`.
 */
class MarketIntelligenceRepository(
    private val marketsGateway: MarketsGateway,
    private val nowEpochMs: () -> Long = System::currentTimeMillis,
) {
    private val pulseMutex = Mutex()
    private val stateLock = Any()

    private var cachedPulse: CloudMarketPulse? = null
    private var pulseFetchedAtMs: Long? = null

    private val themeBriefsBySlug = HashMap<String, CloudThemeBrief>()

    private data class CachedStockInsight(
        val fetch: StockInsightFetch,
        val fetchedAtMs: Long,
    )

    private val stockInsightsLru = object : LinkedHashMap<String, CachedStockInsight>(
        StockInsightRefreshPolicy.CACHE_LIMIT + 1,
        0.75f,
        true,
    ) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedStockInsight>?): Boolean =
            size > StockInsightRefreshPolicy.CACHE_LIMIT
    }

    suspend fun fetchMarketPulse(forceRefresh: Boolean = false): CloudMarketPulse {
        val now = nowEpochMs()
        if (!forceRefresh) {
            synchronized(stateLock) {
                val existing = cachedPulse
                val fetchedAt = pulseFetchedAtMs
                if (existing != null && fetchedAt != null && now - fetchedAt < PULSE_TTL_MS) {
                    return existing
                }
            }
        }
        return pulseMutex.withLock {
            val innerNow = nowEpochMs()
            if (!forceRefresh) {
                synchronized(stateLock) {
                    val existing = cachedPulse
                    val fetchedAt = pulseFetchedAtMs
                    if (existing != null && fetchedAt != null && innerNow - fetchedAt < PULSE_TTL_MS) {
                        return@withLock existing
                    }
                }
            }
            val fresh = marketsGateway.fetchMarketPulse()
            synchronized(stateLock) {
                cachedPulse = fresh
                pulseFetchedAtMs = nowEpochMs()
            }
            fresh
        }
    }

    fun cachedMarketPulse(): CloudMarketPulse? = synchronized(stateLock) { cachedPulse }

    suspend fun fetchThemeBrief(slug: String, forceRefresh: Boolean = false): CloudThemeBrief? {
        val normalized = slug.trim().lowercase()
        if (normalized.isEmpty()) return null
        if (!forceRefresh) {
            synchronized(stateLock) {
                themeBriefsBySlug[normalized]?.let { return it }
            }
        }
        val fetched = marketsGateway.fetchThemeBrief(normalized) ?: return null
        synchronized(stateLock) {
            themeBriefsBySlug[normalized] = fetched
        }
        return fetched
    }

    fun cachedThemeBrief(slug: String): CloudThemeBrief? {
        val normalized = slug.trim().lowercase()
        if (normalized.isEmpty()) return null
        return synchronized(stateLock) { themeBriefsBySlug[normalized] }
    }

    suspend fun fetchStockInsight(symbol: String, forceRefresh: Boolean = false): StockInsightFetch {
        val normalized = symbol.trim().uppercase()
        if (normalized.isEmpty()) return StockInsightFetch.Unavailable

        val now = nowEpochMs()
        if (!forceRefresh) {
            synchronized(stateLock) {
                val entry = stockInsightsLru[normalized]
                if (entry != null && now - entry.fetchedAtMs < StockInsightRefreshPolicy.FRESH_TTL_MS) {
                    return entry.fetch
                }
            }
        }

        val fetched = marketsGateway.fetchStockInsight(normalized)
        synchronized(stateLock) {
            stockInsightsLru[normalized] = CachedStockInsight(fetch = fetched, fetchedAtMs = nowEpochMs())
        }
        return fetched
    }

    fun cachedStockInsight(symbol: String): StockInsightFetch? {
        val normalized = symbol.trim().uppercase()
        if (normalized.isEmpty()) return null
        return synchronized(stateLock) { stockInsightsLru[normalized]?.fetch }
    }

    /**
     * Polls pending/refreshing Stock Insights every [StockInsightRefreshPolicy.POLL_INTERVAL_MS] (4s)
     * up to [StockInsightRefreshPolicy.POLL_LIMIT] (12) attempts.
     */
    suspend fun pollStockInsight(
        symbol: String,
        forceInitialRefresh: Boolean = false,
        delayFn: suspend (Long) -> Unit = { ms -> delay(ms) },
        onUpdate: suspend (StockInsightFetch) -> Unit = {},
    ): StockInsightFetch {
        var current = fetchStockInsight(symbol = symbol, forceRefresh = forceInitialRefresh)
        onUpdate(current)
        var attempts = 0
        while (StockInsightRefreshPolicy.shouldPoll(current, attempts)) {
            delayFn(StockInsightRefreshPolicy.POLL_INTERVAL_MS)
            attempts++
            current = fetchStockInsight(symbol = symbol, forceRefresh = true)
            onUpdate(current)
        }
        return current
    }

    fun clearAll() {
        synchronized(stateLock) {
            cachedPulse = null
            pulseFetchedAtMs = null
            themeBriefsBySlug.clear()
            stockInsightsLru.clear()
        }
    }

    companion object {
        const val PULSE_TTL_MS: Long = 120_000L
    }
}
