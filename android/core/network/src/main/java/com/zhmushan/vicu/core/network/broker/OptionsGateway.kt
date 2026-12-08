package com.zhmushan.vicu.core.network.broker

import com.zhmushan.vicu.core.model.ActiveAccountContext
import com.zhmushan.vicu.core.model.AlpacaOptionBarsPage
import com.zhmushan.vicu.core.model.AlpacaOptionChainPage
import com.zhmushan.vicu.core.model.AlpacaOptionContractType
import com.zhmushan.vicu.core.model.AlpacaOptionFeed
import com.zhmushan.vicu.core.model.AlpacaOptionSnapshot
import com.zhmushan.vicu.core.model.AlpacaOptionSnapshotsPage
import com.zhmushan.vicu.core.model.AlpacaOptionTrade
import com.zhmushan.vicu.core.model.AlpacaOptionTradesPage
import com.zhmushan.vicu.core.model.AlpacaSortDirection
import com.zhmushan.vicu.core.model.AssetChartRange
import com.zhmushan.vicu.core.model.BrokerExecutionRoute
import com.zhmushan.vicu.core.model.OptionExpiration
import com.zhmushan.vicu.core.model.OptionHistoricalWindow
import com.zhmushan.vicu.core.network.alpaca.AlpacaService
import com.zhmushan.vicu.core.network.vicuserver.VicuMarketService
import com.zhmushan.vicu.core.storage.cache.InMemoryOptionDataCache
import com.zhmushan.vicu.core.storage.cache.OptionBarsPageCacheKey
import com.zhmushan.vicu.core.storage.cache.OptionCacheLookup
import com.zhmushan.vicu.core.storage.cache.OptionChainPageCacheKey
import com.zhmushan.vicu.core.storage.cache.OptionDataCacheStore
import com.zhmushan.vicu.core.storage.cache.OptionExpirationCacheKey
import com.zhmushan.vicu.core.storage.cache.OptionLatestTradeCacheKey
import com.zhmushan.vicu.core.storage.cache.OptionSnapshotCacheKey
import com.zhmushan.vicu.core.storage.cache.OptionTradesPageCacheKey
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Clean options gateway supporting Direct Alpaca and `vicu-server` Managed execution routes
 * with dual-layer TTL caching via [OptionDataCacheStore].
 */
interface OptionsGateway {
    suspend fun fetchOptionExpirations(
        symbol: String,
        context: ActiveAccountContext,
        forceRefresh: Boolean = false,
    ): List<OptionExpiration>

    suspend fun fetchOptionChain(
        symbol: String,
        type: AlpacaOptionContractType? = null,
        expirationDate: String? = null,
        limit: Int = 250,
        pageToken: String? = null,
        feed: AlpacaOptionFeed = AlpacaOptionFeed.INDICATIVE,
        context: ActiveAccountContext,
        forceRefresh: Boolean = false,
    ): AlpacaOptionChainPage

    suspend fun fetchOptionSnapshots(
        symbols: List<String>,
        feed: AlpacaOptionFeed = AlpacaOptionFeed.INDICATIVE,
        context: ActiveAccountContext,
        forceRefresh: Boolean = false,
    ): Map<String, AlpacaOptionSnapshot>

    suspend fun fetchOptionSnapshot(
        symbol: String,
        feed: AlpacaOptionFeed = AlpacaOptionFeed.INDICATIVE,
        context: ActiveAccountContext,
        forceRefresh: Boolean = false,
    ): AlpacaOptionSnapshot?

    suspend fun fetchOptionBars(
        symbol: String,
        range: AssetChartRange,
        limit: Int = 10_000,
        pageToken: String? = null,
        sort: AlpacaSortDirection = AlpacaSortDirection.ASC,
        context: ActiveAccountContext,
        forceRefresh: Boolean = false,
    ): AlpacaOptionBarsPage

    suspend fun fetchOptionTrades(
        symbol: String,
        range: AssetChartRange,
        limit: Int = 100,
        pageToken: String? = null,
        sort: AlpacaSortDirection = AlpacaSortDirection.DESC,
        context: ActiveAccountContext,
        forceRefresh: Boolean = false,
    ): AlpacaOptionTradesPage

    suspend fun fetchLatestOptionTrades(
        symbols: List<String>,
        feed: AlpacaOptionFeed = AlpacaOptionFeed.INDICATIVE,
        context: ActiveAccountContext,
        forceRefresh: Boolean = false,
    ): Map<String, AlpacaOptionTrade>
}

class DefaultOptionsGateway(
    private val alpacaService: AlpacaService,
    private val marketService: VicuMarketService,
    private val optionCache: OptionDataCacheStore = InMemoryOptionDataCache(),
) : OptionsGateway {

    override suspend fun fetchOptionExpirations(
        symbol: String,
        context: ActiveAccountContext,
        forceRefresh: Boolean,
    ): List<OptionExpiration> {
        val normalized = symbol.trim().uppercase()
        if (normalized.isEmpty()) return emptyList()

        val today = LocalDate.now(NY_ZONE)
        val startDate = ISO_DATE.format(today)
        val endDate = ISO_DATE.format(today.plusDays(365))
        val cacheKey = OptionExpirationCacheKey(
            scopeId = context.cacheScopeId,
            symbol = normalized,
            startDate = startDate,
            endDate = endDate,
        )

        if (!forceRefresh) {
            val cached = optionCache.getExpirations(cacheKey)
            if (cached != null) {
                return cached.mapNotNull { OptionExpiration.parseIso(it) }.distinct().sorted()
            }
        }

        val resolved: List<OptionExpiration> = when (val route = context.route) {
            is BrokerExecutionRoute.VicuManaged -> {
                marketService.fetchOptionExpirations(normalized)
            }
            is BrokerExecutionRoute.Direct -> {
                if (context.usesVicuMarketData) {
                    val vicu = runCatching { marketService.fetchOptionExpirations(normalized) }.getOrNull()
                    if (!vicu.isNullOrEmpty()) vicu else fetchAlpacaExpirations(normalized, startDate, endDate, route)
                } else {
                    fetchAlpacaExpirations(normalized, startDate, endDate, route)
                }
            }
        }

        optionCache.putExpirations(cacheKey, resolved.map { it.id })
        return resolved
    }

    private suspend fun fetchAlpacaExpirations(
        symbol: String,
        startDate: String,
        endDate: String,
        route: BrokerExecutionRoute.Direct,
    ): List<OptionExpiration> {
        val collected = linkedSetOf<OptionExpiration>()
        var pageToken: String? = null
        var pages = 0
        while (pages < 4) {
            val page = alpacaService.fetchOptionContracts(
                underlyingSymbol = symbol,
                expirationDateGte = startDate,
                expirationDateLte = endDate,
                limit = 1_000,
                pageToken = pageToken,
                credentials = route.credentials,
            )
            page.contracts.forEach { contract ->
                OptionExpiration.parseIso(contract.expirationDate)?.let { collected.add(it) }
            }
            pages++
            val next = page.nextPageToken?.takeIf { it.isNotBlank() } ?: break
            pageToken = next
        }
        return collected.sorted()
    }

    override suspend fun fetchOptionChain(
        symbol: String,
        type: AlpacaOptionContractType?,
        expirationDate: String?,
        limit: Int,
        pageToken: String?,
        feed: AlpacaOptionFeed,
        context: ActiveAccountContext,
        forceRefresh: Boolean,
    ): AlpacaOptionChainPage {
        val normalized = symbol.trim().uppercase()
        if (normalized.isEmpty()) return AlpacaOptionChainPage()

        val cacheKey = OptionChainPageCacheKey(
            scopeId = context.cacheScopeId,
            symbol = normalized,
            type = type,
            expirationDate = expirationDate,
            limit = limit,
            pageToken = pageToken,
        )
        if (!forceRefresh) {
            optionCache.getChainPage(cacheKey)?.let { return it }
        }

        val page = when (val route = context.route) {
            is BrokerExecutionRoute.VicuManaged -> {
                marketService.fetchOptionChain(
                    symbol = normalized,
                    type = type,
                    expirationDate = expirationDate,
                    limit = limit,
                    pageToken = pageToken,
                )
            }
            is BrokerExecutionRoute.Direct -> {
                alpacaService.fetchOptionChain(
                    underlyingSymbol = normalized,
                    type = type,
                    expirationDate = expirationDate,
                    limit = limit,
                    pageToken = pageToken,
                    feed = feed,
                    credentials = route.credentials,
                )
            }
        }

        optionCache.putChainPage(cacheKey, page)
        return page
    }

    override suspend fun fetchOptionSnapshots(
        symbols: List<String>,
        feed: AlpacaOptionFeed,
        context: ActiveAccountContext,
        forceRefresh: Boolean,
    ): Map<String, AlpacaOptionSnapshot> {
        val cleaned = symbols.map { it.trim().uppercase() }.filter { it.isNotEmpty() }.distinct()
        if (cleaned.isEmpty()) return emptyMap()

        val result = linkedMapOf<String, AlpacaOptionSnapshot>()
        val missing = ArrayList<String>()
        if (!forceRefresh) {
            for (sym in cleaned) {
                when (val hit = optionCache.getSnapshot(OptionSnapshotCacheKey(context.cacheScopeId, sym))) {
                    is OptionCacheLookup.Hit -> hit.value?.let { result[sym] = it }
                    OptionCacheLookup.Miss -> missing.add(sym)
                }
            }
        } else {
            missing.addAll(cleaned)
        }

        if (missing.isEmpty()) return result

        val fetchedList: List<AlpacaOptionSnapshot> = when (val route = context.route) {
            is BrokerExecutionRoute.VicuManaged -> {
                coroutineScope {
                    missing.chunked(100).map { chunk ->
                        async { marketService.fetchOptionSnapshots(symbols = chunk, limit = chunk.size) }
                    }.awaitAll().flatMap { it.snapshots }
                }
            }
            is BrokerExecutionRoute.Direct -> {
                coroutineScope {
                    missing.chunked(100).map { chunk ->
                        async {
                            alpacaService.fetchOptionSnapshots(
                                symbols = chunk,
                                feed = feed,
                                limit = chunk.size,
                                credentials = route.credentials,
                            )
                        }
                    }.awaitAll().flatMap { it.snapshots }
                }
            }
        }

        val fetchedBySymbol = fetchedList.associateBy { it.contractSymbol.trim().uppercase() }
        for (sym in missing) {
            val snap = fetchedBySymbol[sym]
            optionCache.putSnapshot(OptionSnapshotCacheKey(context.cacheScopeId, sym), snap)
            if (snap != null) {
                result[sym] = snap
            }
        }
        return result
    }

    override suspend fun fetchOptionSnapshot(
        symbol: String,
        feed: AlpacaOptionFeed,
        context: ActiveAccountContext,
        forceRefresh: Boolean,
    ): AlpacaOptionSnapshot? {
        val normalized = symbol.trim().uppercase()
        if (normalized.isEmpty()) return null
        return fetchOptionSnapshots(
            symbols = listOf(normalized),
            feed = feed,
            context = context,
            forceRefresh = forceRefresh,
        )[normalized]
    }

    override suspend fun fetchOptionBars(
        symbol: String,
        range: AssetChartRange,
        limit: Int,
        pageToken: String?,
        sort: AlpacaSortDirection,
        context: ActiveAccountContext,
        forceRefresh: Boolean,
    ): AlpacaOptionBarsPage {
        val normalized = symbol.trim().uppercase()
        if (normalized.isEmpty()) return AlpacaOptionBarsPage()

        val cacheKey = OptionBarsPageCacheKey(
            scopeId = context.cacheScopeId,
            symbol = normalized,
            range = range,
            limit = limit,
            pageToken = pageToken,
        )
        if (!forceRefresh) {
            optionCache.getBarsPage(cacheKey)?.let { return it }
        }

        val directCreds = context.directCredentials ?: return AlpacaOptionBarsPage()
        val (startIso, endIso) = OptionHistoricalWindow.startAndEndIso(range)
        val page = alpacaService.fetchOptionBars(
            symbol = normalized,
            range = range,
            limit = limit,
            pageToken = pageToken,
            sort = sort,
            startIso = startIso,
            endIso = endIso,
            credentials = directCreds,
        )
        optionCache.putBarsPage(cacheKey, page)
        return page
    }

    override suspend fun fetchOptionTrades(
        symbol: String,
        range: AssetChartRange,
        limit: Int,
        pageToken: String?,
        sort: AlpacaSortDirection,
        context: ActiveAccountContext,
        forceRefresh: Boolean,
    ): AlpacaOptionTradesPage {
        val normalized = symbol.trim().uppercase()
        if (normalized.isEmpty()) return AlpacaOptionTradesPage()

        val cacheKey = OptionTradesPageCacheKey(
            scopeId = context.cacheScopeId,
            symbol = normalized,
            range = range,
            limit = limit,
            pageToken = pageToken,
        )
        if (!forceRefresh) {
            optionCache.getTradesPage(cacheKey)?.let { return it }
        }

        val directCreds = context.directCredentials ?: return AlpacaOptionTradesPage()
        val (startIso, endIso) = OptionHistoricalWindow.startAndEndIso(range)
        val page = alpacaService.fetchOptionTrades(
            symbol = normalized,
            range = range,
            limit = limit,
            pageToken = pageToken,
            sort = sort,
            startIso = startIso,
            endIso = endIso,
            credentials = directCreds,
        )
        optionCache.putTradesPage(cacheKey, page)
        return page
    }

    override suspend fun fetchLatestOptionTrades(
        symbols: List<String>,
        feed: AlpacaOptionFeed,
        context: ActiveAccountContext,
        forceRefresh: Boolean,
    ): Map<String, AlpacaOptionTrade> {
        val cleaned = symbols.map { it.trim().uppercase() }.filter { it.isNotEmpty() }.distinct()
        if (cleaned.isEmpty()) return emptyMap()

        val result = linkedMapOf<String, AlpacaOptionTrade>()
        val missing = ArrayList<String>()
        if (!forceRefresh) {
            for (sym in cleaned) {
                when (val hit = optionCache.getLatestTrade(OptionLatestTradeCacheKey(context.cacheScopeId, sym))) {
                    is OptionCacheLookup.Hit -> hit.value?.let { result[sym] = it }
                    OptionCacheLookup.Miss -> missing.add(sym)
                }
            }
        } else {
            missing.addAll(cleaned)
        }

        if (missing.isEmpty()) return result

        val fetched: Map<String, AlpacaOptionTrade> = when (val route = context.route) {
            is BrokerExecutionRoute.VicuManaged -> marketService.fetchLatestOptionTrades(missing)
            is BrokerExecutionRoute.Direct -> alpacaService.fetchLatestOptionTrades(
                symbols = missing,
                feed = feed,
                credentials = route.credentials,
            )
        }

        for (sym in missing) {
            val trade = fetched[sym]
            optionCache.putLatestTrade(OptionLatestTradeCacheKey(context.cacheScopeId, sym), trade)
            if (trade != null) {
                result[sym] = trade
            }
        }
        return result
    }

    private companion object {
        val NY_ZONE: ZoneId = ZoneId.of("America/New_York")
        val ISO_DATE: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE
    }
}
