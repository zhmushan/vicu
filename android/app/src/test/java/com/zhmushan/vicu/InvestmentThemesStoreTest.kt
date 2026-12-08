package com.zhmushan.vicu

import com.zhmushan.vicu.core.model.ActiveAccountContext
import com.zhmushan.vicu.core.model.AlpacaMarketDataFeed
import com.zhmushan.vicu.core.model.BrokerMarketSchedule
import com.zhmushan.vicu.core.model.CloudMarketPulse
import com.zhmushan.vicu.core.model.CloudMarketTemperature
import com.zhmushan.vicu.core.model.CompanyBrief
import com.zhmushan.vicu.core.model.CompanySearchHit
import com.zhmushan.vicu.core.model.CompanySearchScope
import com.zhmushan.vicu.core.model.InvestmentTheme
import com.zhmushan.vicu.core.model.InvestmentThemeDetail
import com.zhmushan.vicu.core.model.InvestmentThemeList
import com.zhmushan.vicu.core.model.InvestmentThemeSort
import com.zhmushan.vicu.core.model.MarketIndexQuote
import com.zhmushan.vicu.core.model.MarketOverview
import com.zhmushan.vicu.core.model.SearchableAssetRecord
import com.zhmushan.vicu.core.model.ThemeHeat
import com.zhmushan.vicu.core.model.ThemeMember
import com.zhmushan.vicu.core.model.ThemeMemberQuote
import com.zhmushan.vicu.core.model.ThemeQuoteSummary
import com.zhmushan.vicu.core.model.ThemeQuotesFrame
import com.zhmushan.vicu.core.model.VicuLiveQuoteUpdate
import com.zhmushan.vicu.core.network.broker.MarketsGateway
import com.zhmushan.vicu.core.storage.cache.InMemoryMarketCacheStore
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

class InvestmentThemesStoreTest {
    private open class StubMarketsGateway : MarketsGateway {
        var themesResponse: Pair<List<InvestmentTheme>, Long> = emptyList<InvestmentTheme>() to 0L
        var detailResponseBySlug: MutableMap<String, Pair<InvestmentThemeDetail, Long>> = mutableMapOf()
        var searchResponse: suspend (String) -> List<CompanySearchHit> = { emptyList() }

        override suspend fun fetchIndexQuotes(
            context: ActiveAccountContext?,
            feed: AlpacaMarketDataFeed,
            hasVicuSession: Boolean,
        ): List<MarketIndexQuote> = emptyList()

        override suspend fun fetchMarketSchedule(
            context: ActiveAccountContext,
            startDate: String?,
            endDate: String?,
        ): BrokerMarketSchedule = DemoMarketFixture.marketSchedule

        override suspend fun fetchMarketOverview(
            context: ActiveAccountContext?,
            feed: AlpacaMarketDataFeed,
            hasVicuSession: Boolean,
        ): MarketOverview = MarketOverview()

        override suspend fun fetchQuotes(symbols: List<String>): Map<String, VicuLiveQuoteUpdate> = emptyMap()
        override suspend fun fetchMarketTemperature(historyDays: Int): CloudMarketTemperature = DemoMarketFixture.marketTemperature
        override suspend fun fetchMarketPulse(): CloudMarketPulse = DemoMarketFixture.marketPulse
        override suspend fun fetchThemes(): Pair<List<InvestmentTheme>, Long> = themesResponse
        override suspend fun fetchThemeDetail(slug: String): Pair<InvestmentThemeDetail, Long> =
            detailResponseBySlug.getValue(slug)

        override suspend fun searchCompanies(
            query: String,
            scope: CompanySearchScope,
            limit: Int,
        ): List<CompanySearchHit> = searchResponse(query)

        override suspend fun batchGetCompanyBriefs(symbols: List<String>): Map<String, CompanyBrief> = emptyMap()
        override suspend fun fetchCatalogAssets(context: ActiveAccountContext?): List<SearchableAssetRecord> = emptyList()
    }

    @Test
    fun `cache hydration does not overwrite live cleared quotes and HOT respects ThemeHeat rank`() = runTest {
        val gateway = StubMarketsGateway()
        val cache = InMemoryMarketCacheStore()

        val staleAi = InvestmentTheme(
            id = "ai",
            title = "AI Chips",
            heat = ThemeHeat(rank = 2, score = BigDecimal("88.0")),
            quote = ThemeQuoteSummary(BigDecimal("1.5"), advancers = 5, decliners = 2, total = 7),
        )
        val staleCyber = InvestmentTheme(
            id = "cyber",
            title = "Cybersecurity",
            heat = ThemeHeat(rank = 1, score = BigDecimal("92.0")),
            quote = ThemeQuoteSummary(BigDecimal("0.4"), advancers = 4, decliners = 3, total = 7),
        )
        cache.saveThemeCatalog("scope-1", listOf(staleAi, staleCyber), quotesVersion = 3L)

        // Newer REST catalog updates theme quotes at version 10 where "ai" summary was explicitly cleared (null).
        val remoteAi = staleAi.copy(quote = null)
        val remoteCyber = staleCyber.copy(quote = ThemeQuoteSummary(BigDecimal("2.2"), 6, 1, 0, 7))
        gateway.themesResponse = listOf(remoteAi, remoteCyber) to 10L

        val coordinator = ThemesCoordinator(gateway, cache, realtimeCoordinator = null, scope = this)
        coordinator.hydrateAndRefreshCatalog("scope-1", hasVicuSession = true)

        assertNull(coordinator.state.value.quotesBySlug["ai"]?.quote)
        assertEquals(0, BigDecimal("2.2").compareTo(coordinator.state.value.quotesBySlug["cyber"]!!.quote!!.changePercent))

        // Older cache frame applied after version 10 cannot resurrect "ai".
        val updatedAfterCache = InvestmentThemeList.applyCachedQuotesIfAbsent(
            listOf(staleAi),
            coordinator.state.value.quotesBySlug,
        )
        assertNull(updatedAfterCache["ai"]?.quote)

        // An older WS quotes frame (version 8 < 10) is ignored.
        val afterStaleWs = InvestmentThemeList.applyQuotesFrame(
            ThemeQuotesFrame(version = 8L, quotesBySlug = mapOf("ai" to staleAi.quote)),
            updatedAfterCache,
        )
        assertNull(afterStaleWs["ai"]?.quote)

        // HOT sort places ThemeHeat rank #1 (cyber) before rank #2 (ai).
        coordinator.setSortOrder(InvestmentThemeSort.HOT)
        assertEquals(listOf("cyber", "ai"), coordinator.state.value.sortedThemes.map { it.id })
    }

    @Test
    fun `REST theme detail refreshes heat while keeping newer WS member quotes`() = runTest {
        val gateway = StubMarketsGateway()
        val cache = InMemoryMarketCacheStore()
        val liveNvda = ThemeMemberQuote(symbol = "NVDA", lastPrice = BigDecimal("149.99"), changePercent = BigDecimal("5.0"))
        val cachedDetail = InvestmentThemeDetail(
            theme = InvestmentTheme(id = "ai", title = "AI Chips", heat = null),
            members = listOf(ThemeMember(symbol = "NVDA", name = "NVIDIA", quote = liveNvda)),
        )
        // Cached at version 20 to simulate newer live WS state already held in memory.
        val (seededDetails, seededQuotes) = InvestmentThemeList.mergeDetailFromRest(
            slug = "ai",
            incoming = cachedDetail,
            restQuotesVersion = 20L,
            existingDetails = emptyMap(),
            existingQuotes = emptyMap(),
        )

        val updatedHeat = ThemeHeat(rank = 1, score = BigDecimal("96.4"), change5dPercent = BigDecimal("7.1"), change20dPercent = BigDecimal("19.3"))
        val staleMemberQuote = ThemeMemberQuote(symbol = "NVDA", lastPrice = BigDecimal("130.00"), changePercent = BigDecimal("-1.0"))
        val incomingDetail = InvestmentThemeDetail(
            theme = InvestmentTheme(id = "ai", title = "AI Chips", heat = updatedHeat),
            members = listOf(ThemeMember(symbol = "NVDA", name = "NVIDIA", quote = staleMemberQuote)),
        )

        val (merged, _) = InvestmentThemeList.mergeDetailFromRest(
            slug = "ai",
            incoming = incomingDetail,
            restQuotesVersion = 15L,
            existingDetails = seededDetails,
            existingQuotes = seededQuotes,
        )

        val result = merged.getValue("ai").detail
        assertEquals(1, result.theme.heat?.rank)
        assertEquals(0, BigDecimal("149.99").compareTo(result.members.first().quote!!.lastPrice!!))
    }
}
