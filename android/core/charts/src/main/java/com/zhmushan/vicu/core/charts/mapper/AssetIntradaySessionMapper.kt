package com.zhmushan.vicu.core.charts.mapper

import com.zhmushan.vicu.core.charts.FinancialChartSessionBand
import com.zhmushan.vicu.core.charts.engine.DoubleDomain
import com.zhmushan.vicu.core.model.AlpacaDateParser
import com.zhmushan.vicu.core.model.AlpacaMarketBar
import com.zhmushan.vicu.core.model.AlpacaMarketDataFeed
import com.zhmushan.vicu.core.model.AlpacaStockQuote
import com.zhmushan.vicu.core.model.AlpacaStockTrade
import com.zhmushan.vicu.core.model.AssetChartRange
import com.zhmushan.vicu.core.model.AssetSessionInterval
import com.zhmushan.vicu.core.model.AssetSessionProgress
import com.zhmushan.vicu.core.model.MarketSessionKind
import com.zhmushan.vicu.core.model.activePriority
import com.zhmushan.vicu.core.model.usesLatestRegularBarsFallback
import java.math.BigDecimal
import java.math.MathContext
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

data class AssetParsedMarketBar(
    val bar: AlpacaMarketBar,
    val epochMillis: Long,
    val minuteKey: Long,
) {
    companion object {
        fun from(bar: AlpacaMarketBar): AssetParsedMarketBar? {
            val epochMillis = AlpacaDateParser.parseEpochMillis(bar.timestamp) ?: return null
            return AssetParsedMarketBar(
                bar = bar,
                epochMillis = epochMillis,
                minuteKey = floor(epochMillis / 60_000.0).toLong(),
            )
        }
    }
}

data class AssetChartInputBar(
    val bar: AlpacaMarketBar,
    val epochMillis: Long?,
    val xPosition: Double,
    val session: MarketSessionKind? = null,
)

data class AssetChartRenderInput(
    val bars: List<AssetChartInputBar>,
    val xDomain: DoubleDomain?,
    val priceChangeBaseline: BigDecimal?,
    val sessionBands: List<FinancialChartSessionBand> = emptyList(),
)

data class AssetIntradaySessionContext(
    val symbol: String,
    val feed: AlpacaMarketDataFeed,
    val sessionProgress: AssetSessionProgress? = null,
    val latestTrade: AlpacaStockTrade? = null,
    val quote: AlpacaStockQuote? = null,
    val latestOvernightBar: AlpacaMarketBar? = null,
    val overnightSupplementEntries: List<AssetParsedMarketBar> = emptyList(),
)

/**
 * Pure, testable mapper that translates raw Alpaca bars + intraday session schedules
 * into normalized, pre-parsed chart inputs (`Features/AssetDetail/Chart/AssetIntradaySessionMapper.swift`).
 */
object AssetIntradaySessionMapper {
    const val ONE_DAY_CHART_SLOT_DURATION_MS = 5 * 60_000L
    const val MAX_RETAINED_BARS = 900
    const val MAX_OVERNIGHT_SUPPLEMENT_BARS = 300

    private val nyZone: ZoneId = ZoneId.of("America/New_York")
    private val TWO = BigDecimal("2")

    fun makeRenderInput(
        sourceBars: List<AlpacaMarketBar>,
        range: AssetChartRange,
        priceChangeBaseline: BigDecimal?,
        context: AssetIntradaySessionContext,
    ): AssetChartRenderInput = makeRenderInputFromParsed(
        parsedSource = preParseBars(sourceBars),
        range = range,
        priceChangeBaseline = priceChangeBaseline,
        context = context,
    )

    fun makeRenderInputFromParsed(
        parsedSource: List<AssetParsedMarketBar>,
        range: AssetChartRange,
        priceChangeBaseline: BigDecimal?,
        context: AssetIntradaySessionContext,
    ): AssetChartRenderInput {
        val attachSessions = range == AssetChartRange.ONE_DAY
        val indexedSourceBars = indexedInputBars(parsedSource, attachSessions = attachSessions)

        if (range != AssetChartRange.ONE_DAY) {
            return AssetChartRenderInput(
                bars = indexedSourceBars,
                xDomain = null,
                priceChangeBaseline = priceChangeBaseline,
                sessionBands = emptyList(),
            )
        }

        if (context.feed != AlpacaMarketDataFeed.OVERNIGHT) {
            extendedSessionFallbackInput(
                parsedBars = parsedSource,
                priceChangeBaseline = priceChangeBaseline,
                context = context,
            )?.let { return it }

            activeSessionInput(
                parsedBars = parsedSource,
                priceChangeBaseline = priceChangeBaseline,
                context = context,
            )?.let { return it }

            return AssetChartRenderInput(
                bars = indexedSourceBars,
                xDomain = null,
                priceChangeBaseline = priceChangeBaseline,
                sessionBands = buildSessionBands(indexedSourceBars),
            )
        }

        val overnightBars = overnightChartBars(
            referenceBar = parsedSource.lastOrNull(),
            context = context,
        )
        val latestOvernightDate = overnightBars.lastOrNull()?.epochMillis
        if (overnightBars.isEmpty() || latestOvernightDate == null) {
            return AssetChartRenderInput(
                bars = indexedSourceBars,
                xDomain = null,
                priceChangeBaseline = priceChangeBaseline,
                sessionBands = buildSessionBands(indexedSourceBars),
            )
        }

        val overnightKeys = overnightBars.mapTo(HashSet()) { it.minuteKey }
        val dedupedSource = parsedSource.filterNot { it.minuteKey in overnightKeys }
        val sourceInputBars = indexedInputBars(dedupedSource, attachSessions = true)
        val sourceCount = sourceInputBars.size

        val overnightInputBars = overnightBars.map { parsedBar ->
            AssetChartInputBar(
                bar = parsedBar.bar,
                epochMillis = parsedBar.epochMillis,
                xPosition = overnightLatestXPosition(
                    epochMillis = parsedBar.epochMillis,
                    sourceCount = sourceCount,
                    sessionProgress = context.sessionProgress,
                ),
                session = MarketSessionKind.OVERNIGHT,
            )
        }

        val latestXPosition = overnightInputBars.lastOrNull()?.xPosition
            ?: return AssetChartRenderInput(
                bars = indexedSourceBars,
                xDomain = null,
                priceChangeBaseline = priceChangeBaseline,
                sessionBands = buildSessionBands(indexedSourceBars),
            )

        val xDomain = overnightXDomain(
            epochMillis = latestOvernightDate,
            sourceCount = sourceCount,
            latestXPosition = latestXPosition,
            sessionProgress = context.sessionProgress,
        )
        val combined = sourceInputBars + overnightInputBars
        return AssetChartRenderInput(
            bars = combined,
            xDomain = xDomain,
            priceChangeBaseline = priceChangeBaseline,
            sessionBands = buildSessionBands(combined),
        )
    }

    fun normalizedBars(
        bars: List<AlpacaMarketBar>,
        maxCount: Int = MAX_RETAINED_BARS,
    ): List<AlpacaMarketBar> {
        val sorted = bars.map { bar ->
            bar to (AlpacaDateParser.parseEpochMillis(bar.timestamp) ?: Long.MIN_VALUE)
        }.sortedBy { it.second }.map { it.first }

        if (sorted.size <= maxCount) return sorted
        return sorted.subList(sorted.size - maxCount, sorted.size)
    }

    fun minuteKey(bar: AlpacaMarketBar): Long? {
        val ms = AlpacaDateParser.parseEpochMillis(bar.timestamp) ?: return null
        return floor(ms / 60_000.0).toLong()
    }

    fun minuteTimestampMillis(epochMillis: Long): Long =
        floor(epochMillis / 60_000.0).toLong() * 60_000L

    fun hasValidMarketPrice(price: BigDecimal?): Boolean =
        price != null && price > BigDecimal.ZERO

    fun activeReferenceInterval(sessionProgress: AssetSessionProgress?): AssetSessionInterval? {
        sessionProgress ?: return null
        return sessionProgress.intervals
            .filter { it.contains(sessionProgress.referenceEpochMillis) }
            .minWithOrNull(sessionIntervalPriorityComparator)
    }

    fun completedExtendedInterval(
        epochMillis: Long,
        progress: AssetSessionProgress,
    ): AssetSessionInterval? =
        progress.intervals
            .filter { interval ->
                interval.session != MarketSessionKind.REGULAR &&
                    interval.startEpochMillis <= epochMillis &&
                    epochMillis <= interval.endEpochMillis &&
                    interval.endEpochMillis <= progress.referenceEpochMillis
            }
            .minWithOrNull(sessionIntervalPriorityComparator)

    fun latestOvernightChartBar(context: AssetIntradaySessionContext): AlpacaMarketBar? {
        val baseBar = context.latestOvernightBar ?: return null
        return applyingLatestRealtimePrice(baseBar, context)
    }

    fun chartQuotePrice(quote: AlpacaStockQuote?): BigDecimal? {
        quote ?: return null
        val validBid = hasValidMarketPrice(quote.bidPrice)
        val validAsk = hasValidMarketPrice(quote.askPrice)
        return when {
            validBid && validAsk -> quote.bidPrice!!.add(quote.askPrice!!).divide(TWO, MathContext.DECIMAL128)
            validBid -> quote.bidPrice
            validAsk -> quote.askPrice
            else -> null
        }
    }

    fun classifySession(epochMillis: Long): MarketSessionKind {
        val zdt = ZonedDateTime.ofInstant(Instant.ofEpochMilli(epochMillis), nyZone)
        val minutes = zdt.hour * 60 + zdt.minute
        return when {
            minutes in (4 * 60) until (9 * 60 + 30) -> MarketSessionKind.PRE_MARKET
            minutes in (9 * 60 + 30) until (16 * 60) -> MarketSessionKind.REGULAR
            minutes in (16 * 60) until (20 * 60) -> MarketSessionKind.AFTER_HOURS
            else -> MarketSessionKind.OVERNIGHT
        }
    }

    fun buildSessionBands(bars: List<AssetChartInputBar>): List<FinancialChartSessionBand> {
        if (bars.size < 2) return emptyList()
        val bands = ArrayList<FinancialChartSessionBand>()
        var currentSession: MarketSessionKind? = null
        var bandStartX = 0.0
        var bandEndX = 0.0

        for (i in bars.indices) {
            val bar = bars[i]
            val session = bar.session ?: bar.epochMillis?.let(::classifySession)
            val nextX = if (i + 1 < bars.size) bars[i + 1].xPosition else bar.xPosition + 1.0
            if (session != null && session != MarketSessionKind.REGULAR) {
                if (currentSession == session) {
                    bandEndX = max(bandEndX, nextX)
                } else {
                    if (currentSession != null && bandEndX > bandStartX) {
                        bands.add(FinancialChartSessionBand(currentSession, bandStartX, bandEndX))
                    }
                    currentSession = session
                    bandStartX = bar.xPosition
                    bandEndX = nextX
                }
            } else {
                if (currentSession != null && bandEndX > bandStartX) {
                    bands.add(FinancialChartSessionBand(currentSession, bandStartX, bandEndX))
                }
                currentSession = null
            }
        }
        if (currentSession != null && bandEndX > bandStartX) {
            bands.add(FinancialChartSessionBand(currentSession, bandStartX, bandEndX))
        }
        return bands
    }

    private fun preParseBars(bars: List<AlpacaMarketBar>): List<AssetParsedMarketBar> =
        bars.mapNotNull { AssetParsedMarketBar.from(it) }

    private fun indexedInputBars(
        parsedBars: List<AssetParsedMarketBar>,
        attachSessions: Boolean,
    ): List<AssetChartInputBar> =
        parsedBars.mapIndexed { offset, item ->
            AssetChartInputBar(
                bar = item.bar,
                epochMillis = item.epochMillis,
                xPosition = offset.toDouble(),
                session = if (attachSessions) classifySession(item.epochMillis) else null,
            )
        }

    private fun extendedSessionFallbackInput(
        parsedBars: List<AssetParsedMarketBar>,
        priceChangeBaseline: BigDecimal?,
        context: AssetIntradaySessionContext,
    ): AssetChartRenderInput? {
        val interval = activeReferenceInterval(context.sessionProgress) ?: return null
        if (!interval.session.usesLatestRegularBarsFallback) return null

        val baseBars = parsedBars.filter { it.epochMillis < interval.startEpochMillis }
        if (baseBars.size < 2) return null

        val baseInputBars = indexedInputBars(baseBars, attachSessions = true)
        val baseCount = baseInputBars.size
        val overlayInputBars = parsedBars.mapNotNull { item ->
            if (item.epochMillis < interval.startEpochMillis || item.epochMillis > interval.endEpochMillis) {
                null
            } else {
                AssetChartInputBar(
                    bar = item.bar,
                    epochMillis = item.epochMillis,
                    xPosition = baseCount.toDouble() + oneDayXPosition(item.epochMillis, interval),
                    session = interval.session,
                )
            }
        }.toMutableList()

        realtimeActiveSessionInputBar(interval, context)?.let { realtimeInputBar ->
            upsertNewerChartInputBar(
                realtimeInputBar.copy(xPosition = baseCount.toDouble() + realtimeInputBar.xPosition),
                overlayInputBars,
            )
        }

        if (overlayInputBars.isEmpty()) return null

        overlayInputBars.sortWith(
            compareBy<AssetChartInputBar> { it.xPosition }
                .thenBy { it.epochMillis ?: Long.MIN_VALUE },
        )

        val totalUnits = oneDaySlotMetrics(interval.endEpochMillis, interval).second
        val upperBound = maxOf(
            baseCount.toDouble() + totalUnits,
            (overlayInputBars.lastOrNull()?.xPosition ?: 0.0) + 1.0,
            baseCount.toDouble(),
            1.0,
        )
        val combined = baseInputBars + overlayInputBars
        return AssetChartRenderInput(
            bars = combined,
            xDomain = DoubleDomain(0.0, upperBound),
            priceChangeBaseline = priceChangeBaseline,
            sessionBands = buildSessionBands(combined),
        )
    }

    private fun activeSessionInput(
        parsedBars: List<AssetParsedMarketBar>,
        priceChangeBaseline: BigDecimal?,
        context: AssetIntradaySessionContext,
    ): AssetChartRenderInput? {
        val latestBarDate = parsedBars.lastOrNull()?.epochMillis
        val interval = activeNonOvernightInterval(latestBarDate, context.sessionProgress) ?: return null

        val resolvedInputBars = parsedBars.mapNotNull { item ->
            if (item.epochMillis < interval.startEpochMillis || item.epochMillis > interval.endEpochMillis) {
                null
            } else {
                AssetChartInputBar(
                    bar = item.bar,
                    epochMillis = item.epochMillis,
                    xPosition = oneDayXPosition(item.epochMillis, interval),
                    session = interval.session,
                )
            }
        }.toMutableList()

        realtimeActiveSessionInputBar(interval, context)?.let { realtimeInputBar ->
            upsertNewerChartInputBar(realtimeInputBar, resolvedInputBars)
        }

        resolvedInputBars.sortWith(
            compareBy<AssetChartInputBar> { it.xPosition }
                .thenBy { it.epochMillis ?: Long.MIN_VALUE },
        )

        if (resolvedInputBars.size < 2) return null

        val totalUnits = oneDaySlotMetrics(interval.endEpochMillis, interval).second
        val upper = maxOf(totalUnits, (resolvedInputBars.lastOrNull()?.xPosition ?: 0.0) + 1.0, 1.0)
        return AssetChartRenderInput(
            bars = resolvedInputBars,
            xDomain = DoubleDomain(0.0, upper),
            priceChangeBaseline = priceChangeBaseline,
            sessionBands = buildSessionBands(resolvedInputBars),
        )
    }

    private fun realtimeActiveSessionInputBar(
        interval: AssetSessionInterval,
        context: AssetIntradaySessionContext,
    ): AssetChartInputBar? {
        val (price, timestamp) = latestRealtimeChartPrice(context) ?: return null
        val realtimeEpochMillis = AlpacaDateParser.parseEpochMillis(timestamp) ?: return null
        if (realtimeEpochMillis < interval.startEpochMillis || realtimeEpochMillis > interval.endEpochMillis) {
            return null
        }

        val chartDateMs = minuteTimestampMillis(realtimeEpochMillis)
        return AssetChartInputBar(
            bar = AlpacaMarketBar(
                timestamp = AlpacaDateParser.formatIsoUtc(chartDateMs),
                open = price,
                high = price,
                low = price,
                close = price,
                volume = BigDecimal.ZERO,
            ),
            epochMillis = chartDateMs,
            xPosition = oneDayXPosition(chartDateMs, interval),
            session = interval.session,
        )
    }

    private fun upsertNewerChartInputBar(
        inputBar: AssetChartInputBar,
        inputBars: MutableList<AssetChartInputBar>,
    ) {
        val inputEpochMillis = inputBar.epochMillis ?: AlpacaDateParser.parseEpochMillis(inputBar.bar.timestamp)
        if (inputEpochMillis == null) {
            inputBars.add(inputBar)
            return
        }

        val inputKey = floor(inputEpochMillis / 60_000.0).toLong()
        val index = inputBars.indexOfFirst { existing ->
            val existingEpoch = existing.epochMillis ?: AlpacaDateParser.parseEpochMillis(existing.bar.timestamp)
                ?: return@indexOfFirst false
            floor(existingEpoch / 60_000.0).toLong() == inputKey
        }
        if (index == -1) {
            inputBars.add(inputBar)
            return
        }

        val existingEpoch = inputBars[index].epochMillis
            ?: AlpacaDateParser.parseEpochMillis(inputBars[index].bar.timestamp)
            ?: Long.MIN_VALUE
        if (inputEpochMillis >= existingEpoch) {
            inputBars[index] = inputBar
        }
    }

    private fun overnightChartBars(
        referenceBar: AssetParsedMarketBar?,
        context: AssetIntradaySessionContext,
    ): List<AssetParsedMarketBar> {
        val barsByKey = HashMap<Long, AssetParsedMarketBar>(context.overnightSupplementEntries.size + 1)

        for (entry in context.overnightSupplementEntries) {
            val existing = barsByKey[entry.minuteKey]
            if (existing != null && existing.epochMillis > entry.epochMillis) continue
            barsByKey[entry.minuteKey] = entry
        }

        latestOvernightChartBar(context)?.let { latestBar ->
            AssetParsedMarketBar.from(latestBar)?.let { candidate ->
                val existing = barsByKey[candidate.minuteKey]
                if (existing == null || candidate.epochMillis >= existing.epochMillis) {
                    barsByKey[candidate.minuteKey] = candidate
                }
            }
        }

        val referenceEpochMillis = referenceBar?.epochMillis
        return barsByKey.values
            .filter { item -> referenceEpochMillis == null || item.epochMillis > referenceEpochMillis }
            .sortedBy { it.epochMillis }
    }

    private fun applyingLatestRealtimePrice(
        baseBar: AlpacaMarketBar,
        context: AssetIntradaySessionContext,
    ): AlpacaMarketBar {
        val (price, timestamp) = latestRealtimeChartPrice(context) ?: return baseBar
        val realtimeEpochMillis = AlpacaDateParser.parseEpochMillis(timestamp) ?: return baseBar
        val baseEpochMillis = AlpacaDateParser.parseEpochMillis(baseBar.timestamp) ?: return baseBar
        if (realtimeEpochMillis < baseEpochMillis) return baseBar

        val realtimeMinuteMs = minuteTimestampMillis(realtimeEpochMillis)
        if (realtimeMinuteMs == baseEpochMillis) {
            val high = baseBar.high?.let { if (price > it) price else it } ?: price
            val low = baseBar.low?.let { if (price < it) price else it } ?: price
            return baseBar.copy(
                high = high,
                low = low,
                close = price,
            )
        }

        val open = baseBar.close ?: price
        return AlpacaMarketBar(
            timestamp = AlpacaDateParser.formatIsoUtc(realtimeMinuteMs),
            open = open,
            high = if (open > price) open else price,
            low = if (open < price) open else price,
            close = price,
            volume = BigDecimal.ZERO,
        )
    }

    private fun latestRealtimeChartPrice(context: AssetIntradaySessionContext): Pair<BigDecimal, String>? {
        val trade = context.latestTrade
        val tradePrice = if (trade != null && hasValidMarketPrice(trade.price) && trade.timestamp != null) {
            trade.price to trade.timestamp!!
        } else {
            null
        }
        val quoteMid = chartQuotePrice(context.quote)
        val quoteTimestamp = context.quote?.timestamp
        val quotePrice = if (quoteMid != null && quoteTimestamp != null) {
            quoteMid to quoteTimestamp
        } else {
            null
        }
        return newerChartPrice(preferred = tradePrice, fallback = quotePrice)
    }

    private fun newerChartPrice(
        preferred: Pair<BigDecimal, String>?,
        fallback: Pair<BigDecimal, String>?,
    ): Pair<BigDecimal, String>? {
        if (preferred == null) return fallback
        if (fallback == null) return preferred
        val preferredMs = AlpacaDateParser.parseEpochMillis(preferred.second)
            ?: return if (AlpacaDateParser.parseEpochMillis(fallback.second) == null) preferred else fallback
        val fallbackMs = AlpacaDateParser.parseEpochMillis(fallback.second) ?: return preferred
        return if (preferredMs >= fallbackMs) preferred else fallback
    }

    private fun overnightLatestXPosition(
        epochMillis: Long,
        sourceCount: Int,
        sessionProgress: AssetSessionProgress?,
    ): Double {
        val interval = activeOvernightInterval(epochMillis, sessionProgress) ?: return sourceCount.toDouble()
        return sourceCount.toDouble() + oneDaySlotMetrics(epochMillis, interval).first
    }

    private fun overnightXDomain(
        epochMillis: Long,
        sourceCount: Int,
        latestXPosition: Double,
        sessionProgress: AssetSessionProgress?,
    ): DoubleDomain {
        val interval = activeOvernightInterval(epochMillis, sessionProgress)
        val upperBound = if (interval != null) {
            sourceCount.toDouble() + oneDaySlotMetrics(epochMillis, interval).second
        } else {
            latestXPosition + 1.0
        }
        return DoubleDomain(0.0, maxOf(upperBound, latestXPosition + 1.0, 1.0))
    }

    private fun oneDayXPosition(epochMillis: Long, interval: AssetSessionInterval): Double =
        oneDaySlotMetrics(epochMillis, interval).first

    private fun oneDaySlotMetrics(epochMillis: Long, interval: AssetSessionInterval): Pair<Double, Double> {
        val totalSlots = max(
            1.0,
            (interval.endEpochMillis - interval.startEpochMillis).toDouble() / ONE_DAY_CHART_SLOT_DURATION_MS.toDouble(),
        )
        val elapsedSlots = (epochMillis - interval.startEpochMillis).toDouble() / ONE_DAY_CHART_SLOT_DURATION_MS.toDouble()
        return min(max(elapsedSlots, 0.0), totalSlots) to totalSlots
    }

    private fun activeOvernightInterval(
        epochMillis: Long,
        sessionProgress: AssetSessionProgress?,
    ): AssetSessionInterval? {
        val intervals = sessionProgress?.intervals.orEmpty()
        intervals.firstOrNull { it.session == MarketSessionKind.OVERNIGHT && it.contains(epochMillis) }?.let { return it }
        val ref = sessionProgress?.referenceEpochMillis
        if (ref != null) {
            intervals.firstOrNull { it.session == MarketSessionKind.OVERNIGHT && it.contains(ref) }?.let { return it }
        }
        return intervals.firstOrNull { it.session == MarketSessionKind.OVERNIGHT }
    }

    private fun activeNonOvernightInterval(
        epochMillis: Long?,
        sessionProgress: AssetSessionProgress?,
    ): AssetSessionInterval? {
        val intervals = sessionProgress?.intervals?.filter { it.session != MarketSessionKind.OVERNIGHT }.orEmpty()
        if (epochMillis != null) {
            intervals.filter { it.startEpochMillis <= epochMillis && epochMillis <= it.endEpochMillis }
                .minWithOrNull(sessionIntervalPriorityComparator)
                ?.let { return it }
        }
        val ref = sessionProgress?.referenceEpochMillis
        if (ref != null) {
            intervals.firstOrNull { it.contains(ref) }?.let { return it }
        }
        return null
    }

    private val sessionIntervalPriorityComparator =
        compareBy<AssetSessionInterval> { it.session.activePriority }
            .thenBy { it.startEpochMillis }
}
