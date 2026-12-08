package com.zhmushan.vicu.core.charts

import com.zhmushan.vicu.core.charts.engine.ChartPoint
import com.zhmushan.vicu.core.charts.engine.ChartSize
import com.zhmushan.vicu.core.charts.engine.FinancialChartCoordinateSystem
import com.zhmushan.vicu.core.charts.engine.FinancialChartDownsampler
import com.zhmushan.vicu.core.charts.engine.FinancialChartExtremaFormatter
import com.zhmushan.vicu.core.charts.engine.FinancialChartMorphCurve
import com.zhmushan.vicu.core.charts.engine.FinancialChartPathBuilder
import com.zhmushan.vicu.core.charts.engine.FinancialChartTradeMarkerLayout
import com.zhmushan.vicu.core.charts.engine.FinancialChartViewport
import com.zhmushan.vicu.core.charts.engine.FinancialChartYAxisSolver
import com.zhmushan.vicu.core.charts.engine.domainTo
import com.zhmushan.vicu.core.charts.mapper.AssetIntradaySessionContext
import com.zhmushan.vicu.core.charts.mapper.AssetIntradaySessionMapper
import com.zhmushan.vicu.core.charts.mapper.AssetTradeMarkerMapper
import com.zhmushan.vicu.core.charts.ui.ChartGestureArbiter
import com.zhmushan.vicu.core.model.AlpacaCalendarDay
import com.zhmushan.vicu.core.model.AlpacaMarketBar
import com.zhmushan.vicu.core.model.AlpacaMarketDataFeed
import com.zhmushan.vicu.core.model.AlpacaOrder
import com.zhmushan.vicu.core.model.AssetChartRange
import com.zhmushan.vicu.core.model.AssetSessionProgress
import com.zhmushan.vicu.core.model.AssetSessionScheduleBuilder
import com.zhmushan.vicu.core.model.MarketSessionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class FinancialChartEngineTest {

    @Test
    fun monotoneCubicSplineNeverOvershootsStepJump() {
        val points = listOf(
            ChartPoint(0f, 100f),
            ChartPoint(30f, 100f),
            ChartPoint(60f, 100f),
            ChartPoint(90f, 20f),
            ChartPoint(120f, 20f),
            ChartPoint(150f, 90f),
        )
        val segments = FinancialChartPathBuilder.computeMonotoneCubicSegments(points)
        assertEquals(points.size - 1, segments.size)

        val bounds = FinancialChartPathBuilder.evaluateBoundingRect(segments)
        assertTrue("minY ${bounds.minY} dipped below 20", bounds.minY >= 20f - 0.05f)
        assertTrue("maxY ${bounds.maxY} exceeded 100", bounds.maxY <= 100f + 0.05f)
    }

    @Test
    fun candleBodyRectKeepsPositiveDojiHeightInPixelSpace() {
        val coordSys = FinancialChartCoordinateSystem.create(
            canvasSize = ChartSize(320f, 200f),
            insets = FinancialChartInsets.Compact,
            xDomain = 0.0 domainTo 10.0,
            yDomain = 90.0 domainTo 110.0,
        )
        val doji = FinancialChartPoint.ohlc(
            epochMillis = 1_700_000_000_000L,
            x = 5.0,
            open = 100.0,
            high = 104.0,
            low = 96.0,
            close = 100.0,
        )
        val rect = coordSys.candleBodyRect(doji, width = 8f, minBodyHeight = 2.0f)
        assertEquals(8f, rect.width, 0.001f)
        assertTrue("Doji body height must meet minimum pixel height", rect.height >= 2.0f)
        assertEquals(coordSys.y(100.0), rect.top + rect.height * 0.5f, 0.01f)
    }

    @Test
    fun downsamplerLttbPreservesEndpointsAndSpikeExtrema() {
        val points = (0 until 100).map { i ->
            val y = if (i == 47) 260.0 else 100.0 + (i % 5).toDouble()
            FinancialChartPoint.value(
                epochMillis = 1_700_000_000_000L + i * 60_000L,
                x = i.toDouble(),
                value = y,
            )
        }
        val sampled = FinancialChartDownsampler.lttb(points, targetCount = 24)
        assertEquals(24, sampled.size)
        assertEquals(points.first().x, sampled.first().x, 1e-9)
        assertEquals(points.last().x, sampled.last().x, 1e-9)
        assertTrue("LTTB should preserve prominent peak", sampled.any { it.close == 260.0 })
    }

    @Test
    fun downsamplerAggregateCandlesPreservesOhlcAndVolumeSum() {
        val bars = listOf(
            FinancialChartPoint.ohlc(1_000L, 0.0, 10.0, 15.0, 9.0, 12.0, volume = 100.0),
            FinancialChartPoint.ohlc(2_000L, 1.0, 12.0, 18.0, 8.0, 11.0, volume = 250.0),
            FinancialChartPoint.ohlc(3_000L, 2.0, 11.0, 14.0, 10.0, 13.0, volume = 50.0),
            FinancialChartPoint.ohlc(4_000L, 3.0, 13.0, 16.0, 12.0, 15.0, volume = 150.0),
        )
        val aggregated = FinancialChartDownsampler.aggregateCandles(bars, maxCount = 2)
        assertEquals(2, aggregated.size)

        val first = aggregated[0]
        assertEquals(10.0, first.open, 1e-6)
        assertEquals(18.0, first.high, 1e-6)
        assertEquals(8.0, first.low, 1e-6)
        assertEquals(11.0, first.close, 1e-6)
        assertEquals(350.0, first.volume, 1e-6)

        val second = aggregated[1]
        assertEquals(11.0, second.open, 1e-6)
        assertEquals(16.0, second.high, 1e-6)
        assertEquals(10.0, second.low, 1e-6)
        assertEquals(15.0, second.close, 1e-6)
        assertEquals(200.0, second.volume, 1e-6)
    }

    @Test
    fun downsamplerNearestIndexAndVisibleSliceBehaveAtBoundaries() {
        val points = (0..10).map { i ->
            FinancialChartPoint.value(1_000L * (i + 1), x = i * 2.0, value = 100.0 + i)
        }
        assertEquals(0, FinancialChartDownsampler.nearestIndex(points, -5.0))
        assertEquals(10, FinancialChartDownsampler.nearestIndex(points, 99.0))
        assertEquals(3, FinancialChartDownsampler.nearestIndex(points, 6.4))

        val slice = FinancialChartDownsampler.visibleSlice(points, 4.5 domainTo 8.5)
        assertEquals(listOf(4.0, 6.0, 8.0, 10.0), slice.map { it.x })
    }

    @Test
    fun yAxisSolverSoftIncludeRespectsMaxExpansionRatio() {
        val points = listOf(
            FinancialChartPoint.value(1_000L, 0.0, 100.0),
            FinancialChartPoint.value(2_000L, 1.0, 104.0),
            FinancialChartPoint.value(3_000L, 2.0, 102.0),
        )

        val closeBaseline = FinancialChartYAxisSolver.solve(
            points = points,
            kind = FinancialChartKind.LINE,
            baselinePolicy = FinancialChartBaselinePolicy.SoftInclude(value = 99.5, maxExpansionRatio = 0.55),
            config = FinancialChartYScaleConfig.FinancialPrice,
        )
        assertTrue(closeBaseline.baselinePlacement is FinancialChartBaselinePlacement.InPlot)
        assertTrue(closeBaseline.domain.lowerBound < 99.5)

        val farGapBaseline = FinancialChartYAxisSolver.solve(
            points = points,
            kind = FinancialChartKind.LINE,
            baselinePolicy = FinancialChartBaselinePolicy.SoftInclude(value = 70.0, maxExpansionRatio = 0.55),
            config = FinancialChartYScaleConfig.FinancialPrice,
        )
        assertTrue(farGapBaseline.baselinePlacement is FinancialChartBaselinePlacement.BelowPlot)
        assertTrue("Should not squash chart down to 70", farGapBaseline.domain.lowerBound > 95.0)
    }

    @Test
    fun yAxisSolverHandlesCandlesHighLowAndFlatSeries() {
        val flat = listOf(
            FinancialChartPoint.value(1_000L, 0.0, 50.0),
            FinancialChartPoint.value(2_000L, 1.0, 50.0),
        )
        val flatSolution = FinancialChartYAxisSolver.solve(
            points = flat,
            kind = FinancialChartKind.LINE,
            baselinePolicy = FinancialChartBaselinePolicy.None,
            config = FinancialChartYScaleConfig.FinancialPrice,
        )
        assertTrue(flatSolution.domain.span > 0.05)

        val candlePoints = listOf(
            FinancialChartPoint.ohlc(1_000L, 0.0, 100.0, 112.0, 95.0, 102.0),
            FinancialChartPoint.ohlc(2_000L, 1.0, 102.0, 105.0, 98.0, 101.0),
        )
        val candleSolution = FinancialChartYAxisSolver.solve(
            points = candlePoints,
            kind = FinancialChartKind.CANDLES,
            baselinePolicy = FinancialChartBaselinePolicy.None,
            config = FinancialChartYScaleConfig.FinancialPrice,
        )
        assertTrue(candleSolution.domain.lowerBound < 95.0)
        assertTrue(candleSolution.domain.upperBound > 112.0)
    }

    @Test
    fun viewportZoomAndPanClampStrictlyToFullDomain() {
        val initial = FinancialChartViewport.create(0.0 domainTo 100.0, maxZoomScale = 4.0)
        assertFalse(initial.isZoomed)

        val zoomed = initial.zoomed(factor = 2.0, anchorFraction = 0.5)
        assertTrue(zoomed.isZoomed)
        assertEquals(50.0, zoomed.visibleDomain.span, 1e-6)
        assertEquals(25.0, zoomed.visibleDomain.lowerBound, 1e-6)
        assertEquals(75.0, zoomed.visibleDomain.upperBound, 1e-6)

        val pannedLeftBeyondEdge = zoomed.panned(deltaFraction = 3.0)
        assertEquals(0.0, pannedLeftBeyondEdge.visibleDomain.lowerBound, 1e-6)
        assertEquals(50.0, pannedLeftBeyondEdge.visibleDomain.upperBound, 1e-6)

        val maxZoomClamped = initial.zoomed(factor = 20.0, anchorFraction = 0.0)
        assertEquals(25.0, maxZoomClamped.visibleDomain.span, 1e-6)
    }

    @Test
    fun morphCurveResamplingAndInterpolationPreserveTopology() {
        val coordSys = FinancialChartCoordinateSystem.create(
            canvasSize = ChartSize(300f, 180f),
            insets = FinancialChartInsets.Standard,
            xDomain = 0.0 domainTo 10.0,
            yDomain = 90.0 domainTo 110.0,
        )
        val sourcePoints = (0..5).map { i ->
            FinancialChartPoint.value(1_000L + i * 1_000L, i.toDouble(), 100.0 + i)
        }
        val targetPoints = (0..20).map { i ->
            FinancialChartPoint.value(1_000L + i * 1_000L, i * 0.5, 95.0 + (i % 6))
        }
        val sourceCurve = FinancialChartMorphCurve.exact(sourcePoints, coordSys)
        val (alignedFrom, alignedTo) = FinancialChartMorphCurve.alignedPair(
            sourceCurve = sourceCurve,
            targetPoints = targetPoints,
            coordinateSystem = coordSys,
        )
        assertEquals(alignedTo.samples.size, alignedFrom.samples.size)

        val midPoints = FinancialChartMorphCurve.interpolatedScreenPoints(
            from = alignedFrom,
            to = alignedTo,
            progress = 0.5f,
            plotRect = coordSys.plotRect,
        )
        assertEquals(alignedTo.samples.size, midPoints.size)

        val wave = FinancialChartMorphCurve.loadingWave(phase = 0.5)
        assertEquals(FinancialChartMorphCurve.DEFAULT_SAMPLE_COUNT, wave.samples.size)
    }

    @Test
    fun tradeMarkerLayoutSeparatesBuyAndSellAndDecluttersDenseFills() {
        val points = (0 until 20).map { i ->
            FinancialChartPoint.ohlc(
                epochMillis = 1_700_000_000_000L + i * 60_000L,
                x = i.toDouble(),
                open = 100.0,
                high = 103.0,
                low = 98.0,
                close = 101.0,
            )
        }
        val markers = listOf(
            FinancialChartTradeMarker("b1", FinancialChartTradeSide.BUY, 5.0, points[5].epochMillis, 100.5, 10.0, 1, 101.0, 103.0, 98.0),
            FinancialChartTradeMarker("b2", FinancialChartTradeSide.BUY, 5.1, points[5].epochMillis, 100.6, 5.0, 1, 101.0, 103.0, 98.0),
            FinancialChartTradeMarker("s1", FinancialChartTradeSide.SELL, 5.0, points[5].epochMillis, 102.0, 8.0, 1, 101.0, 103.0, 98.0),
        )
        val coordSys = FinancialChartCoordinateSystem.create(
            canvasSize = ChartSize(320f, 200f),
            insets = FinancialChartInsets.Standard,
            xDomain = 0.0 domainTo 19.0,
            yDomain = 96.0 domainTo 105.0,
        )
        val placed = FinancialChartTradeMarkerLayout.place(
            markers = markers,
            displayPoints = points,
            kind = FinancialChartKind.LINE,
            coordinateSystem = coordSys,
        )
        assertEquals(2, placed.size)
        val buyPlaced = placed.first { it.side == FinancialChartTradeSide.BUY }
        val sellPlaced = placed.first { it.side == FinancialChartTradeSide.SELL }
        assertEquals(2, buyPlaced.clusterCount)
        assertTrue(buyPlaced.isBelowAnchor)
        assertFalse(sellPlaced.isBelowAnchor)
    }

    @Test
    fun intradaySessionMapperBuildsSessionBandsAndMapsTradeMarkers() {
        val rawBars = listOf(
            AlpacaMarketBar("2026-06-15T02:00:00Z", BigDecimal("197.2"), BigDecimal("197.8"), BigDecimal("197.0"), BigDecimal("197.5"), BigDecimal("200")),
            AlpacaMarketBar("2026-06-15T12:00:00Z", BigDecimal("198.0"), BigDecimal("199.0"), BigDecimal("197.5"), BigDecimal("198.5"), BigDecimal("500")),
            AlpacaMarketBar("2026-06-15T13:30:00Z", BigDecimal("199.0"), BigDecimal("201.0"), BigDecimal("198.5"), BigDecimal("200.5"), BigDecimal("1200")),
            AlpacaMarketBar("2026-06-15T14:00:00Z", BigDecimal("200.5"), BigDecimal("202.0"), BigDecimal("200.0"), BigDecimal("201.5"), BigDecimal("900")),
            AlpacaMarketBar("2026-06-15T21:00:00Z", BigDecimal("201.5"), BigDecimal("202.5"), BigDecimal("201.0"), BigDecimal("202.2"), BigDecimal("350")),
        )
        val renderInput = AssetIntradaySessionMapper.makeRenderInput(
            sourceBars = rawBars,
            range = AssetChartRange.ONE_DAY,
            priceChangeBaseline = BigDecimal("197.0"),
            context = AssetIntradaySessionContext(
                symbol = "AAPL",
                feed = AlpacaMarketDataFeed.SIP,
                sessionProgress = null,
            ),
        )
        assertEquals(5, renderInput.bars.size)
        assertTrue(renderInput.sessionBands.any { it.session == MarketSessionKind.OVERNIGHT })
        assertTrue(renderInput.sessionBands.any { it.session == MarketSessionKind.PRE_MARKET })
        assertTrue(renderInput.sessionBands.any { it.session == MarketSessionKind.AFTER_HOURS })

        // Verify active regular-session progress produces anchored partial-width xDomain
        val day = AlpacaCalendarDay(
            date = "2026-06-15",
            coreStart = "09:30",
            coreEnd = "16:00",
            preStart = "04:00",
            postEnd = "20:00",
        )
        val intervals = AssetSessionScheduleBuilder.buildIntervals(listOf(day))
        val regStart = intervals.first { it.session == MarketSessionKind.REGULAR }.startEpochMillis
        val activeProgress = AssetSessionProgress(
            intervals = intervals,
            referenceEpochMillis = regStart + 30 * 60_000L,
        )
        val regularAnchored = AssetIntradaySessionMapper.makeRenderInput(
            sourceBars = rawBars.take(4),
            range = AssetChartRange.ONE_DAY,
            priceChangeBaseline = BigDecimal("197.0"),
            context = AssetIntradaySessionContext(
                symbol = "AAPL",
                feed = AlpacaMarketDataFeed.SIP,
                sessionProgress = activeProgress,
            ),
        )
        assertNotNull(regularAnchored.xDomain)
        assertEquals(2, regularAnchored.bars.size)
        assertTrue(regularAnchored.xDomain!!.upperBound > regularAnchored.bars.last().xPosition + 10.0)

        // Verify after-hours fallback anchors extended session overlay on top of prior regular bars
        val postStart = intervals.first { it.session == MarketSessionKind.AFTER_HOURS }.startEpochMillis
        val afterHoursProgress = AssetSessionProgress(
            intervals = intervals,
            referenceEpochMillis = postStart + 60 * 60_000L,
        )
        val afterHoursInput = AssetIntradaySessionMapper.makeRenderInput(
            sourceBars = rawBars,
            range = AssetChartRange.ONE_DAY,
            priceChangeBaseline = BigDecimal("197.0"),
            context = AssetIntradaySessionContext(
                symbol = "AAPL",
                feed = AlpacaMarketDataFeed.SIP,
                sessionProgress = afterHoursProgress,
            ),
        )
        assertNotNull(afterHoursInput.xDomain)
        assertTrue(afterHoursInput.sessionBands.any { it.session == MarketSessionKind.AFTER_HOURS })
        assertTrue(afterHoursInput.xDomain!!.upperBound > afterHoursInput.bars.last().xPosition)

        val chartPoints = renderInput.bars.mapNotNull { inputBar ->
            val epochMs = inputBar.epochMillis ?: return@mapNotNull null
            FinancialChartPoint.ohlc(
                epochMillis = epochMs,
                x = inputBar.xPosition,
                open = inputBar.bar.open?.toDouble() ?: 0.0,
                high = inputBar.bar.high?.toDouble() ?: 0.0,
                low = inputBar.bar.low?.toDouble() ?: 0.0,
                close = inputBar.bar.close?.toDouble() ?: 0.0,
                volume = inputBar.bar.volume?.toDouble() ?: 0.0,
                session = inputBar.session,
            )
        }
        val orders = listOf(
            AlpacaOrder(
                id = "ord-filled",
                symbol = "AAPL",
                side = "buy",
                type = "limit",
                status = "filled",
                filledQuantity = "4",
                filledAveragePrice = "200.5",
                filledAt = "2026-06-15T13:31:00Z",
            ),
            AlpacaOrder(
                id = "ord-canceled",
                symbol = "AAPL",
                side = "sell",
                type = "limit",
                status = "canceled",
                quantity = "2",
                submittedAt = "2026-06-15T14:00:00Z",
            ),
        )
        val executions = AssetTradeMarkerMapper.executions(orders, "AAPL")
        val mapped = AssetTradeMarkerMapper.map(
            executions = executions,
            points = chartPoints,
            range = AssetChartRange.ONE_DAY,
        )
        assertEquals(1, mapped.markers.size)
        assertEquals(FinancialChartTradeSide.BUY, mapped.markers[0].side)
        assertEquals(4.0, mapped.markers[0].totalQuantity, 1e-6)
    }

    @Test
    fun gestureArbiterRespectsLeftEdgePredictiveBackAndVerticalScroll() {
        val edgeYield = ChartGestureArbiter.classifyDrag(
            startX = 20f,
            dx = 80f,
            dy = 5f,
            edgeExclusionPx = 48f,
            touchSlopPx = 16f,
        )
        assertEquals(ChartGestureArbiter.DragIntent.YIELD_TO_SYSTEM_BACK, edgeYield)

        val undecided = ChartGestureArbiter.classifyDrag(
            startX = 180f,
            dx = 6f,
            dy = 8f,
            edgeExclusionPx = 48f,
            touchSlopPx = 16f,
        )
        assertEquals(ChartGestureArbiter.DragIntent.UNDECIDED, undecided)

        val horizontal = ChartGestureArbiter.classifyDrag(
            startX = 180f,
            dx = 42f,
            dy = 10f,
            edgeExclusionPx = 48f,
            touchSlopPx = 16f,
        )
        assertEquals(ChartGestureArbiter.DragIntent.CLAIM_HORIZONTAL, horizontal)

        val vertical = ChartGestureArbiter.classifyDrag(
            startX = 180f,
            dx = 12f,
            dy = 36f,
            edgeExclusionPx = 48f,
            touchSlopPx = 16f,
        )
        assertEquals(ChartGestureArbiter.DragIntent.YIELD_TO_VERTICAL_SCROLL, vertical)
    }

    @Test
    fun extremaFormatterHandlesSubDollarAndStandardPrices() {
        val regular = FinancialChartExtremaFormatter.formatExtremaPrice(185.25)
        assertTrue(regular.contains("185.25"))

        val subDollar = FinancialChartExtremaFormatter.formatExtremaPrice(0.0425)
        assertTrue(subDollar.contains("0.0425"))
        assertNull(FinancialChartDownsampler.nearestIndex(emptyList(), 0.0))
    }
}
