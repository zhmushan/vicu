package com.zhmushan.vicu

import com.zhmushan.vicu.core.charts.FinancialChartKind
import com.zhmushan.vicu.core.charts.FinancialChartSelection
import com.zhmushan.vicu.core.model.AlpacaDateParser
import com.zhmushan.vicu.core.model.AlpacaMarketBar
import com.zhmushan.vicu.core.model.AlpacaMarketDataFeed
import com.zhmushan.vicu.core.model.AlpacaNewsArticle
import com.zhmushan.vicu.core.model.AlpacaNewsPage
import com.zhmushan.vicu.core.model.AlpacaResolvedStockSnapshot
import com.zhmushan.vicu.core.model.AlpacaStockQuote
import com.zhmushan.vicu.core.model.AlpacaStockQuotesPage
import com.zhmushan.vicu.core.model.AlpacaStockSnapshot
import com.zhmushan.vicu.core.model.AlpacaStockTrade
import com.zhmushan.vicu.core.model.AppFormatting
import com.zhmushan.vicu.core.model.AssetChartRange
import com.zhmushan.vicu.core.model.AssetLevelOneBookModel
import com.zhmushan.vicu.core.model.AssetRealtimeEvent
import com.zhmushan.vicu.core.model.AssetSessionProgress
import com.zhmushan.vicu.core.model.MarketSessionKind
import com.zhmushan.vicu.feature.asset.store.AssetDetailDataSource
import com.zhmushan.vicu.feature.asset.store.AssetDetailInitialBundle
import com.zhmushan.vicu.feature.asset.store.AssetDetailRealtimeBatch
import com.zhmushan.vicu.feature.asset.store.AssetDetailStore
import com.zhmushan.vicu.feature.asset.store.DemoAssetDetailDataSource
import com.zhmushan.vicu.feature.asset.store.DemoAssetDetailFixture
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
class AssetDetailStoreTest {

    @Test
    fun demoDataSourceLoadsRichBarsSessionBandsBookBriefAndNews() = runTest {
        val store = AssetDetailStore(
            rawSymbol = "nvda",
            dataSource = DemoAssetDetailDataSource(),
            scope = this,
            realtimeScope = backgroundScope,
        )
        store.loadInitial()
        advanceUntilIdle()

        val s = store.state.value
        assertFalse("Expected loaded state but got error=${s.errorMessage}, bars=${s.barsByRange.keys}, asset=${s.asset}", s.isLoading)
        assertEquals("NVDA", s.symbol)
        assertEquals("NVIDIA Corporation", s.companyBrief?.nameEn)
        assertNotNull(s.levelOneBook.bidPrice)
        assertNotNull(s.levelOneBook.askPrice)
        assertNotNull(s.levelOneBook.spread)
        assertTrue(s.chartSeries.points.isNotEmpty())
        assertTrue(s.chartSeries.sessionBands.any { it.session == MarketSessionKind.PRE_MARKET })
        assertTrue(s.chartSeries.tradeMarkers.isNotEmpty())
        assertTrue(s.newsArticles.isNotEmpty())

        // Verify OHLC invariants across every timeframe
        for (range in AssetChartRange.entries) {
            val bars = DemoAssetDetailFixture.demoBars("NVDA", range)
            assertTrue("Bars empty for $range", bars.isNotEmpty())
            bars.forEach { bar ->
                val o = bar.open!!
                val h = bar.high!!
                val l = bar.low!!
                val c = bar.close!!
                assertTrue("High < max(open,close) in $range", h >= o.max(c))
                assertTrue("Low > min(open,close) in $range", l <= o.min(c))
            }
        }
    }

    @Test
    fun slowOutOfOrderRangeFetchCannotClobberNewerSelection() = runTest {
        val fakeDataSource = object : AssetDetailDataSource {
            override val supportsNews = false
            override val supportsQuoteHistory = false
            override val isLiveStreamingCapable = false

            override suspend fun loadInitialBundle(symbol: String, range: AssetChartRange): AssetDetailInitialBundle {
                return AssetDetailInitialBundle(
                    asset = DemoAssetDetailFixture.demoAsset(symbol),
                    companyBrief = null,
                    resolvedSnapshot = AlpacaResolvedStockSnapshot(
                        snapshot = DemoAssetDetailFixture.demoSnapshot(symbol),
                        feed = AlpacaMarketDataFeed.IEX,
                        activeSession = MarketSessionKind.REGULAR,
                        latestBar = null,
                    ),
                    bars = DemoAssetDetailFixture.demoBars(symbol, range),
                    sessionProgress = null,
                    orders = emptyList(),
                    initialNews = AlpacaNewsPage(emptyList()),
                )
            }

            override suspend fun loadBars(
                symbol: String,
                range: AssetChartRange,
                feed: AlpacaMarketDataFeed,
                sessionProgress: AssetSessionProgress?,
            ): List<AlpacaMarketBar> {
                if (range == AssetChartRange.ONE_MONTH) {
                    delay(500) // slow out-of-order 1M response
                } else {
                    delay(50) // fast 1Y response
                }
                return DemoAssetDetailFixture.demoBars(symbol, range)
            }

            override suspend fun loadNews(symbol: String, pageToken: String?) = AlpacaNewsPage(emptyList())
            override suspend fun loadHistoricalQuotes(
                symbol: String,
                startIso: String,
                endIso: String,
                feed: AlpacaMarketDataFeed,
                pageToken: String?,
            ) = AlpacaStockQuotesPage(emptyList())
        }

        val store = AssetDetailStore(
            rawSymbol = "AAPL",
            dataSource = fakeDataSource,
            scope = this,
            realtimeScope = backgroundScope,
        )
        store.loadInitial()
        advanceUntilIdle()

        store.selectRange(AssetChartRange.ONE_MONTH)
        runCurrent()
        advanceTimeBy(10)
        store.selectRange(AssetChartRange.ONE_YEAR)
        advanceUntilIdle()

        assertEquals(AssetChartRange.ONE_YEAR, store.state.value.selectedRange)
        assertFalse("Expected isLoadingRange=false, state=${store.state.value}", store.state.value.isLoadingRange)
        assertTrue(store.state.value.barsByRange.containsKey(AssetChartRange.ONE_YEAR))
        assertFalse(store.state.value.barsByRange.containsKey(AssetChartRange.ONE_MONTH))
    }

    @Test
    fun realtimeTradeAndQuoteStreamUpdatesLiveHeroAndPreventsStaleSnapshotOverwrite() = runTest {
        val stream = MutableSharedFlow<AssetRealtimeEvent>(extraBufferCapacity = 32)
        val slowSnapshotSource = object : AssetDetailDataSource {
            override val supportsNews = true
            override val supportsQuoteHistory = true
            override val isLiveStreamingCapable = true

            override suspend fun loadInitialBundle(symbol: String, range: AssetChartRange): AssetDetailInitialBundle {
                delay(400) // simulate snapshot resolving AFTER a newer websocket trade arrived
                val olderSnap = AlpacaStockSnapshot(
                    symbol = symbol,
                    latestTrade = AlpacaStockTrade("2026-04-02T14:00:00Z", BigDecimal("140.00")),
                    latestQuote = AlpacaStockQuote("2026-04-02T14:00:00Z", askPrice = BigDecimal("140.04"), bidPrice = BigDecimal("139.96")),
                    prevDailyBar = AlpacaMarketBar("2026-04-01T20:00:00Z", close = BigDecimal("138.00")),
                    updatedAtIso = "2026-04-02T14:00:00Z",
                )
                return AssetDetailInitialBundle(
                    asset = DemoAssetDetailFixture.demoAsset(symbol),
                    companyBrief = null,
                    resolvedSnapshot = AlpacaResolvedStockSnapshot(olderSnap, AlpacaMarketDataFeed.SIP, MarketSessionKind.REGULAR, null),
                    bars = listOf(
                        AlpacaMarketBar("2026-04-02T13:55:00Z", BigDecimal("139.0"), BigDecimal("140.1"), BigDecimal("138.9"), BigDecimal("140.0")),
                    ),
                    sessionProgress = null,
                    orders = emptyList(),
                    initialNews = AlpacaNewsPage(listOf(AlpacaNewsArticle("n1", headline = "Headline"))),
                )
            }

            override suspend fun loadBars(
                symbol: String,
                range: AssetChartRange,
                feed: AlpacaMarketDataFeed,
                sessionProgress: AssetSessionProgress?,
            ) = emptyList<AlpacaMarketBar>()

            override suspend fun loadNews(symbol: String, pageToken: String?) = AlpacaNewsPage(emptyList())
            override suspend fun loadHistoricalQuotes(
                symbol: String,
                startIso: String,
                endIso: String,
                feed: AlpacaMarketDataFeed,
                pageToken: String?,
            ) = AlpacaStockQuotesPage(emptyList())
        }

        val store = AssetDetailStore(
            rawSymbol = "NVDA",
            dataSource = slowSnapshotSource,
            scope = this,
            alpacaStreamEvents = stream,
            realtimeScope = backgroundScope,
        )
        store.loadInitial()
        runCurrent()
        advanceTimeBy(100)
        runCurrent()

        // Newer WS trade arrives while initial snapshot HTTP call is still in flight
        stream.emit(AssetRealtimeEvent.Trade("NVDA", AlpacaStockTrade("2026-04-02T14:05:00Z", BigDecimal("145.50"))))
        stream.emit(
            AssetRealtimeEvent.Quote(
                "NVDA",
                AlpacaStockQuote(
                    timestamp = "2026-04-02T14:05:01Z",
                    askPrice = BigDecimal("145.54"),
                    askSize = BigDecimal("400"),
                    bidPrice = BigDecimal("145.48"),
                    bidSize = BigDecimal("600"),
                ),
            ),
        )
        advanceUntilIdle()

        val state = store.state.value
        assertEquals("state=$state", BigDecimal("145.50"), state.livePrice)
        assertEquals(BigDecimal("0.06"), state.levelOneBook.spread)
        assertTrue(state.levelOneBook.isLive)

        // Verify crosshair scrub overrides Hero price cleanly and clears back to livePrice
        val pt = state.chartSeries.points.first()
        val scrubbedHero = state.heroMetrics(FinancialChartSelection(pt, 0, listOf(pt.epochMillis)))
        assertTrue(scrubbedHero.isScrubbing)
        assertEquals(pt.close, scrubbedHero.price!!.toDouble(), 0.01)

        val liveHero = state.heroMetrics(null)
        assertFalse(liveHero.isScrubbing)
        assertEquals(BigDecimal("145.50"), liveHero.price)
    }

    @Test
    fun levelOneBookComputesExactBigDecimalSpreadAndBps() {
        val quote = AlpacaStockQuote(
            timestamp = AlpacaDateParser.formatIsoUtc(1_700_000_000_000L),
            bidPrice = BigDecimal("100.00"),
            askPrice = BigDecimal("100.05"),
            bidSize = BigDecimal("300"),
            askSize = BigDecimal("700"),
        )
        val book = AssetLevelOneBookModel.fromQuote(quote, isLive = true)
        assertTrue(book.hasValidQuote)
        assertEquals(BigDecimal("0.05"), book.spread)
        // 0.05 / 100.025 * 10000 ~= 4.99875 bps
        assertTrue(book.spreadBps!! > BigDecimal("4.9") && book.spreadBps!! < BigDecimal("5.1"))
        assertEquals(0.3f, book.bidRatio, 0.01f)
    }

    @Test
    fun realtimeBatchRejectsOutOfOrderOlderEvents() {
        val batch = AssetDetailRealtimeBatch()
        assertTrue(batch.acceptTrade(AlpacaStockTrade("2026-04-02T14:05:00Z", BigDecimal("150.00"))))
        assertFalse(batch.acceptTrade(AlpacaStockTrade("2026-04-02T14:04:00Z", BigDecimal("149.00"))))
        assertEquals(BigDecimal("150.00"), batch.latestTrade?.price)

        assertTrue(batch.acceptChartKindChartTogglePreservesSelectionBehavior())
    }

    private fun AssetDetailRealtimeBatch.acceptChartKindChartTogglePreservesSelectionBehavior(): Boolean =
        !shouldAcceptSnapshotTrade("2026-04-02T14:00:00Z") &&
            shouldAcceptSnapshotTrade("2026-04-02T14:06:00Z")

    @Test
    fun heroMetricsAndScrubFormatPercentageAsTrueFractionNot100x() {
        val prevClose = BigDecimal("139.10")
        val positiveSnap = AlpacaStockSnapshot(
            symbol = "NVDA",
            latestTrade = AlpacaStockTrade("2026-04-02T16:45:00Z", BigDecimal("142.50")),
            prevDailyBar = AlpacaMarketBar("2026-04-01T20:00:00Z", close = prevClose),
        )
        val uiState = com.zhmushan.vicu.feature.asset.store.AssetDetailUiState(
            symbol = "NVDA",
            snapshot = positiveSnap,
            livePrice = BigDecimal("142.50"),
            previousClose = prevClose,
        )
        val liveHero = uiState.heroMetrics(null)
        assertTrue(liveHero.isPositive)
        assertEquals("(+2.44%)", "(${AppFormatting.signedPercent(liveHero.deltaPercent)})")

        // Scrubbing down below previous close -> negative percentage
        val dropPoint = com.zhmushan.vicu.core.charts.FinancialChartPoint(
            epochMillis = 1_775_141_100_000L,
            x = 0.0,
            open = 135.0,
            high = 135.5,
            low = 134.5,
            close = 135.0,
            volume = 100.0,
        )
        val negativeHero = uiState.heroMetrics(
            FinancialChartSelection(dropPoint, 0, listOf(dropPoint.epochMillis)),
        )
        assertFalse(negativeHero.isPositive)
        assertEquals("(-2.95%)", "(${AppFormatting.signedPercent(negativeHero.deltaPercent)})")

        // Snapshot-only fallback (when livePrice & bars are absent) also converts percentage points to fraction
        val snapshotFallbackState = com.zhmushan.vicu.feature.asset.store.AssetDetailUiState(
            symbol = "NVDA",
            snapshot = AlpacaStockSnapshot(
                symbol = "NVDA",
                latestTrade = AlpacaStockTrade("2026-04-02T16:45:00Z", BigDecimal("142.50")),
                prevDailyBar = AlpacaMarketBar("2026-04-01T20:00:00Z", close = prevClose),
            ),
            livePrice = null,
            previousClose = null,
        )
        val fallbackHero = snapshotFallbackState.heroMetrics(null)
        assertEquals("(+2.44%)", "(${AppFormatting.signedPercent(fallbackHero.deltaPercent)})")

        // Position unrealizedPlpcDecimal (e.g. 0.1274) also formats as +12.74% (not +1274.00%)
        assertEquals("+12.74%", AppFormatting.signedPercent(DemoPortfolioFixture.positions.first().unrealizedPlpcDecimal))
    }
}
