package com.zhmushan.vicu.core.charts

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.zhmushan.vicu.core.charts.engine.ChartPoint
import com.zhmushan.vicu.core.charts.engine.DoubleDomain
import com.zhmushan.vicu.core.charts.engine.domainTo
import com.zhmushan.vicu.core.designsystem.VicuColorTokens
import com.zhmushan.vicu.core.model.MarketSessionKind
import kotlin.math.max
import kotlin.math.min

enum class FinancialChartKind(val rawValue: String) {
    LINE("line"),
    AREA("area"),
    CANDLES("candles"),
}

enum class FinancialChartInterpolation {
    /** True price segments without spline overshoot. */
    LINEAR,

    /** Fritsch-Carlson monotone cubic spline (smooth yet strictly overshoot-free). */
    MONOTONE,
}

sealed interface FinancialChartAreaFillStyle {
    data object None : FinancialChartAreaFillStyle
    data object Gradient : FinancialChartAreaFillStyle

    /** OKX-inspired dot-matrix halftone gradient fill with soft ambient glow beneath the curve. */
    data class DotMatrix(
        val spacingDp: Float = 5.5f,
        val dotDiameterDp: Float = 1.65f,
    ) : FinancialChartAreaFillStyle
}

data class FinancialChartSessionBand(
    val session: MarketSessionKind,
    val startX: Double,
    val endX: Double,
)

@Immutable
data class FinancialChartPoint(
    val epochMillis: Long,
    val x: Double,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Double = 0.0,
    val session: MarketSessionKind? = null,
) {
    val sanitizedHigh: Double = maxOf(high, open, close)
    val sanitizedLow: Double = minOf(low, open, close)
    val sanitizedVolume: Double = max(volume, 0.0)

    val isBullish: Boolean
        get() = close >= open

    fun withX(newX: Double): FinancialChartPoint = copy(x = newX)

    companion object {
        fun ohlc(
            epochMillis: Long,
            x: Double,
            open: Double,
            high: Double,
            low: Double,
            close: Double,
            volume: Double = 0.0,
            session: MarketSessionKind? = null,
        ): FinancialChartPoint = FinancialChartPoint(
            epochMillis = epochMillis,
            x = x,
            open = open,
            high = maxOf(high, open, close),
            low = minOf(low, open, close),
            close = close,
            volume = max(volume, 0.0),
            session = session,
        )

        fun value(
            epochMillis: Long,
            x: Double,
            value: Double,
            volume: Double = 0.0,
            session: MarketSessionKind? = null,
        ): FinancialChartPoint = FinancialChartPoint(
            epochMillis = epochMillis,
            x = x,
            open = value,
            high = value,
            low = value,
            close = value,
            volume = max(volume, 0.0),
            session = session,
        )

        fun fromOhlcBar(
            bar: OhlcBar,
            x: Double,
            session: MarketSessionKind? = null,
        ): FinancialChartPoint = ohlc(
            epochMillis = bar.epochMillis,
            x = x,
            open = bar.open.toDouble(),
            high = bar.high.toDouble(),
            low = bar.low.toDouble(),
            close = bar.close.toDouble(),
            volume = bar.volume.toDouble(),
            session = session,
        )
    }
}

sealed interface FinancialChartBaselinePolicy {
    val showsReferenceLine: Boolean
        get() = false

    data object None : FinancialChartBaselinePolicy

    /**
     * Includes the reference baseline in the Y-axis domain only if doing so does not
     * expand the data span beyond [maxExpansionRatio], preventing gap moves from squashing the series.
     */
    data class SoftInclude(
        val value: Double,
        val maxExpansionRatio: Double = 0.55,
        override val showsReferenceLine: Boolean = true,
    ) : FinancialChartBaselinePolicy

    /** Always includes the reference baseline in the Y-axis domain. */
    data class AlwaysInclude(
        val value: Double,
        override val showsReferenceLine: Boolean = true,
    ) : FinancialChartBaselinePolicy

    val referenceValue: Double?
        get() = when (this) {
            None -> null
            is SoftInclude -> value.takeIf { it.isFinite() }
            is AlwaysInclude -> value.takeIf { it.isFinite() }
        }
}

sealed interface FinancialChartBaselinePlacement {
    data object Hidden : FinancialChartBaselinePlacement
    data class InPlot(val value: Double) : FinancialChartBaselinePlacement
    data class AbovePlot(val value: Double) : FinancialChartBaselinePlacement
    data class BelowPlot(val value: Double) : FinancialChartBaselinePlacement
}

data class FinancialChartYScaleConfig(
    val minRelativeSpan: Double,
    val minAbsoluteSpan: Double?,
    val topPaddingFraction: Double,
    val bottomPaddingFraction: Double,
    val hardLowerBound: Double?,
) {
    companion object {
        val FinancialPrice = FinancialChartYScaleConfig(
            minRelativeSpan = 0.0025,
            minAbsoluteSpan = null,
            topPaddingFraction = 0.06,
            bottomPaddingFraction = 0.06,
            hardLowerBound = null,
        )

        val PortfolioEquity = FinancialChartYScaleConfig(
            minRelativeSpan = 0.0015,
            minAbsoluteSpan = 1.0,
            topPaddingFraction = 0.08,
            bottomPaddingFraction = 0.08,
            hardLowerBound = null,
        )

        val PortfolioProfitLoss = FinancialChartYScaleConfig(
            minRelativeSpan = 0.002,
            minAbsoluteSpan = 1.0,
            topPaddingFraction = 0.08,
            bottomPaddingFraction = 0.08,
            hardLowerBound = null,
        )

        val PortfolioPerformance = FinancialChartYScaleConfig(
            minRelativeSpan = 0.02,
            minAbsoluteSpan = 0.002,
            topPaddingFraction = 0.08,
            bottomPaddingFraction = 0.08,
            hardLowerBound = null,
        )

        val NonNegativeMetric = FinancialChartYScaleConfig(
            minRelativeSpan = 0.0,
            minAbsoluteSpan = 0.01,
            topPaddingFraction = 0.10,
            bottomPaddingFraction = 0.04,
            hardLowerBound = 0.0,
        )

        val Sparkline = FinancialChartYScaleConfig(
            minRelativeSpan = 0.002,
            minAbsoluteSpan = null,
            topPaddingFraction = 0.08,
            bottomPaddingFraction = 0.10,
            hardLowerBound = null,
        )
    }
}

data class FinancialChartInsets(
    val top: Float,
    val leading: Float,
    val bottom: Float,
    val trailing: Float,
) {
    fun scaled(scale: Float): FinancialChartInsets = FinancialChartInsets(
        top = top * scale,
        leading = leading * scale,
        bottom = bottom * scale,
        trailing = trailing * scale,
    )

    companion object {
        val Standard = FinancialChartInsets(top = 28f, leading = 6f, bottom = 16f, trailing = 14f)
        val OkxSimple = FinancialChartInsets(top = 24f, leading = 2f, bottom = 10f, trailing = 15f)
        val Compact = FinancialChartInsets(top = 24f, leading = 2f, bottom = 10f, trailing = 6f)
        val Sparkline = FinancialChartInsets(top = 12f, leading = 10f, bottom = 12f, trailing = 14f)
        val Minimal = FinancialChartInsets(top = 6f, leading = 2f, bottom = 6f, trailing = 2f)
    }
}

object FinancialChartLayoutMetrics {
    fun recommendedHeightDp(
        widthDp: Float,
        showsVolume: Boolean = false,
        minHeightDp: Float = 224f,
        maxHeightDp: Float = 268f,
    ): Float {
        val baseHeight = if (widthDp.isFinite() && widthDp > 0f) {
            min(max(widthDp / 1.56f, minHeightDp), maxHeightDp)
        } else {
            244f
        }
        return if (showsVolume) baseHeight + 48f else baseHeight
    }
}

@Immutable
data class FinancialChartStyle(
    val lineColor: Color = VicuColorTokens.LightColors.positive,
    val positiveColor: Color = VicuColorTokens.LightColors.positive,
    val negativeColor: Color = VicuColorTokens.LightColors.negative,
    val areaFillStyle: FinancialChartAreaFillStyle = FinancialChartAreaFillStyle.Gradient,
    val areaTopOpacity: Float = 0.22f,
    val areaBottomOpacity: Float = 0.02f,
    val lineWidthDp: Float = 2.4f,
    val glowRadiusDp: Float = 0f,
    val glowOpacity: Float = 0f,
    val lineHighlightColor: Color? = null,
    val lineHighlightWidthDp: Float = 0f,
    val gridColor: Color = Color(0x28767680),
    val referenceLineColor: Color = Color(0x998E8E93),
    val crosshairColor: Color = Color(0xD98E8E93),
    val preMarketShadeColor: Color = Color(0x14FF9F0A),
    val afterHoursShadeColor: Color = Color(0x145E5CE6),
    val overnightShadeColor: Color = Color(0x145E5CE6),
    val volumeOpacity: Float = 0.28f,
    val showsGrid: Boolean = false,
    val showsVolume: Boolean = false,
    val showsEndpointPulse: Boolean = true,
    val showsHighLowCallouts: Boolean = false,
    val showsSessionBands: Boolean = true,
    val interpolation: FinancialChartInterpolation = FinancialChartInterpolation.MONOTONE,
) {
    fun fingerprint(): Int {
        var result = lineColor.hashCode()
        result = 31 * result + positiveColor.hashCode()
        result = 31 * result + negativeColor.hashCode()
        result = 31 * result + areaFillStyle.hashCode()
        result = 31 * result + areaTopOpacity.hashCode()
        result = 31 * result + areaBottomOpacity.hashCode()
        result = 31 * result + lineWidthDp.hashCode()
        result = 31 * result + glowRadiusDp.hashCode()
        result = 31 * result + glowOpacity.hashCode()
        result = 31 * result + (lineHighlightColor?.hashCode() ?: 0)
        result = 31 * result + lineHighlightWidthDp.hashCode()
        result = 31 * result + gridColor.hashCode()
        result = 31 * result + referenceLineColor.hashCode()
        result = 31 * result + volumeOpacity.hashCode()
        result = 31 * result + showsGrid.hashCode()
        result = 31 * result + showsVolume.hashCode()
        result = 31 * result + showsHighLowCallouts.hashCode()
        result = 31 * result + showsSessionBands.hashCode()
        result = 31 * result + interpolation.hashCode()
        return result
    }
}

enum class FinancialChartTradeSide(val rawValue: String) {
    BUY("buy"),
    SELL("sell"),
}

/** Aggregated buy or sell execution summary anchored to a single bar on a chart series. */
data class FinancialChartTradeMarker(
    val id: String,
    val side: FinancialChartTradeSide,
    val x: Double,
    val barEpochMillis: Long,
    val averagePrice: Double,
    val totalQuantity: Double,
    val fillCount: Int,
    val barClose: Double,
    val barHigh: Double,
    val barLow: Double,
)

/** Pre-resolved screen-space marker geometry computed once per snapshot (never during 120Hz scrubbing). */
data class FinancialChartPlacedTradeMarker(
    val side: FinancialChartTradeSide,
    val anchorPoint: ChartPoint,
    val badgeCenter: ChartPoint,
    val isBelowAnchor: Boolean,
    val clusterCount: Int,
)

data class FinancialChartSeries(
    val id: Long,
    val kind: FinancialChartKind,
    val points: List<FinancialChartPoint>,
    val xDomain: DoubleDomain,
    val baselinePolicy: FinancialChartBaselinePolicy = FinancialChartBaselinePolicy.None,
    val yScaleConfig: FinancialChartYScaleConfig = FinancialChartYScaleConfig.FinancialPrice,
    val allowsZoomAndPan: Boolean = false,
    val tradeMarkers: List<FinancialChartTradeMarker> = emptyList(),
    val sessionBands: List<FinancialChartSessionBand> = emptyList(),
) {
    companion object {
        val Empty = create(
            id = 0L,
            kind = FinancialChartKind.LINE,
            points = emptyList(),
            xDomain = DoubleDomain.Unit,
        )

        fun create(
            id: Long? = null,
            pointsDigest: Long? = null,
            kind: FinancialChartKind,
            points: List<FinancialChartPoint>,
            xDomain: DoubleDomain? = null,
            baselinePolicy: FinancialChartBaselinePolicy = FinancialChartBaselinePolicy.None,
            yScaleConfig: FinancialChartYScaleConfig = FinancialChartYScaleConfig.FinancialPrice,
            allowsZoomAndPan: Boolean = false,
            tradeMarkers: List<FinancialChartTradeMarker> = emptyList(),
            tradeMarkersDigest: Long? = null,
            sessionBands: List<FinancialChartSessionBand> = emptyList(),
        ): FinancialChartSeries {
            val resolvedDomain = xDomain ?: defaultXDomain(points)
            val resolvedPointsDigest = pointsDigest ?: pointsDigest(points)
            val resolvedMarkersDigest = tradeMarkersDigest ?: tradeMarkersDigest(tradeMarkers)
            val resolvedId = id ?: computeDigest(
                kind = kind,
                pointsDigest = resolvedPointsDigest,
                xDomain = resolvedDomain,
                baselinePolicy = baselinePolicy,
                yScaleConfig = yScaleConfig,
                tradeMarkersDigest = resolvedMarkersDigest,
                sessionBands = sessionBands,
            )
            return FinancialChartSeries(
                id = resolvedId,
                kind = kind,
                points = points,
                xDomain = resolvedDomain,
                baselinePolicy = baselinePolicy,
                yScaleConfig = yScaleConfig,
                allowsZoomAndPan = allowsZoomAndPan,
                tradeMarkers = tradeMarkers,
                sessionBands = sessionBands,
            )
        }

        fun pointsDigest(points: List<FinancialChartPoint>): Long {
            var h = -3750763034362895579L
            h = mix(h, points.size.toLong())
            for (p in points) {
                h = mix(h, p.epochMillis)
                h = mix(h, java.lang.Double.doubleToRawLongBits(p.x))
                h = mix(h, java.lang.Double.doubleToRawLongBits(p.open))
                h = mix(h, java.lang.Double.doubleToRawLongBits(p.sanitizedHigh))
                h = mix(h, java.lang.Double.doubleToRawLongBits(p.sanitizedLow))
                h = mix(h, java.lang.Double.doubleToRawLongBits(p.close))
                h = mix(h, java.lang.Double.doubleToRawLongBits(p.sanitizedVolume))
            }
            return h
        }

        fun tradeMarkersDigest(markers: List<FinancialChartTradeMarker>): Long {
            if (markers.isEmpty()) return 0L
            var h = -3750763034362895579L
            h = mix(h, markers.size.toLong())
            for (m in markers) {
                h = mix(h, m.id.hashCode().toLong())
                h = mix(h, m.side.ordinal.toLong())
                h = mix(h, java.lang.Double.doubleToRawLongBits(m.x))
                h = mix(h, java.lang.Double.doubleToRawLongBits(m.averagePrice))
                h = mix(h, java.lang.Double.doubleToRawLongBits(m.totalQuantity))
                h = mix(h, m.fillCount.toLong())
            }
            return h
        }

        private fun defaultXDomain(points: List<FinancialChartPoint>): DoubleDomain {
            val first = points.firstOrNull()
            val last = points.lastOrNull()
            if (first == null || last == null || last.x <= first.x) {
                return DoubleDomain.Unit
            }
            return first.x domainTo last.x
        }

        private fun computeDigest(
            kind: FinancialChartKind,
            pointsDigest: Long,
            xDomain: DoubleDomain,
            baselinePolicy: FinancialChartBaselinePolicy,
            yScaleConfig: FinancialChartYScaleConfig,
            tradeMarkersDigest: Long,
            sessionBands: List<FinancialChartSessionBand>,
        ): Long {
            var h = -3750763034362895579L
            h = mix(h, kind.ordinal.toLong())
            h = mix(h, pointsDigest)
            h = mix(h, java.lang.Double.doubleToRawLongBits(xDomain.lowerBound))
            h = mix(h, java.lang.Double.doubleToRawLongBits(xDomain.upperBound))
            h = mix(h, baselinePolicy.hashCode().toLong())
            h = mix(h, yScaleConfig.hashCode().toLong())
            h = mix(h, tradeMarkersDigest)
            h = mix(h, sessionBands.hashCode().toLong())
            return h
        }

        private fun mix(hash: Long, value: Long): Long {
            var x = hash xor value
            x *= 1099511628211L
            return x
        }
    }
}

data class FinancialChartSelection(
    val point: FinancialChartPoint,
    val index: Int,
    val axisEpochMillis: List<Long?>,
)
