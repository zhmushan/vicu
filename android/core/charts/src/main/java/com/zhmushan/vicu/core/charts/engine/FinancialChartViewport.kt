package com.zhmushan.vicu.core.charts.engine

import kotlin.math.max
import kotlin.math.min

/**
 * Pure value-type viewport controller supporting smooth zoom (pinch) and pan
 * over a chart's X domain with guaranteed clamping to valid bounds.
 */
data class FinancialChartViewport(
    val fullDomain: DoubleDomain,
    val visibleDomain: DoubleDomain,
    val maxZoomScale: Double = 8.0,
) {
    val isZoomed: Boolean
        get() = zoomScale > 1.02

    val zoomScale: Double
        get() {
            val fullSpan = max(fullDomain.upperBound - fullDomain.lowerBound, 1e-9)
            val visibleSpan = max(visibleDomain.upperBound - visibleDomain.lowerBound, 1e-9)
            return fullSpan / visibleSpan
        }

    fun reset(newFullDomain: DoubleDomain): FinancialChartViewport =
        create(fullDomain = newFullDomain, maxZoomScale = maxZoomScale)

    fun zoomed(factor: Double, anchorFraction: Double): FinancialChartViewport {
        if (!factor.isFinite() || factor <= 0.0) return this

        val fullSpan = fullDomain.upperBound - fullDomain.lowerBound
        val currentSpan = visibleDomain.upperBound - visibleDomain.lowerBound
        if (fullSpan <= 0.0 || currentSpan <= 0.0) return this

        val minSpan = fullSpan / maxZoomScale
        val targetSpan = min(max(currentSpan / factor, minSpan), fullSpan)
        val clampedAnchor = min(max(anchorFraction, 0.0), 1.0)
        val anchorValue = visibleDomain.lowerBound + currentSpan * clampedAnchor

        var newLower = anchorValue - targetSpan * clampedAnchor
        var newUpper = newLower + targetSpan

        if (newLower < fullDomain.lowerBound) {
            newLower = fullDomain.lowerBound
            newUpper = newLower + targetSpan
        }
        if (newUpper > fullDomain.upperBound) {
            newUpper = fullDomain.upperBound
            newLower = max(fullDomain.lowerBound, newUpper - targetSpan)
        }

        return copy(visibleDomain = DoubleDomain(newLower, newUpper))
    }

    fun panned(deltaFraction: Double): FinancialChartViewport {
        if (!deltaFraction.isFinite()) return this

        val currentSpan = visibleDomain.upperBound - visibleDomain.lowerBound
        val fullSpan = fullDomain.upperBound - fullDomain.lowerBound
        if (currentSpan >= fullSpan) return this

        val deltaData = -deltaFraction * currentSpan
        var newLower = visibleDomain.lowerBound + deltaData
        var newUpper = visibleDomain.upperBound + deltaData

        if (newLower < fullDomain.lowerBound) {
            newLower = fullDomain.lowerBound
            newUpper = newLower + currentSpan
        }
        if (newUpper > fullDomain.upperBound) {
            newUpper = fullDomain.upperBound
            newLower = newUpper - currentSpan
        }

        return copy(visibleDomain = DoubleDomain(newLower, newUpper))
    }

    companion object {
        fun create(
            fullDomain: DoubleDomain,
            maxZoomScale: Double = 8.0,
        ): FinancialChartViewport {
            val safeDomain = if (fullDomain.upperBound > fullDomain.lowerBound) {
                fullDomain
            } else {
                DoubleDomain.Unit
            }
            return FinancialChartViewport(
                fullDomain = safeDomain,
                visibleDomain = safeDomain,
                maxZoomScale = max(maxZoomScale, 1.0),
            )
        }
    }
}
