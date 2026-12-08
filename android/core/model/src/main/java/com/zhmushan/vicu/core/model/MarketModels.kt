package com.zhmushan.vicu.core.model

import kotlinx.serialization.Serializable
import java.math.BigDecimal

enum class AlpacaMarketDataFeed(
    val queryValue: String,
    val streamPath: String,
) {
    IEX("iex", "v2/iex"),
    SIP("sip", "v2/sip"),
    DELAYED_SIP("delayed_sip", "v2/delayed_sip"),
    BOATS("boats", "v1beta1/boats"),
    OVERNIGHT("overnight", "v1beta1/overnight"),
    VICU_SERVER("vicu_server", "v2/iex"),
    ;

    val isOvernightFeed: Boolean
        get() = this == BOATS || this == OVERNIGHT
}

enum class MarketMostActiveSort(val rawValue: String) {
    TRADES("trades"),
    VOLUME("volume"),
}

@Serializable
data class AlpacaMarketBar(
    val timestamp: String? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val open: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val high: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val low: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val close: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val volume: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val vwap: BigDecimal? = null,
    val tradeCount: Long? = null,
)

@Serializable
data class AlpacaStockTrade(
    val timestamp: String? = null,
    @Serializable(with = BigDecimalSerializer::class)
    val price: BigDecimal,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val size: BigDecimal? = null,
    val exchange: String? = null,
    val conditions: List<String> = emptyList(),
    val tape: String? = null,
)

@Serializable
data class AlpacaStockQuote(
    val timestamp: String? = null,
    val askExchange: String? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val askPrice: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val askSize: BigDecimal? = null,
    val bidExchange: String? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val bidPrice: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val bidSize: BigDecimal? = null,
    val conditions: List<String> = emptyList(),
    val tape: String? = null,
) {
    val spread: BigDecimal?
        get() {
            val bid = bidPrice ?: return null
            val ask = askPrice ?: return null
            if (bid <= BigDecimal.ZERO || ask <= BigDecimal.ZERO) return null
            val diff = ask.subtract(bid)
            return if (diff < BigDecimal.ZERO) BigDecimal.ZERO else diff
        }
}

@Serializable
data class AlpacaStockSnapshot(
    val symbol: String,
    val latestTrade: AlpacaStockTrade? = null,
    val latestQuote: AlpacaStockQuote? = null,
    val minuteBar: AlpacaMarketBar? = null,
    val dailyBar: AlpacaMarketBar? = null,
    val prevDailyBar: AlpacaMarketBar? = null,
    val session: MarketSessionKind? = null,
    val updatedAtIso: String? = null,
    val isFallbackSession: Boolean = false,
) {
    val effectivePrice: BigDecimal?
        get() = latestTrade?.price
            ?: minuteBar?.close
            ?: dailyBar?.close
            ?: prevDailyBar?.close

    val referenceClose: BigDecimal?
        get() = prevDailyBar?.close ?: dailyBar?.open

    val change: BigDecimal?
        get() {
            val price = effectivePrice ?: return null
            val ref = referenceClose ?: return null
            return BigDecimalMath.normalizeSignedZero(price.subtract(ref))
        }

    val changePercent: BigDecimal?
        get() {
            val price = effectivePrice ?: return null
            val ref = referenceClose ?: return null
            return BigDecimalMath.percentChange(price, ref)
        }
}

@Serializable
data class MarketIndexQuote(
    val symbol: String,
    val indexName: String,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val price: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val prevClose: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val change: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val changePercent: BigDecimal? = null,
    val session: MarketSessionKind? = null,
    val effectiveTimestampIso: String? = null,
    val isFallbackSession: Boolean = false,
) {
    companion object {
        val DEFAULT_PROXIES: List<Pair<String, String>> = listOf(
            "SPY" to "S&P 500",
            "QQQ" to "Nasdaq 100",
            "DIA" to "Dow 30",
        )
    }
}

@Serializable
data class MarketMover(
    val symbol: String,
    val name: String? = null,
    @Serializable(with = BigDecimalSerializer::class)
    val price: BigDecimal,
    @Serializable(with = BigDecimalSerializer::class)
    val change: BigDecimal,
    @Serializable(with = BigDecimalSerializer::class)
    val percentChange: BigDecimal,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val volume: BigDecimal? = null,
)

@Serializable
data class MarketActiveSymbol(
    val symbol: String,
    val name: String? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val volume: BigDecimal? = null,
    val tradeCount: Long? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val lastPrice: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val changePercent: BigDecimal? = null,
)

@Serializable
data class MarketOverview(
    val feed: AlpacaMarketDataFeed = AlpacaMarketDataFeed.IEX,
    val gainers: List<MarketMover> = emptyList(),
    val losers: List<MarketMover> = emptyList(),
    val mostActivesByTrades: List<MarketActiveSymbol> = emptyList(),
    val mostActivesByVolume: List<MarketActiveSymbol> = emptyList(),
    val snapshotsBySymbol: Map<String, AlpacaStockSnapshot> = emptyMap(),
    val fetchedAtEpochMillis: Long = 0L,
    val lastUpdatedLabel: String? = null,
)

/**
 * Unified WebSocket quote event emitted by [VicuMarketStreamClient] / [AlpacaStockStreamClient].
 */
data class VicuLiveQuoteUpdate(
    val symbol: String,
    val lastDone: BigDecimal? = null,
    val effectivePrice: BigDecimal? = null,
    val prevClose: BigDecimal? = null,
    val change: BigDecimal? = null,
    val changePercent: BigDecimal? = null,
    val volume: BigDecimal? = null,
    val session: MarketSessionKind? = null,
    val timestampIso: String? = null,
    val effectiveTimestampIso: String? = null,
)

enum class AssetRealtimeConnectionStatus {
    DISCONNECTED,
    CONNECTING,
    AUTHENTICATED,
    COOLDOWN,
    FAILED,
}

sealed interface AlpacaRealtimeChannel {
    val channelName: String

    data object Trades : AlpacaRealtimeChannel {
        override val channelName: String = "trades"
    }

    data object Quotes : AlpacaRealtimeChannel {
        override val channelName: String = "quotes"
    }

    data object MinuteBars : AlpacaRealtimeChannel {
        override val channelName: String = "bars"
    }

    data object UpdatedBars : AlpacaRealtimeChannel {
        override val channelName: String = "updatedBars"
    }

    data object DailyBars : AlpacaRealtimeChannel {
        override val channelName: String = "dailyBars"
    }

    data object Statuses : AlpacaRealtimeChannel {
        override val channelName: String = "statuses"
    }
}

sealed interface AssetRealtimeEvent {
    data class Trade(val symbol: String, val trade: AlpacaStockTrade) : AssetRealtimeEvent
    data class Quote(val symbol: String, val quote: AlpacaStockQuote) : AssetRealtimeEvent
    data class Bar(
        val symbol: String,
        val channel: AlpacaRealtimeChannel,
        val bar: AlpacaMarketBar,
    ) : AssetRealtimeEvent

    data class TradingStatus(
        val symbol: String,
        val statusCode: String,
        val statusMessage: String? = null,
        val reasonCode: String? = null,
        val timestamp: String? = null,
    ) : AssetRealtimeEvent

    data class ConnectionChanged(
        val status: AssetRealtimeConnectionStatus,
        val message: String? = null,
    ) : AssetRealtimeEvent
}
