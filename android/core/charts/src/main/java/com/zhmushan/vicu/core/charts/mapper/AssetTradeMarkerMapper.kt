package com.zhmushan.vicu.core.charts.mapper

import com.zhmushan.vicu.core.charts.FinancialChartPoint
import com.zhmushan.vicu.core.charts.FinancialChartSeries
import com.zhmushan.vicu.core.charts.FinancialChartTradeMarker
import com.zhmushan.vicu.core.charts.FinancialChartTradeSide
import com.zhmushan.vicu.core.model.AlpacaDateParser
import com.zhmushan.vicu.core.model.AlpacaOrder
import com.zhmushan.vicu.core.model.AssetChartRange
import com.zhmushan.vicu.core.model.NumberParser
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.abs
import kotlin.math.max

/** Lightweight normalized trade execution extracted from a filled or partially-filled [AlpacaOrder]. */
data class AssetTradeExecution(
    val id: String,
    val symbol: String,
    val side: FinancialChartTradeSide,
    val executedAtEpochMillis: Long,
    val quantity: Double,
    val price: Double,
)

/** Pre-indexed set of chart trade markers for O(1) Compose recomposition and O(log M) scrub lookups. */
data class AssetChartTradeMarkerSet(
    val markers: List<FinancialChartTradeMarker>,
    val digest: Long = FinancialChartSeries.tradeMarkersDigest(markers),
) {
    private val markersByTimestamp: Map<Long, List<FinancialChartTradeMarker>> =
        markers.groupBy { it.barEpochMillis }

    val isEmpty: Boolean
        get() = markers.isEmpty()

    fun markersFor(point: FinancialChartPoint, xTolerance: Double = 0.55): List<FinancialChartTradeMarker> {
        if (markers.isEmpty()) return emptyList()

        markersByTimestamp[point.epochMillis]?.let { return it }

        if (xTolerance <= 0.0) return emptyList()

        val targetX = point.x
        var low = 0
        var high = markers.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (markers[mid].x < targetX - xTolerance) {
                low = mid + 1
            } else {
                high = mid
            }
        }

        val matched = ArrayList<FinancialChartTradeMarker>()
        var idx = low
        while (idx < markers.size && markers[idx].x <= targetX + xTolerance) {
            matched.add(markers[idx])
            idx++
        }
        return matched
    }

    companion object {
        val Empty = AssetChartTradeMarkerSet(emptyList(), 0L)
    }
}

/**
 * Pure, testable mapper projecting filled [AlpacaOrder] records onto chart bars across all
 * timeframes (`Features/AssetDetail/Chart/AssetTradeMarkerMapper.swift`).
 */
object AssetTradeMarkerMapper {
    const val HISTORY_LOOKBACK_DAYS = 400L

    private val nyZone: ZoneId = ZoneId.of("America/New_York")

    fun historyStartEpochMillis(nowEpochMillis: Long = System.currentTimeMillis()): Long =
        ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowEpochMillis), nyZone)
            .minusDays(HISTORY_LOOKBACK_DAYS)
            .toInstant()
            .toEpochMilli()

    fun executions(orders: List<AlpacaOrder>, symbol: String): List<AssetTradeExecution> {
        val normalizedSymbol = symbol.trim().uppercase()
        if (normalizedSymbol.isEmpty() || orders.isEmpty()) return emptyList()

        val flattened = ArrayList<AlpacaOrder>(orders.size)
        val seenIds = HashSet<String>(orders.size)
        fun collect(list: List<AlpacaOrder>) {
            for (order in list) {
                if (seenIds.add(order.id)) {
                    flattened.add(order)
                }
                val legs = order.legs
                if (!legs.isNullOrEmpty()) {
                    collect(legs)
                }
            }
        }
        collect(orders)

        val results = ArrayList<AssetTradeExecution>(flattened.size)
        for (order in flattened) {
            if (!order.symbol.trim().equals(normalizedSymbol, ignoreCase = true)) continue

            val side = when (order.side?.trim()?.lowercase()) {
                "buy" -> FinancialChartTradeSide.BUY
                "sell" -> FinancialChartTradeSide.SELL
                else -> continue
            }

            val qtyBd = NumberParser.decimal(order.filledQuantity) ?: continue
            val priceBd = NumberParser.decimal(order.filledAveragePrice) ?: continue
            if (qtyBd <= BigDecimal.ZERO || priceBd <= BigDecimal.ZERO) continue

            val status = order.status?.trim()?.lowercase().orEmpty()
            val executedAtMs = AlpacaDateParser.parseEpochMillis(order.filledAt)
                ?: if (status == "filled" || status == "partially_filled") {
                    AlpacaDateParser.parseEpochMillis(order.updatedAt)
                } else {
                    null
                }
                ?: continue

            results.add(
                AssetTradeExecution(
                    id = order.id,
                    symbol = normalizedSymbol,
                    side = side,
                    executedAtEpochMillis = executedAtMs,
                    quantity = qtyBd.toDouble(),
                    price = priceBd.toDouble(),
                ),
            )
        }

        results.sortWith(
            compareBy<AssetTradeExecution> { it.executedAtEpochMillis }
                .thenBy { it.id },
        )
        return results
    }

    fun map(
        executions: List<AssetTradeExecution>,
        points: List<FinancialChartPoint>,
        range: AssetChartRange,
    ): AssetChartTradeMarkerSet {
        if (executions.isEmpty() || points.isEmpty()) return AssetChartTradeMarkerSet.Empty
        val firstPoint = points.first()
        val lastPoint = points.last()

        val isDailyRange = range == AssetChartRange.ONE_MONTH || range == AssetChartRange.THREE_MONTHS
        val (windowLowerBound, windowUpperBound) = when (range) {
            AssetChartRange.ONE_DAY -> {
                val overnightStart = nyStartOfDayMillis(firstPoint.epochMillis) - 4L * 3_600_000L
                val lastDayEnd = nyNextDayStartMillis(lastPoint.epochMillis)
                minOf(firstPoint.epochMillis - 5L * 60_000L, overnightStart) to
                    maxOf(lastPoint.epochMillis + 20L * 60_000L, lastDayEnd)
            }
            AssetChartRange.ONE_WEEK -> {
                (firstPoint.epochMillis - 15L * 60_000L) to (lastPoint.epochMillis + 20L * 3_600_000L)
            }
            AssetChartRange.ONE_MONTH, AssetChartRange.THREE_MONTHS -> {
                nyStartOfDayMillis(firstPoint.epochMillis) to nyNextDayStartMillis(lastPoint.epochMillis)
            }
            AssetChartRange.ONE_YEAR, AssetChartRange.ALL -> {
                nyStartOfDayMillis(firstPoint.epochMillis) to (lastPoint.epochMillis + 7L * 86_400_000L)
            }
        }

        val startExecIndex = lowerBoundExecutionIndex(windowLowerBound, executions)
        if (startExecIndex >= executions.size || executions[startExecIndex].executedAtEpochMillis > windowUpperBound) {
            return AssetChartTradeMarkerSet.Empty
        }

        val dailyIndexByKey = HashMap<Int, Int>()
        if (isDailyRange) {
            points.forEachIndexed { index, point ->
                dailyIndexByKey[nyDayKey(point.epochMillis)] = index
            }
        }

        data class BucketKey(val barIndex: Int, val side: FinancialChartTradeSide)
        class BucketAccumulator {
            var totalQuantity: Double = 0.0
            var weightedPriceSum: Double = 0.0
            var fillCount: Int = 0
        }

        val buckets = HashMap<BucketKey, BucketAccumulator>()
        for (execIndex in startExecIndex until executions.size) {
            val execution = executions[execIndex]
            if (execution.executedAtEpochMillis > windowUpperBound) break

            val matchedIndex = when {
                range == AssetChartRange.ONE_DAY -> matchFiveMinuteIntradayBarIndex(execution.executedAtEpochMillis, points)
                isDailyRange -> matchDailyBarIndex(execution.executedAtEpochMillis, points, dailyIndexByKey)
                range == AssetChartRange.ONE_YEAR || range == AssetChartRange.ALL ->
                    matchWeeklyBarIndex(execution.executedAtEpochMillis, points)
                else -> matchFifteenMinuteBarIndex(execution.executedAtEpochMillis, points)
            } ?: continue

            val key = BucketKey(matchedIndex, execution.side)
            val acc = buckets.getOrPut(key) { BucketAccumulator() }
            acc.totalQuantity += execution.quantity
            acc.weightedPriceSum += execution.quantity * execution.price
            acc.fillCount += 1
        }

        if (buckets.isEmpty()) return AssetChartTradeMarkerSet.Empty

        val sortedEntries = buckets.entries.sortedWith(
            compareBy<Map.Entry<BucketKey, BucketAccumulator>> { it.key.barIndex }
                .thenBy { if (it.key.side == FinancialChartTradeSide.BUY) 0 else 1 },
        )

        val markers = ArrayList<FinancialChartTradeMarker>(sortedEntries.size)
        for ((key, acc) in sortedEntries) {
            if (acc.totalQuantity <= 0.0) continue
            val bar = points[key.barIndex]
            val avgPrice = acc.weightedPriceSum / acc.totalQuantity
            markers.add(
                FinancialChartTradeMarker(
                    id = "${key.barIndex}-${key.side.rawValue}-${bar.epochMillis / 1000L}",
                    side = key.side,
                    x = bar.x,
                    barEpochMillis = bar.epochMillis,
                    averagePrice = avgPrice,
                    totalQuantity = acc.totalQuantity,
                    fillCount = acc.fillCount,
                    barClose = bar.close,
                    barHigh = bar.sanitizedHigh,
                    barLow = bar.sanitizedLow,
                ),
            )
        }

        return AssetChartTradeMarkerSet(markers)
    }

    private fun lowerBoundExecutionIndex(
        targetMs: Long,
        executions: List<AssetTradeExecution>,
    ): Int {
        var low = 0
        var high = executions.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (executions[mid].executedAtEpochMillis < targetMs) {
                low = mid + 1
            } else {
                high = mid
            }
        }
        return low
    }

    private fun matchFiveMinuteIntradayBarIndex(
        execMs: Long,
        points: List<FinancialChartPoint>,
    ): Int? {
        val first = points.firstOrNull() ?: return null
        val last = points.lastOrNull() ?: return null

        val overnightStart = nyStartOfDayMillis(first.epochMillis) - 4L * 3_600_000L
        val lastDayEnd = nyNextDayStartMillis(last.epochMillis)
        val lowerBound = minOf(first.epochMillis - 5L * 60_000L, overnightStart)
        val upperBound = maxOf(last.epochMillis + 20L * 60_000L, lastDayEnd)
        if (execMs < lowerBound || execMs > upperBound) return null

        if (execMs <= first.epochMillis) return 0
        if (execMs >= last.epochMillis) return points.size - 1

        val idx = lastIndexAtOrBefore(execMs, points)
        if (idx + 1 < points.size) {
            val deltaPrev = abs(execMs - points[idx].epochMillis)
            val deltaNext = abs(points[idx + 1].epochMillis - execMs)
            if (deltaPrev < 5L * 60_000L) return idx
            val execDay = nyDayKey(execMs)
            val prevDay = nyDayKey(points[idx].epochMillis)
            val nextDay = nyDayKey(points[idx + 1].epochMillis)
            return if (minOf(deltaPrev, deltaNext) <= 30L * 60_000L || execDay == prevDay || execDay == nextDay) {
                if (deltaPrev <= deltaNext) idx else idx + 1
            } else {
                null
            }
        }
        return idx
    }

    private fun matchDailyBarIndex(
        execMs: Long,
        points: List<FinancialChartPoint>,
        dayIndexByKey: Map<Int, Int>,
    ): Int? {
        dayIndexByKey[nyDayKey(execMs)]?.let { return it }
        val first = points.firstOrNull() ?: return null
        val last = points.lastOrNull() ?: return null

        val firstDayStart = nyStartOfDayMillis(first.epochMillis)
        val lastDayEnd = nyNextDayStartMillis(last.epochMillis)
        if (execMs < firstDayStart || execMs > lastDayEnd) return null

        val idx = nearestDateIndex(execMs, points)
        return if (abs(points[idx].epochMillis - execMs) <= 48L * 3_600_000L) idx else null
    }

    private fun matchWeeklyBarIndex(
        execMs: Long,
        points: List<FinancialChartPoint>,
    ): Int? {
        val first = points.firstOrNull() ?: return null
        val last = points.lastOrNull() ?: return null
        val firstDayStart = nyStartOfDayMillis(first.epochMillis)
        val maxEnd = last.epochMillis + 7L * 86_400_000L
        if (execMs < firstDayStart || execMs > maxEnd) return null
        if (execMs < first.epochMillis) return 0
        return lastIndexAtOrBefore(execMs, points)
    }

    private fun matchFifteenMinuteBarIndex(
        execMs: Long,
        points: List<FinancialChartPoint>,
    ): Int? {
        val first = points.firstOrNull() ?: return null
        val last = points.lastOrNull() ?: return null
        val lowerBound = first.epochMillis - 15L * 60_000L
        val upperBound = last.epochMillis + 20L * 3_600_000L
        if (execMs < lowerBound || execMs > upperBound) return null
        if (execMs <= first.epochMillis) return 0

        val idx = lastIndexAtOrBefore(execMs, points)
        if (idx + 1 < points.size) {
            val deltaPrev = abs(execMs - points[idx].epochMillis)
            val deltaNext = abs(points[idx + 1].epochMillis - execMs)
            if (deltaPrev <= 15L * 60_000L) return idx
            return if (deltaPrev <= deltaNext) idx else idx + 1
        }
        return idx
    }

    private fun lastIndexAtOrBefore(execMs: Long, points: List<FinancialChartPoint>): Int {
        var low = 0
        var high = points.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (points[mid].epochMillis <= execMs) {
                low = mid + 1
            } else {
                high = mid
            }
        }
        return max(low - 1, 0)
    }

    private fun nearestDateIndex(execMs: Long, points: List<FinancialChartPoint>): Int {
        val idx = lastIndexAtOrBefore(execMs, points)
        if (idx + 1 >= points.size) return idx
        val d0 = abs(execMs - points[idx].epochMillis)
        val d1 = abs(points[idx + 1].epochMillis - execMs)
        return if (d0 <= d1) idx else idx + 1
    }

    private fun nyDayKey(epochMillis: Long): Int {
        val zdt = ZonedDateTime.ofInstant(Instant.ofEpochMilli(epochMillis), nyZone)
        return zdt.year * 10_000 + zdt.monthValue * 100 + zdt.dayOfMonth
    }

    private fun nyStartOfDayMillis(epochMillis: Long): Long {
        val zdt = ZonedDateTime.ofInstant(Instant.ofEpochMilli(epochMillis), nyZone)
        return zdt.toLocalDate().atStartOfDay(nyZone).toInstant().toEpochMilli()
    }

    private fun nyNextDayStartMillis(epochMillis: Long): Long {
        val zdt = ZonedDateTime.ofInstant(Instant.ofEpochMilli(epochMillis), nyZone)
        return zdt.toLocalDate().plusDays(1).atStartOfDay(nyZone).toInstant().toEpochMilli()
    }
}
