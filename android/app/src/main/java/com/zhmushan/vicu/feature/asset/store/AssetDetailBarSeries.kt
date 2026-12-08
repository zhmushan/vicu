package com.zhmushan.vicu.feature.asset.store

import com.zhmushan.vicu.core.charts.mapper.AssetIntradaySessionMapper
import com.zhmushan.vicu.core.model.AlpacaDateParser
import com.zhmushan.vicu.core.model.AlpacaMarketBar
import java.math.BigDecimal
import kotlin.math.floor

/**
 * Pure bar-series normalizer and minute-level realtime upsert helper aligned with
 * upstream `Features/AssetDetail/Store/AssetDetailBarSeries.swift`.
 */
object AssetDetailBarSeries {

    fun normalize(
        bars: List<AlpacaMarketBar>,
        maxCount: Int = AssetIntradaySessionMapper.MAX_RETAINED_BARS,
    ): List<AlpacaMarketBar> = AssetIntradaySessionMapper.normalizedBars(bars, maxCount = maxCount)

    fun upsertBar(
        existing: List<AlpacaMarketBar>,
        incoming: AlpacaMarketBar,
        maxCount: Int = AssetIntradaySessionMapper.MAX_RETAINED_BARS,
    ): List<AlpacaMarketBar> {
        val incomingMs = AlpacaDateParser.parseEpochMillis(incoming.timestamp) ?: return existing
        val incomingMinute = floor(incomingMs / 60_000.0).toLong()

        val mutable = existing.toMutableList()
        val matchIdx = mutable.indexOfFirst { bar ->
            val ms = AlpacaDateParser.parseEpochMillis(bar.timestamp) ?: return@indexOfFirst false
            floor(ms / 60_000.0).toLong() == incomingMinute
        }
        if (matchIdx >= 0) {
            mutable[matchIdx] = incoming
        } else {
            mutable.add(incoming)
        }
        return normalize(mutable, maxCount = maxCount)
    }

    fun mergeRealtimeTick(
        existing: List<AlpacaMarketBar>,
        price: BigDecimal,
        timestampIso: String?,
        volume: BigDecimal? = null,
        maxCount: Int = AssetIntradaySessionMapper.MAX_RETAINED_BARS,
    ): List<AlpacaMarketBar> {
        if (price <= BigDecimal.ZERO) return existing
        val tickMs = AlpacaDateParser.parseEpochMillis(timestampIso) ?: return existing
        val tickMinuteMs = AssetIntradaySessionMapper.minuteTimestampMillis(tickMs)

        val lastBar = existing.lastOrNull()
        if (lastBar == null) {
            return listOf(
                AlpacaMarketBar(
                    timestamp = AlpacaDateParser.formatIsoUtc(tickMinuteMs),
                    open = price,
                    high = price,
                    low = price,
                    close = price,
                    volume = volume ?: BigDecimal.ZERO,
                ),
            )
        }

        val lastMs = AlpacaDateParser.parseEpochMillis(lastBar.timestamp) ?: return existing
        val lastMinuteMs = AssetIntradaySessionMapper.minuteTimestampMillis(lastMs)

        // Never regress intraday trailing bar on out-of-order older ticks
        if (tickMinuteMs < lastMinuteMs) return existing

        return if (tickMinuteMs == lastMinuteMs) {
            val updated = lastBar.copy(
                high = lastBar.high?.let { if (price > it) price else it } ?: price,
                low = lastBar.low?.let { if (price < it) price else it } ?: price,
                close = price,
                volume = if (volume != null && volume >= BigDecimal.ZERO) volume else lastBar.volume,
            )
            existing.dropLast(1) + updated
        } else {
            val openPrice = lastBar.close ?: price
            val appended = AlpacaMarketBar(
                timestamp = AlpacaDateParser.formatIsoUtc(tickMinuteMs),
                open = openPrice,
                high = if (openPrice > price) openPrice else price,
                low = if (openPrice < price) openPrice else price,
                close = price,
                volume = volume ?: BigDecimal.ZERO,
            )
            val combined = existing + appended
            if (combined.size > maxCount) combined.takeLast(maxCount) else combined
        }
    }
}
