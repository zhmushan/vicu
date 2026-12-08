package com.zhmushan.vicu.feature.asset.store

import com.zhmushan.vicu.core.model.AlpacaDateParser
import com.zhmushan.vicu.core.model.AlpacaMarketBar
import com.zhmushan.vicu.core.model.AlpacaRealtimeChannel
import com.zhmushan.vicu.core.model.AlpacaStockQuote
import com.zhmushan.vicu.core.model.AlpacaStockTrade
import java.math.BigDecimal
import java.math.MathContext

/**
 * Coordinates WebSocket ticks vs REST snapshot responses to guarantee monotonic freshness
 * (`Features/AssetDetail/Store/AssetDetailRealtimeBatch.swift`), preventing older HTTP snapshot
 * responses from overwriting newer live stream prices or Level 1 quotes.
 */
data class AssetDetailRealtimeBatch(
    var latestTrade: AlpacaStockTrade? = null,
    var latestQuote: AlpacaStockQuote? = null,
    var latestMinuteBar: AlpacaMarketBar? = null,
    var latestDailyBar: AlpacaMarketBar? = null,
    var latestTradeEpochMillis: Long = Long.MIN_VALUE,
    var latestQuoteEpochMillis: Long = Long.MIN_VALUE,
    var latestBarEpochMillis: Long = Long.MIN_VALUE,
    var lastStatusCode: String? = null,
) {
    private val two = BigDecimal("2")

    fun acceptTrade(trade: AlpacaStockTrade): Boolean {
        if (trade.price <= BigDecimal.ZERO) return false
        val ms = AlpacaDateParser.parseEpochMillis(trade.timestamp)
        if (ms != null && ms < latestTradeEpochMillis) return false
        if (ms != null) latestTradeEpochMillis = ms
        latestTrade = trade
        return true
    }

    fun acceptQuote(quote: AlpacaStockQuote): Boolean {
        val ms = AlpacaDateParser.parseEpochMillis(quote.timestamp)
        if (ms != null && ms < latestQuoteEpochMillis) return false
        if (ms != null) latestQuoteEpochMillis = ms
        latestQuote = quote
        return true
    }

    fun acceptBar(channel: AlpacaRealtimeChannel, bar: AlpacaMarketBar): Boolean {
        val ms = AlpacaDateParser.parseEpochMillis(bar.timestamp)
        if (channel == AlpacaRealtimeChannel.DailyBars) {
            latestDailyBar = bar
            return true
        }
        if (ms != null && ms < latestBarEpochMillis) return false
        if (ms != null) latestBarEpochMillis = ms
        latestMinuteBar = bar
        return true
    }

    fun shouldAcceptSnapshotTrade(snapshotTimestampIso: String?): Boolean {
        if (latestTradeEpochMillis == Long.MIN_VALUE) return true
        val snapMs = AlpacaDateParser.parseEpochMillis(snapshotTimestampIso) ?: return false
        return snapMs >= latestTradeEpochMillis
    }

    fun shouldAcceptSnapshotQuote(snapshotQuoteTimestampIso: String?): Boolean {
        if (latestQuoteEpochMillis == Long.MIN_VALUE) return true
        val snapMs = AlpacaDateParser.parseEpochMillis(snapshotQuoteTimestampIso) ?: return false
        return snapMs >= latestQuoteEpochMillis
    }

    fun resolvedRealtimePrice(): Pair<BigDecimal, String?>? {
        val trade = latestTrade
        if (trade != null && trade.price > BigDecimal.ZERO) {
            return trade.price to trade.timestamp
        }
        val quote = latestQuote
        val bid = quote?.bidPrice?.takeIf { it > BigDecimal.ZERO }
        val ask = quote?.askPrice?.takeIf { it > BigDecimal.ZERO }
        val mid = when {
            bid != null && ask != null -> bid.add(ask).divide(two, MathContext.DECIMAL128)
            bid != null -> bid
            ask != null -> ask
            else -> null
        }
        if (mid != null) {
            return mid to quote?.timestamp
        }
        val barClose = latestMinuteBar?.close?.takeIf { it > BigDecimal.ZERO }
        if (barClose != null) {
            return barClose to latestMinuteBar?.timestamp
        }
        return null
    }
}
