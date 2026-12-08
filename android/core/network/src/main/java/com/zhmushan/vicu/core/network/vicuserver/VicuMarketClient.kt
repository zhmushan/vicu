package com.zhmushan.vicu.core.network.vicuserver

import com.zhmushan.vicu.core.model.AlpacaMarketBar
import com.zhmushan.vicu.core.model.AlpacaStockQuote
import com.zhmushan.vicu.core.model.AlpacaStockSnapshot
import com.zhmushan.vicu.core.model.AlpacaStockTrade
import com.zhmushan.vicu.core.model.AssetChartRange
import com.zhmushan.vicu.core.model.BigDecimalMath
import com.zhmushan.vicu.core.model.MarketIndexQuote
import com.zhmushan.vicu.core.model.MarketSessionKind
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
}
