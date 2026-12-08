package com.zhmushan.vicu.core.network.alpaca

import com.zhmushan.vicu.core.model.AlpacaAccount
import com.zhmushan.vicu.core.model.AlpacaAccountActivitiesPage
import com.zhmushan.vicu.core.model.AlpacaAccountActivity
import com.zhmushan.vicu.core.model.AlpacaAsset
import com.zhmushan.vicu.core.model.AlpacaCalendarDay
import com.zhmushan.vicu.core.model.AlpacaClock
import com.zhmushan.vicu.core.model.AlpacaCredentials
import com.zhmushan.vicu.core.model.AlpacaMarketBar
import com.zhmushan.vicu.core.model.AlpacaMarketDataFeed
import com.zhmushan.vicu.core.model.AlpacaNewsArticle
import com.zhmushan.vicu.core.model.AlpacaNewsPage
import com.zhmushan.vicu.core.model.AlpacaOptionBarsPage
import com.zhmushan.vicu.core.model.AlpacaOptionChainPage
import com.zhmushan.vicu.core.model.AlpacaOptionContract
import com.zhmushan.vicu.core.model.AlpacaOptionContractType
import com.zhmushan.vicu.core.model.AlpacaOptionContractsPage
import com.zhmushan.vicu.core.model.AlpacaOptionFeed
import com.zhmushan.vicu.core.model.AlpacaOptionGreeks
import com.zhmushan.vicu.core.model.AlpacaOptionQuote
import com.zhmushan.vicu.core.model.AlpacaOptionSnapshot
import com.zhmushan.vicu.core.model.AlpacaOptionSnapshotsPage
import com.zhmushan.vicu.core.model.AlpacaOptionTrade
import com.zhmushan.vicu.core.model.AlpacaOptionTradesPage
import com.zhmushan.vicu.core.model.AlpacaOrder
import com.zhmushan.vicu.core.model.AlpacaPosition
import com.zhmushan.vicu.core.model.AlpacaReplaceOrderRequest
import com.zhmushan.vicu.core.model.AlpacaSortDirection
import com.zhmushan.vicu.core.model.AlpacaStockQuote
import com.zhmushan.vicu.core.model.AlpacaStockQuotesPage
import com.zhmushan.vicu.core.model.AlpacaStockSnapshot
import com.zhmushan.vicu.core.model.AlpacaStockTrade
import com.zhmushan.vicu.core.model.AlpacaWatchlist
import com.zhmushan.vicu.core.model.AssetChartRange
import com.zhmushan.vicu.core.model.BigDecimalMath
import com.zhmushan.vicu.core.model.BrokerMarketSchedule
import com.zhmushan.vicu.core.model.MarketActiveSymbol
import com.zhmushan.vicu.core.model.MarketIndexQuote
import com.zhmushan.vicu.core.model.MarketMostActiveSort
import com.zhmushan.vicu.core.model.MarketMover
import com.zhmushan.vicu.core.model.MarketOverview
import com.zhmushan.vicu.core.model.OptionHistoricalWindow
import com.zhmushan.vicu.core.model.OrderDraft
import com.zhmushan.vicu.core.model.PortfolioHistoryPoint
import com.zhmushan.vicu.core.model.PortfolioHistoryRange
import com.zhmushan.vicu.core.model.SearchableAssetRecord
import com.zhmushan.vicu.core.model.TradeEnvironment
import com.zhmushan.vicu.core.network.VicuEndpoints
import com.zhmushan.vicu.core.network.vicuserver.ApiClientError
import com.zhmushan.vicu.core.network.vicuserver.BrokerError
import com.zhmushan.vicu.core.network.vicuserver.VicuApiPaths
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import okhttp3.OkHttpClient
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

interface AlpacaService {
    suspend fun testConnection(credentials: AlpacaCredentials)
    suspend fun fetchAccount(credentials: AlpacaCredentials): AlpacaAccount
    suspend fun fetchPositions(credentials: AlpacaCredentials): List<AlpacaPosition>
    suspend fun fetchOpenPosition(symbolOrAssetId: String, credentials: AlpacaCredentials): AlpacaPosition?
    suspend fun fetchAsset(symbolOrAssetId: String, credentials: AlpacaCredentials): AlpacaAsset
    suspend fun fetchClock(credentials: AlpacaCredentials): AlpacaClock
    suspend fun fetchMarketSchedule(startDate: String?, endDate: String?, credentials: AlpacaCredentials): BrokerMarketSchedule
    suspend fun fetchPortfolioHistory(
        range: PortfolioHistoryRange,
        accountCreatedAt: String?,
        credentials: AlpacaCredentials,
    ): List<PortfolioHistoryPoint>
    suspend fun fetchRecentOrders(credentials: AlpacaCredentials): List<AlpacaOrder>
    suspend fun fetchOrder(orderId: String, nested: Boolean = true, credentials: AlpacaCredentials): AlpacaOrder
    suspend fun submitOrder(draft: OrderDraft, clientOrderId: String?, credentials: AlpacaCredentials): AlpacaOrder
    suspend fun replaceOrder(
        orderId: String,
        request: AlpacaReplaceOrderRequest,
        credentials: AlpacaCredentials,
    ): AlpacaOrder
    suspend fun cancelOrder(orderId: String, credentials: AlpacaCredentials)
    suspend fun fetchAccountActivities(
        activityTypes: List<String> = emptyList(),
        pageToken: String? = null,
        pageSize: Int = 50,
        credentials: AlpacaCredentials,
    ): AlpacaAccountActivitiesPage
    suspend fun fetchAssets(
        status: String = "active",
        assetClass: String = "us_equity",
        credentials: AlpacaCredentials,
    ): List<SearchableAssetRecord>
    suspend fun fetchStockSnapshots(
        symbols: List<String>,
        feed: AlpacaMarketDataFeed = AlpacaMarketDataFeed.IEX,
        credentials: AlpacaCredentials,
    ): Map<String, AlpacaStockSnapshot>
    suspend fun fetchStockBars(
        symbol: String,
        timeframe: String,
        startIso: String? = null,
        endIso: String? = null,
        limit: Int = 1000,
        feed: AlpacaMarketDataFeed = AlpacaMarketDataFeed.IEX,
        adjustment: String = "raw",
        sort: AlpacaSortDirection = AlpacaSortDirection.ASC,
        credentials: AlpacaCredentials,
    ): List<AlpacaMarketBar> = emptyList()
    suspend fun fetchLatestStockBar(
        symbol: String,
        feed: AlpacaMarketDataFeed = AlpacaMarketDataFeed.IEX,
        credentials: AlpacaCredentials,
    ): AlpacaMarketBar? = null
    suspend fun fetchLatestStockQuotes(
        symbols: List<String>,
        feed: AlpacaMarketDataFeed = AlpacaMarketDataFeed.IEX,
        credentials: AlpacaCredentials,
    ): Map<String, AlpacaStockQuote> = emptyMap()
    suspend fun fetchHistoricalStockQuotes(
        symbol: String,
        startIso: String,
        endIso: String,
        limit: Int = 50,
        pageToken: String? = null,
        feed: AlpacaMarketDataFeed = AlpacaMarketDataFeed.IEX,
        sort: AlpacaSortDirection = AlpacaSortDirection.DESC,
        credentials: AlpacaCredentials,
    ): AlpacaStockQuotesPage = AlpacaStockQuotesPage(emptyList())
    suspend fun fetchLatestStockTrade(
        symbol: String,
        feed: AlpacaMarketDataFeed = AlpacaMarketDataFeed.IEX,
        credentials: AlpacaCredentials,
    ): AlpacaStockTrade? = null
    suspend fun fetchNews(
        symbols: List<String>,
        limit: Int = 20,
        pageToken: String? = null,
        includeContent: Boolean = false,
        credentials: AlpacaCredentials,
    ): AlpacaNewsPage = AlpacaNewsPage(emptyList())
    suspend fun fetchSymbolOrders(
        symbol: String,
        afterIso: String? = null,
        limit: Int = 200,
        credentials: AlpacaCredentials,
    ): List<AlpacaOrder> = emptyList()
    suspend fun fetchMarketIndexQuotes(
        feed: AlpacaMarketDataFeed = AlpacaMarketDataFeed.IEX,
        credentials: AlpacaCredentials,
    ): List<MarketIndexQuote>
    suspend fun fetchMostActiveMarketSymbols(
        by: MarketMostActiveSort = MarketMostActiveSort.TRADES,
        top: Int = 20,
        credentials: AlpacaCredentials,
    ): List<MarketActiveSymbol>
    suspend fun fetchMarketOverview(
        feed: AlpacaMarketDataFeed = AlpacaMarketDataFeed.IEX,
        credentials: AlpacaCredentials,
    ): MarketOverview
    suspend fun fetchWatchlists(credentials: AlpacaCredentials): List<AlpacaWatchlist>
    suspend fun fetchWatchlist(watchlistId: String, credentials: AlpacaCredentials): AlpacaWatchlist
    suspend fun createWatchlist(name: String, symbols: List<String>, credentials: AlpacaCredentials): AlpacaWatchlist
    suspend fun updateWatchlist(watchlistId: String, name: String, symbols: List<String>, credentials: AlpacaCredentials): AlpacaWatchlist
    suspend fun deleteWatchlist(watchlistId: String, credentials: AlpacaCredentials)
    suspend fun addWatchlistSymbol(watchlistId: String, symbol: String, credentials: AlpacaCredentials): AlpacaWatchlist
    suspend fun removeWatchlistSymbol(watchlistId: String, symbol: String, credentials: AlpacaCredentials): AlpacaWatchlist

    suspend fun fetchOptionContracts(
        underlyingSymbol: String,
        expirationDateGte: String? = null,
        expirationDateLte: String? = null,
        limit: Int = 1_000,
        pageToken: String? = null,
        credentials: AlpacaCredentials,
    ): AlpacaOptionContractsPage = AlpacaOptionContractsPage()

    suspend fun fetchOptionChain(
        underlyingSymbol: String,
        type: AlpacaOptionContractType? = null,
        expirationDate: String? = null,
        limit: Int = 250,
        pageToken: String? = null,
        feed: AlpacaOptionFeed = AlpacaOptionFeed.INDICATIVE,
        credentials: AlpacaCredentials,
    ): AlpacaOptionChainPage = AlpacaOptionChainPage()

    suspend fun fetchOptionSnapshots(
        symbols: List<String>,
        feed: AlpacaOptionFeed = AlpacaOptionFeed.INDICATIVE,
        limit: Int = 1_000,
        pageToken: String? = null,
        credentials: AlpacaCredentials,
    ): AlpacaOptionSnapshotsPage = AlpacaOptionSnapshotsPage()

    suspend fun fetchOptionBars(
        symbol: String,
        range: AssetChartRange,
        limit: Int = 10_000,
        pageToken: String? = null,
        sort: AlpacaSortDirection = AlpacaSortDirection.ASC,
        startIso: String? = null,
        endIso: String? = null,
        credentials: AlpacaCredentials,
    ): AlpacaOptionBarsPage = AlpacaOptionBarsPage()

    suspend fun fetchOptionTrades(
        symbol: String,
        range: AssetChartRange,
        limit: Int = 100,
        pageToken: String? = null,
        sort: AlpacaSortDirection = AlpacaSortDirection.DESC,
        startIso: String? = null,
        endIso: String? = null,
        credentials: AlpacaCredentials,
    ): AlpacaOptionTradesPage = AlpacaOptionTradesPage()

    suspend fun fetchLatestOptionTrades(
        symbols: List<String>,
        feed: AlpacaOptionFeed = AlpacaOptionFeed.INDICATIVE,
        credentials: AlpacaCredentials,
    ): Map<String, AlpacaOptionTrade> = emptyMap()
}

/**
 * Direct Alpaca REST client built on Ktor (`ktor-client-okhttp`) + strict `kotlinx.serialization`.
 */
class AlpacaClient(
    private val baseUrlProvider: (TradeEnvironment) -> String = { it.alpacaTradingBaseUrl },
    private val dataBaseUrlProvider: (TradeEnvironment) -> String = { VicuEndpoints.ALPACA_DATA_BASE_URL },
    okHttpClient: OkHttpClient? = null,
) : AlpacaService {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
        explicitNulls = false
    }

    private val httpClient = HttpClient(OkHttp) {
        engine {
            preconfigured = okHttpClient ?: OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .build()
        }
    }

    @Serializable
    private data class AlpacaErrorBody(
        val code: JsonElement? = null,
        val message: String? = null,
    )

    @Serializable
    private data class AlpacaClockResponse(
        val clocks: List<AlpacaClockPayload> = emptyList(),
    ) {
        @Serializable
        data class AlpacaClockPayload(
            @SerialName("is_market_day") val isMarketDay: Boolean = false,
            val market: MarketInfo,
            val timestamp: String? = null,
            @SerialName("next_market_open") val nextOpen: String? = null,
            @SerialName("next_market_close") val nextClose: String? = null,
            val phase: String? = null,
            @SerialName("phase_until") val phaseUntil: String? = null,
        ) {
            @Serializable
            data class MarketInfo(val acronym: String = "")

            fun toClock(): AlpacaClock = AlpacaClock(
                timestamp = timestamp,
                isMarketDay = isMarketDay,
                isOpen = phase == "open",
                nextOpen = nextOpen,
                nextClose = nextClose,
                phase = phase,
                phaseUntil = phaseUntil,
            )
        }
    }

    @Serializable
    private data class AlpacaCalendarResponse(val calendar: List<AlpacaCalendarDay> = emptyList())

    @Serializable
    private data class AlpacaPortfolioHistoryDto(
        val timestamp: List<Long>? = null,
        val equity: List<JsonElement?>? = null,
        @SerialName("profit_loss") val profitLoss: List<JsonElement?>? = null,
        @SerialName("profit_loss_pct") val profitLossPct: List<JsonElement?>? = null,
    ) {
        fun toPoints(): List<PortfolioHistoryPoint> {
            val tsList = timestamp ?: return emptyList()
            val eqList = equity ?: return emptyList()
            val map = sortedMapOf<Long, PortfolioHistoryPoint>()
            val count = minOf(tsList.size, eqList.size)
            for (i in 0 until count) {
                val eq = (eqList[i] as? JsonPrimitive)?.content?.toBigDecimalOrNull() ?: continue
                val ts = tsList[i]
                val pl = (profitLoss?.getOrNull(i) as? JsonPrimitive)?.content?.toBigDecimalOrNull()
                val plPct = (profitLossPct?.getOrNull(i) as? JsonPrimitive)?.content?.toBigDecimalOrNull()
                map[ts] = PortfolioHistoryPoint(
                    timestampEpochSeconds = ts,
                    equity = eq,
                    profitLoss = pl,
                    profitLossPercent = plPct,
                )
            }
            return map.values.toList()
        }
    }

    override suspend fun testConnection(credentials: AlpacaCredentials) {
        fetchAccount(credentials)
    }

    override suspend fun fetchAccount(credentials: AlpacaCredentials): AlpacaAccount =
        getJson(VicuApiPaths.AlpacaTrading.ACCOUNT, credentials)

    override suspend fun fetchPositions(credentials: AlpacaCredentials): List<AlpacaPosition> =
        getJson(VicuApiPaths.AlpacaTrading.POSITIONS, credentials)

    override suspend fun fetchOpenPosition(symbolOrAssetId: String, credentials: AlpacaCredentials): AlpacaPosition? {
        return try {
            getJson(VicuApiPaths.AlpacaTrading.position(symbolOrAssetId), credentials)
        } catch (err: ApiClientError.RequestFailed) {
            if (err.statusCode == 404) null else throw err
        }
    }

    override suspend fun fetchAsset(symbolOrAssetId: String, credentials: AlpacaCredentials): AlpacaAsset =
        getJson(VicuApiPaths.AlpacaTrading.asset(symbolOrAssetId), credentials)

    override suspend fun fetchClock(credentials: AlpacaCredentials): AlpacaClock {
        val resp: AlpacaClockResponse = getJson(
            path = VicuApiPaths.AlpacaTrading.MARKET_CLOCK,
            credentials = credentials,
            queryParams = mapOf("markets" to "NYSE,NASDAQ"),
        )
        val nyse = resp.clocks.firstOrNull { it.market.acronym == "NYSE" }
            ?: resp.clocks.firstOrNull()
            ?: throw ApiClientError.DecodingFailed("AlpacaClockResponse", "Missing NYSE clock")
        return nyse.toClock()
    }

    override suspend fun fetchMarketSchedule(
        startDate: String?,
        endDate: String?,
        credentials: AlpacaCredentials,
    ): BrokerMarketSchedule {
        val start = startDate?.takeIf { it.isNotBlank() } ?: LocalDate.now(ZoneOffset.UTC).minusDays(1).toString()
        val end = endDate?.takeIf { it.isNotBlank() } ?: LocalDate.now(ZoneOffset.UTC).plusDays(14).toString()
        val clock = fetchClock(credentials)
        val calResp: AlpacaCalendarResponse = getJson(
            path = VicuApiPaths.AlpacaTrading.marketCalendar("NYSE"),
            credentials = credentials,
            queryParams = mapOf("start" to start, "end" to end),
        )
        return BrokerMarketSchedule(clock = clock, calendar = calResp.calendar, overnightCalendar = emptyList())
    }

    override suspend fun fetchPortfolioHistory(
        range: PortfolioHistoryRange,
        accountCreatedAt: String?,
        credentials: AlpacaCredentials,
    ): List<PortfolioHistoryPoint> {
        val query = when (range) {
            PortfolioHistoryRange.ONE_DAY -> mapOf(
                "period" to "1D",
                "timeframe" to "5Min",
                "intraday_reporting" to "continuous",
            )
            PortfolioHistoryRange.ONE_WEEK -> mapOf(
                "period" to "1W",
                "timeframe" to "1H",
                "intraday_reporting" to "continuous",
                "pnl_reset" to "no_reset",
            )
            else -> {
                val (startSec, endSec) = range.calendarWindowEpochSeconds()
                val fmt = DateTimeFormatter.ISO_OFFSET_DATE_TIME
                val ny = java.time.ZoneId.of("America/New_York")
                mapOf(
                    "start" to java.time.Instant.ofEpochSecond(startSec).atZone(ny).format(fmt),
                    "end" to java.time.Instant.ofEpochSecond(endSec).atZone(ny).format(fmt),
                    "timeframe" to "1D",
                    "pnl_reset" to "no_reset",
                )
            }
        }
        val dto: AlpacaPortfolioHistoryDto = getJson(
            path = VicuApiPaths.AlpacaTrading.PORTFOLIO_HISTORY,
            credentials = credentials,
            queryParams = query,
        )
        return dto.toPoints()
    }

    override suspend fun fetchRecentOrders(credentials: AlpacaCredentials): List<AlpacaOrder> =
        getJson(
            path = VicuApiPaths.AlpacaTrading.ORDERS,
            credentials = credentials,
            queryParams = mapOf("status" to "all", "limit" to "50", "direction" to "desc"),
        )

    override suspend fun fetchOrder(
        orderId: String,
        nested: Boolean,
        credentials: AlpacaCredentials,
    ): AlpacaOrder = getJson(
        path = VicuApiPaths.AlpacaTrading.order(orderId),
        credentials = credentials,
        queryParams = if (nested) mapOf("nested" to "true") else emptyMap(),
    )

    override suspend fun submitOrder(
        draft: OrderDraft,
        clientOrderId: String?,
        credentials: AlpacaCredentials,
    ): AlpacaOrder = executeOrderMutation {
        val payload = draft.requestPayload(clientOrderId)
        postJson(
            path = VicuApiPaths.AlpacaTrading.ORDERS,
            bodyText = json.encodeToString(payload),
            credentials = credentials,
        )
    }

    override suspend fun replaceOrder(
        orderId: String,
        request: AlpacaReplaceOrderRequest,
        credentials: AlpacaCredentials,
    ): AlpacaOrder = executeOrderMutation {
        patchJson(
            path = VicuApiPaths.AlpacaTrading.order(orderId),
            bodyText = json.encodeToString(request),
            credentials = credentials,
        )
    }

    override suspend fun cancelOrder(orderId: String, credentials: AlpacaCredentials) = executeOrderMutation {
        val url = "${baseUrlProvider(credentials.environment).trimEnd('/')}/${VicuApiPaths.AlpacaTrading.order(orderId)}"
        val response = executeSafe {
            httpClient.delete(url) {
                header("APCA-API-KEY-ID", credentials.keyId)
                header("APCA-API-SECRET-KEY", credentials.secretKey)
                header("Accept", "application/json")
            }
        }
        validateResponse(response)
        Unit
    }

    override suspend fun fetchAccountActivities(
        activityTypes: List<String>,
        pageToken: String?,
        pageSize: Int,
        credentials: AlpacaCredentials,
    ): AlpacaAccountActivitiesPage {
        val params = linkedMapOf(
            "direction" to "desc",
            "page_size" to pageSize.coerceIn(1, 100).toString(),
        )
        val joinedTypes = activityTypes.map { it.trim().uppercase() }.filter { it.isNotEmpty() }
        if (joinedTypes.isNotEmpty()) {
            params["activity_types"] = joinedTypes.joinToString(",")
        }
        if (!pageToken.isNullOrBlank()) {
            params["page_token"] = pageToken.trim()
        }
        val items: List<AlpacaAccountActivity> = getJson(
            path = VicuApiPaths.AlpacaTrading.ACCOUNT_ACTIVITIES,
            credentials = credentials,
            queryParams = params,
        )
        val next = if (items.size >= pageSize) items.lastOrNull()?.id else null
        return AlpacaAccountActivitiesPage(items = items, nextPageToken = next)
    }

    override suspend fun fetchAssets(
        status: String,
        assetClass: String,
        credentials: AlpacaCredentials,
    ): List<SearchableAssetRecord> {
        val assets: List<AlpacaAsset> = getJson(
            path = VicuApiPaths.AlpacaTrading.ASSETS,
            credentials = credentials,
            queryParams = mapOf(
                "status" to status,
                "asset_class" to assetClass,
            ),
        )
        return assets.asSequence()
            .filter { it.tradable != false && it.symbol.isNotBlank() }
            .map { asset ->
                SearchableAssetRecord(
                    symbol = asset.symbol.trim().uppercase(),
                    name = asset.name?.trim().orEmpty(),
                    exchange = asset.exchange?.trim().orEmpty(),
                    assetClass = asset.assetClass ?: assetClass,
                    tradable = asset.tradable ?: true,
                    marginable = asset.marginable ?: false,
                    shortable = asset.shortable ?: false,
                    fractionable = asset.fractionable ?: false,
                    easyToBorrow = asset.easyToBorrow ?: false,
                    attributes = asset.attributes.orEmpty(),
                )
            }
            .toList()
    }

    @Serializable
    private data class AlpacaTradeDto(
        val t: String? = null,
        val p: JsonElement? = null,
        val s: JsonElement? = null,
        val x: String? = null,
        val c: List<String> = emptyList(),
        val z: String? = null,
    ) {
        fun toDomain(): AlpacaStockTrade? {
            val price = parseJsonBigDecimal(p) ?: return null
            return AlpacaStockTrade(
                timestamp = t,
                price = price,
                size = parseJsonBigDecimal(s),
                exchange = x,
                conditions = c,
                tape = z,
            )
        }
    }

    @Serializable
    private data class AlpacaQuoteDto(
        val t: String? = null,
        val ax: String? = null,
        val ap: JsonElement? = null,
        @SerialName("as") val askSize: JsonElement? = null,
        val bx: String? = null,
        val bp: JsonElement? = null,
        val bs: JsonElement? = null,
        val c: List<String> = emptyList(),
        val z: String? = null,
    ) {
        fun toDomain(): AlpacaStockQuote = AlpacaStockQuote(
            timestamp = t,
            askExchange = ax,
            askPrice = parseJsonBigDecimal(ap),
            askSize = parseJsonBigDecimal(askSize),
            bidExchange = bx,
            bidPrice = parseJsonBigDecimal(bp),
            bidSize = parseJsonBigDecimal(bs),
            conditions = c,
            tape = z,
        )
    }

    @Serializable
    private data class AlpacaBarDto(
        val t: String? = null,
        val o: JsonElement? = null,
        val h: JsonElement? = null,
        val l: JsonElement? = null,
        val c: JsonElement? = null,
        val v: JsonElement? = null,
        val vw: JsonElement? = null,
        val n: Long? = null,
    ) {
        fun toDomain(): AlpacaMarketBar = AlpacaMarketBar(
            timestamp = t,
            open = parseJsonBigDecimal(o),
            high = parseJsonBigDecimal(h),
            low = parseJsonBigDecimal(l),
            close = parseJsonBigDecimal(c),
            volume = parseJsonBigDecimal(v),
            vwap = parseJsonBigDecimal(vw),
            tradeCount = n,
        )
    }

    @Serializable
    private data class AlpacaSnapshotDto(
        val latestTrade: AlpacaTradeDto? = null,
        val latestQuote: AlpacaQuoteDto? = null,
        val minuteBar: AlpacaBarDto? = null,
        val dailyBar: AlpacaBarDto? = null,
        val prevDailyBar: AlpacaBarDto? = null,
    ) {
        fun toDomain(symbol: String): AlpacaStockSnapshot = AlpacaStockSnapshot(
            symbol = symbol.trim().uppercase(),
            latestTrade = latestTrade?.toDomain(),
            latestQuote = latestQuote?.toDomain(),
            minuteBar = minuteBar?.toDomain(),
            dailyBar = dailyBar?.toDomain(),
            prevDailyBar = prevDailyBar?.toDomain(),
            updatedAtIso = latestTrade?.t ?: minuteBar?.t ?: dailyBar?.t,
        )
    }

    @Serializable
    private data class MostActivesResponseDto(
        @SerialName("most_actives") val mostActives: List<MostActiveItemDto> = emptyList(),
    ) {
        @Serializable
        data class MostActiveItemDto(
            val symbol: String = "",
            val volume: JsonElement? = null,
            @SerialName("trade_count") val tradeCount: Long? = null,
        )
    }

    @Serializable
    private data class MarketMoversResponseDto(
        val gainers: List<MoverItemDto> = emptyList(),
        val losers: List<MoverItemDto> = emptyList(),
    ) {
        @Serializable
        data class MoverItemDto(
            val symbol: String = "",
            val price: JsonElement? = null,
            val change: JsonElement? = null,
            @SerialName("percent_change") val percentChange: JsonElement? = null,
        ) {
            fun toDomain(): MarketMover? {
                val p = parseJsonBigDecimal(price) ?: return null
                val c = parseJsonBigDecimal(change) ?: BigDecimal.ZERO
                val pct = parseJsonBigDecimal(percentChange) ?: BigDecimal.ZERO
                val sym = symbol.trim().uppercase()
                if (sym.isEmpty()) return null
                return MarketMover(symbol = sym, price = p, change = c, percentChange = pct)
            }
        }
    }

    @Serializable
    private data class WatchlistCreatePayload(
        val name: String,
        val symbols: List<String>,
    )

    @Serializable
    private data class WatchlistAddSymbolPayload(
        val symbol: String,
    )

    @Serializable
    private data class AlpacaStockBarsEnvelopeDto(
        val bars: JsonElement? = null,
        @SerialName("next_page_token") val nextPageToken: String? = null,
    )

    @Serializable
    private data class AlpacaLatestBarEnvelopeDto(
        val bars: Map<String, AlpacaBarDto> = emptyMap(),
        val bar: AlpacaBarDto? = null,
    )

    @Serializable
    private data class AlpacaLatestQuotesEnvelopeDto(
        val quotes: Map<String, AlpacaQuoteDto> = emptyMap(),
    )

    @Serializable
    private data class AlpacaHistoricalQuotesEnvelopeDto(
        val quotes: JsonElement? = null,
        @SerialName("next_page_token") val nextPageToken: String? = null,
    )

    @Serializable
    private data class AlpacaLatestTradesEnvelopeDto(
        val trades: Map<String, AlpacaTradeDto> = emptyMap(),
        val trade: AlpacaTradeDto? = null,
    )

    @Serializable
    private data class AlpacaNewsItemDto(
        val id: JsonElement? = null,
        val headline: String? = null,
        val summary: String? = null,
        val author: String? = null,
        @SerialName("created_at") val createdAt: String? = null,
        @SerialName("updated_at") val updatedAt: String? = null,
        val url: String? = null,
        val symbols: List<String> = emptyList(),
        val source: String? = null,
    ) {
        fun toDomain(): AlpacaNewsArticle = AlpacaNewsArticle(
            id = (id as? JsonPrimitive)?.content ?: headline.orEmpty(),
            headline = headline,
            summary = summary,
            author = author,
            createdAt = createdAt,
            updatedAt = updatedAt,
            url = url,
            symbols = symbols,
            source = source,
        )
    }

    @Serializable
    private data class AlpacaNewsEnvelopeDto(
        val news: List<AlpacaNewsItemDto> = emptyList(),
        @SerialName("next_page_token") val nextPageToken: String? = null,
    )

    @Serializable
    private data class AlpacaOptionContractDto(
        val id: String? = null,
        val symbol: String = "",
        val name: String? = null,
        val status: String? = null,
        @SerialName("expiration_date") val expirationDate: String? = null,
        @SerialName("root_symbol") val rootSymbol: String? = null,
        @SerialName("underlying_symbol") val underlyingSymbol: String? = null,
        val type: String? = null,
        @SerialName("strike_price") val strikePrice: JsonElement? = null,
        @SerialName("open_interest") val openInterest: JsonElement? = null,
    ) {
        fun toDomain(): AlpacaOptionContract? {
            val cleanSymbol = symbol.trim().uppercase()
            if (cleanSymbol.isEmpty()) return null
            val strikeStr = (strikePrice as? JsonPrimitive)?.content?.trim()?.takeIf { it.isNotEmpty() }
            val oi = parseJsonBigDecimal(openInterest)?.toLong()
            return AlpacaOptionContract(
                contractId = id,
                symbol = cleanSymbol,
                name = name,
                status = status,
                expirationDate = expirationDate,
                rootSymbol = rootSymbol?.trim()?.uppercase(),
                underlyingSymbol = underlyingSymbol?.trim()?.uppercase(),
                type = type,
                strikePrice = strikeStr,
                openInterest = oi,
            )
        }
    }

    @Serializable
    private data class AlpacaOptionContractsResponseDto(
        @SerialName("option_contracts") val optionContracts: List<AlpacaOptionContractDto> = emptyList(),
        val contracts: List<AlpacaOptionContractDto> = emptyList(),
        @SerialName("next_page_token") val nextPageToken: String? = null,
    )

    @Serializable
    private data class AlpacaOptionTradeDto(
        val i: JsonElement? = null,
        val x: String? = null,
        val p: JsonElement? = null,
        val s: JsonElement? = null,
        val t: String? = null,
    ) {
        fun toDomain(): AlpacaOptionTrade = AlpacaOptionTrade(
            tradeId = (i as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() },
            exchange = x,
            price = parseJsonBigDecimal(p),
            size = parseJsonBigDecimal(s),
            timestamp = t,
        )
    }

    @Serializable
    private data class AlpacaOptionQuoteDto(
        val ax: String? = null,
        val ap: JsonElement? = null,
        @SerialName("as") val askSize: JsonElement? = null,
        val bx: String? = null,
        val bp: JsonElement? = null,
        val bs: JsonElement? = null,
        val t: String? = null,
    ) {
        fun toDomain(): AlpacaOptionQuote = AlpacaOptionQuote(
            askExchange = ax,
            askPrice = parseJsonBigDecimal(ap),
            askSize = parseJsonBigDecimal(askSize),
            bidExchange = bx,
            bidPrice = parseJsonBigDecimal(bp),
            bidSize = parseJsonBigDecimal(bs),
            timestamp = t,
        )
    }

    @Serializable
    private data class AlpacaOptionGreeksDto(
        val delta: JsonElement? = null,
        val gamma: JsonElement? = null,
        val rho: JsonElement? = null,
        val theta: JsonElement? = null,
        val vega: JsonElement? = null,
    ) {
        fun toDomain(): AlpacaOptionGreeks = AlpacaOptionGreeks(
            delta = parseJsonBigDecimal(delta),
            gamma = parseJsonBigDecimal(gamma),
            rho = parseJsonBigDecimal(rho),
            theta = parseJsonBigDecimal(theta),
            vega = parseJsonBigDecimal(vega),
        )
    }

    @Serializable
    private data class AlpacaOptionSnapshotPayloadDto(
        val latestTrade: AlpacaOptionTradeDto? = null,
        val latestQuote: AlpacaOptionQuoteDto? = null,
        val greeks: AlpacaOptionGreeksDto? = null,
        val impliedVolatility: JsonElement? = null,
        @SerialName("implied_volatility") val impliedVolatilitySnake: JsonElement? = null,
        @SerialName("open_interest") val openInterest: JsonElement? = null,
        val volume: JsonElement? = null,
    ) {
        fun toDomain(contractSymbol: String): AlpacaOptionSnapshot = AlpacaOptionSnapshot(
            contractSymbol = contractSymbol.trim().uppercase(),
            latestTrade = latestTrade?.toDomain(),
            latestQuote = latestQuote?.toDomain(),
            greeks = greeks?.toDomain(),
            impliedVolatility = parseJsonBigDecimal(impliedVolatility ?: impliedVolatilitySnake),
            openInterest = parseJsonBigDecimal(openInterest)?.toLong(),
            volume = parseJsonBigDecimal(volume),
        )
    }

    @Serializable
    private data class AlpacaOptionSnapshotsEnvelopeDto(
        val snapshots: Map<String, AlpacaOptionSnapshotPayloadDto> = emptyMap(),
        @SerialName("next_page_token") val nextPageToken: String? = null,
    )

    @Serializable
    private data class AlpacaOptionBarsEnvelopeDto(
        val bars: Map<String, List<AlpacaBarDto>> = emptyMap(),
        @SerialName("next_page_token") val nextPageToken: String? = null,
    )

    @Serializable
    private data class AlpacaOptionTradesEnvelopeDto(
        val trades: Map<String, List<AlpacaOptionTradeDto>> = emptyMap(),
        @SerialName("next_page_token") val nextPageToken: String? = null,
    )

    @Serializable
    private data class AlpacaLatestOptionTradesEnvelopeDto(
        val trades: Map<String, AlpacaOptionTradeDto> = emptyMap(),
    )

    override suspend fun fetchStockSnapshots(
        symbols: List<String>,
        feed: AlpacaMarketDataFeed,
        credentials: AlpacaCredentials,
    ): Map<String, AlpacaStockSnapshot> {
        val cleaned = symbols.map { it.trim().uppercase() }.filter { it.isNotEmpty() }.distinct()
        if (cleaned.isEmpty()) return emptyMap()
        val root: JsonElement = getDataJson(
            path = VicuApiPaths.AlpacaMarketData.STOCK_SNAPSHOTS,
            credentials = credentials,
            queryParams = mapOf(
                "symbols" to cleaned.joinToString(","),
                "feed" to feed.queryValue,
            ),
        )
        val rawMap: Map<String, AlpacaSnapshotDto> = when (root) {
            is JsonObject -> {
                val unwrapped = (root["snapshots"] as? JsonObject) ?: root
                unwrapped.entries.mapNotNull { (k, v) ->
                    runCatching { k to json.decodeFromJsonElement<AlpacaSnapshotDto>(v) }.getOrNull()
                }.toMap()
            }
            else -> emptyMap()
        }
        return rawMap.entries.associate { (sym, dto) ->
            val key = sym.trim().uppercase()
            key to dto.toDomain(key)
        }
    }

    override suspend fun fetchStockBars(
        symbol: String,
        timeframe: String,
        startIso: String?,
        endIso: String?,
        limit: Int,
        feed: AlpacaMarketDataFeed,
        adjustment: String,
        sort: AlpacaSortDirection,
        credentials: AlpacaCredentials,
    ): List<AlpacaMarketBar> {
        val normalized = symbol.trim().uppercase()
        if (normalized.isEmpty()) return emptyList()

        val collected = ArrayList<AlpacaMarketBar>()
        var pageToken: String? = null
        var pagesFetched = 0

        while (pagesFetched < 4) {
            val params = linkedMapOf(
                "symbols" to normalized,
                "timeframe" to timeframe,
                "limit" to limit.coerceIn(1, 10_000).toString(),
                "feed" to feed.queryValue,
                "adjustment" to adjustment,
                "sort" to sort.rawValue,
            )
            startIso?.takeIf { it.isNotBlank() }?.let { params["start"] = it }
            endIso?.takeIf { it.isNotBlank() }?.let { params["end"] = it }
            pageToken?.takeIf { it.isNotBlank() }?.let { params["page_token"] = it }

            val envelope: AlpacaStockBarsEnvelopeDto = getDataJson(
                path = VicuApiPaths.AlpacaMarketData.STOCK_BARS,
                credentials = credentials,
                queryParams = params,
            )

            val barDtos: List<AlpacaBarDto> = when (val barsEl = envelope.bars) {
                is JsonArray -> barsEl.mapNotNull {
                    runCatching { json.decodeFromJsonElement<AlpacaBarDto>(it) }.getOrNull()
                }
                is JsonObject -> {
                    val symEl = barsEl[normalized]
                        ?: barsEl.entries.firstOrNull { it.key.equals(normalized, ignoreCase = true) }?.value
                    if (symEl is JsonArray) {
                        symEl.mapNotNull {
                            runCatching { json.decodeFromJsonElement<AlpacaBarDto>(it) }.getOrNull()
                        }
                    } else {
                        emptyList()
                    }
                }
                else -> emptyList()
            }
            barDtos.forEach { collected.add(it.toDomain()) }
            pagesFetched++
            val next = envelope.nextPageToken?.takeIf { it.isNotBlank() }
            if (next == null || barDtos.isEmpty() || collected.size >= limit) break
            pageToken = next
        }
        return collected
    }

    override suspend fun fetchLatestStockBar(
        symbol: String,
        feed: AlpacaMarketDataFeed,
        credentials: AlpacaCredentials,
    ): AlpacaMarketBar? {
        val normalized = symbol.trim().uppercase()
        if (normalized.isEmpty()) return null
        val envelope: AlpacaLatestBarEnvelopeDto = getDataJson(
            path = VicuApiPaths.AlpacaMarketData.STOCK_LATEST_BARS,
            credentials = credentials,
            queryParams = mapOf(
                "symbols" to normalized,
                "feed" to feed.queryValue,
            ),
        )
        val dto = envelope.bars[normalized]
            ?: envelope.bars.entries.firstOrNull { it.key.equals(normalized, ignoreCase = true) }?.value
            ?: envelope.bar
        return dto?.toDomain()
    }

    override suspend fun fetchLatestStockQuotes(
        symbols: List<String>,
        feed: AlpacaMarketDataFeed,
        credentials: AlpacaCredentials,
    ): Map<String, AlpacaStockQuote> {
        val cleaned = symbols.map { it.trim().uppercase() }.filter { it.isNotEmpty() }.distinct()
        if (cleaned.isEmpty()) return emptyMap()
        val envelope: AlpacaLatestQuotesEnvelopeDto = getDataJson(
            path = VicuApiPaths.AlpacaMarketData.STOCK_LATEST_QUOTES,
            credentials = credentials,
            queryParams = mapOf(
                "symbols" to cleaned.joinToString(","),
                "feed" to feed.queryValue,
            ),
        )
        return envelope.quotes.entries.associate { (sym, dto) ->
            sym.trim().uppercase() to dto.toDomain()
        }
    }

    override suspend fun fetchHistoricalStockQuotes(
        symbol: String,
        startIso: String,
        endIso: String,
        limit: Int,
        pageToken: String?,
        feed: AlpacaMarketDataFeed,
        sort: AlpacaSortDirection,
        credentials: AlpacaCredentials,
    ): AlpacaStockQuotesPage {
        val normalized = symbol.trim().uppercase()
        if (normalized.isEmpty()) return AlpacaStockQuotesPage(emptyList())
        val params = linkedMapOf(
            "symbols" to normalized,
            "start" to startIso,
            "end" to endIso,
            "limit" to limit.coerceIn(1, 1000).toString(),
            "feed" to feed.queryValue,
            "sort" to sort.rawValue,
        )
        pageToken?.takeIf { it.isNotBlank() }?.let { params["page_token"] = it }
        val envelope: AlpacaHistoricalQuotesEnvelopeDto = getDataJson(
            path = VicuApiPaths.AlpacaMarketData.STOCK_QUOTES,
            credentials = credentials,
            queryParams = params,
        )
        val quoteDtos: List<AlpacaQuoteDto> = when (val quotesEl = envelope.quotes) {
            is JsonArray -> quotesEl.mapNotNull {
                runCatching { json.decodeFromJsonElement<AlpacaQuoteDto>(it) }.getOrNull()
            }
            is JsonObject -> {
                val symEl = quotesEl[normalized]
                    ?: quotesEl.entries.firstOrNull { it.key.equals(normalized, ignoreCase = true) }?.value
                if (symEl is JsonArray) {
                    symEl.mapNotNull {
                        runCatching { json.decodeFromJsonElement<AlpacaQuoteDto>(it) }.getOrNull()
                    }
                } else {
                    emptyList()
                }
            }
            else -> emptyList()
        }
        return AlpacaStockQuotesPage(
            quotes = quoteDtos.map { it.toDomain() },
            nextPageToken = envelope.nextPageToken?.takeIf { it.isNotBlank() },
        )
    }

    override suspend fun fetchLatestStockTrade(
        symbol: String,
        feed: AlpacaMarketDataFeed,
        credentials: AlpacaCredentials,
    ): AlpacaStockTrade? {
        val normalized = symbol.trim().uppercase()
        if (normalized.isEmpty()) return null
        val envelope: AlpacaLatestTradesEnvelopeDto = getDataJson(
            path = VicuApiPaths.AlpacaMarketData.STOCK_LATEST_TRADES,
            credentials = credentials,
            queryParams = mapOf(
                "symbols" to normalized,
                "feed" to feed.queryValue,
            ),
        )
        val dto = envelope.trades[normalized]
            ?: envelope.trades.entries.firstOrNull { it.key.equals(normalized, ignoreCase = true) }?.value
            ?: envelope.trade
        return dto?.toDomain()
    }

    override suspend fun fetchNews(
        symbols: List<String>,
        limit: Int,
        pageToken: String?,
        includeContent: Boolean,
        credentials: AlpacaCredentials,
    ): AlpacaNewsPage {
        val cleaned = symbols.map { it.trim().uppercase() }.filter { it.isNotEmpty() }.distinct()
        val params = linkedMapOf(
            "limit" to limit.coerceIn(1, 50).toString(),
            "include_content" to includeContent.toString(),
        )
        if (cleaned.isNotEmpty()) {
            params["symbols"] = cleaned.joinToString(",")
        }
        pageToken?.takeIf { it.isNotBlank() }?.let { params["page_token"] = it }

        val envelope: AlpacaNewsEnvelopeDto = getDataJson(
            path = VicuApiPaths.AlpacaMarketData.NEWS,
            credentials = credentials,
            queryParams = params,
        )
        return AlpacaNewsPage(
            articles = envelope.news.map { it.toDomain() },
            nextPageToken = envelope.nextPageToken?.takeIf { it.isNotBlank() },
        )
    }

    override suspend fun fetchSymbolOrders(
        symbol: String,
        afterIso: String?,
        limit: Int,
        credentials: AlpacaCredentials,
    ): List<AlpacaOrder> {
        val normalized = symbol.trim().uppercase()
        if (normalized.isEmpty()) return emptyList()
        val params = linkedMapOf(
            "status" to "all",
            "symbols" to normalized,
            "nested" to "true",
            "direction" to "desc",
            "limit" to limit.coerceIn(1, 500).toString(),
        )
        afterIso?.takeIf { it.isNotBlank() }?.let { params["after"] = it }
        return getJson(
            path = VicuApiPaths.AlpacaTrading.ORDERS,
            credentials = credentials,
            queryParams = params,
        )
    }

    override suspend fun fetchMarketIndexQuotes(
        feed: AlpacaMarketDataFeed,
        credentials: AlpacaCredentials,
    ): List<MarketIndexQuote> {
        val snapshots = fetchStockSnapshots(
            symbols = MarketIndexQuote.DEFAULT_PROXIES.map { it.first },
            feed = feed,
            credentials = credentials,
        )
        return MarketIndexQuote.DEFAULT_PROXIES.map { (sym, title) ->
            val snap = snapshots[sym]
            MarketIndexQuote(
                symbol = sym,
                indexName = title,
                price = snap?.effectivePrice,
                prevClose = snap?.referenceClose,
                change = snap?.change,
                changePercent = snap?.changePercent,
                session = snap?.session,
                effectiveTimestampIso = snap?.updatedAtIso,
                isFallbackSession = snap?.isFallbackSession ?: false,
            )
        }
    }

    override suspend fun fetchMostActiveMarketSymbols(
        by: MarketMostActiveSort,
        top: Int,
        credentials: AlpacaCredentials,
    ): List<MarketActiveSymbol> {
        val resp: MostActivesResponseDto = getDataJson(
            path = VicuApiPaths.AlpacaMarketData.MOST_ACTIVE_STOCKS,
            credentials = credentials,
            queryParams = mapOf(
                "by" to by.rawValue,
                "top" to top.coerceIn(1, 50).toString(),
            ),
        )
        return resp.mostActives
            .mapNotNull { item ->
                val sym = item.symbol.trim().uppercase()
                if (sym.isEmpty()) return@mapNotNull null
                MarketActiveSymbol(
                    symbol = sym,
                    volume = parseJsonBigDecimal(item.volume),
                    tradeCount = item.tradeCount,
                )
            }
    }

    override suspend fun fetchOptionContracts(
        underlyingSymbol: String,
        expirationDateGte: String?,
        expirationDateLte: String?,
        limit: Int,
        pageToken: String?,
        credentials: AlpacaCredentials,
    ): AlpacaOptionContractsPage {
        val normalized = underlyingSymbol.trim().uppercase()
        if (normalized.isEmpty()) return AlpacaOptionContractsPage()
        val params = linkedMapOf(
            "underlying_symbols" to normalized,
            "status" to "active",
            "limit" to limit.coerceIn(1, 10_000).toString(),
        )
        expirationDateGte?.trim()?.takeIf { it.isNotEmpty() }?.let { params["expiration_date_gte"] = it }
        expirationDateLte?.trim()?.takeIf { it.isNotEmpty() }?.let { params["expiration_date_lte"] = it }
        pageToken?.trim()?.takeIf { it.isNotEmpty() }?.let { params["page_token"] = it }

        val envelope: AlpacaOptionContractsResponseDto = getJson(
            path = VicuApiPaths.AlpacaTrading.OPTION_CONTRACTS,
            credentials = credentials,
            queryParams = params,
        )
        val raw = envelope.optionContracts.ifEmpty { envelope.contracts }
        return AlpacaOptionContractsPage(
            contracts = raw.mapNotNull { it.toDomain() },
            nextPageToken = envelope.nextPageToken?.takeIf { it.isNotBlank() },
        )
    }

    override suspend fun fetchOptionChain(
        underlyingSymbol: String,
        type: AlpacaOptionContractType?,
        expirationDate: String?,
        limit: Int,
        pageToken: String?,
        feed: AlpacaOptionFeed,
        credentials: AlpacaCredentials,
    ): AlpacaOptionChainPage {
        val normalized = underlyingSymbol.trim().uppercase()
        if (normalized.isEmpty()) return AlpacaOptionChainPage()
        val params = linkedMapOf(
            "feed" to feed.rawValue,
            "limit" to limit.coerceIn(1, 1_000).toString(),
        )
        type?.let { params["type"] = it.rawValue }
        expirationDate?.trim()?.takeIf { it.isNotEmpty() }?.let { params["expiration_date"] = it }
        pageToken?.trim()?.takeIf { it.isNotEmpty() }?.let { params["page_token"] = it }

        val envelope: AlpacaOptionSnapshotsEnvelopeDto = getDataJson(
            path = VicuApiPaths.AlpacaMarketData.optionChain(normalized),
            credentials = credentials,
            queryParams = params,
        )
        return AlpacaOptionChainPage(
            snapshots = envelope.snapshots.entries.map { (sym, payload) -> payload.toDomain(sym) },
            nextPageToken = envelope.nextPageToken?.takeIf { it.isNotBlank() },
        )
    }

    override suspend fun fetchOptionSnapshots(
        symbols: List<String>,
        feed: AlpacaOptionFeed,
        limit: Int,
        pageToken: String?,
        credentials: AlpacaCredentials,
    ): AlpacaOptionSnapshotsPage {
        val cleaned = symbols.map { it.trim().uppercase() }.filter { it.isNotEmpty() }.distinct()
        if (cleaned.isEmpty()) return AlpacaOptionSnapshotsPage()
        val params = linkedMapOf(
            "symbols" to cleaned.joinToString(","),
            "feed" to feed.rawValue,
            "limit" to limit.coerceIn(1, 1_000).toString(),
        )
        pageToken?.trim()?.takeIf { it.isNotEmpty() }?.let { params["page_token"] = it }

        val envelope: AlpacaOptionSnapshotsEnvelopeDto = getDataJson(
            path = VicuApiPaths.AlpacaMarketData.OPTION_SNAPSHOTS,
            credentials = credentials,
            queryParams = params,
        )
        return AlpacaOptionSnapshotsPage(
            snapshots = envelope.snapshots.entries.map { (sym, payload) -> payload.toDomain(sym) },
            nextPageToken = envelope.nextPageToken?.takeIf { it.isNotBlank() },
        )
    }

    override suspend fun fetchOptionBars(
        symbol: String,
        range: AssetChartRange,
        limit: Int,
        pageToken: String?,
        sort: AlpacaSortDirection,
        startIso: String?,
        endIso: String?,
        credentials: AlpacaCredentials,
    ): AlpacaOptionBarsPage {
        val normalized = symbol.trim().uppercase()
        if (normalized.isEmpty()) return AlpacaOptionBarsPage()
        val (defaultStart, defaultEnd) = OptionHistoricalWindow.startAndEndIso(range)
        val params = linkedMapOf(
            "symbols" to normalized,
            "timeframe" to range.timeframe,
            "start" to (startIso?.takeIf { it.isNotBlank() } ?: defaultStart),
            "end" to (endIso?.takeIf { it.isNotBlank() } ?: defaultEnd),
            "limit" to limit.coerceIn(1, 10_000).toString(),
            "sort" to sort.rawValue,
        )
        pageToken?.trim()?.takeIf { it.isNotEmpty() }?.let { params["page_token"] = it }

        val envelope: AlpacaOptionBarsEnvelopeDto = getDataJson(
            path = VicuApiPaths.AlpacaMarketData.OPTION_BARS,
            credentials = credentials,
            queryParams = params,
        )
        val rawBars = envelope.bars[normalized]
            ?: envelope.bars.entries.firstOrNull { it.key.equals(normalized, ignoreCase = true) }?.value
            ?: emptyList()
        return AlpacaOptionBarsPage(
            bars = rawBars.map { it.toDomain() },
            nextPageToken = envelope.nextPageToken?.takeIf { it.isNotBlank() },
        )
    }

    override suspend fun fetchOptionTrades(
        symbol: String,
        range: AssetChartRange,
        limit: Int,
        pageToken: String?,
        sort: AlpacaSortDirection,
        startIso: String?,
        endIso: String?,
        credentials: AlpacaCredentials,
    ): AlpacaOptionTradesPage {
        val normalized = symbol.trim().uppercase()
        if (normalized.isEmpty()) return AlpacaOptionTradesPage()
        val (defaultStart, defaultEnd) = OptionHistoricalWindow.startAndEndIso(range)
        val params = linkedMapOf(
            "symbols" to normalized,
            "start" to (startIso?.takeIf { it.isNotBlank() } ?: defaultStart),
            "end" to (endIso?.takeIf { it.isNotBlank() } ?: defaultEnd),
            "limit" to limit.coerceIn(1, 10_000).toString(),
            "sort" to sort.rawValue,
        )
        pageToken?.trim()?.takeIf { it.isNotEmpty() }?.let { params["page_token"] = it }

        val envelope: AlpacaOptionTradesEnvelopeDto = getDataJson(
            path = VicuApiPaths.AlpacaMarketData.OPTION_TRADES,
            credentials = credentials,
            queryParams = params,
        )
        val rawTrades = envelope.trades[normalized]
            ?: envelope.trades.entries.firstOrNull { it.key.equals(normalized, ignoreCase = true) }?.value
            ?: emptyList()
        return AlpacaOptionTradesPage(
            trades = rawTrades.map { it.toDomain() },
            nextPageToken = envelope.nextPageToken?.takeIf { it.isNotBlank() },
        )
    }

    override suspend fun fetchLatestOptionTrades(
        symbols: List<String>,
        feed: AlpacaOptionFeed,
        credentials: AlpacaCredentials,
    ): Map<String, AlpacaOptionTrade> {
        val cleaned = symbols.map { it.trim().uppercase() }.filter { it.isNotEmpty() }.distinct()
        if (cleaned.isEmpty()) return emptyMap()
        val envelope: AlpacaLatestOptionTradesEnvelopeDto = getDataJson(
            path = VicuApiPaths.AlpacaMarketData.OPTION_LATEST_TRADES,
            credentials = credentials,
            queryParams = mapOf(
                "symbols" to cleaned.joinToString(","),
                "feed" to feed.rawValue,
            ),
        )
        return envelope.trades.entries.associate { (sym, dto) ->
            sym.trim().uppercase() to dto.toDomain()
        }
    }

    override suspend fun fetchMarketOverview(
        feed: AlpacaMarketDataFeed,
        credentials: AlpacaCredentials,
    ): MarketOverview = coroutineScope {
        val byTradesDeferred = async {
            runCatching { fetchMostActiveMarketSymbols(MarketMostActiveSort.TRADES, 15, credentials) }
                .getOrDefault(emptyList())
        }
        val byVolumeDeferred = async {
            runCatching { fetchMostActiveMarketSymbols(MarketMostActiveSort.VOLUME, 15, credentials) }
                .getOrDefault(emptyList())
        }
        val moversDeferred = async {
            runCatching {
                getDataJson<MarketMoversResponseDto>(
                    path = VicuApiPaths.AlpacaMarketData.TOP_MARKET_MOVERS,
                    credentials = credentials,
                    queryParams = mapOf("market_type" to "stocks", "top" to "10"),
                )
            }.getOrNull()
        }

        val byTrades = byTradesDeferred.await()
        val byVolume = byVolumeDeferred.await()
        val movers = moversDeferred.await()

        val activeSymbols = (byTrades.map { it.symbol } + byVolume.map { it.symbol } + FALLBACK_LEADER_SYMBOLS)
            .distinct()
            .take(30)
        val snapshots = runCatching { fetchStockSnapshots(activeSymbols, feed, credentials) }
            .getOrDefault(emptyMap())

        val enrichedTrades = byTrades.map { item ->
            val snap = snapshots[item.symbol]
            item.copy(
                lastPrice = snap?.effectivePrice ?: item.lastPrice,
                changePercent = snap?.changePercent ?: item.changePercent,
            )
        }
        val enrichedVolume = byVolume.map { item ->
            val snap = snapshots[item.symbol]
            item.copy(
                lastPrice = snap?.effectivePrice ?: item.lastPrice,
                changePercent = snap?.changePercent ?: item.changePercent,
            )
        }

        MarketOverview(
            feed = feed,
            gainers = movers?.gainers.orEmpty().mapNotNull { it.toDomain() },
            losers = movers?.losers.orEmpty().mapNotNull { it.toDomain() },
            mostActivesByTrades = enrichedTrades,
            mostActivesByVolume = enrichedVolume,
            snapshotsBySymbol = snapshots,
            fetchedAtEpochMillis = System.currentTimeMillis(),
        )
    }

    override suspend fun fetchWatchlists(credentials: AlpacaCredentials): List<AlpacaWatchlist> = coroutineScope {
        val summaries: List<AlpacaWatchlist> = getJson(
            path = VicuApiPaths.AlpacaTrading.WATCHLISTS,
            credentials = credentials,
        )
        if (summaries.isEmpty()) return@coroutineScope emptyList()
        summaries.map { summary ->
            async {
                if (!summary.assets.isNullOrEmpty()) {
                    summary
                } else {
                    fetchWatchlist(summary.id, credentials)
                }
            }
        }.awaitAll()
    }

    override suspend fun fetchWatchlist(watchlistId: String, credentials: AlpacaCredentials): AlpacaWatchlist =
        getJson(
            path = VicuApiPaths.AlpacaTrading.watchlist(watchlistId),
            credentials = credentials,
        )

    override suspend fun createWatchlist(
        name: String,
        symbols: List<String>,
        credentials: AlpacaCredentials,
    ): AlpacaWatchlist {
        val payload = WatchlistCreatePayload(
            name = name.trim(),
            symbols = symbols.map { it.trim().uppercase() }.filter { it.isNotEmpty() }.distinct(),
        )
        return postJson(
            path = VicuApiPaths.AlpacaTrading.WATCHLISTS,
            bodyText = json.encodeToString(payload),
            credentials = credentials,
        )
    }

    override suspend fun updateWatchlist(
        watchlistId: String,
        name: String,
        symbols: List<String>,
        credentials: AlpacaCredentials,
    ): AlpacaWatchlist {
        val payload = WatchlistCreatePayload(
            name = name.trim(),
            symbols = symbols.map { it.trim().uppercase() }.filter { it.isNotEmpty() }.distinct(),
        )
        return putJson(
            path = VicuApiPaths.AlpacaTrading.watchlist(watchlistId),
            bodyText = json.encodeToString(payload),
            credentials = credentials,
        )
    }

    override suspend fun deleteWatchlist(watchlistId: String, credentials: AlpacaCredentials) {
        val url = "${baseUrlProvider(credentials.environment).trimEnd('/')}/${VicuApiPaths.AlpacaTrading.watchlist(watchlistId)}"
        val response = executeSafe {
            httpClient.delete(url) {
                header("APCA-API-KEY-ID", credentials.keyId)
                header("APCA-API-SECRET-KEY", credentials.secretKey)
                header("Accept", "application/json")
            }
        }
        validateResponse(response)
    }

    override suspend fun addWatchlistSymbol(
        watchlistId: String,
        symbol: String,
        credentials: AlpacaCredentials,
    ): AlpacaWatchlist {
        val payload = WatchlistAddSymbolPayload(symbol = symbol.trim().uppercase())
        return postJson(
            path = VicuApiPaths.AlpacaTrading.watchlist(watchlistId),
            bodyText = json.encodeToString(payload),
            credentials = credentials,
        )
    }

    override suspend fun removeWatchlistSymbol(
        watchlistId: String,
        symbol: String,
        credentials: AlpacaCredentials,
    ): AlpacaWatchlist {
        val url = "${baseUrlProvider(credentials.environment).trimEnd('/')}/${VicuApiPaths.AlpacaTrading.watchlistSymbol(watchlistId, symbol.trim().uppercase())}"
        val response = executeSafe {
            httpClient.delete(url) {
                header("APCA-API-KEY-ID", credentials.keyId)
                header("APCA-API-SECRET-KEY", credentials.secretKey)
                header("Accept", "application/json")
            }
        }
        val bytes = validateResponse(response)
        return json.decodeFromString(bytes.toString(Charsets.UTF_8))
    }

    private suspend inline fun <reified T> getDataJson(
        path: String,
        credentials: AlpacaCredentials,
        queryParams: Map<String, String> = emptyMap(),
    ): T {
        val base = dataBaseUrlProvider(credentials.environment).trimEnd('/')
        val url = "$base/${path.trimStart('/')}"
        val response = executeSafe {
            httpClient.get(url) {
                header("APCA-API-KEY-ID", credentials.keyId)
                header("APCA-API-SECRET-KEY", credentials.secretKey)
                header("Accept", "application/json")
                queryParams.forEach { (k, v) -> parameter(k, v) }
            }
        }
        val bytes = validateResponse(response)
        val text = bytes.toString(Charsets.UTF_8)
        return try {
            json.decodeFromString(text)
        } catch (err: Throwable) {
            throw ApiClientError.DecodingFailed(T::class.simpleName ?: "Unknown", err.message ?: "decode error")
        }
    }

    private suspend inline fun <reified T> postJson(
        path: String,
        bodyText: String,
        credentials: AlpacaCredentials,
    ): T {
        val base = baseUrlProvider(credentials.environment).trimEnd('/')
        val url = "$base/${path.trimStart('/')}"
        val response = executeSafe {
            httpClient.post(url) {
                header("APCA-API-KEY-ID", credentials.keyId)
                header("APCA-API-SECRET-KEY", credentials.secretKey)
                header("Accept", "application/json")
                contentType(ContentType.Application.Json)
                setBody(bodyText)
            }
        }
        val bytes = validateResponse(response)
        return try {
            json.decodeFromString(bytes.toString(Charsets.UTF_8))
        } catch (err: Throwable) {
            throw ApiClientError.DecodingFailed(T::class.simpleName ?: "Unknown", err.message ?: "decode error")
        }
    }

    private suspend inline fun <reified T> putJson(
        path: String,
        bodyText: String,
        credentials: AlpacaCredentials,
    ): T {
        val base = baseUrlProvider(credentials.environment).trimEnd('/')
        val url = "$base/${path.trimStart('/')}"
        val response = executeSafe {
            httpClient.put(url) {
                header("APCA-API-KEY-ID", credentials.keyId)
                header("APCA-API-SECRET-KEY", credentials.secretKey)
                header("Accept", "application/json")
                contentType(ContentType.Application.Json)
                setBody(bodyText)
            }
        }
        val bytes = validateResponse(response)
        return try {
            json.decodeFromString(bytes.toString(Charsets.UTF_8))
        } catch (err: Throwable) {
            throw ApiClientError.DecodingFailed(T::class.simpleName ?: "Unknown", err.message ?: "decode error")
        }
    }

    private suspend inline fun <reified T> patchJson(
        path: String,
        bodyText: String,
        credentials: AlpacaCredentials,
    ): T {
        val base = baseUrlProvider(credentials.environment).trimEnd('/')
        val url = "$base/${path.trimStart('/')}"
        val response = executeSafe {
            httpClient.patch(url) {
                header("APCA-API-KEY-ID", credentials.keyId)
                header("APCA-API-SECRET-KEY", credentials.secretKey)
                header("Accept", "application/json")
                contentType(ContentType.Application.Json)
                setBody(bodyText)
            }
        }
        val bytes = validateResponse(response)
        return try {
            json.decodeFromString(bytes.toString(Charsets.UTF_8))
        } catch (err: Throwable) {
            throw ApiClientError.DecodingFailed(T::class.simpleName ?: "Unknown", err.message ?: "decode error")
        }
    }

    private suspend inline fun <T> executeOrderMutation(block: () -> T): T {
        return try {
            block()
        } catch (err: ApiClientError.RequestFailed) {
            when (err.statusCode) {
                400, 403, 404, 422 -> throw BrokerError.BrokerRejected(err.message)
                in 500..599 -> throw BrokerError.OutcomeUnknown
                else -> throw err
            }
        } catch (_: ApiClientError.Transport) {
            throw BrokerError.OutcomeUnknown
        }
    }

    private companion object {
        private val FALLBACK_LEADER_SYMBOLS = listOf(
            "SPY", "QQQ", "DIA", "NVDA", "AAPL", "MSFT", "AMZN", "META", "GOOGL", "TSLA", "AMD", "PLTR",
        )

        fun parseJsonBigDecimal(element: JsonElement?): BigDecimal? =
            (element as? JsonPrimitive)?.content?.let { BigDecimalMath.parseFinite(it) }
    }

    private suspend inline fun <reified T> getJson(
        path: String,
        credentials: AlpacaCredentials,
        queryParams: Map<String, String> = emptyMap(),
    ): T {
        val base = baseUrlProvider(credentials.environment).trimEnd('/')
        val url = "$base/${path.trimStart('/')}"
        val response = executeSafe {
            httpClient.get(url) {
                header("APCA-API-KEY-ID", credentials.keyId)
                header("APCA-API-SECRET-KEY", credentials.secretKey)
                header("Accept", "application/json")
                queryParams.forEach { (k, v) -> parameter(k, v) }
            }
        }
        val bytes = validateResponse(response)
        val text = bytes.toString(Charsets.UTF_8)
        return try {
            json.decodeFromString(text)
        } catch (err: Throwable) {
            throw ApiClientError.DecodingFailed(T::class.simpleName ?: "Unknown", err.message ?: "decode error")
        }
    }

    private suspend inline fun executeSafe(block: () -> HttpResponse): HttpResponse =
        try {
            block()
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (err: Throwable) {
            throw ApiClientError.Transport(err.message ?: "Network request failed", err)
        }

    private suspend fun validateResponse(response: HttpResponse): ByteArray {
        val status = response.status.value
        val bytes = response.bodyAsBytes()
        if (status in 200..299) return bytes

        val rawText = bytes.toString(Charsets.UTF_8)
        val parsedMsg = runCatching { json.decodeFromString<AlpacaErrorBody>(rawText) }
            .getOrNull()
            ?.let { it.message?.takeIf { m -> m.isNotBlank() } ?: (it.code as? JsonPrimitive)?.content }
        throw ApiClientError.RequestFailed(
            statusCode = status,
            message = parsedMsg ?: rawText.ifBlank { "HTTP $status" },
        )
    }
}
