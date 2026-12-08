package com.zhmushan.vicu.core.network.broker

import com.zhmushan.vicu.core.model.ActiveAccountContext
import com.zhmushan.vicu.core.model.AlpacaAsset
import com.zhmushan.vicu.core.model.AlpacaDateParser
import com.zhmushan.vicu.core.model.AlpacaMarketBar
import com.zhmushan.vicu.core.model.AlpacaMarketDataFeed
import com.zhmushan.vicu.core.model.AlpacaNewsPage
import com.zhmushan.vicu.core.model.AlpacaOrder
import com.zhmushan.vicu.core.model.AlpacaResolvedStockSnapshot
import com.zhmushan.vicu.core.model.AlpacaSortDirection
import com.zhmushan.vicu.core.model.AlpacaStockQuotesPage
import com.zhmushan.vicu.core.model.AssetChartRange
import com.zhmushan.vicu.core.model.AssetSessionProgress
import com.zhmushan.vicu.core.model.AssetSessionScheduleBuilder
import com.zhmushan.vicu.core.model.BrokerExecutionRoute
import com.zhmushan.vicu.core.model.BrokerMarketSchedule
import com.zhmushan.vicu.core.model.CompanyBrief
import com.zhmushan.vicu.core.model.MarketSessionKind
import com.zhmushan.vicu.core.network.alpaca.AlpacaService
import com.zhmushan.vicu.core.network.vicuserver.VicuCompanyService
import com.zhmushan.vicu.core.network.vicuserver.VicuMarketService
import java.time.Instant

/**
 * Clean abstraction for Asset Detail network reads across Direct Alpaca and `vicu-server` Managed modes.
 */
interface AssetDetailGateway {
    suspend fun fetchAsset(symbol: String, context: ActiveAccountContext): AlpacaAsset
    suspend fun fetchMarketSchedule(context: ActiveAccountContext): BrokerMarketSchedule
    suspend fun fetchResolvedSnapshot(symbol: String, context: ActiveAccountContext): AlpacaResolvedStockSnapshot
    suspend fun fetchBars(
        symbol: String,
        range: AssetChartRange,
        feed: AlpacaMarketDataFeed,
        sessionProgress: AssetSessionProgress? = null,
        context: ActiveAccountContext,
    ): List<AlpacaMarketBar>
    suspend fun fetchLatestOvernightBar(symbol: String, context: ActiveAccountContext): AlpacaMarketBar?
    suspend fun fetchCompanyBrief(symbol: String, locale: String = "en-US"): CompanyBrief?
    suspend fun fetchNews(
        symbol: String,
        limit: Int = 20,
        pageToken: String? = null,
        context: ActiveAccountContext,
    ): AlpacaNewsPage
    suspend fun fetchHistoricalQuotes(
        symbol: String,
        startIso: String,
        endIso: String,
        limit: Int = 50,
        pageToken: String? = null,
        feed: AlpacaMarketDataFeed = AlpacaMarketDataFeed.IEX,
        context: ActiveAccountContext,
    ): AlpacaStockQuotesPage
    suspend fun fetchTradeMarkerOrders(
        symbol: String,
        afterIso: String?,
        context: ActiveAccountContext,
    ): List<AlpacaOrder>
}

class DefaultAssetDetailGateway(
    private val alpacaService: AlpacaService,
    private val brokerGateway: BrokerGateway,
    private val vicuMarketService: VicuMarketService,
    private val vicuCompanyService: VicuCompanyService,
) : AssetDetailGateway {

    override suspend fun fetchAsset(symbol: String, context: ActiveAccountContext): AlpacaAsset =
        runCatching { brokerGateway.fetchAsset(symbol, context) }
            .getOrElse {
                AlpacaAsset(
                    id = symbol.trim().uppercase(),
                    symbol = symbol.trim().uppercase(),
                    name = symbol.trim().uppercase(),
                    assetClass = "us_equity",
                    status = "active",
                    tradable = true,
                )
            }

    override suspend fun fetchMarketSchedule(context: ActiveAccountContext): BrokerMarketSchedule =
        brokerGateway.fetchMarketSchedule(startDate = null, endDate = null, context = context)

    override suspend fun fetchResolvedSnapshot(
        symbol: String,
        context: ActiveAccountContext,
    ): AlpacaResolvedStockSnapshot {
        val normalized = symbol.trim().uppercase()
        return when (val route = context.route) {
            is BrokerExecutionRoute.VicuManaged -> {
                val snap = runCatching { vicuMarketService.getStockSnapshot(normalized) }.getOrNull()
                AlpacaResolvedStockSnapshot(
                    snapshot = snap,
                    feed = AlpacaMarketDataFeed.VICU_SERVER,
                    activeSession = snap?.session,
                    latestBar = snap?.dailyBar ?: snap?.minuteBar,
                )
            }
            is BrokerExecutionRoute.Direct -> {
                val schedule = runCatching { fetchMarketSchedule(context) }.getOrNull()
                val activeSession = schedule?.clock?.activeSession
                val preferredFeed = if (activeSession == MarketSessionKind.OVERNIGHT) {
                    AlpacaMarketDataFeed.OVERNIGHT
                } else {
                    AlpacaMarketDataFeed.SIP
                }

                val preferredSnap = runCatching {
                    alpacaService.fetchStockSnapshots(listOf(normalized), preferredFeed, route.credentials)[normalized]
                }.getOrNull()

                if (preferredSnap?.effectivePrice != null) {
                    AlpacaResolvedStockSnapshot(
                        snapshot = preferredSnap,
                        feed = preferredFeed,
                        activeSession = activeSession,
                        latestBar = preferredSnap.dailyBar ?: preferredSnap.minuteBar,
                    )
                } else {
                    val iexSnap = runCatching {
                        alpacaService.fetchStockSnapshots(listOf(normalized), AlpacaMarketDataFeed.IEX, route.credentials)[normalized]
                    }.getOrNull()
                    AlpacaResolvedStockSnapshot(
                        snapshot = iexSnap ?: preferredSnap,
                        feed = if (iexSnap?.effectivePrice != null) AlpacaMarketDataFeed.IEX else preferredFeed,
                        activeSession = activeSession,
                        latestBar = (iexSnap ?: preferredSnap)?.let { it.dailyBar ?: it.minuteBar },
                    )
                }
            }
        }
    }

    override suspend fun fetchBars(
        symbol: String,
        range: AssetChartRange,
        feed: AlpacaMarketDataFeed,
        sessionProgress: AssetSessionProgress?,
        context: ActiveAccountContext,
    ): List<AlpacaMarketBar> {
        val normalized = symbol.trim().uppercase()
        if (normalized.isEmpty()) return emptyList()

        return when (val route = context.route) {
            is BrokerExecutionRoute.VicuManaged -> {
                vicuMarketService.getCandlesticks(normalized, range, count = range.requestLimit.coerceAtMost(400))
            }
            is BrokerExecutionRoute.Direct -> {
                if (feed == AlpacaMarketDataFeed.VICU_SERVER) {
                    return vicuMarketService.getCandlesticks(normalized, range, count = 240)
                }
                val startIso = if (range == AssetChartRange.ONE_DAY && sessionProgress?.cycleStartEpochMillis != null) {
                    AlpacaDateParser.formatIsoUtc(sessionProgress.cycleStartEpochMillis!! - 4 * 3_600_000L)
                } else {
                    AlpacaDateParser.formatIsoUtc(range.startEpochSeconds(Instant.now().epochSecond) * 1000L)
                }
                val resolvedFeed = if (feed.isOvernightFeed && range != AssetChartRange.ONE_DAY) {
                    AlpacaMarketDataFeed.IEX
                } else {
                    feed
                }
                val primaryBars = runCatching {
                    alpacaService.fetchStockBars(
                        symbol = normalized,
                        timeframe = range.timeframe,
                        startIso = startIso,
                        endIso = null,
                        limit = range.requestLimit,
                        feed = resolvedFeed,
                        sort = AlpacaSortDirection.ASC,
                        credentials = route.credentials,
                    )
                }.getOrDefault(emptyList())

                if (primaryBars.isNotEmpty() || resolvedFeed == AlpacaMarketDataFeed.IEX) {
                    primaryBars
                } else {
                    runCatching {
                        alpacaService.fetchStockBars(
                            symbol = normalized,
                            timeframe = range.timeframe,
                            startIso = startIso,
                            endIso = null,
                            limit = range.requestLimit,
                            feed = AlpacaMarketDataFeed.IEX,
                            sort = AlpacaSortDirection.ASC,
                            credentials = route.credentials,
                        )
                    }.getOrDefault(emptyList())
                }
            }
        }
    }

    override suspend fun fetchLatestOvernightBar(
        symbol: String,
        context: ActiveAccountContext,
    ): AlpacaMarketBar? {
        val route = context.route as? BrokerExecutionRoute.Direct ?: return null
        val normalized = symbol.trim().uppercase()
        return runCatching {
            alpacaService.fetchLatestStockBar(normalized, AlpacaMarketDataFeed.OVERNIGHT, route.credentials)
        }.getOrNull() ?: runCatching {
            alpacaService.fetchLatestStockBar(normalized, AlpacaMarketDataFeed.BOATS, route.credentials)
        }.getOrNull()
    }

    override suspend fun fetchCompanyBrief(symbol: String, locale: String): CompanyBrief? =
        runCatching { vicuCompanyService.getCompanyBrief(symbol, locale) }.getOrNull()

    override suspend fun fetchNews(
        symbol: String,
        limit: Int,
        pageToken: String?,
        context: ActiveAccountContext,
    ): AlpacaNewsPage {
        val route = context.route as? BrokerExecutionRoute.Direct ?: return AlpacaNewsPage(emptyList())
        return alpacaService.fetchNews(
            symbols = listOf(symbol.trim().uppercase()),
            limit = limit,
            pageToken = pageToken,
            includeContent = false,
            credentials = route.credentials,
        )
    }

    override suspend fun fetchHistoricalQuotes(
        symbol: String,
        startIso: String,
        endIso: String,
        limit: Int,
        pageToken: String?,
        feed: AlpacaMarketDataFeed,
        context: ActiveAccountContext,
    ): AlpacaStockQuotesPage {
        val route = context.route as? BrokerExecutionRoute.Direct
            ?: return AlpacaStockQuotesPage(emptyList())
        val effectiveFeed = if (feed == AlpacaMarketDataFeed.VICU_SERVER) AlpacaMarketDataFeed.IEX else feed
        return alpacaService.fetchHistoricalStockQuotes(
            symbol = symbol.trim().uppercase(),
            startIso = startIso,
            endIso = endIso,
            limit = limit,
            pageToken = pageToken,
            feed = effectiveFeed,
            sort = AlpacaSortDirection.DESC,
            credentials = route.credentials,
        )
    }

    override suspend fun fetchTradeMarkerOrders(
        symbol: String,
        afterIso: String?,
        context: ActiveAccountContext,
    ): List<AlpacaOrder> {
        val normalized = symbol.trim().uppercase()
        if (normalized.isEmpty()) return emptyList()
        return when (val route = context.route) {
            is BrokerExecutionRoute.Direct -> alpacaService.fetchSymbolOrders(
                symbol = normalized,
                afterIso = afterIso,
                limit = 200,
                credentials = route.credentials,
            )
            is BrokerExecutionRoute.VicuManaged -> brokerGateway.fetchRecentOrders(context)
                .filter { it.symbol.trim().uppercase() == normalized }
        }
    }

    companion object {
        fun buildSessionProgress(schedule: BrokerMarketSchedule?, nowEpochMillis: Long = System.currentTimeMillis()): AssetSessionProgress? {
            if (schedule == null) return null
            val intervals = AssetSessionScheduleBuilder.buildIntervals(schedule.calendar, schedule.overnightCalendar)
            val active = AssetSessionScheduleBuilder.activeInterval(nowEpochMillis, intervals) ?: return null
            return AssetSessionScheduleBuilder.progressForActiveInterval(active, intervals, nowEpochMillis)
        }
    }
}
