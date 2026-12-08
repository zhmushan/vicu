package com.zhmushan.vicu.core.charts.engine

import com.zhmushan.vicu.core.charts.FinancialChartKind
import com.zhmushan.vicu.core.charts.FinancialChartPlacedTradeMarker
import com.zhmushan.vicu.core.charts.FinancialChartPoint
import com.zhmushan.vicu.core.charts.FinancialChartTradeMarker
import com.zhmushan.vicu.core.charts.FinancialChartTradeSide
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure O(log M + K) screen-space layout and decluttering solver for buy/sell trade markers,
 * matching iOS `FinancialChartTradeMarkerLayout.swift`.
 */
object FinancialChartTradeMarkerLayout {
    const val BADGE_DIAMETER = 15.0f
    const val MIN_HORIZONTAL_SPACING = 18.0f
    const val LINE_STEM_CENTER_OFFSET = 16.0f
    const val CANDLE_BADGE_OFFSET = 13.0f
    const val CANDLE_WICK_GAP = 2.5f

    private data class MarkerCluster(
        var representative: FinancialChartTradeMarker,
        var screenX: Float,
        var clusterCount: Int,
        var maxQuantity: Double,
        var minLow: Double,
        var maxHigh: Double,
    )

    fun place(
        markers: List<FinancialChartTradeMarker>,
        displayPoints: List<FinancialChartPoint>,
        kind: FinancialChartKind,
        coordinateSystem: FinancialChartCoordinateSystem,
        scale: Float = 1.0f,
    ): List<FinancialChartPlacedTradeMarker> {
        if (markers.isEmpty() || displayPoints.isEmpty()) return emptyList()

        val resolvedScale = max(scale, 0.5f)
        val plotRect = coordinateSystem.plotRect
        if (plotRect.width <= 1f || plotRect.height <= 1f) return emptyList()

        val visibleSlice = visibleMarkersSlice(markers, coordinateSystem.xDomain)
        if (visibleSlice.isEmpty()) return emptyList()

        val buyMarkers = ArrayList<FinancialChartTradeMarker>(visibleSlice.size)
        val sellMarkers = ArrayList<FinancialChartTradeMarker>(visibleSlice.size)
        for (marker in visibleSlice) {
            when (marker.side) {
                FinancialChartTradeSide.BUY -> buyMarkers.add(marker)
                FinancialChartTradeSide.SELL -> sellMarkers.add(marker)
            }
        }

        val minSpacing = MIN_HORIZONTAL_SPACING * resolvedScale
        val buyClusters = cluster(buyMarkers, coordinateSystem, minSpacing)
        val sellClusters = cluster(sellMarkers, coordinateSystem, minSpacing)

        val bucketWidth = 10.0f * resolvedScale
        val buyPositions = buyClusters.mapTo(HashSet()) { (it.screenX / bucketWidth).roundToInt() }
        val sellPositions = sellClusters.mapTo(HashSet()) { (it.screenX / bucketWidth).roundToInt() }

        val placed = ArrayList<FinancialChartPlacedTradeMarker>(buyClusters.size + sellClusters.size)
        for (item in buyClusters) {
            placed.add(
                placeCluster(
                    cluster = item,
                    side = FinancialChartTradeSide.BUY,
                    hasOppositeNearby = hasNearbyBucket(item.screenX, bucketWidth, sellPositions),
                    displayPoints = displayPoints,
                    kind = kind,
                    coordinateSystem = coordinateSystem,
                    scale = resolvedScale,
                ),
            )
        }
        for (item in sellClusters) {
            placed.add(
                placeCluster(
                    cluster = item,
                    side = FinancialChartTradeSide.SELL,
                    hasOppositeNearby = hasNearbyBucket(item.screenX, bucketWidth, buyPositions),
                    displayPoints = displayPoints,
                    kind = kind,
                    coordinateSystem = coordinateSystem,
                    scale = resolvedScale,
                ),
            )
        }

        return placed
    }

    private fun visibleMarkersSlice(
        markers: List<FinancialChartTradeMarker>,
        xDomain: DoubleDomain,
    ): List<FinancialChartTradeMarker> {
        val lower = lowerBoundIndex(markers, xDomain.lowerBound)
        val upper = upperBoundIndex(markers, xDomain.upperBound)
        if (lower > upper || lower >= markers.size || upper < 0) return emptyList()
        return markers.subList(lower, upper + 1)
    }

    private fun lowerBoundIndex(markers: List<FinancialChartTradeMarker>, targetX: Double): Int {
        var low = 0
        var high = markers.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (markers[mid].x < targetX) low = mid + 1 else high = mid
        }
        return low
    }

    private fun upperBoundIndex(markers: List<FinancialChartTradeMarker>, targetX: Double): Int {
        var low = 0
        var high = markers.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (markers[mid].x <= targetX) low = mid + 1 else high = mid
        }
        return low - 1
    }

    private fun cluster(
        markers: List<FinancialChartTradeMarker>,
        coordinateSystem: FinancialChartCoordinateSystem,
        minSpacing: Float,
    ): List<MarkerCluster> {
        if (markers.isEmpty()) return emptyList()

        val clusters = ArrayList<MarkerCluster>(markers.size)
        for (marker in markers) {
            val screenX = coordinateSystem.x(marker.x)
            val last = clusters.lastOrNull()
            if (last != null && abs(screenX - last.screenX) < minSpacing) {
                last.clusterCount += max(marker.fillCount, 1)
                last.minLow = min(last.minLow, marker.barLow)
                last.maxHigh = max(last.maxHigh, marker.barHigh)
                if (marker.totalQuantity >= last.maxQuantity) {
                    last.representative = marker
                    last.screenX = screenX
                    last.maxQuantity = marker.totalQuantity
                }
            } else {
                clusters.add(
                    MarkerCluster(
                        representative = marker,
                        screenX = screenX,
                        clusterCount = max(marker.fillCount, 1),
                        maxQuantity = marker.totalQuantity,
                        minLow = marker.barLow,
                        maxHigh = marker.barHigh,
                    ),
                )
            }
        }
        return clusters
    }

    private fun hasNearbyBucket(screenX: Float, bucketWidth: Float, buckets: Set<Int>): Boolean {
        val bucket = (screenX / max(bucketWidth, 1f)).roundToInt()
        return (bucket in buckets) || ((bucket - 1) in buckets) || ((bucket + 1) in buckets)
    }

    private fun placeCluster(
        cluster: MarkerCluster,
        side: FinancialChartTradeSide,
        hasOppositeNearby: Boolean,
        displayPoints: List<FinancialChartPoint>,
        kind: FinancialChartKind,
        coordinateSystem: FinancialChartCoordinateSystem,
        scale: Float,
    ): FinancialChartPlacedTradeMarker {
        val plotRect = coordinateSystem.plotRect
        val halfBadge = (BADGE_DIAMETER * scale) * 0.5f
        val stemOffset = LINE_STEM_CENTER_OFFSET * scale
        val clampedBadgeX = min(
            max(cluster.screenX, plotRect.minX + halfBadge + 1.5f),
            plotRect.maxX - halfBadge - 1.5f,
        )

        return when (kind) {
            FinancialChartKind.LINE, FinancialChartKind.AREA -> {
                val curvePrice = interpolatedCurvePrice(
                    targetX = cluster.representative.x,
                    displayPoints = displayPoints,
                    fallback = cluster.representative.barClose,
                )
                val anchorY = min(max(coordinateSystem.y(curvePrice), plotRect.minY), plotRect.maxY)
                val anchorPoint = ChartPoint(cluster.screenX, anchorY)

                val defaultBelow = side == FinancialChartTradeSide.BUY
                var isBelow = defaultBelow
                var badgeY = if (defaultBelow) anchorY + stemOffset else anchorY - stemOffset

                val topLimit = max(plotRect.minY - 8.0f * scale, halfBadge + 2.0f)
                val bottomLimit = min(
                    plotRect.maxY + 4.0f * scale,
                    coordinateSystem.canvasSize.height - halfBadge - 2.0f,
                )

                if (isBelow && badgeY > bottomLimit) {
                    if (!hasOppositeNearby && (anchorY - stemOffset) >= topLimit) {
                        isBelow = false
                        badgeY = anchorY - stemOffset
                    } else {
                        badgeY = bottomLimit
                    }
                } else if (!isBelow && badgeY < topLimit) {
                    if (!hasOppositeNearby && (anchorY + stemOffset) <= bottomLimit) {
                        isBelow = true
                        badgeY = anchorY + stemOffset
                    } else {
                        badgeY = topLimit
                    }
                }

                FinancialChartPlacedTradeMarker(
                    side = side,
                    anchorPoint = anchorPoint,
                    badgeCenter = ChartPoint(clampedBadgeX, badgeY),
                    isBelowAnchor = isBelow,
                    clusterCount = cluster.clusterCount,
                )
            }

            FinancialChartKind.CANDLES -> {
                val matchedCandle = nearestPoint(cluster.representative.x, displayPoints)
                val candleX = matchedCandle?.let { coordinateSystem.x(it.x) } ?: cluster.screenX
                val candleClampedX = min(
                    max(candleX, plotRect.minX + halfBadge + 1.5f),
                    plotRect.maxX - halfBadge - 1.5f,
                )
                val effectiveLow = min(matchedCandle?.sanitizedLow ?: cluster.minLow, cluster.minLow)
                val effectiveHigh = max(matchedCandle?.sanitizedHigh ?: cluster.maxHigh, cluster.maxHigh)

                val wickGap = CANDLE_WICK_GAP * scale
                val badgeOffset = CANDLE_BADGE_OFFSET * scale
                val topLimit = max(plotRect.minY - 12.0f * scale, halfBadge + 2.0f)
                val bottomLimit = plotRect.maxY - halfBadge - 1.0f

                if (side == FinancialChartTradeSide.BUY) {
                    val lowY = coordinateSystem.y(effectiveLow)
                    val anchorY = min(lowY + wickGap, bottomLimit - 6.0f * scale)
                    val badgeY = min(max(anchorY + badgeOffset, topLimit), bottomLimit)
                    FinancialChartPlacedTradeMarker(
                        side = FinancialChartTradeSide.BUY,
                        anchorPoint = ChartPoint(candleX, anchorY),
                        badgeCenter = ChartPoint(candleClampedX, badgeY),
                        isBelowAnchor = true,
                        clusterCount = cluster.clusterCount,
                    )
                } else {
                    val highY = coordinateSystem.y(effectiveHigh)
                    val anchorY = max(highY - wickGap, topLimit + 6.0f * scale)
                    val badgeY = min(max(anchorY - badgeOffset, topLimit), bottomLimit)
                    FinancialChartPlacedTradeMarker(
                        side = FinancialChartTradeSide.SELL,
                        anchorPoint = ChartPoint(candleX, anchorY),
                        badgeCenter = ChartPoint(candleClampedX, badgeY),
                        isBelowAnchor = false,
                        clusterCount = cluster.clusterCount,
                    )
                }
            }
        }
    }

    private fun interpolatedCurvePrice(
        targetX: Double,
        displayPoints: List<FinancialChartPoint>,
        fallback: Double,
    ): Double {
        if (displayPoints.isEmpty()) return fallback
        if (targetX <= displayPoints[0].x) return displayPoints[0].close
        val last = displayPoints.last()
        if (targetX >= last.x) return last.close

        var low = 0
        var high = displayPoints.size - 1
        while (low < high) {
            val mid = (low + high) ushr 1
            if (displayPoints[mid].x < targetX) low = mid + 1 else high = mid
        }

        val right = displayPoints[low]
        if (low == 0 || right.x == targetX) return right.close
        val left = displayPoints[low - 1]
        val span = right.x - left.x
        if (span <= 1e-9) return right.close
        val t = min(max((targetX - left.x) / span, 0.0), 1.0)
        return left.close + (right.close - left.close) * t
    }

    private fun nearestPoint(
        targetX: Double,
        displayPoints: List<FinancialChartPoint>,
    ): FinancialChartPoint? =
        FinancialChartDownsampler.nearestIndex(displayPoints, targetX)?.let { displayPoints[it] }
}
