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
import com.zhmushan.vicu.core.model.MarketIndexQuote
import com.zhmushan.vicu.core.model.MarketOverview
import com.zhmushan.vicu.core.model.MarketSearchScope
import com.zhmushan.vicu.core.model.SearchableAssetRecord
import com.zhmushan.vicu.core.model.VicuLiveQuoteUpdate
import com.zhmushan.vicu.core.network.broker.MarketsGateway
import com.zhmushan.vicu.core.network.vicuserver.VicuServerError
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
class MarketSearchStoreTest {
    private class FakeSearchGateway : MarketsGateway {
        var searchCallCount = 0
        var nextHandler: suspend (String) -> List<CompanySearchHit> = { emptyList() }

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
        override suspend fun fetchThemes(): Pair<List<InvestmentTheme>, Long> = emptyList<InvestmentTheme>() to 0L
        override suspend fun fetchThemeDetail(slug: String): Pair<InvestmentThemeDetail, Long> =
            throw UnsupportedOperationException()

        override suspend fun searchCompanies(
            query: String,
            scope: CompanySearchScope,
            limit: Int,
        ): List<CompanySearchHit> {
            searchCallCount++
            return nextHandler(query)
        }

        override suspend fun batchGetCompanyBriefs(symbols: List<String>): Map<String, CompanyBrief> = emptyMap()
        override suspend fun fetchCatalogAssets(context: ActiveAccountContext?): List<SearchableAssetRecord> =
            DemoMarketFixture.searchableAssets
    }

    @Test
    fun `server search replaces non-empty results and preserves local on empty server response`() = runTest {
        val gateway = FakeSearchGateway()
        val prefs = InMemoryRecentSearchPreferences()
        val store = MarketSearchStore(gateway, prefs, scope = this, ioDispatcher = StandardTestDispatcher(testScheduler))
        store.configureContext(
            scopeKey = "paper.1",
            owned = emptySet(),
            favorites = emptySet(),
            themes = DemoMarketFixture.themes,
            hasVicuSession = true,
        )

        gateway.nextHandler = {
            listOf(
                CompanySearchHit(
                    symbol = "SNOW",
                    name = "Snowflake Inc.",
                    exchange = "NYSE",
                    lastPrice = BigDecimal("175.00"),
                ),
            )
        }
        store.setQuery("NVIDIA")
        // Instant local index returns NVDA on frame 0.
        assertTrue(store.state.value.results.any { it.symbol == "NVDA" })

        advanceTimeBy(300L)
        advanceUntilIdle()
        // Non-empty server response overrides result set with server hit + cached hit metadata.
        assertEquals(listOf("SNOW"), store.state.value.results.map { it.symbol })
        assertTrue(store.state.value.serverHitsBySymbol.containsKey("SNOW"))

        // Empty server response preserves local results.
        gateway.nextHandler = { emptyList() }
        store.setQuery("AAPL")
        advanceTimeBy(300L)
        advanceUntilIdle()
        assertTrue(store.state.value.results.any { it.symbol == "AAPL" })
    }

    @Test
    fun `unauthenticated or unimplemented server enters 10m cooldown and retry clears it`() = runTest {
        val gateway = FakeSearchGateway()
        val prefs = InMemoryRecentSearchPreferences()
        var nowMs = 1_000_000L
        val store = MarketSearchStore(gateway, prefs, scope = this, ioDispatcher = StandardTestDispatcher(testScheduler), clockMs = { nowMs })
        store.configureContext(
            scopeKey = "paper.1",
            owned = setOf("NVDA"),
            favorites = emptySet(),
            themes = emptyList(),
            hasVicuSession = true,
        )

        gateway.nextHandler = {
            throw VicuServerError.ConnectError(statusCode = 404, code = "unimplemented", message = "Not deployed")
        }
        store.setQuery("NVDA")
        advanceTimeBy(300L)
        advanceUntilIdle()
        assertEquals(1, gateway.searchCallCount)
        assertTrue(store.state.value.remoteCooldownActive)

        // Another query during the 10-minute cooldown skips server calls silently.
        nowMs += 60_000L
        store.setQuery("MSFT")
        advanceTimeBy(300L)
        advanceUntilIdle()
        assertEquals(1, gateway.searchCallCount)
        assertTrue(store.state.value.results.any { it.symbol == "MSFT" })

        // Explicit retry overrides cooldown cleanly.
        gateway.nextHandler = { listOf(CompanySearchHit(symbol = "MSFT", name = "Microsoft")) }
        store.retryRemoteSearch()
        advanceUntilIdle()
        assertEquals(2, gateway.searchCallCount)
        assertFalse(store.state.value.remoteCooldownActive)
    }

    @Test
    fun `recent search symbols keep MRU order and cap at 10 per scope`() = runTest {
        val store = MarketSearchStore(FakeSearchGateway(), InMemoryRecentSearchPreferences(), scope = this)
        store.configureContext("scope-a", emptySet(), emptySet(), emptyList(), hasVicuSession = false)

        (1..12).forEach { i -> store.recordRecentSymbol("SYM$i") }
        val recents = store.state.value.recentSymbols
        assertEquals(10, recents.size)
        assertEquals("SYM12", recents.first())
        assertEquals("SYM3", recents.last())

        store.recordRecentSymbol("SYM5")
        assertEquals("SYM5", store.state.value.recentSymbols.first())
        assertEquals(10, store.state.value.recentSymbols.size)

        store.clearRecentSymbols()
        assertTrue(store.state.value.recentSymbols.isEmpty())
    }
}
