package com.zhmushan.vicu.core.network.vicuserver

import com.zhmushan.vicu.core.model.AlpacaMarketBar
import com.zhmushan.vicu.core.model.AlpacaOptionChainPage
import com.zhmushan.vicu.core.model.AlpacaOptionContract
import com.zhmushan.vicu.core.model.AlpacaOptionContractType
import com.zhmushan.vicu.core.model.AlpacaOptionContractsPage
import com.zhmushan.vicu.core.model.AlpacaOptionSnapshot
import com.zhmushan.vicu.core.model.AlpacaOptionSnapshotsPage
import com.zhmushan.vicu.core.model.AlpacaOptionTrade
import com.zhmushan.vicu.core.model.AlpacaStockQuote
import com.zhmushan.vicu.core.model.AlpacaStockSnapshot
import com.zhmushan.vicu.core.model.AlpacaStockTrade
import com.zhmushan.vicu.core.model.AssetChartRange
import com.zhmushan.vicu.core.model.BigDecimalMath
import com.zhmushan.vicu.core.model.MarketIndexQuote
import com.zhmushan.vicu.core.model.MarketSessionKind
import com.zhmushan.vicu.core.model.OptionExpiration
import com.zhmushan.vicu.core.model.VicuLiveQuoteUpdate
import com.zhmushan.vicu.core.network.signing.VicuSigningAuthMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import java.math.BigDecimal

@Serializable
data class VicuStockQuoteDto(
    val symbol: String = "",
    @SerialName("lastDone") val lastDone: JsonElement? = null,
    @SerialName("last_done") val lastDoneSnake: JsonElement? = null,
    @SerialName("effectivePrice") val effectivePrice: JsonElement? = null,
    @SerialName("effective_price") val effectivePriceSnake: JsonElement? = null,
    @SerialName("prevClose") val prevClose: JsonElement? = null,
    @SerialName("prev_close") val prevCloseSnake: JsonElement? = null,
    val change: JsonElement? = null,
    @SerialName("changePercent") val changePercent: JsonElement? = null,
    @SerialName("change_percent") val changePercentSnake: JsonElement? = null,
    val volume: JsonElement? = null,
    val session: String? = null,
    val timestamp: String? = null,
    @SerialName("effectiveTimestamp") val effectiveTimestamp: String? = null,
    @SerialName("effective_timestamp") val effectiveTimestampSnake: String? = null,
    @SerialName("isFallbackSession") val isFallbackSession: Boolean? = null,
    @SerialName("is_fallback_session") val isFallbackSessionSnake: Boolean? = null,
) {
    fun toLiveQuoteUpdate(): VicuLiveQuoteUpdate {
        val resolvedLastDone = VicuProtoJson.decodeProtoBigDecimal(lastDone ?: lastDoneSnake)
        val resolvedEffective = VicuProtoJson.decodeProtoBigDecimal(effectivePrice ?: effectivePriceSnake)
            ?: resolvedLastDone
        val resolvedPrevClose = VicuProtoJson.decodeProtoBigDecimal(prevClose ?: prevCloseSnake)
        val resolvedChange = VicuProtoJson.decodeProtoBigDecimal(change)
            ?: if (resolvedEffective != null && resolvedPrevClose != null) {
                BigDecimalMath.normalizeSignedZero(resolvedEffective.subtract(resolvedPrevClose))
            } else {
                null
            }
        val resolvedPct = VicuProtoJson.decodeProtoBigDecimal(changePercent ?: changePercentSnake)
            ?: if (resolvedEffective != null && resolvedPrevClose != null) {
                BigDecimalMath.percentChange(resolvedEffective, resolvedPrevClose)
            } else {
                null
            }
        return VicuLiveQuoteUpdate(
            symbol = symbol.trim().uppercase(),
            lastDone = resolvedLastDone,
            effectivePrice = resolvedEffective,
            prevClose = resolvedPrevClose,
            change = resolvedChange,
            changePercent = resolvedPct,
            volume = VicuProtoJson.decodeProtoBigDecimal(volume),
            session = parseSession(session),
            timestampIso = timestamp,
            effectiveTimestampIso = effectiveTimestamp ?: effectiveTimestampSnake ?: timestamp,
        )
    }

    fun toIndexQuote(indexName: String): MarketIndexQuote {
        val live = toLiveQuoteUpdate()
        val effectivePrev = live.prevClose ?: if (live.effectivePrice != null && live.change != null) {
            BigDecimalMath.normalizeSignedZero(live.effectivePrice!!.subtract(live.change!!))
        } else {
            null
        }
        return MarketIndexQuote(
            symbol = live.symbol,
            indexName = indexName,
            price = live.effectivePrice ?: live.lastDone,
            prevClose = effectivePrev,
            change = live.change,
            changePercent = live.changePercent,
            session = live.session,
            effectiveTimestampIso = live.effectiveTimestampIso,
            isFallbackSession = isFallbackSession ?: isFallbackSessionSnake ?: false,
        )
    }

    companion object {
        fun parseSession(raw: String?): MarketSessionKind? {
            val clean = raw?.trim()?.lowercase().orEmpty()
            return when {
                clean.contains("overnight") -> MarketSessionKind.OVERNIGHT
                clean.contains("pre") -> MarketSessionKind.PRE_MARKET
                clean.contains("regular") || clean == "open" -> MarketSessionKind.REGULAR
                clean.contains("after") || clean.contains("post") -> MarketSessionKind.AFTER_HOURS
                else -> null
            }
        }
    }
}

data class VicuDepthLevel(
    val price: BigDecimal? = null,
    val size: BigDecimal? = null,
)

data class VicuOrderDepth(
    val symbol: String,
    val bids: List<VicuDepthLevel> = emptyList(),
    val asks: List<VicuDepthLevel> = emptyList(),
    val timestampIso: String? = null,
)

interface VicuMarketService {
    suspend fun getQuotes(symbols: List<String>): Map<String, VicuLiveQuoteUpdate>
    suspend fun getDepth(symbol: String): VicuOrderDepth
    suspend fun fetchIndexQuotes(): List<MarketIndexQuote>
    suspend fun getCandlesticks(
        symbol: String,
        range: AssetChartRange,
        count: Int = 240,
    ): List<AlpacaMarketBar> = emptyList()
    suspend fun getStockSnapshot(symbol: String): AlpacaStockSnapshot? = null

    suspend fun fetchOptionExpirations(symbol: String): List<OptionExpiration> = emptyList()

    suspend fun fetchOptionContracts(
        symbol: String,
        expirationDateGte: String? = null,
        expirationDateLte: String? = null,
    ): AlpacaOptionContractsPage = AlpacaOptionContractsPage()

    suspend fun fetchOptionChain(
        symbol: String,
        type: AlpacaOptionContractType? = null,
        expirationDate: String? = null,
        limit: Int = 100,
        pageToken: String? = null,
    ): AlpacaOptionChainPage = AlpacaOptionChainPage()

    suspend fun fetchOptionSnapshots(
        symbols: List<String>,
        limit: Int = 100,
    ): AlpacaOptionSnapshotsPage = AlpacaOptionSnapshotsPage()

    suspend fun fetchLatestOptionTrades(symbols: List<String>): Map<String, AlpacaOptionTrade> = emptyMap()
}

class VicuMarketClient(
    private val serverClient: VicuServerClient,
) : VicuMarketService {
    @Serializable
    private data class GetQuotesRequest(val symbols: List<String>)

    @Serializable
    private data class GetQuotesResponse(
        val quotes: List<VicuStockQuoteDto> = emptyList(),
    )

    @Serializable
    private data class GetDepthRequest(val symbol: String)

    @Serializable
    private data class DepthLevelDto(
        val price: JsonElement? = null,
        val size: JsonElement? = null,
        val volume: JsonElement? = null,
    )

    @Serializable
    private data class GetDepthResponse(
        val symbol: String = "",
        val bids: List<DepthLevelDto> = emptyList(),
        val asks: List<DepthLevelDto> = emptyList(),
        val timestamp: String? = null,
    )

    @Serializable
    private data class GetCandlesticksRequest(
        val symbol: String,
        val period: String,
        val count: Int,
        @SerialName("trade_session") val tradeSessionSnake: String? = null,
        val tradeSession: String? = null,
        val adjustment: String = "CANDLESTICK_ADJUSTMENT_SPLIT",
    )

    @Serializable
    private data class CandlestickDto(
        val timestamp: String? = null,
        val open: JsonElement? = null,
        val high: JsonElement? = null,
        val low: JsonElement? = null,
        val close: JsonElement? = null,
        val volume: JsonElement? = null,
    ) {
        fun toMarketBar(): AlpacaMarketBar = AlpacaMarketBar(
            timestamp = timestamp,
            open = VicuProtoJson.decodeProtoBigDecimal(open),
            high = VicuProtoJson.decodeProtoBigDecimal(high),
            low = VicuProtoJson.decodeProtoBigDecimal(low),
            close = VicuProtoJson.decodeProtoBigDecimal(close),
            volume = VicuProtoJson.decodeProtoBigDecimal(volume),
        )
    }

    @Serializable
    private data class GetCandlesticksResponse(
        val candlesticks: List<CandlestickDto> = emptyList(),
        val bars: List<CandlestickDto> = emptyList(),
    )

    @Serializable
    private data class SingleSymbolRequest(val symbol: String)

    @Serializable
    private data class GetOptionChainExpiriesResponseDto(
        val expiryDates: List<String> = emptyList(),
    )

    @Serializable
    private data class GetOptionChainRequest(
        val symbol: String,
        val expiryDate: String,
        val standardOnly: Boolean = false,
        val offset: Int = 0,
        val limit: Int = 100,
    )

    @Serializable
    private data class VicuOptionContractDto(
        val symbol: String = "",
        val occSymbol: String? = null,
        val direction: String? = null,
        val strikePrice: JsonElement? = null,
    )

    @Serializable
    private data class GetOptionChainResponseDto(
        val contracts: List<VicuOptionContractDto> = emptyList(),
        val nextOffset: Int = 0,
    )

    @Serializable
    private data class VicuOptionQuoteDto(
        val symbol: String = "",
        val occSymbol: String? = null,
        val lastDone: JsonElement? = null,
        val impliedVolatility: JsonElement? = null,
        val timestamp: String? = null,
    ) {
        fun toSnapshot(fallbackSymbol: String? = null): AlpacaOptionSnapshot {
            val occ = occSymbol?.trim()?.takeIf { it.isNotEmpty() }
                ?: fallbackSymbol?.trim()?.takeIf { it.isNotEmpty() }
                ?: symbol.trim().uppercase()
            val price = VicuProtoJson.decodeProtoBigDecimal(lastDone)?.takeIf { it > BigDecimal.ZERO }
            val iv = VicuProtoJson.decodeProtoBigDecimal(impliedVolatility)
            val trade = price?.let {
                AlpacaOptionTrade(
                    price = it,
                    timestamp = timestamp?.takeIf { ts -> ts.isNotBlank() },
                )
            }
            return AlpacaOptionSnapshot(
                contractSymbol = occ.uppercase(),
                latestTrade = trade,
                impliedVolatility = iv,
            )
        }
    }

    @Serializable
    private data class GetOptionQuotesResponseDto(
        val quotes: List<VicuOptionQuoteDto> = emptyList(),
    )

    override suspend fun getQuotes(symbols: List<String>): Map<String, VicuLiveQuoteUpdate> {
        val cleaned = symbols.map { it.trim().uppercase() }.filter { it.isNotEmpty() }.distinct()
        if (cleaned.isEmpty()) return emptyMap()
        val response: GetQuotesResponse = serverClient.post(
            path = VicuApiPaths.Market.GET_QUOTES,
            body = GetQuotesRequest(cleaned),
            auth = VicuSigningAuthMode.REQUIRED_APP_SESSION,
        )
        return response.quotes
            .map { it.toLiveQuoteUpdate() }
            .filter { it.symbol.isNotEmpty() }
            .associateBy { it.symbol }
    }

    override suspend fun getDepth(symbol: String): VicuOrderDepth {
        val normalized = symbol.trim().uppercase()
        val response: GetDepthResponse = serverClient.post(
            path = VicuApiPaths.Market.GET_DEPTH,
            body = GetDepthRequest(normalized),
            auth = VicuSigningAuthMode.REQUIRED_APP_SESSION,
        )
        return VicuOrderDepth(
            symbol = response.symbol.ifBlank { normalized }.uppercase(),
            bids = response.bids.map {
                VicuDepthLevel(
                    price = VicuProtoJson.decodeProtoBigDecimal(it.price),
                    size = VicuProtoJson.decodeProtoBigDecimal(it.size ?: it.volume),
                )
            },
            asks = response.asks.map {
                VicuDepthLevel(
                    price = VicuProtoJson.decodeProtoBigDecimal(it.price),
                    size = VicuProtoJson.decodeProtoBigDecimal(it.size ?: it.volume),
                )
            },
            timestampIso = response.timestamp,
        )
    }

    override suspend fun fetchIndexQuotes(): List<MarketIndexQuote> {
        val symbols = MarketIndexQuote.DEFAULT_PROXIES.map { it.first }
        val response: GetQuotesResponse = serverClient.post(
            path = VicuApiPaths.Market.GET_QUOTES,
            body = GetQuotesRequest(symbols),
            auth = VicuSigningAuthMode.REQUIRED_APP_SESSION,
        )
        val dtoBySymbol = response.quotes.associateBy { it.symbol.trim().uppercase() }
        return MarketIndexQuote.DEFAULT_PROXIES.map { (symbol, label) ->
            dtoBySymbol[symbol]?.toIndexQuote(label)
                ?: MarketIndexQuote(symbol = symbol, indexName = label)
        }
    }

    override suspend fun getCandlesticks(
        symbol: String,
        range: AssetChartRange,
        count: Int,
    ): List<AlpacaMarketBar> {
        val normalized = symbol.trim().uppercase()
        if (normalized.isEmpty()) return emptyList()
        val period = when (range) {
            AssetChartRange.ONE_DAY -> "5m"
            AssetChartRange.ONE_WEEK -> "15m"
            AssetChartRange.ONE_MONTH, AssetChartRange.THREE_MONTHS -> "1d"
            AssetChartRange.ONE_YEAR, AssetChartRange.ALL -> "1w"
        }
        val session = if (range == AssetChartRange.ONE_DAY) {
            "CANDLESTICK_TRADE_SESSION_ALL"
        } else {
            "CANDLESTICK_TRADE_SESSION_REGULAR"
        }
        val response: GetCandlesticksResponse = serverClient.post(
            path = VicuApiPaths.Market.GET_CANDLESTICKS,
            body = GetCandlesticksRequest(
                symbol = normalized,
                period = period,
                count = count.coerceIn(20, 1000),
                tradeSession = session,
            ),
            auth = VicuSigningAuthMode.REQUIRED_APP_SESSION,
        )
        val list = response.candlesticks.ifEmpty { response.bars }
        return list.map { it.toMarketBar() }.filter { !it.timestamp.isNullOrBlank() && it.close != null }
    }

    override suspend fun getStockSnapshot(symbol: String): AlpacaStockSnapshot? = coroutineScope {
        val normalized = symbol.trim().uppercase()
        if (normalized.isEmpty()) return@coroutineScope null
        val quoteDeferred = async { getQuotes(listOf(normalized))[normalized] }
        val depthDeferred = async(Dispatchers.IO) {
            withTimeoutOrNull(1_000L) {
                runCatching { getDepth(normalized) }.getOrNull()
            }
        }
        val quote = quoteDeferred.await() ?: return@coroutineScope null
        val depth = depthDeferred.await()

        val effectivePrice = quote.effectivePrice ?: quote.lastDone
        val bestBid = depth?.bids?.firstOrNull()
        val bestAsk = depth?.asks?.firstOrNull()
        val levelOneQuote = if (bestBid?.price != null || bestAsk?.price != null) {
            AlpacaStockQuote(
                timestamp = depth.timestampIso ?: quote.effectiveTimestampIso ?: quote.timestampIso,
                askPrice = bestAsk?.price,
                askSize = bestAsk?.size,
                bidPrice = bestBid?.price,
                bidSize = bestBid?.size,
            )
        } else {
            null
        }
        AlpacaStockSnapshot(
            symbol = normalized,
            latestTrade = effectivePrice?.let { price ->
                AlpacaStockTrade(
                    timestamp = quote.effectiveTimestampIso ?: quote.timestampIso,
                    price = price,
                )
            },
            latestQuote = levelOneQuote,
            dailyBar = effectivePrice?.let { price ->
                AlpacaMarketBar(
                    timestamp = quote.effectiveTimestampIso ?: quote.timestampIso,
                    open = quote.prevClose ?: price,
                    high = price,
                    low = price,
                    close = price,
                    volume = quote.volume,
                )
            },
            prevDailyBar = quote.prevClose?.let { prev ->
                AlpacaMarketBar(
                    timestamp = quote.timestampIso,
                    close = prev,
                )
            },
            session = quote.session,
            updatedAtIso = quote.effectiveTimestampIso ?: quote.timestampIso,
        )
    }

    override suspend fun fetchOptionExpirations(symbol: String): List<OptionExpiration> {
        val normalized = symbol.trim().uppercase()
        if (normalized.isEmpty()) return emptyList()
        val response: GetOptionChainExpiriesResponseDto = serverClient.post(
            path = VicuApiPaths.Market.GET_OPTION_CHAIN_EXPIRIES,
            body = SingleSymbolRequest(normalized),
            auth = VicuSigningAuthMode.REQUIRED_APP_SESSION,
        )
        return response.expiryDates
            .mapNotNull { OptionExpiration.parseIso(it) }
            .distinct()
            .sorted()
    }

    override suspend fun fetchOptionContracts(
        symbol: String,
        expirationDateGte: String?,
        expirationDateLte: String?,
    ): AlpacaOptionContractsPage {
        val normalized = symbol.trim().uppercase()
        if (normalized.isEmpty()) return AlpacaOptionContractsPage()
        val expirations = fetchOptionExpirations(normalized)
        val contracts = expirations
            .filter { exp ->
                val gteOk = expirationDateGte.isNullOrBlank() || exp.id >= expirationDateGte
                val lteOk = expirationDateLte.isNullOrBlank() || exp.id <= expirationDateLte
                gteOk && lteOk
            }
            .map { exp ->
                AlpacaOptionContract(
                    contractId = "$normalized-${exp.id}",
                    symbol = normalized,
                    status = "active",
                    expirationDate = exp.id,
                    rootSymbol = normalized,
                    underlyingSymbol = normalized,
                )
            }
        return AlpacaOptionContractsPage(contracts = contracts, nextPageToken = null)
    }

    override suspend fun fetchOptionChain(
        symbol: String,
        type: AlpacaOptionContractType?,
        expirationDate: String?,
        limit: Int,
        pageToken: String?,
    ): AlpacaOptionChainPage {
        val normalized = symbol.trim().uppercase()
        if (normalized.isEmpty()) return AlpacaOptionChainPage()

        val resolvedExpiry = expirationDate?.trim()?.takeIf { it.isNotEmpty() }
            ?: fetchOptionExpirations(normalized).firstOrNull()?.id
            ?: return AlpacaOptionChainPage()

        val offset = pageToken?.toIntOrNull()?.coerceAtLeast(0) ?: 0
        val chainResponse: GetOptionChainResponseDto = serverClient.post(
            path = VicuApiPaths.Market.GET_OPTION_CHAIN,
            body = GetOptionChainRequest(
                symbol = normalized,
                expiryDate = resolvedExpiry,
                standardOnly = false,
                offset = offset,
                limit = limit.coerceIn(1, 250),
            ),
            auth = VicuSigningAuthMode.REQUIRED_APP_SESSION,
        )

        val filtered = chainResponse.contracts.filter { contract ->
            when (type) {
                null -> true
                AlpacaOptionContractType.CALL -> contract.direction == "OPTION_DIRECTION_CALL"
                AlpacaOptionContractType.PUT -> contract.direction == "OPTION_DIRECTION_PUT"
            }
        }

        val quoteSymbols = filtered.take(100)
            .mapNotNull { it.symbol.trim().takeIf { s -> s.isNotEmpty() } ?: it.occSymbol?.trim()?.takeIf { s -> s.isNotEmpty() } }
            .distinct()
        val quotesBySymbol = mutableMapOf<String, VicuOptionQuoteDto>()
        if (quoteSymbols.isNotEmpty()) {
            val quotesResp = runCatching {
                serverClient.post<GetQuotesRequest, GetOptionQuotesResponseDto>(
                    path = VicuApiPaths.Market.GET_OPTION_QUOTES,
                    body = GetQuotesRequest(quoteSymbols),
                    auth = VicuSigningAuthMode.REQUIRED_APP_SESSION,
                )
            }.getOrNull()
            quotesResp?.quotes.orEmpty().forEach { q ->
                val occ = q.occSymbol?.trim()?.takeIf { it.isNotEmpty() }?.uppercase()
                val sym = q.symbol.trim().takeIf { it.isNotEmpty() }?.uppercase()
                if (occ != null) quotesBySymbol[occ] = q
                if (sym != null) quotesBySymbol[sym] = q
            }
        }

        val snapshots = filtered.mapNotNull { contract ->
            val occ = contract.occSymbol?.trim()?.takeIf { it.isNotEmpty() }?.uppercase()
                ?: contract.symbol.trim().takeIf { it.isNotEmpty() }?.uppercase()
                ?: return@mapNotNull null
            val quote = quotesBySymbol[occ] ?: quotesBySymbol[contract.symbol.trim().uppercase()]
            quote?.toSnapshot(fallbackSymbol = occ)
                ?: AlpacaOptionSnapshot(contractSymbol = occ)
        }

        val nextToken = chainResponse.nextOffset.takeIf { it > 0 }?.toString()
        return AlpacaOptionChainPage(snapshots = snapshots, nextPageToken = nextToken)
    }

    override suspend fun fetchOptionSnapshots(
        symbols: List<String>,
        limit: Int,
    ): AlpacaOptionSnapshotsPage {
        val cleaned = symbols.map { it.trim().uppercase() }.filter { it.isNotEmpty() }.distinct()
        if (cleaned.isEmpty()) return AlpacaOptionSnapshotsPage()
        val batch = cleaned.take(limit.coerceIn(1, 100))
        val response: GetOptionQuotesResponseDto = serverClient.post(
            path = VicuApiPaths.Market.GET_OPTION_QUOTES,
            body = GetQuotesRequest(batch),
            auth = VicuSigningAuthMode.REQUIRED_APP_SESSION,
        )
        return AlpacaOptionSnapshotsPage(
            snapshots = response.quotes.map { it.toSnapshot() }.filter { it.contractSymbol.isNotEmpty() },
            nextPageToken = null,
        )
    }

    override suspend fun fetchLatestOptionTrades(symbols: List<String>): Map<String, AlpacaOptionTrade> {
        val page = fetchOptionSnapshots(symbols = symbols, limit = 100)
        return page.snapshots.mapNotNull { snap ->
            snap.latestTrade?.let { trade -> snap.contractSymbol to trade }
        }.toMap()
    }
}
