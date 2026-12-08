package com.zhmushan.vicu.core.network.broker

import com.zhmushan.vicu.core.model.ActiveAccountContext
import com.zhmushan.vicu.core.model.AlpacaMarketDataFeed
import com.zhmushan.vicu.core.model.BrokerExecutionRoute
import com.zhmushan.vicu.core.model.BrokerMarketSchedule
import com.zhmushan.vicu.core.model.CloudMarketPulse
import com.zhmushan.vicu.core.model.CloudMarketTemperature
import com.zhmushan.vicu.core.model.CloudThemeBrief
import com.zhmushan.vicu.core.model.CompanyBrief
import com.zhmushan.vicu.core.model.CompanySearchHit
import com.zhmushan.vicu.core.model.CompanySearchScope
import com.zhmushan.vicu.core.model.InvestmentTheme
import com.zhmushan.vicu.core.model.InvestmentThemeDetail
import com.zhmushan.vicu.core.model.MarketActiveSymbol
import com.zhmushan.vicu.core.model.MarketIndexQuote
import com.zhmushan.vicu.core.model.MarketMostActiveSort
import com.zhmushan.vicu.core.model.MarketOverview
import com.zhmushan.vicu.core.model.SearchableAssetRecord
import com.zhmushan.vicu.core.model.StockInsightFetch
import com.zhmushan.vicu.core.model.VicuLiveQuoteUpdate
import com.zhmushan.vicu.core.network.alpaca.AlpacaService
import com.zhmushan.vicu.core.network.vicuserver.VicuCompanyService
import com.zhmushan.vicu.core.network.vicuserver.VicuMarketIntelligenceService
import com.zhmushan.vicu.core.network.vicuserver.VicuMarketService
import com.zhmushan.vicu.core.network.vicuserver.VicuThemeService
import java.math.BigDecimal

interface MarketsGateway {
    suspend fun fetchIndexQuotes(
        context: ActiveAccountContext?,
        feed: AlpacaMarketDataFeed,
        hasVicuSession: Boolean,
    ): List<MarketIndexQuote>

    suspend fun fetchMarketSchedule(
        context: ActiveAccountContext,
        startDate: String?,
        endDate: String?,
    ): BrokerMarketSchedule

    suspend fun fetchMarketOverview(
        context: ActiveAccountContext?,
        feed: AlpacaMarketDataFeed,
        hasVicuSession: Boolean,
    ): MarketOverview

    suspend fun fetchQuotes(symbols: List<String>): Map<String, VicuLiveQuoteUpdate>
    suspend fun fetchMarketTemperature(historyDays: Int = 14): CloudMarketTemperature
    suspend fun fetchMarketPulse(): CloudMarketPulse
    suspend fun fetchThemeBrief(slug: String): CloudThemeBrief? = null
    suspend fun fetchStockInsight(symbol: String): StockInsightFetch = StockInsightFetch.Unavailable
    suspend fun fetchThemes(): Pair<List<InvestmentTheme>, Long>
    suspend fun fetchThemeDetail(slug: String): Pair<InvestmentThemeDetail, Long>
    suspend fun searchCompanies(
        query: String,
        scope: CompanySearchScope = CompanySearchScope.ALL,
        limit: Int = 25,
    ): List<CompanySearchHit>

    suspend fun batchGetCompanyBriefs(symbols: List<String>): Map<String, CompanyBrief>
    suspend fun fetchCatalogAssets(context: ActiveAccountContext?): List<SearchableAssetRecord>
}

class DefaultMarketsGateway(
    private val alpacaService: AlpacaService,
    private val brokerGateway: BrokerGateway,
    private val marketService: VicuMarketService,
    private val companyService: VicuCompanyService,
    private val intelligenceService: VicuMarketIntelligenceService,
    private val themeService: VicuThemeService,
) : MarketsGateway {

    override suspend fun fetchIndexQuotes(
        context: ActiveAccountContext?,
        feed: AlpacaMarketDataFeed,
        hasVicuSession: Boolean,
    ): List<MarketIndexQuote> {
        val direct = (context?.route as? BrokerExecutionRoute.Direct)?.credentials
        if (hasVicuSession) {
            val vicuQuotes = runCatching { marketService.fetchIndexQuotes() }.getOrNull()
            if (vicuQuotes != null && vicuQuotes.any { it.price != null }) {
                return vicuQuotes
            }
        }
        if (direct != null) {
            return alpacaService.fetchMarketIndexQuotes(feed = feed, credentials = direct)
        }
        return marketService.fetchIndexQuotes()
    }

    override suspend fun fetchMarketSchedule(
        context: ActiveAccountContext,
        startDate: String?,
        endDate: String?,
    ): BrokerMarketSchedule = brokerGateway.fetchMarketSchedule(startDate, endDate, context)

    override suspend fun fetchMarketOverview(
        context: ActiveAccountContext?,
        feed: AlpacaMarketDataFeed,
        hasVicuSession: Boolean,
    ): MarketOverview {
        val direct = (context?.route as? BrokerExecutionRoute.Direct)?.credentials
        if (direct != null) {
            return alpacaService.fetchMarketOverview(feed = feed, credentials = direct)
        }
        if (hasVicuSession) {
            val quotes = marketService.getQuotes(POPULAR_LEADER_SYMBOLS)
            val actives = POPULAR_LEADER_SYMBOLS.mapNotNull { sym ->
                val q = quotes[sym] ?: return@mapNotNull null
                MarketActiveSymbol(
                    symbol = sym,
                    volume = q.volume,
                    tradeCount = null,
                    lastPrice = q.effectivePrice ?: q.lastDone,
                    changePercent = q.changePercent,
                )
            }
            return MarketOverview(
                feed = feed,
                mostActivesByTrades = actives,
                mostActivesByVolume = actives.sortedByDescending { it.volume ?: BigDecimal.ZERO },
                fetchedAtEpochMillis = System.currentTimeMillis(),
            )
        }
        return MarketOverview(feed = feed)
    }

    override suspend fun fetchQuotes(symbols: List<String>): Map<String, VicuLiveQuoteUpdate> =
        marketService.getQuotes(symbols)

    override suspend fun fetchMarketTemperature(historyDays: Int): CloudMarketTemperature =
        intelligenceService.getMarketTemperature(historyDays)

    override suspend fun fetchMarketPulse(): CloudMarketPulse =
        intelligenceService.getMarketPulse()

    override suspend fun fetchThemeBrief(slug: String): CloudThemeBrief? {
        val normalized = slug.trim().lowercase()
        if (normalized.isEmpty()) return null
        return intelligenceService.getThemeBrief(normalized)
    }

    override suspend fun fetchStockInsight(symbol: String): StockInsightFetch {
        val normalized = symbol.trim().uppercase()
        if (normalized.isEmpty()) return StockInsightFetch.Unavailable
        return intelligenceService.getStockInsight(normalized)
    }

    override suspend fun fetchThemes(): Pair<List<InvestmentTheme>, Long> =
        themeService.listThemes()

    override suspend fun fetchThemeDetail(slug: String): Pair<InvestmentThemeDetail, Long> =
        themeService.getTheme(slug)

    override suspend fun searchCompanies(
        query: String,
        scope: CompanySearchScope,
        limit: Int,
    ): List<CompanySearchHit> = companyService.searchCompanies(query, scope, limit)

    override suspend fun batchGetCompanyBriefs(symbols: List<String>): Map<String, CompanyBrief> =
        companyService.batchGetCompanyBriefs(symbols)

    override suspend fun fetchCatalogAssets(context: ActiveAccountContext?): List<SearchableAssetRecord> {
        val direct = (context?.route as? BrokerExecutionRoute.Direct)?.credentials
        return if (direct != null) {
            alpacaService.fetchAssets(credentials = direct)
        } else {
            emptyList()
        }
    }

    companion object {
        private val POPULAR_LEADER_SYMBOLS = listOf(
            "NVDA", "TSLA", "AAPL", "MSFT", "AMZN", "META", "GOOGL", "AMD", "PLTR", "SPY", "QQQ", "DIA",
        )
    }
}
