package com.zhmushan.vicu.core.charts.engine

import com.zhmushan.vicu.core.charts.FinancialChartInsets
import com.zhmushan.vicu.core.charts.FinancialChartPoint
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Bidirectional data <-> pixel coordinate system aligned 1:1 with iOS
 * `DesignSystem/Charts/Engine/FinancialChartCoordinateSystem.swift`.
 */
data class FinancialChartCoordinateSystem(
    val canvasSize: ChartSize,
    val insets: FinancialChartInsets,
    val xDomain: DoubleDomain,
    val yDomain: DoubleDomain,
    val plotRect: ChartRect,
    val volumeRect: ChartRect?,
) {
    val xSpan: Double
        get() = max(xDomain.upperBound - xDomain.lowerBound, 1e-9)

    val ySpan: Double
        get() = max(yDomain.upperBound - yDomain.lowerBound, 1e-9)

    fun axisTimestamps(points: List<FinancialChartPoint>, count: Int): List<Long?> {
        if (count <= 0 || points.isEmpty()) return emptyList()
        val first = points.first()
        val last = points.last()
        return (0 until count).map { slot ->
            val screenX = canvasSize.width * (slot.toFloat() + 0.5f) / count.toFloat()
            val value = dataX(screenX)
            if (value < first.x || value > last.x) {
                null
            } else {
                val index = FinancialChartDownsampler.nearestIndex(points, value)
                index?.let { points[it].epochMillis }
            }
        }
    }

    fun x(dataX: Double): Float {
        val progress = (dataX - xDomain.lowerBound) / xSpan
        return plotRect.minX + progress.toFloat() * plotRect.width
    }

    fun y(price: Double): Float {
        val progress = (price - yDomain.lowerBound) / ySpan
        return plotRect.maxY - progress.toFloat() * plotRect.height
    }

    fun point(x: Double, price: Double): ChartPoint =
        ChartPoint(x = x(x), y = y(price))

    fun dataX(screenX: Float): Double {
        val clampedX = min(max(screenX, plotRect.minX), plotRect.maxX)
        val progress = (clampedX - plotRect.minX).toDouble() / max(plotRect.width, 1f).toDouble()
        return xDomain.lowerBound + progress * xSpan
    }

    fun price(screenY: Float): Double {
        val clampedY = min(max(screenY, plotRect.minY), plotRect.maxY)
        val progress = (plotRect.maxY - clampedY).toDouble() / max(plotRect.height, 1f).toDouble()
        return yDomain.lowerBound + progress * ySpan
    }

    /** Computes dynamic candle body width from plot width and visible bar count. */
    fun candleWidth(visibleCount: Int, densityScale: Float = 1f): Float {
        if (visibleCount <= 0) return 4f * densityScale
        val step = plotRect.width / max(visibleCount, 1).toFloat()
        return min(max(step * 0.66f, 1.8f * densityScale), 12.0f * densityScale)
    }

    fun wickWidth(candleWidth: Float, densityScale: Float = 1f): Float =
        min(max(candleWidth * 0.18f, 1.0f * densityScale), 1.5f * densityScale)

    /**
     * Computes candle body rectangle strictly in pixel space so doji bars (`open == close`)
     * always render as crisp thin horizontal bars without distorting price data.
     */
    fun candleBodyRect(
        point: FinancialChartPoint,
        width: Float,
        minBodyHeight: Float = 1.5f,
    ): ChartRect {
        val centerX = x(point.x)
        val yOpen = y(point.open)
        val yClose = y(point.close)
        val topY = min(yOpen, yClose)
        val rawHeight = abs(yClose - yOpen)

        if (rawHeight < minBodyHeight) {
            val midY = (yOpen + yClose) * 0.5f
            return ChartRect(
                left = centerX - width * 0.5f,
                top = midY - minBodyHeight * 0.5f,
                width = width,
                height = minBodyHeight,
            )
        }

        return ChartRect(
            left = centerX - width * 0.5f,
            top = topY,
            width = width,
            height = rawHeight,
        )
    }

    fun volumeBarRect(
        point: FinancialChartPoint,
        maxVolume: Double,
        barWidth: Float,
        minBarHeight: Float = 1.0f,
    ): ChartRect? {
        val volRect = volumeRect ?: return null
        if (maxVolume <= 0.0 || point.sanitizedVolume <= 0.0) return null

        val centerX = x(point.x)
        val fraction = min(max(point.sanitizedVolume / maxVolume, 0.0), 1.0)
        val height = max(fraction.toFloat() * volRect.height, minBarHeight)
        return ChartRect(
            left = centerX - barWidth * 0.5f,
            top = volRect.maxY - height,
            width = barWidth,
            height = height,
        )
    }

    companion object {
        fun create(
            canvasSize: ChartSize,
            insets: FinancialChartInsets,
            xDomain: DoubleDomain,
            yDomain: DoubleDomain,
            showsVolume: Boolean = false,
            volumeHeightFraction: Float = 0.20f,
            volumeGap: Float = 8f,
        ): FinancialChartCoordinateSystem {
            val innerWidth = max(canvasSize.width - insets.leading - insets.trailing, 1f)
            val innerHeight = max(canvasSize.height - insets.top - insets.bottom, 1f)

            val (plotRect, volumeRect) = if (showsVolume && innerHeight > 72f) {
                val clampedFraction = min(max(volumeHeightFraction, 0.14f), 0.30f)
                val volHeight = max((innerHeight - volumeGap) * clampedFraction, 18f)
                val priceHeight = max(innerHeight - volHeight - volumeGap, 1f)
                ChartRect(
                    left = insets.leading,
                    top = insets.top,
                    width = innerWidth,
                    height = priceHeight,
                ) to ChartRect(
                    left = insets.leading,
                    top = insets.top + priceHeight + volumeGap,
                    width = innerWidth,
                    height = volHeight,
                )
            } else {
                ChartRect(
                    left = insets.leading,
                    top = insets.top,
                    width = innerWidth,
                    height = innerHeight,
                ) to null
            }

            return FinancialChartCoordinateSystem(
                canvasSize = canvasSize,
                insets = insets,
                xDomain = xDomain,
                yDomain = yDomain,
                plotRect = plotRect,
                volumeRect = volumeRect,
            )
        }
    }
}
