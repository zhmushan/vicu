package com.zhmushan.vicu.core.network.vicuserver

import com.zhmushan.vicu.core.model.BigDecimalMath
import com.zhmushan.vicu.core.model.MarketIndexQuote
import com.zhmushan.vicu.core.model.MarketSessionKind
import com.zhmushan.vicu.core.model.VicuLiveQuoteUpdate
import com.zhmushan.vicu.core.network.signing.VicuSigningAuthMode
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
}
