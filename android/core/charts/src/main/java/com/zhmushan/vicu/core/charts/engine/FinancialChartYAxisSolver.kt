package com.zhmushan.vicu.core.charts.engine

import com.zhmushan.vicu.core.charts.FinancialChartBaselinePlacement
import com.zhmushan.vicu.core.charts.FinancialChartBaselinePolicy
import com.zhmushan.vicu.core.charts.FinancialChartKind
import com.zhmushan.vicu.core.charts.FinancialChartPoint
import com.zhmushan.vicu.core.charts.FinancialChartYScaleConfig
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class FinancialChartYAxisSolution(
    val domain: DoubleDomain,
    val dataMin: Double,
    val dataMax: Double,
    val baselinePlacement: FinancialChartBaselinePlacement,
)

/**
 * Balanced Y-axis domain solver aligned 1:1 with iOS `FinancialChartYAxisSolver.swift`.
 */
object FinancialChartYAxisSolver {
    fun solve(
        points: List<FinancialChartPoint>,
        kind: FinancialChartKind,
        baselinePolicy: FinancialChartBaselinePolicy,
        config: FinancialChartYScaleConfig,
    ): FinancialChartYAxisSolution {
        var rawMin = Double.MAX_VALUE
        var rawMax = -Double.MAX_VALUE
        var hasFinite = false

        when (kind) {
            FinancialChartKind.LINE, FinancialChartKind.AREA -> {
                for (point in points) {
                    if (point.close.isFinite()) {
                        rawMin = min(rawMin, point.close)
                        rawMax = max(rawMax, point.close)
                        hasFinite = true
                    }
                }
            }
            FinancialChartKind.CANDLES -> {
                for (point in points) {
                    val lo = point.sanitizedLow
                    val hi = point.sanitizedHigh
                    if (lo.isFinite() && hi.isFinite()) {
                        rawMin = min(rawMin, lo)
                        rawMax = max(rawMax, hi)
                        hasFinite = true
                    }
                }
            }
        }

        if (!hasFinite || !rawMin.isFinite() || !rawMax.isFinite()) {
            val fallbackCenter = baselinePolicy.referenceValue ?: 0.0
            val fallbackHalf = max(config.minAbsoluteSpan ?: 1.0, 0.5)
            var lower = fallbackCenter - fallbackHalf
            val upper = fallbackCenter + fallbackHalf
            config.hardLowerBound?.let { lower = max(lower, it) }
            return FinancialChartYAxisSolution(
                domain = DoubleDomain(lower, max(upper, lower + 0.01)),
                dataMin = fallbackCenter,
                dataMax = fallbackCenter,
                baselinePlacement = FinancialChartBaselinePlacement.Hidden,
            )
        }

        val dataMin = rawMin
        val dataMax = rawMax
        var workingMin = dataMin
        var workingMax = dataMax
        var baselinePlacement: FinancialChartBaselinePlacement = FinancialChartBaselinePlacement.Hidden

        val reference = baselinePolicy.referenceValue
        if (reference != null) {
            val showsLine = baselinePolicy.showsReferenceLine
            when (baselinePolicy) {
                FinancialChartBaselinePolicy.None -> {
                    baselinePlacement = FinancialChartBaselinePlacement.Hidden
                }
                is FinancialChartBaselinePolicy.AlwaysInclude -> {
                    workingMin = min(workingMin, reference)
                    workingMax = max(workingMax, reference)
                    baselinePlacement = if (showsLine) {
                        FinancialChartBaselinePlacement.InPlot(reference)
                    } else {
                        FinancialChartBaselinePlacement.Hidden
                    }
                }
                is FinancialChartBaselinePolicy.SoftInclude -> {
                    val dataSpan = max(
                        dataMax - dataMin,
                        adaptiveMinimumSpan(midpoint = (dataMin + dataMax) * 0.5, config = config),
                    )
                    val allowedMargin = dataSpan * max(baselinePolicy.maxExpansionRatio, 0.0)
                    if (reference >= dataMin - allowedMargin && reference <= dataMax + allowedMargin) {
                        workingMin = min(workingMin, reference)
                        workingMax = max(workingMax, reference)
                        baselinePlacement = if (showsLine) {
                            FinancialChartBaselinePlacement.InPlot(reference)
                        } else {
                            FinancialChartBaselinePlacement.Hidden
                        }
                    } else if (showsLine) {
                        baselinePlacement = if (reference > dataMax) {
                            FinancialChartBaselinePlacement.AbovePlot(reference)
                        } else {
                            FinancialChartBaselinePlacement.BelowPlot(reference)
                        }
                    } else {
                        baselinePlacement = FinancialChartBaselinePlacement.Hidden
                    }
                }
            }
        }

        val midpoint = (workingMin + workingMax) * 0.5
        val minSpan = adaptiveMinimumSpan(midpoint = midpoint, config = config)
        val currentSpan = workingMax - workingMin

        if (currentSpan < minSpan) {
            val halfSpan = minSpan * 0.5
            workingMin = midpoint - halfSpan
            workingMax = midpoint + halfSpan
        }

        val effectiveSpan = max(workingMax - workingMin, 1e-6)
        var lower = workingMin - effectiveSpan * max(config.bottomPaddingFraction, 0.0)
        var upper = workingMax + effectiveSpan * max(config.topPaddingFraction, 0.0)

        config.hardLowerBound?.let { hardLower ->
            lower = max(lower, hardLower)
            if (upper <= lower) {
                upper = lower + max(minSpan, 0.01)
            }
        }

        when (baselinePlacement) {
            is FinancialChartBaselinePlacement.AbovePlot -> {
                if (baselinePlacement.value <= upper) {
                    baselinePlacement = FinancialChartBaselinePlacement.InPlot(baselinePlacement.value)
                }
            }
            is FinancialChartBaselinePlacement.BelowPlot -> {
                if (baselinePlacement.value >= lower) {
                    baselinePlacement = FinancialChartBaselinePlacement.InPlot(baselinePlacement.value)
                }
            }
            else -> Unit
        }

        return FinancialChartYAxisSolution(
            domain = DoubleDomain(lower, upper),
            dataMin = dataMin,
            dataMax = dataMax,
            baselinePlacement = baselinePlacement,
        )
    }

    private fun adaptiveMinimumSpan(
        midpoint: Double,
        config: FinancialChartYScaleConfig,
    ): Double {
        val absMid = abs(midpoint)
        val relativeFloor = absMid * max(config.minRelativeSpan, 0.0)

        config.minAbsoluteSpan?.let { explicitFloor ->
            return maxOf(relativeFloor, explicitFloor, 1e-6)
        }

        val tickFloor = when {
            absMid < 0.25 -> 0.004
            absMid < 1.0 -> 0.01
            absMid < 10.0 -> 0.04
            absMid < 100.0 -> 0.15
            else -> 0.25
        }
        return maxOf(relativeFloor, tickFloor, 1e-6)
    }
}
