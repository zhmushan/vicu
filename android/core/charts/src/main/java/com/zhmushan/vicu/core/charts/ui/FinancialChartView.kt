package com.zhmushan.vicu.core.charts.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhmushan.vicu.core.charts.FinancialChartInsets
import com.zhmushan.vicu.core.charts.FinancialChartKind
import com.zhmushan.vicu.core.charts.FinancialChartPoint
import com.zhmushan.vicu.core.charts.FinancialChartSelection
import com.zhmushan.vicu.core.charts.FinancialChartSeries
import com.zhmushan.vicu.core.charts.FinancialChartStyle
import com.zhmushan.vicu.core.charts.engine.ChartSize
import com.zhmushan.vicu.core.charts.engine.FinancialChartCoordinateSystem
import com.zhmushan.vicu.core.charts.engine.FinancialChartDownsampler
import com.zhmushan.vicu.core.charts.engine.FinancialChartMorphCurve
import com.zhmushan.vicu.core.charts.engine.FinancialChartTradeMarkerLayout
import com.zhmushan.vicu.core.charts.engine.FinancialChartViewport
import com.zhmushan.vicu.core.charts.engine.FinancialChartYAxisSolver
import com.zhmushan.vicu.core.designsystem.VicuTheme
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Interactive high-density financial Canvas chart (`DesignSystem/Charts/Views/FinancialChartView.swift`):
 * - Supports Line/Area (monotone spline + dot-matrix/gradient fill) and OHLC Candles + Volume.
 * - Pre-market / after-hours / overnight session bands and dashed previous-close baseline.
 * - Declarative buy/sell trade markers (`B`/`S` circular cutout badges).
 * - Smooth cross-timeframe curve morphing & ambient cold-load wave.
 * - Strict directional gesture arbitration preserving vertical scroll & left 24dp predictive back.
 */
@Composable
fun FinancialChartView(
    series: FinancialChartSeries,
    modifier: Modifier = Modifier,
    style: FinancialChartStyle = FinancialChartStyle(),
    insets: FinancialChartInsets = FinancialChartInsets.Standard,
    isLoading: Boolean = false,
    showsTimeAxisStrip: Boolean = true,
    axisTimeFormatter: ((Long) -> String)? = null,
    scrubTimeFormatter: ((Long) -> String)? = null,
    accessibilityLabel: String? = null,
    onSelectionChanged: (FinancialChartSelection?) -> Unit = {},
) {
    val colors = VicuTheme.colors
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val textMeasurer = rememberTextMeasurer()

    var canvasIntSize by remember { mutableStateOf(IntSize.Zero) }
    var viewport by remember(series.kind) {
        mutableStateOf(FinancialChartViewport.create(series.xDomain))
    }
    var lastXDomain by remember(series.kind) { mutableStateOf(series.xDomain) }
    LaunchedEffect(series.xDomain) {
        if (series.xDomain != lastXDomain) {
            viewport = if (viewport.isZoomed) {
                FinancialChartViewport(
                    fullDomain = series.xDomain,
                    visibleDomain = viewport.visibleDomain.let { prev ->
                        val lo = max(series.xDomain.lowerBound, prev.lowerBound)
                        val hi = min(series.xDomain.upperBound, prev.upperBound)
                        if (hi > lo) com.zhmushan.vicu.core.charts.engine.DoubleDomain(lo, hi) else series.xDomain
                    },
                )
            } else {
                FinancialChartViewport.create(series.xDomain)
            }
            lastXDomain = series.xDomain
        }
    }

    var activeScrubScreenX by remember { mutableStateOf<Float?>(null) }
    var selectedSourceIndex by remember { mutableIntStateOf(-1) }

    val widthDp = with(density) { canvasIntSize.width.toDp().value }.coerceAtLeast(1f)
    val densityScale = density.density
    val scaledInsets = remember(insets, densityScale) { insets.scaled(densityScale) }

    // Visible slice + responsive downsampling
    val visibleRawPoints = remember(series.points, viewport.visibleDomain, viewport.isZoomed) {
        if (viewport.isZoomed) {
            FinancialChartDownsampler.visibleSlice(series.points, viewport.visibleDomain)
        } else {
            series.points
        }
    }

    val displayPoints = remember(visibleRawPoints, series.kind, widthDp) {
        when (series.kind) {
            FinancialChartKind.CANDLES -> {
                val candleTarget = (widthDp / 7.5f).roundToInt().coerceIn(24, 140)
                FinancialChartDownsampler.aggregateCandles(visibleRawPoints, candleTarget)
            }
            FinancialChartKind.LINE, FinancialChartKind.AREA -> {
                val lineTarget = (widthDp * 1.15f).roundToInt().coerceIn(80, 320)
                FinancialChartDownsampler.lttb(visibleRawPoints, lineTarget)
            }
        }
    }

    val yAxisSolution = remember(displayPoints, series.kind, series.baselinePolicy, series.yScaleConfig) {
        FinancialChartYAxisSolver.solve(
            points = displayPoints,
            kind = series.kind,
            baselinePolicy = series.baselinePolicy,
            config = series.yScaleConfig,
        )
    }

    val canvasSize = ChartSize(
        width = max(canvasIntSize.width.toFloat(), 1f),
        height = max(canvasIntSize.height.toFloat(), 1f),
    )

    val coordinateSystem = remember(
        canvasSize,
        scaledInsets,
        viewport.visibleDomain,
        yAxisSolution.domain,
        style.showsVolume,
        series.kind,
    ) {
        val showVol = style.showsVolume || series.kind == FinancialChartKind.CANDLES
        FinancialChartCoordinateSystem.create(
            canvasSize = canvasSize,
            insets = scaledInsets,
            xDomain = viewport.visibleDomain,
            yDomain = yAxisSolution.domain,
            showsVolume = showVol,
        )
    }

    val placedTradeMarkers = remember(
        series.tradeMarkers,
        displayPoints,
        series.kind,
        coordinateSystem,
        densityScale,
    ) {
        FinancialChartTradeMarkerLayout.place(
            markers = series.tradeMarkers,
            displayPoints = displayPoints,
            kind = series.kind,
            coordinateSystem = coordinateSystem,
            scale = densityScale,
        )
    }

    // Resolve scrub point & propagate changes with light haptic ticks
    val scrubSourcePoints = if (series.kind == FinancialChartKind.CANDLES) displayPoints else series.points
    val activeSelection: Pair<FinancialChartPoint, FinancialChartSelection>? = remember(
        activeScrubScreenX,
        scrubSourcePoints,
        coordinateSystem,
    ) {
        val screenX = activeScrubScreenX ?: return@remember null
        if (scrubSourcePoints.isEmpty()) return@remember null
        val targetDataX = coordinateSystem.dataX(screenX)
        val idx = FinancialChartDownsampler.nearestIndex(scrubSourcePoints, targetDataX) ?: return@remember null
        val pt = scrubSourcePoints[idx]
        val axisMillis = coordinateSystem.axisTimestamps(series.points, 5)
        pt to FinancialChartSelection(
            point = pt,
            index = idx,
            axisEpochMillis = axisMillis,
        )
    }

    LaunchedEffect(activeSelection) {
        val nextIndex = activeSelection?.second?.index ?: -1
        if (nextIndex != -1 && nextIndex != selectedSourceIndex && selectedSourceIndex != -1) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        selectedSourceIndex = nextIndex
        onSelectionChanged(activeSelection?.second)
    }

    // Morph animation between non-candle range/series transitions
    val morphProgress = remember { Animatable(1f) }
    var previousCurve by remember { mutableStateOf<FinancialChartMorphCurve?>(null) }
    var morphFromCurve by remember { mutableStateOf<FinancialChartMorphCurve?>(null) }
    var morphToCurve by remember { mutableStateOf<FinancialChartMorphCurve?>(null) }
    var lastMorphedSeriesId by remember { mutableStateOf(series.id) }

    val exactTargetCurve = remember(displayPoints, coordinateSystem) {
        if (displayPoints.size >= 2 && canvasIntSize.width > 10 && canvasIntSize.height > 10) {
            FinancialChartMorphCurve.exact(displayPoints, coordinateSystem)
        } else {
            null
        }
    }

    LaunchedEffect(series.id, series.kind, canvasIntSize) {
        if (canvasIntSize.width <= 10 || canvasIntSize.height <= 10) return@LaunchedEffect
        val prevCurve = previousCurve
        if (lastMorphedSeriesId != series.id &&
            series.kind != FinancialChartKind.CANDLES &&
            prevCurve != null &&
            displayPoints.size >= 2
        ) {
            val (alignedFrom, alignedTo) = FinancialChartMorphCurve.alignedPair(
                sourceCurve = prevCurve,
                targetPoints = displayPoints,
                coordinateSystem = coordinateSystem,
            )
            morphFromCurve = alignedFrom
            morphToCurve = alignedTo
            morphProgress.snapTo(0f)
            morphProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
            )
        }
        if (exactTargetCurve != null) {
            previousCurve = exactTargetCurve
        }
        lastMorphedSeriesId = series.id
    }

    // Cold-load ambient wave transition
    val showLoadingWave = isLoading && displayPoints.isEmpty()
    val infiniteTransition = rememberInfiniteTransition(label = "chartAmbient")
    val loadingPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "loadingWavePhase",
    )

    val pulseProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "endpointPulse",
    )

    val axisTimestamps = remember(series.points, coordinateSystem) {
        coordinateSystem.axisTimestamps(series.points, 5)
    }

    val extremaTextStyle = remember(colors.textSecondary) {
        TextStyle(
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = colors.textSecondary,
        )
    }
    val tradeBadgeTextStyle = remember {
        TextStyle(
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
    }

    Column(
        modifier = modifier
            .semantics {
                accessibilityLabel?.let { contentDescription = it }
            },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .onSizeChanged { canvasIntSize = it }
                .financialChartGestures(
                    enabled = displayPoints.isNotEmpty() && !showLoadingWave,
                    allowsZoomAndPan = series.allowsZoomAndPan,
                    isZoomed = viewport.isZoomed,
                    onScrubStart = { sx -> activeScrubScreenX = sx },
                    onScrubMove = { sx -> activeScrubScreenX = sx },
                    onScrubEnd = { activeScrubScreenX = null },
                    onZoom = { factor, anchor -> viewport = viewport.zoomed(factor, anchor) },
                    onPanDeltaFraction = { delta -> viewport = viewport.panned(delta) },
                    onResetZoom = { viewport = viewport.reset(series.xDomain) },
                ),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val plot = coordinateSystem.plotRect
                val plotComposeRect = Rect(plot.minX, plot.minY, plot.maxX, plot.maxY)

                if (showLoadingWave) {
                    val waveCurve = FinancialChartMorphCurve.loadingWave(phase = loadingPhase.toDouble())
                    val offsets = waveCurve.screenPoints(plot).map { Offset(it.x, it.y) }
                    FinancialChartCanvasRenderers.drawLineAndArea(
                        scope = this,
                        plotRect = plotComposeRect,
                        screenOffsets = offsets,
                        style = style.copy(
                            areaFillStyle = com.zhmushan.vicu.core.charts.FinancialChartAreaFillStyle.Gradient,
                            areaTopOpacity = 0.14f,
                            areaBottomOpacity = 0.01f,
                        ),
                        effectiveColor = colors.textSecondary.copy(alpha = 0.42f),
                    )
                    return@Canvas
                }

                if (displayPoints.isEmpty()) return@Canvas

                FinancialChartCanvasRenderers.drawSessionBands(
                    scope = this,
                    coordinateSystem = coordinateSystem,
                    bands = series.sessionBands,
                    style = style,
                )

                if (style.showsGrid) {
                    FinancialChartCanvasRenderers.drawGrid(
                        scope = this,
                        coordinateSystem = coordinateSystem,
                        gridColor = style.gridColor,
                    )
                }

                FinancialChartCanvasRenderers.drawReferenceLine(
                    scope = this,
                    coordinateSystem = coordinateSystem,
                    baselinePlacement = yAxisSolution.baselinePlacement,
                    referenceLineColor = style.referenceLineColor,
                )

                FinancialChartCanvasRenderers.drawVolumeBars(
                    scope = this,
                    coordinateSystem = coordinateSystem,
                    points = displayPoints,
                    style = style,
                    densityScale = densityScale,
                )

                when (series.kind) {
                    FinancialChartKind.CANDLES -> {
                        FinancialChartCanvasRenderers.drawCandles(
                            scope = this,
                            coordinateSystem = coordinateSystem,
                            points = displayPoints,
                            style = style,
                            densityScale = densityScale,
                        )
                    }
                    FinancialChartKind.LINE, FinancialChartKind.AREA -> {
                        val isMorphing = morphProgress.value < 0.999f &&
                            morphFromCurve != null &&
                            morphToCurve != null
                        val screenOffsets = if (isMorphing) {
                            FinancialChartMorphCurve.interpolatedScreenPoints(
                                from = morphFromCurve!!,
                                to = morphToCurve!!,
                                progress = morphProgress.value,
                                plotRect = plot,
                            ).map { Offset(it.x, it.y) }
                        } else {
                            displayPoints.map { pt ->
                                Offset(coordinateSystem.x(pt.x), coordinateSystem.y(pt.close))
                            }
                        }

                        FinancialChartCanvasRenderers.drawLineAndArea(
                            scope = this,
                            plotRect = plotComposeRect,
                            screenOffsets = screenOffsets,
                            style = style,
                            effectiveColor = style.lineColor,
                        )

                        if (style.showsEndpointPulse &&
                            !isMorphing &&
                            activeSelection == null &&
                            screenOffsets.isNotEmpty()
                        ) {
                            val endPt = screenOffsets.last()
                            val pulseRadius = (4.dp.toPx() + 8.dp.toPx() * pulseProgress)
                            val pulseAlpha = (1f - pulseProgress) * 0.42f
                            drawCircle(
                                color = style.lineColor.copy(alpha = pulseAlpha),
                                radius = pulseRadius,
                                center = endPt,
                            )
                            drawCircle(
                                color = colors.groupedSurface,
                                radius = 4.2.dp.toPx(),
                                center = endPt,
                            )
                            drawCircle(
                                color = style.lineColor,
                                radius = 2.8.dp.toPx(),
                                center = endPt,
                            )
                        }
                    }
                }

                if (style.showsHighLowCallouts && activeSelection == null) {
                    FinancialChartCanvasRenderers.drawHighLowCallouts(
                        scope = this,
                        coordinateSystem = coordinateSystem,
                        points = displayPoints,
                        placedMarkers = placedTradeMarkers,
                        textMeasurer = textMeasurer,
                        textStyle = extremaTextStyle,
                        pillColor = colors.groupedSurface.copy(alpha = 0.88f),
                    )
                }

                if (placedTradeMarkers.isNotEmpty()) {
                    FinancialChartCanvasRenderers.drawTradeMarkers(
                        scope = this,
                        placedMarkers = placedTradeMarkers,
                        buyColor = style.positiveColor,
                        sellColor = colors.warning,
                        cutoutColor = colors.groupedSurface,
                        textMeasurer = textMeasurer,
                        badgeLabelStyle = tradeBadgeTextStyle,
                        densityScale = densityScale,
                    )
                }

                val selectedPoint = activeSelection?.first
                if (selectedPoint != null) {
                    FinancialChartCanvasRenderers.drawCrosshair(
                        scope = this,
                        coordinateSystem = coordinateSystem,
                        selectedPoint = selectedPoint,
                        showAnchorDot = series.kind != FinancialChartKind.CANDLES,
                        effectiveColor = style.lineColor,
                        crosshairColor = style.crosshairColor,
                        cutoutColor = colors.groupedSurface,
                    )
                }
            }

            // Clamped top timestamp pill above crosshair while scrubbing
            val scrubbed = activeSelection?.first
            if (scrubbed != null && scrubTimeFormatter != null && canvasIntSize.width > 0) {
                val label = scrubTimeFormatter(scrubbed.epochMillis)
                if (label.isNotBlank()) {
                    val cx = coordinateSystem.x(scrubbed.x)
                    var pillWidthPx by remember { mutableIntStateOf(0) }
                    val halfWidth = pillWidthPx * 0.5f
                    val minX = with(density) { 4.dp.toPx() }
                    val maxX = max(minX, canvasIntSize.width.toFloat() - pillWidthPx - minX)
                    val offsetX = (cx - halfWidth).coerceIn(minX, maxX).roundToInt()

                    Box(
                        modifier = Modifier
                            .offset { IntOffset(offsetX, 0) }
                            .onSizeChanged { pillWidthPx = it.width }
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.textPrimary)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = label,
                            style = VicuTheme.typography.caption.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                            color = colors.groupedSurface,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        if (showsTimeAxisStrip && axisTimeFormatter != null) {
            FinancialChartTimeAxisStrip(
                timestampsEpochMillis = axisTimestamps,
                formatter = axisTimeFormatter,
            )
        }
    }
}

/**
 * Evenly spaced 5-column time axis strip aligned directly with `FinancialChartCoordinateSystem.axisTimestamps`.
 */
@Composable
fun FinancialChartTimeAxisStrip(
    timestampsEpochMillis: List<Long?>,
    formatter: (Long) -> String,
    modifier: Modifier = Modifier,
) {
    val colors = VicuTheme.colors
    if (timestampsEpochMillis.isEmpty()) return
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        timestampsEpochMillis.forEach { epoch ->
            val label = epoch?.let(formatter).orEmpty()
            Text(
                text = label,
                style = VicuTheme.typography.caption.copy(fontSize = 11.sp),
                color = colors.textSecondary.copy(alpha = 0.78f),
                maxLines = 1,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/**
 * Non-interactive ultra-light Canvas sparkline for portfolio cards & indices.
 */
@Composable
fun StaticSparklineChartView(
    series: FinancialChartSeries,
    lineColor: Color,
    modifier: Modifier = Modifier,
    lineWidthDp: Float = 1.8f,
    areaTopOpacity: Float = 0.20f,
) {
    var canvasIntSize by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val scaledInsets = remember(density.density) { FinancialChartInsets.Sparkline.scaled(density.density) }

    val ySolution = remember(series.points, series.baselinePolicy, series.yScaleConfig) {
        FinancialChartYAxisSolver.solve(
            points = series.points,
            kind = FinancialChartKind.LINE,
            baselinePolicy = series.baselinePolicy,
            config = series.yScaleConfig,
        )
    }

    val style = remember(lineColor, lineWidthDp, areaTopOpacity) {
        FinancialChartStyle(
            lineColor = lineColor,
            positiveColor = lineColor,
            negativeColor = lineColor,
            lineWidthDp = lineWidthDp,
            areaTopOpacity = areaTopOpacity,
            areaBottomOpacity = 0.0f,
            showsEndpointPulse = false,
            showsSessionBands = false,
        )
    }

    Canvas(
        modifier = modifier.onSizeChanged { canvasIntSize = it },
    ) {
        if (series.points.size < 2 || canvasIntSize.width <= 4 || canvasIntSize.height <= 4) return@Canvas
        val sampled = FinancialChartDownsampler.lttb(series.points, targetCount = 64)
        val coordSys = FinancialChartCoordinateSystem.create(
            canvasSize = ChartSize(canvasIntSize.width.toFloat(), canvasIntSize.height.toFloat()),
            insets = scaledInsets,
            xDomain = series.xDomain,
            yDomain = ySolution.domain,
            showsVolume = false,
        )
        val offsets = sampled.map { Offset(coordSys.x(it.x), coordSys.y(it.close)) }
        val plot = coordSys.plotRect
        FinancialChartCanvasRenderers.drawLineAndArea(
            scope = this,
            plotRect = Rect(plot.minX, plot.minY, plot.maxX, plot.maxY),
            screenOffsets = offsets,
            style = style,
            effectiveColor = lineColor,
        )
    }
}
