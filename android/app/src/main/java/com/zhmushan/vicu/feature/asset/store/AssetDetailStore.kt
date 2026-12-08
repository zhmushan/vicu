package com.zhmushan.vicu.feature.asset.store

import com.zhmushan.vicu.core.charts.FinancialChartKind
import com.zhmushan.vicu.core.charts.FinancialChartPoint
import com.zhmushan.vicu.core.charts.FinancialChartSelection
import com.zhmushan.vicu.core.charts.FinancialChartSeries
import com.zhmushan.vicu.core.charts.mapper.AssetChartTradeMarkerSet
import com.zhmushan.vicu.core.charts.mapper.AssetIntradaySessionMapper
import com.zhmushan.vicu.core.charts.mapper.MarketSessionTimeline
import com.zhmushan.vicu.core.model.AlpacaAsset
import com.zhmushan.vicu.core.model.AlpacaDateParser
import com.zhmushan.vicu.core.model.AlpacaMarketBar
import com.zhmushan.vicu.core.model.AlpacaMarketDataFeed
import com.zhmushan.vicu.core.model.AlpacaNewsArticle
import com.zhmushan.vicu.core.model.AlpacaNewsPage
import com.zhmushan.vicu.core.model.AlpacaOrder
import com.zhmushan.vicu.core.model.AlpacaPosition
import com.zhmushan.vicu.core.model.AlpacaResolvedStockSnapshot
import com.zhmushan.vicu.core.model.AlpacaStockQuote
import com.zhmushan.vicu.core.model.AlpacaStockQuotesPage
import com.zhmushan.vicu.core.model.AlpacaStockSnapshot
import com.zhmushan.vicu.core.model.AssetChartRange
import com.zhmushan.vicu.core.model.AssetLevelOneBookModel
import com.zhmushan.vicu.core.model.AssetRealtimeEvent
import com.zhmushan.vicu.core.model.AssetSessionProgress
import com.zhmushan.vicu.core.model.BigDecimalMath
import com.zhmushan.vicu.core.model.CompanyBrief
import com.zhmushan.vicu.core.model.MarketSessionKind
import com.zhmushan.vicu.core.model.VicuLiveQuoteUpdate
import com.zhmushan.vicu.core.network.broker.DefaultAssetDetailGateway
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Pure async data source interface behind [AssetDetailStore] for live, Demo, and unit-test injection.
 */
interface AssetDetailDataSource {
    val supportsNews: Boolean
    val supportsQuoteHistory: Boolean
    val isLiveStreamingCapable: Boolean

    suspend fun loadInitialBundle(symbol: String, range: AssetChartRange): AssetDetailInitialBundle
    suspend fun loadBars(
        symbol: String,
        range: AssetChartRange,
        feed: AlpacaMarketDataFeed,
        sessionProgress: AssetSessionProgress?,
    ): List<AlpacaMarketBar>

    suspend fun loadNews(symbol: String, pageToken: String?): AlpacaNewsPage
    suspend fun loadHistoricalQuotes(
        symbol: String,
        startIso: String,
        endIso: String,
        feed: AlpacaMarketDataFeed,
        pageToken: String?,
    ): AlpacaStockQuotesPage
}

data class AssetDetailInitialBundle(
    val asset: AlpacaAsset,
    val companyBrief: CompanyBrief?,
    val resolvedSnapshot: AlpacaResolvedStockSnapshot,
    val bars: List<AlpacaMarketBar>,
    val sessionProgress: AssetSessionProgress?,
    val orders: List<AlpacaOrder>,
    val initialNews: AlpacaNewsPage,
    val latestOvernightBar: AlpacaMarketBar? = null,
)

data class AssetDetailHeroSnapshot(
    val price: BigDecimal?,
    val baseline: BigDecimal?,
    val delta: BigDecimal?,
    /** Fractional ratio (e.g. `0.0244` for `+2.44%`) consumed directly by [AppFormatting.signedPercent]. */
    val deltaPercent: BigDecimal?,
    val isPositive: Boolean,
    val timestampEpochMillis: Long?,
    val ohlcPoint: FinancialChartPoint?,
    val isScrubbing: Boolean,
)

data class AssetDetailUiState(
    val symbol: String,
    val asset: AlpacaAsset? = null,
    val companyBrief: CompanyBrief? = null,
    val snapshot: AlpacaStockSnapshot? = null,
    val selectedRange: AssetChartRange = AssetChartRange.ONE_DAY,
    val chartKind: FinancialChartKind = FinancialChartKind.LINE,
    val showsTradeMarkers: Boolean = true,
    val feed: AlpacaMarketDataFeed = AlpacaMarketDataFeed.IEX,
    val activeSession: MarketSessionKind? = null,
    val sessionProgress: AssetSessionProgress? = null,
    val sessionTimeline: MarketSessionTimeline? = null,
    val barsByRange: Map<AssetChartRange, List<AlpacaMarketBar>> = emptyMap(),
    val orders: List<AlpacaOrder> = emptyList(),
    val chartSeries: FinancialChartSeries = FinancialChartSeries.Empty,
    val tradeMarkerSet: AssetChartTradeMarkerSet = AssetChartTradeMarkerSet.Empty,
    val livePrice: BigDecimal? = null,
    val previousClose: BigDecimal? = null,
    val levelOneBook: AssetLevelOneBookModel = AssetLevelOneBookModel.fromQuote(null, false),
    val position: AlpacaPosition? = null,
    val newsArticles: List<AlpacaNewsArticle> = emptyList(),
    val newsNextPageToken: String? = null,
    val isLoadingNews: Boolean = false,
    val quoteHistory: List<AlpacaStockQuote> = emptyList(),
    val quoteHistoryNextPageToken: String? = null,
    val isLoadingQuoteHistory: Boolean = false,
    val quoteHistoryError: String? = null,
    val isLoading: Boolean = true,
    val isLoadingRange: Boolean = false,
    val errorMessage: String? = null,
) {
    fun periodBaseline(range: AssetChartRange = selectedRange): BigDecimal? {
        if (range == AssetChartRange.ONE_DAY) {
            return previousClose ?: snapshot?.referenceClose ?: barsByRange[range]?.firstOrNull()?.let { it.open ?: it.close }
        }
        val bars = barsByRange[range].orEmpty()
        return bars.firstOrNull()?.let { it.open ?: it.close } ?: previousClose
    }

    fun heroMetrics(selection: FinancialChartSelection?): AssetDetailHeroSnapshot {
        val baseline = periodBaseline(selectedRange)
        if (selection != null) {
            val scrubPrice = BigDecimal.valueOf(selection.point.close).setScale(4, RoundingMode.HALF_UP).stripTrailingZeros()
            val cleanScrubPrice = if (scrubPrice.scale() < 2) scrubPrice.setScale(2, RoundingMode.HALF_UP) else scrubPrice
            val delta = baseline?.let { BigDecimalMath.normalizeSignedZero(cleanScrubPrice.subtract(it)) }
            val pct = baseline?.let { BigDecimalMath.fractionalChange(cleanScrubPrice, it) }
            val positive = (delta ?: BigDecimal.ZERO) >= BigDecimal.ZERO
            return AssetDetailHeroSnapshot(
                price = cleanScrubPrice,
                baseline = baseline,
                delta = delta,
                deltaPercent = pct,
                isPositive = positive,
                timestampEpochMillis = selection.point.epochMillis,
                ohlcPoint = selection.point,
                isScrubbing = true,
            )
        }
        val current = livePrice ?: snapshot?.effectivePrice ?: barsByRange[selectedRange]?.lastOrNull()?.close
        val delta = if (current != null && baseline != null) {
            BigDecimalMath.normalizeSignedZero(current.subtract(baseline))
        } else {
            snapshot?.change
        }
        val pct = if (current != null && baseline != null) {
            BigDecimalMath.fractionalChange(current, baseline)
        } else {
            snapshot?.changePercent?.let {
                BigDecimalMath.safeDivide(it, BigDecimalMath.ONE_HUNDRED, scale = 8)
            }
        }
        return AssetDetailHeroSnapshot(
            price = current,
            baseline = baseline,
            delta = delta,
            deltaPercent = pct,
            isPositive = (delta ?: BigDecimal.ZERO) >= BigDecimal.ZERO,
            timestampEpochMillis = snapshot?.updatedAtIso?.let { AlpacaDateParser.parseEpochMillis(it) },
            ohlcPoint = null,
            isScrubbing = false,
        )
    }
}

/**
 * Stateful store managing Asset Detail loading, range-switching race protection, realtime tick merging,
 * Level 1 Bid/Ask book derivation, news & historical quote pagination (`Features/AssetDetail/AssetDetailStore.swift`).
 */
class AssetDetailStore(
    rawSymbol: String,
    private val dataSource: AssetDetailDataSource,
    private val scope: CoroutineScope,
    initialQuote: VicuLiveQuoteUpdate? = null,
    initialPosition: AlpacaPosition? = null,
    private val alpacaStreamEvents: Flow<AssetRealtimeEvent> = emptyFlow(),
    private val vicuStreamQuotes: Flow<VicuLiveQuoteUpdate> = emptyFlow(),
    private val realtimeScope: CoroutineScope = scope,
    initialShowsTradeMarkers: Boolean = true,
) {
    val symbol: String = rawSymbol.trim().uppercase()

    private val _state = MutableStateFlow(
        AssetDetailUiState(
            symbol = symbol,
            showsTradeMarkers = initialShowsTradeMarkers,
            livePrice = initialQuote?.effectivePrice ?: initialQuote?.lastDone ?: initialPosition?.currentPriceDecimal,
            previousClose = initialQuote?.prevClose ?: initialPosition?.averageEntryPriceDecimal,
            activeSession = initialQuote?.session,
            position = initialPosition,
            isLoading = true,
        ),
    )
    val state: StateFlow<AssetDetailUiState> = _state.asStateFlow()

    private var realtimeBatch = AssetDetailRealtimeBatch()
    private var latestOvernightBar: AlpacaMarketBar? = null
    private var initialLoadGeneration = 0L
    private var rangeRequestGeneration = 0L
    private var activeLoadJob: Job? = null
    private var rangeJob: Job? = null

    init {
        collectRealtimeStreams()
    }

    private fun collectRealtimeStreams() {
        realtimeScope.launch {
            alpacaStreamEvents.collect { event ->
                when (event) {
                    is AssetRealtimeEvent.Trade -> {
                        if (event.symbol.equals(symbol, ignoreCase = true) && realtimeBatch.acceptTrade(event.trade)) {
                            applyRealtimeUpdate(price = event.trade.price, timestampIso = event.trade.timestamp, volume = event.trade.size)
                        }
                    }
                    is AssetRealtimeEvent.Quote -> {
                        if (event.symbol.equals(symbol, ignoreCase = true) && realtimeBatch.acceptQuote(event.quote)) {
                            val current = _state.value
                            val book = AssetLevelOneBookModel.fromQuote(event.quote, isLive = true)
                            val quotePrice = AssetIntradaySessionMapper.chartQuotePrice(event.quote)
                            _state.update { state ->
                                state.copy(
                                    levelOneBook = book,
                                    livePrice = state.livePrice ?: quotePrice,
                                )
                            }
                            if (current.barsByRange[AssetChartRange.ONE_DAY]?.isNotEmpty() == true && quotePrice != null) {
                                rebuildChartIfNeeded()
                            }
                        }
                    }
                    is AssetRealtimeEvent.Bar -> {
                        if (event.symbol.equals(symbol, ignoreCase = true) && realtimeBatch.acceptBar(event.channel, event.bar)) {
                            _state.update { state ->
                                val existingOneDay = state.barsByRange[AssetChartRange.ONE_DAY].orEmpty()
                                val updatedOneDay = AssetDetailBarSeries.upsertBar(existingOneDay, event.bar)
                                state.copy(
                                    barsByRange = state.barsByRange + (AssetChartRange.ONE_DAY to updatedOneDay),
                                    livePrice = event.bar.close ?: state.livePrice,
                                )
                            }
                            rebuildChartIfNeeded()
                        }
                    }
                    is AssetRealtimeEvent.TradingStatus -> {
                        if (event.symbol.equals(symbol, ignoreCase = true)) {
                            realtimeBatch.lastStatusCode = event.statusCode
                        }
                    }
                    is AssetRealtimeEvent.ConnectionChanged -> Unit
                }
            }
        }

        realtimeScope.launch {
            vicuStreamQuotes.collect { update ->
                if (!update.symbol.equals(symbol, ignoreCase = true)) return@collect
                val price = update.effectivePrice ?: update.lastDone
                if (price != null && price > BigDecimal.ZERO) {
                    val ts = update.effectiveTimestampIso ?: update.timestampIso
                    _state.update { state ->
                        val existingOneDay = state.barsByRange[AssetChartRange.ONE_DAY].orEmpty()
                        val updatedOneDay = if (ts != null) {
                            AssetDetailBarSeries.mergeRealtimeTick(existingOneDay, price, ts, update.volume)
                        } else {
                            existingOneDay
                        }
                        state.copy(
                            livePrice = price,
                            previousClose = update.prevClose ?: state.previousClose,
                            activeSession = update.session ?: state.activeSession,
                            barsByRange = if (updatedOneDay.isNotEmpty()) {
                                state.barsByRange + (AssetChartRange.ONE_DAY to updatedOneDay)
                            } else {
                                state.barsByRange
                            },
                        )
                    }
                    rebuildChartIfNeeded()
                }
            }
        }
    }

    private fun applyRealtimeUpdate(price: BigDecimal, timestampIso: String?, volume: BigDecimal?) {
        _state.update { state ->
            val oneDayBars = state.barsByRange[AssetChartRange.ONE_DAY].orEmpty()
            val merged = if (timestampIso != null) {
                AssetDetailBarSeries.mergeRealtimeTick(oneDayBars, price, timestampIso, volume)
            } else {
                oneDayBars
            }
            state.copy(
                livePrice = price,
                barsByRange = if (merged.isNotEmpty()) {
                    state.barsByRange + (AssetChartRange.ONE_DAY to merged)
                } else {
                    state.barsByRange
                },
            )
        }
        rebuildChartIfNeeded()
    }

    fun loadInitial(forceRefresh: Boolean = false) {
        if (!forceRefresh && _state.value.asset != null && _state.value.barsByRange.isNotEmpty()) return
        activeLoadJob?.cancel()
        val generation = ++initialLoadGeneration
        val requestedRange = _state.value.selectedRange
        activeLoadJob = scope.launch {
            _state.update {
                it.copy(
                    isLoading = it.barsByRange.isEmpty(),
                    errorMessage = null,
                )
            }
            try {
                val bundle = dataSource.loadInitialBundle(symbol, requestedRange)
                if (generation != initialLoadGeneration) return@launch

                latestOvernightBar = bundle.latestOvernightBar
                val snap = bundle.resolvedSnapshot.snapshot
                val normalizedBars = AssetDetailBarSeries.normalize(bundle.bars)

                // Guard against stale snapshot overwriting fresher WebSocket ticks already received
                val acceptSnapPrice = realtimeBatch.shouldAcceptSnapshotTrade(snap?.updatedAtIso)
                val acceptSnapQuote = realtimeBatch.shouldAcceptSnapshotQuote(snap?.latestQuote?.timestamp)

                val resolvedPrice = if (acceptSnapPrice) {
                    snap?.effectivePrice ?: realtimeBatch.resolvedRealtimePrice()?.first ?: normalizedBars.lastOrNull()?.close ?: _state.value.livePrice
                } else {
                    realtimeBatch.resolvedRealtimePrice()?.first ?: snap?.effectivePrice ?: _state.value.livePrice
                }

                val resolvedQuote = if (acceptSnapQuote) {
                    snap?.latestQuote ?: realtimeBatch.latestQuote
                } else {
                    realtimeBatch.latestQuote ?: snap?.latestQuote
                }

                val prevClose = snap?.referenceClose ?: _state.value.previousClose
                val barsMap = _state.value.barsByRange.toMutableMap()
                barsMap[requestedRange] = normalizedBars

                val nextState = _state.value.copy(
                    asset = bundle.asset,
                    companyBrief = bundle.companyBrief,
                    snapshot = snap,
                    feed = bundle.resolvedSnapshot.feed,
                    activeSession = bundle.resolvedSnapshot.activeSession ?: snap?.session ?: _state.value.activeSession,
                    sessionProgress = bundle.sessionProgress,
                    sessionTimeline = MarketSessionTimeline.from(bundle.sessionProgress),
                    barsByRange = barsMap,
                    orders = bundle.orders,
                    livePrice = resolvedPrice,
                    previousClose = prevClose,
                    levelOneBook = AssetLevelOneBookModel.fromQuote(
                        quote = resolvedQuote,
                        isLive = dataSource.isLiveStreamingCapable || !acceptSnapQuote,
                    ),
                    newsArticles = bundle.initialNews.articles,
                    newsNextPageToken = bundle.initialNews.nextPageToken,
                    isLoading = false,
                    isLoadingRange = false,
                    errorMessage = null,
                )
                _state.value = withPreparedChart(nextState)
            } catch (err: Throwable) {
                if (generation != initialLoadGeneration) return@launch
                _state.update {
                    it.copy(
                        isLoading = false,
                        isLoadingRange = false,
                        errorMessage = if (it.barsByRange.isEmpty()) err.message ?: "Failed to load asset details" else null,
                    )
                }
            }
        }
    }

    fun selectRange(range: AssetChartRange) {
        val current = _state.value
        if (current.selectedRange == range && !current.barsByRange[range].isNullOrEmpty()) return

        val generation = ++rangeRequestGeneration
        val cachedBars = current.barsByRange[range]
        if (!cachedBars.isNullOrEmpty()) {
            _state.value = withPreparedChart(
                current.copy(
                    selectedRange = range,
                    isLoadingRange = false,
                ),
            )
            return
        }

        rangeJob?.cancel()
        _state.update { it.copy(selectedRange = range, isLoadingRange = true) }
        rangeJob = scope.launch {
            try {
                val loaded = dataSource.loadBars(
                    symbol = symbol,
                    range = range,
                    feed = _state.value.feed,
                    sessionProgress = _state.value.sessionProgress,
                )
                if (generation != rangeRequestGeneration) return@launch
                val normalized = AssetDetailBarSeries.normalize(loaded)
                _state.update { state ->
                    if (state.selectedRange != range) return@update state
                    val updated = state.copy(
                        barsByRange = state.barsByRange + (range to normalized),
                        isLoadingRange = false,
                    )
                    withPreparedChart(updated)
                }
            } catch (_: Throwable) {
                if (generation != rangeRequestGeneration) return@launch
                _state.update { it.copy(isLoadingRange = false) }
            }
        }
    }

    fun toggleChartKind() {
        _state.update { current ->
            val nextKind = if (current.chartKind == FinancialChartKind.CANDLES) {
                FinancialChartKind.LINE
            } else {
                FinancialChartKind.CANDLES
            }
            withPreparedChart(current.copy(chartKind = nextKind))
        }
    }

    fun toggleTradeMarkers() {
        _state.update { current ->
            withPreparedChart(current.copy(showsTradeMarkers = !current.showsTradeMarkers))
        }
    }

    fun updatePosition(position: AlpacaPosition?) {
        _state.update { it.copy(position = position) }
    }

    fun loadMoreNews() {
        val token = _state.value.newsNextPageToken ?: return
        if (_state.value.isLoadingNews || !dataSource.supportsNews) return
        scope.launch {
            _state.update { it.copy(isLoadingNews = true) }
            runCatching { dataSource.loadNews(symbol, token) }
                .onSuccess { page ->
                    _state.update { state ->
                        val existingIds = state.newsArticles.mapTo(HashSet()) { it.id }
                        val appended = page.articles.filter { existingIds.add(it.id) }
                        state.copy(
                            newsArticles = state.newsArticles + appended,
                            newsNextPageToken = page.nextPageToken,
                            isLoadingNews = false,
                        )
                    }
                }
                .onFailure {
                    _state.update { it.copy(isLoadingNews = false) }
                }
        }
    }

    fun loadQuoteHistory(reset: Boolean = true) {
        if (!dataSource.supportsQuoteHistory) return
        val current = _state.value
        val token = if (reset) null else current.quoteHistoryNextPageToken
        if (!reset && token == null) return
        if (current.isLoadingQuoteHistory) return

        scope.launch {
            _state.update { it.copy(isLoadingQuoteHistory = true, quoteHistoryError = null) }
            val endMs = System.currentTimeMillis()
            val startMs = endMs - 24L * 3_600_000L
            runCatching {
                dataSource.loadHistoricalQuotes(
                    symbol = symbol,
                    startIso = AlpacaDateParser.formatIsoUtc(startMs),
                    endIso = AlpacaDateParser.formatIsoUtc(endMs),
                    feed = _state.value.feed,
                    pageToken = token,
                )
            }.onSuccess { page ->
                _state.update { state ->
                    state.copy(
                        quoteHistory = if (reset) page.quotes else state.quoteHistory + page.quotes,
                        quoteHistoryNextPageToken = page.nextPageToken,
                        isLoadingQuoteHistory = false,
                        quoteHistoryError = null,
                    )
                }
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        isLoadingQuoteHistory = false,
                        quoteHistoryError = err.message ?: "Failed to load quotes",
                    )
                }
            }
        }
    }

    private fun rebuildChartIfNeeded() {
        _state.update { current ->
            if (current.barsByRange[current.selectedRange].isNullOrEmpty()) current else withPreparedChart(current)
        }
    }

    private fun withPreparedChart(state: AssetDetailUiState): AssetDetailUiState {
        val bars = state.barsByRange[state.selectedRange].orEmpty()
        if (bars.isEmpty()) {
            return state.copy(
                chartSeries = FinancialChartSeries.Empty,
                tradeMarkerSet = AssetChartTradeMarkerSet.Empty,
            )
        }
        val prepared = AssetChartPreprocessor.build(
            symbol = state.symbol,
            sourceBars = bars,
            range = state.selectedRange,
            chartKind = state.chartKind,
            feed = state.feed,
            priceChangeBaseline = state.periodBaseline(state.selectedRange),
            sessionProgress = state.sessionProgress,
            latestTrade = realtimeBatch.latestTrade ?: state.snapshot?.latestTrade,
            quote = realtimeBatch.latestQuote ?: state.snapshot?.latestQuote,
            latestOvernightBar = latestOvernightBar,
            orders = state.orders,
            showsTradeMarkers = state.showsTradeMarkers,
        )
        return state.copy(
            chartSeries = prepared.series,
            tradeMarkerSet = prepared.tradeMarkerSet,
        )
    }
}

/** Demo-mode [AssetDetailDataSource] backed purely by deterministic [DemoAssetDetailFixture]. */
class DemoAssetDetailDataSource(
    private val isChineseLocale: () -> Boolean = { false },
) : AssetDetailDataSource {
    override val supportsNews: Boolean = true
    override val supportsQuoteHistory: Boolean = true
    override val isLiveStreamingCapable: Boolean = false

    override suspend fun loadInitialBundle(symbol: String, range: AssetChartRange): AssetDetailInitialBundle {
        val locale = if (isChineseLocale()) "zh-Hans" else "en-US"
        val snap = DemoAssetDetailFixture.demoSnapshot(symbol)
        return AssetDetailInitialBundle(
            asset = DemoAssetDetailFixture.demoAsset(symbol),
            companyBrief = DemoAssetDetailFixture.demoCompanyBrief(symbol, locale),
            resolvedSnapshot = AlpacaResolvedStockSnapshot(
                snapshot = snap,
                feed = AlpacaMarketDataFeed.IEX,
                activeSession = snap.session,
                latestBar = snap.dailyBar ?: snap.minuteBar,
            ),
            bars = DemoAssetDetailFixture.demoBars(symbol, range),
            sessionProgress = DemoAssetDetailFixture.demoSessionProgress,
            orders = DemoAssetDetailFixture.demoTradeOrders(symbol),
            initialNews = AlpacaNewsPage(articles = DemoAssetDetailFixture.demoNews(symbol)),
        )
    }

    override suspend fun loadBars(
        symbol: String,
        range: AssetChartRange,
        feed: AlpacaMarketDataFeed,
        sessionProgress: AssetSessionProgress?,
    ): List<AlpacaMarketBar> = DemoAssetDetailFixture.demoBars(symbol, range)

    override suspend fun loadNews(symbol: String, pageToken: String?): AlpacaNewsPage =
        AlpacaNewsPage(articles = DemoAssetDetailFixture.demoNews(symbol))

    override suspend fun loadHistoricalQuotes(
        symbol: String,
        startIso: String,
        endIso: String,
        feed: AlpacaMarketDataFeed,
        pageToken: String?,
    ): AlpacaStockQuotesPage = AlpacaStockQuotesPage(quotes = DemoAssetDetailFixture.demoQuoteHistory(symbol))
}

/** Live brokerage [AssetDetailDataSource] delegating to `AssetDetailGateway`. */
class LiveAssetDetailDataSource(
    private val gateway: com.zhmushan.vicu.core.network.broker.AssetDetailGateway,
    private val context: com.zhmushan.vicu.core.model.ActiveAccountContext,
    private val isChineseLocale: () -> Boolean = { false },
) : AssetDetailDataSource {
    private val supportsDirectData = context.route is com.zhmushan.vicu.core.model.BrokerExecutionRoute.Direct
    override val supportsNews: Boolean = supportsDirectData
    override val supportsQuoteHistory: Boolean = supportsDirectData
    override val isLiveStreamingCapable: Boolean = true

    override suspend fun loadInitialBundle(symbol: String, range: AssetChartRange): AssetDetailInitialBundle =
        coroutineScope {
            val locale = if (isChineseLocale()) "zh-Hans" else "en-US"
            val assetDeferred = async { gateway.fetchAsset(symbol, context) }
            val briefDeferred = async { gateway.fetchCompanyBrief(symbol, locale) }
            val scheduleDeferred = async { runCatching { gateway.fetchMarketSchedule(context) }.getOrNull() }
            val snapDeferred = async { gateway.fetchResolvedSnapshot(symbol, context) }
            val newsDeferred = async {
                runCatching { gateway.fetchNews(symbol, limit = 15, pageToken = null, context = context) }
                    .getOrDefault(AlpacaNewsPage(emptyList()))
            }
            val ordersDeferred = async {
                runCatching {
                    val afterIso = AlpacaDateParser.formatIsoUtc(
                        com.zhmushan.vicu.core.charts.mapper.AssetTradeMarkerMapper.historyStartEpochMillis(),
                    )
                    gateway.fetchTradeMarkerOrders(symbol, afterIso = afterIso, context = context)
                }.getOrDefault(emptyList())
            }

            val schedule = scheduleDeferred.await()
            val resolvedSnap = snapDeferred.await()
            val sessionProgress = DefaultAssetDetailGateway.buildSessionProgress(schedule)
            val bars = gateway.fetchBars(
                symbol = symbol,
                range = range,
                feed = resolvedSnap.feed,
                sessionProgress = sessionProgress,
                context = context,
            )
            val overnightBar = if (resolvedSnap.feed == AlpacaMarketDataFeed.OVERNIGHT) {
                runCatching { gateway.fetchLatestOvernightBar(symbol, context) }.getOrNull()
            } else {
                null
            }

            AssetDetailInitialBundle(
                asset = assetDeferred.await(),
                companyBrief = briefDeferred.await(),
                resolvedSnapshot = resolvedSnap,
                bars = bars,
                sessionProgress = sessionProgress,
                orders = ordersDeferred.await(),
                initialNews = newsDeferred.await(),
                latestOvernightBar = overnightBar,
            )
        }

    override suspend fun loadBars(
        symbol: String,
        range: AssetChartRange,
        feed: AlpacaMarketDataFeed,
        sessionProgress: AssetSessionProgress?,
    ): List<AlpacaMarketBar> = gateway.fetchBars(symbol, range, feed, sessionProgress, context)

    override suspend fun loadNews(symbol: String, pageToken: String?): AlpacaNewsPage =
        gateway.fetchNews(symbol, limit = 15, pageToken = pageToken, context = context)

    override suspend fun loadHistoricalQuotes(
        symbol: String,
        startIso: String,
        endIso: String,
        feed: AlpacaMarketDataFeed,
        pageToken: String?,
    ): AlpacaStockQuotesPage = gateway.fetchHistoricalQuotes(
        symbol = symbol,
        startIso = startIso,
        endIso = endIso,
        limit = 50,
        pageToken = pageToken,
        feed = feed,
        context = context,
    )
}
