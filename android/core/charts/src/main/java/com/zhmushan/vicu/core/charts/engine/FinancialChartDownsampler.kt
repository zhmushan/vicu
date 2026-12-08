package com.zhmushan.vicu.core.charts.engine

import com.zhmushan.vicu.core.charts.FinancialChartPoint
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * LTTB line downsampler, OHLCV candle aggregator, O(log N) visible slice extractor,
 * and nearest-point binary search aligned 1:1 with iOS `FinancialChartDownsampler.swift`.
 */
object FinancialChartDownsampler {
    fun lttb(
        points: List<FinancialChartPoint>,
        targetCount: Int,
    ): List<FinancialChartPoint> {
        if (targetCount < 3 || points.size <= targetCount) {
            return points
        }

        val sampled = ArrayList<FinancialChartPoint>(targetCount)
        val bucketSize = (points.size - 2).toDouble() / (targetCount - 2).toDouble()
        var selectedIndex = 0
        sampled.add(points[0])

        for (bucket in 0 until (targetCount - 2)) {
            val nextRangeStart = min(floor((bucket + 1).toDouble() * bucketSize).toInt() + 1, points.size - 1)
            val nextRangeEnd = min(floor((bucket + 2).toDouble() * bucketSize).toInt() + 1, points.size)

            var avgX = 0.0
            var avgY = 0.0
            val nextCount = max(nextRangeEnd - nextRangeStart, 1)
            for (idx in nextRangeStart until nextRangeEnd) {
                avgX += points[idx].x
                avgY += points[idx].close
            }
            avgX /= nextCount.toDouble()
            avgY /= nextCount.toDouble()

            val rangeStart = min(floor(bucket.toDouble() * bucketSize).toInt() + 1, points.size - 1)
            val rangeEnd = max(rangeStart + 1, min(nextRangeStart, points.size - 1))

            val prevX = points[selectedIndex].x
            val prevY = points[selectedIndex].close

            var maxArea = -1.0
            var bestIndex = rangeStart

            for (idx in rangeStart until rangeEnd) {
                val area = abs(
                    (prevX - avgX) * (points[idx].close - prevY) -
                        (prevX - points[idx].x) * (avgY - prevY),
                ) * 0.5
                if (area > maxArea) {
                    maxArea = area
                    bestIndex = idx
                }
            }

            sampled.add(points[bestIndex])
            selectedIndex = bestIndex
        }

        sampled.add(points[points.size - 1])
        return sampled
    }

    fun aggregateCandles(
        points: List<FinancialChartPoint>,
        maxCount: Int,
    ): List<FinancialChartPoint> {
        if (maxCount <= 0 || points.size <= maxCount) {
            return points
        }

        val bucketSize = ceil(points.size.toDouble() / maxCount.toDouble()).toInt().coerceAtLeast(1)
        val result = ArrayList<FinancialChartPoint>((points.size + bucketSize - 1) / bucketSize)

        var startIndex = 0
        while (startIndex < points.size) {
            val endIndex = min(points.size, startIndex + bucketSize)
            val first = points[startIndex]
            val last = points[endIndex - 1]

            var high = first.sanitizedHigh
            var low = first.sanitizedLow
            var volume = 0.0
            for (idx in startIndex until endIndex) {
                val p = points[idx]
                if (p.sanitizedHigh > high) high = p.sanitizedHigh
                if (p.sanitizedLow < low) low = p.sanitizedLow
                volume += p.sanitizedVolume
            }

            val centerX = (first.x + last.x) * 0.5
            result.add(
                FinancialChartPoint.ohlc(
                    epochMillis = first.epochMillis,
                    x = centerX,
                    open = first.open,
                    high = high,
                    low = low,
                    close = last.close,
                    volume = volume,
                    session = first.session,
                ),
            )
            startIndex = endIndex
        }

        return result
    }

    fun visibleSlice(
        points: List<FinancialChartPoint>,
        xDomain: DoubleDomain,
    ): List<FinancialChartPoint> {
        if (points.isEmpty()) return points

        val startIndex = max(lowerBoundIndex(points, xDomain.lowerBound) - 1, 0)
        val endIndex = min(upperBoundIndex(points, xDomain.upperBound) + 1, points.size - 1)

        if (startIndex > endIndex) return points
        return points.subList(startIndex, endIndex + 1)
    }

    fun nearestIndex(
        points: List<FinancialChartPoint>,
        targetX: Double,
    ): Int? {
        if (points.isEmpty()) return null

        val idx = lowerBoundIndex(points, targetX)
        if (idx >= points.size) return points.size - 1
        if (idx == 0) return 0

        val prev = points[idx - 1]
        val next = points[idx]
        return if (abs(prev.x - targetX) <= abs(next.x - targetX)) idx - 1 else idx
    }

    private fun lowerBoundIndex(
        points: List<FinancialChartPoint>,
        targetX: Double,
    ): Int {
        var low = 0
        var high = points.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (points[mid].x < targetX) {
                low = mid + 1
            } else {
                high = mid
            }
        }
        return low
    }

    private fun upperBoundIndex(
        points: List<FinancialChartPoint>,
        targetX: Double,
    ): Int {
        var low = 0
        var high = points.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (points[mid].x <= targetX) {
                low = mid + 1
            } else {
                high = mid
            }
        }
        return max(low - 1, 0)
    }
}
