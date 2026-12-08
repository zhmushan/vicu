package com.zhmushan.vicu.core.charts.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import com.zhmushan.vicu.core.charts.FinancialChartAreaFillStyle
import com.zhmushan.vicu.core.charts.FinancialChartBaselinePlacement
import com.zhmushan.vicu.core.charts.FinancialChartInterpolation
import com.zhmushan.vicu.core.charts.FinancialChartPlacedTradeMarker
import com.zhmushan.vicu.core.charts.FinancialChartPoint
import com.zhmushan.vicu.core.charts.FinancialChartSessionBand
import com.zhmushan.vicu.core.charts.FinancialChartStyle
import com.zhmushan.vicu.core.charts.FinancialChartTradeSide
import com.zhmushan.vicu.core.charts.engine.FinancialChartCoordinateSystem
import com.zhmushan.vicu.core.charts.engine.FinancialChartExtremaFormatter
import com.zhmushan.vicu.core.charts.engine.FinancialChartPathBuilder
import com.zhmushan.vicu.core.charts.engine.FinancialChartTradeMarkerLayout
import com.zhmushan.vicu.core.model.MarketSessionKind
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Pure Canvas drawing primitives shared by `FinancialChartView` and `StaticSparklineChartView`.
 */
internal object FinancialChartCanvasRenderers {

    fun drawSessionBands(
        scope: DrawScope,
        coordinateSystem: FinancialChartCoordinateSystem,
        bands: List<FinancialChartSessionBand>,
        style: FinancialChartStyle,
    ) {
        if (!style.showsSessionBands || bands.isEmpty()) return
        val plotRect = coordinateSystem.plotRect
        val bottomY = coordinateSystem.volumeRect?.maxY ?: plotRect.maxY
        val lower = coordinateSystem.xDomain.lowerBound
        val upper = coordinateSystem.xDomain.upperBound

        for (band in bands) {
            val fill = when (band.session) {
                MarketSessionKind.PRE_MARKET -> style.preMarketShadeColor
                MarketSessionKind.AFTER_HOURS -> style.afterHoursShadeColor
                MarketSessionKind.OVERNIGHT -> style.overnightShadeColor
                MarketSessionKind.REGULAR -> continue
            }
            val startX = max(band.startX, lower)
            val endX = min(band.endX, upper)
            if (endX <= startX) continue

            val leftPx = coordinateSystem.x(startX).coerceIn(plotRect.minX, plotRect.maxX)
            val rightPx = coordinateSystem.x(endX).coerceIn(plotRect.minX, plotRect.maxX)
            val widthPx = rightPx - leftPx
            if (widthPx > 0.5f) {
                scope.drawRect(
                    color = fill,
                    topLeft = Offset(leftPx, plotRect.minY),
                    size = Size(widthPx, bottomY - plotRect.minY),
                )
            }
        }
    }

    fun drawGrid(
        scope: DrawScope,
        coordinateSystem: FinancialChartCoordinateSystem,
        gridColor: Color,
    ) {
        val plot = coordinateSystem.plotRect
        if (plot.width <= 1f || plot.height <= 1f) return
        val strokeWidth = with(scope) { 0.75.dp.toPx() }
        val steps = 4
        for (i in 1 until steps) {
            val fraction = i.toFloat() / steps.toFloat()
            val y = plot.minY + plot.height * fraction
            scope.drawLine(
                color = gridColor,
                start = Offset(plot.minX, y),
                end = Offset(plot.maxX, y),
                strokeWidth = strokeWidth,
            )
        }
    }

    fun drawReferenceLine(
        scope: DrawScope,
        coordinateSystem: FinancialChartCoordinateSystem,
        baselinePlacement: FinancialChartBaselinePlacement,
        referenceLineColor: Color,
    ) {
        if (baselinePlacement !is FinancialChartBaselinePlacement.InPlot) return
        val y = coordinateSystem.y(baselinePlacement.value)
        val plot = coordinateSystem.plotRect
        if (y < plot.minY - 2f || y > plot.maxY + 2f) return

        val dash = with(scope) { 4.dp.toPx() }
        val gap = with(scope) { 4.dp.toPx() }
        val strokeWidth = with(scope) { 1.dp.toPx() }
        scope.drawLine(
            color = referenceLineColor,
            start = Offset(plot.minX, y),
            end = Offset(plot.maxX, y),
            strokeWidth = strokeWidth,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, gap), 0f),
        )
    }

    fun drawVolumeBars(
        scope: DrawScope,
        coordinateSystem: FinancialChartCoordinateSystem,
        points: List<FinancialChartPoint>,
        style: FinancialChartStyle,
        densityScale: Float,
    ) {
        if (coordinateSystem.volumeRect == null || points.isEmpty()) return
        val maxVolume = points.maxOfOrNull { it.sanitizedVolume } ?: 0.0
        if (maxVolume <= 0.0) return

        val barWidth = coordinateSystem.candleWidth(points.size, densityScale)
        val minBarHeight = with(scope) { 1.dp.toPx() }
        val posColor = style.positiveColor.copy(alpha = style.volumeOpacity)
        val negColor = style.negativeColor.copy(alpha = style.volumeOpacity)

        for (point in points) {
            val rect = coordinateSystem.volumeBarRect(
                point = point,
                maxVolume = maxVolume,
                barWidth = barWidth,
                minBarHeight = minBarHeight,
            ) ?: continue
            scope.drawRect(
                color = if (point.isBullish) posColor else negColor,
                topLeft = Offset(rect.left, rect.top),
                size = Size(rect.width, rect.height),
            )
        }
    }

    fun drawLineAndArea(
        scope: DrawScope,
        plotRect: Rect,
        screenOffsets: List<Offset>,
        style: FinancialChartStyle,
        effectiveColor: Color,
    ) {
        if (screenOffsets.isEmpty()) return
        if (screenOffsets.size == 1) {
            val p = screenOffsets[0]
            val r = with(scope) { 3.dp.toPx() }
            scope.drawCircle(color = effectiveColor, radius = r, center = p)
            return
        }

        val linePath = FinancialChartPathBuilder.buildLinePath(screenOffsets, style.interpolation)
        val areaPath = FinancialChartPathBuilder.buildAreaPath(
            points = screenOffsets,
            interpolation = style.interpolation,
            baselineY = plotRect.bottom,
        )

        when (val fillStyle = style.areaFillStyle) {
            FinancialChartAreaFillStyle.None -> Unit
            FinancialChartAreaFillStyle.Gradient -> {
                scope.drawPath(
                    path = areaPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            effectiveColor.copy(alpha = style.areaTopOpacity),
                            effectiveColor.copy(alpha = style.areaBottomOpacity),
                        ),
                        startY = plotRect.top,
                        endY = plotRect.bottom,
                    ),
                )
            }
            is FinancialChartAreaFillStyle.DotMatrix -> {
                drawDotMatrixArea(
                    scope = scope,
                    areaPath = areaPath,
                    plotRect = plotRect,
                    effectiveColor = effectiveColor,
                    style = style,
                    dotStyle = fillStyle,
                )
            }
        }

        val strokeWidthPx = with(scope) { style.lineWidthDp.dp.toPx() }
        if (style.glowRadiusDp > 0f && style.glowOpacity > 0f) {
            val glowWidthPx = strokeWidthPx + with(scope) { style.glowRadiusDp.dp.toPx() }
            scope.drawPath(
                path = linePath,
                color = effectiveColor.copy(alpha = style.glowOpacity),
                style = Stroke(width = glowWidthPx, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }

        scope.clipRect(
            left = plotRect.left - strokeWidthPx,
            top = plotRect.top - strokeWidthPx * 2f,
            right = plotRect.right + strokeWidthPx,
            bottom = plotRect.bottom + strokeWidthPx * 2f,
        ) {
            scope.drawPath(
                path = linePath,
                color = effectiveColor,
                style = Stroke(width = strokeWidthPx, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )

            val highlight = style.lineHighlightColor
            if (highlight != null && style.lineHighlightWidthDp > 0f) {
                scope.drawPath(
                    path = linePath,
                    color = highlight,
                    style = Stroke(
                        width = with(scope) { style.lineHighlightWidthDp.dp.toPx() },
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
            }
        }
    }

    private fun drawDotMatrixArea(
        scope: DrawScope,
        areaPath: Path,
        plotRect: Rect,
        effectiveColor: Color,
        style: FinancialChartStyle,
        dotStyle: FinancialChartAreaFillStyle.DotMatrix,
    ) {
        scope.clipPath(areaPath) {
            scope.drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        effectiveColor.copy(alpha = style.areaTopOpacity * 0.58f),
                        effectiveColor.copy(alpha = style.areaBottomOpacity * 0.5f),
                    ),
                    startY = plotRect.top,
                    endY = plotRect.bottom,
                ),
                topLeft = plotRect.topLeft,
                size = plotRect.size,
            )

            val spacingPx = with(scope) { max(dotStyle.spacingDp, 3.5f).dp.toPx() }
            val radiusPx = with(scope) { (max(dotStyle.dotDiameterDp, 0.8f) * 0.5f).dp.toPx() }
            val height = max(plotRect.height, 1f)

            var rowIdx = 0
            var y = plotRect.top + spacingPx * 0.5f
            while (y < plotRect.bottom) {
                val verticalFade = 1f - ((y - plotRect.top) / height).coerceIn(0f, 1f)
                val dotAlpha = (style.areaTopOpacity * 1.45f * verticalFade).coerceIn(0.03f, 0.42f)
                val dotColor = effectiveColor.copy(alpha = dotAlpha)
                val xOffset = if (rowIdx % 2 == 1) spacingPx * 0.5f else 0f
                var x = plotRect.left + xOffset + spacingPx * 0.25f
                while (x <= plotRect.right) {
                    scope.drawCircle(
                        color = dotColor,
                        radius = radiusPx,
                        center = Offset(x, y),
                    )
                    x += spacingPx
                }
                rowIdx++
                y += spacingPx
            }
        }
    }

    fun drawCandles(
        scope: DrawScope,
        coordinateSystem: FinancialChartCoordinateSystem,
        points: List<FinancialChartPoint>,
        style: FinancialChartStyle,
        densityScale: Float,
    ) {
        if (points.isEmpty()) return
        val candleWidth = coordinateSystem.candleWidth(points.size, densityScale)
        val wickWidth = coordinateSystem.wickWidth(candleWidth, densityScale)
        val minBodyHeight = with(scope) { 1.5.dp.toPx() }
        val cornerPx = if (candleWidth >= with(scope) { 3.5.dp.toPx() }) {
            with(scope) { 0.8.dp.toPx() }
        } else {
            0f
        }

        for (point in points) {
            val candleColor = if (point.isBullish) style.positiveColor else style.negativeColor
            val cx = coordinateSystem.x(point.x)
            val highY = coordinateSystem.y(point.sanitizedHigh)
            val lowY = coordinateSystem.y(point.sanitizedLow)
            scope.drawLine(
                color = candleColor,
                start = Offset(cx, highY),
                end = Offset(cx, lowY),
                strokeWidth = wickWidth,
                cap = StrokeCap.Round,
            )

            val body = coordinateSystem.candleBodyRect(
                point = point,
                width = candleWidth,
                minBodyHeight = minBodyHeight,
            )
            if (cornerPx > 0f) {
                scope.drawRoundRect(
                    color = candleColor,
                    topLeft = Offset(body.left, body.top),
                    size = Size(body.width, body.height),
                    cornerRadius = CornerRadius(cornerPx, cornerPx),
                )
            } else {
                scope.drawRect(
                    color = candleColor,
                    topLeft = Offset(body.left, body.top),
                    size = Size(body.width, body.height),
                )
            }
        }
    }

    fun drawHighLowCallouts(
        scope: DrawScope,
        coordinateSystem: FinancialChartCoordinateSystem,
        points: List<FinancialChartPoint>,
        placedMarkers: List<FinancialChartPlacedTradeMarker>,
        textMeasurer: TextMeasurer,
        textStyle: TextStyle,
        pillColor: Color,
    ) {
        if (points.size < 2) return
        var highPoint = points[0]
        var lowPoint = points[0]
        for (p in points) {
            if (p.sanitizedHigh > highPoint.sanitizedHigh) highPoint = p
            if (p.sanitizedLow < lowPoint.sanitizedLow) lowPoint = p
        }
        if (abs(highPoint.sanitizedHigh - lowPoint.sanitizedLow) < 1e-9) return

        val plot = coordinateSystem.plotRect
        drawSingleCallout(
            scope = scope,
            coordinateSystem = coordinateSystem,
            anchorX = coordinateSystem.x(highPoint.x),
            anchorY = coordinateSystem.y(highPoint.sanitizedHigh),
            label = FinancialChartExtremaFormatter.formatExtremaPrice(highPoint.sanitizedHigh),
            preferAbove = true,
            placedMarkers = placedMarkers,
            plotMinX = plot.minX,
            plotMaxX = plot.maxX,
            plotMinY = plot.minY,
            plotMaxY = plot.maxY,
            textMeasurer = textMeasurer,
            textStyle = textStyle,
            pillColor = pillColor,
        )
        drawSingleCallout(
            scope = scope,
            coordinateSystem = coordinateSystem,
            anchorX = coordinateSystem.x(lowPoint.x),
            anchorY = coordinateSystem.y(lowPoint.sanitizedLow),
            label = FinancialChartExtremaFormatter.formatExtremaPrice(lowPoint.sanitizedLow),
            preferAbove = false,
            placedMarkers = placedMarkers,
            plotMinX = plot.minX,
            plotMaxX = plot.maxX,
            plotMinY = plot.minY,
            plotMaxY = plot.maxY,
            textMeasurer = textMeasurer,
            textStyle = textStyle,
            pillColor = pillColor,
        )
    }

    private fun drawSingleCallout(
        scope: DrawScope,
        coordinateSystem: FinancialChartCoordinateSystem,
        anchorX: Float,
        anchorY: Float,
        label: String,
        preferAbove: Boolean,
        placedMarkers: List<FinancialChartPlacedTradeMarker>,
        plotMinX: Float,
        plotMaxX: Float,
        plotMinY: Float,
        plotMaxY: Float,
        textMeasurer: TextMeasurer,
        textStyle: TextStyle,
        pillColor: Color,
    ) {
        val measured = textMeasurer.measure(label, textStyle)
        val padH = with(scope) { 5.dp.toPx() }
        val padV = with(scope) { 2.dp.toPx() }
        val boxW = measured.size.width + padH * 2f
        val boxH = measured.size.height + padV * 2f
        val tickW = with(scope) { 10.dp.toPx() }

        val placeRight = anchorX + tickW + boxW <= plotMaxX - 4f
        val rawBoxLeft = if (placeRight) anchorX + tickW else anchorX - tickW - boxW
        val boxLeft = rawBoxLeft.coerceIn(plotMinX + 2f, max(plotMinX + 2f, plotMaxX - boxW - 2f))

        val offsetY = with(scope) { 4.dp.toPx() }
        var boxTop = if (preferAbove) {
            anchorY - boxH - offsetY
        } else {
            anchorY + offsetY
        }
        val markerAvoidRadius = with(scope) { 14.dp.toPx() }
        if (placedMarkers.any { abs(it.badgeCenter.x - (boxLeft + boxW * 0.5f)) < boxW * 0.7f && abs(it.badgeCenter.y - (boxTop + boxH * 0.5f)) < markerAvoidRadius }) {
            boxTop = if (preferAbove) anchorY + offsetY else anchorY - boxH - offsetY
        }
        boxTop = boxTop.coerceIn(plotMinY + 2f, max(plotMinY + 2f, plotMaxY - boxH - 2f))

        val tickEndX = if (placeRight) boxLeft else boxLeft + boxW
        scope.drawLine(
            color = textStyle.color.copy(alpha = 0.45f),
            start = Offset(anchorX, anchorY),
            end = Offset(tickEndX, anchorY.coerceIn(plotMinY + 2f, plotMaxY - 2f)),
            strokeWidth = with(scope) { 0.85.dp.toPx() },
        )
        scope.drawRoundRect(
            color = pillColor,
            topLeft = Offset(boxLeft, boxTop),
            size = Size(boxW, boxH),
            cornerRadius = CornerRadius(boxH * 0.35f, boxH * 0.35f),
        )
        scope.drawText(
            textLayoutResult = measured,
            topLeft = Offset(boxLeft + padH, boxTop + padV),
        )
    }

    fun drawTradeMarkers(
        scope: DrawScope,
        placedMarkers: List<FinancialChartPlacedTradeMarker>,
        buyColor: Color,
        sellColor: Color,
        cutoutColor: Color,
        textMeasurer: TextMeasurer,
        badgeLabelStyle: TextStyle,
        densityScale: Float,
    ) {
        if (placedMarkers.isEmpty()) return
        val radius = FinancialChartTradeMarkerLayout.BADGE_DIAMETER * 0.5f * densityScale
        val ringWidth = with(scope) { 1.5.dp.toPx() }
        val stemWidth = with(scope) { 1.dp.toPx() }

        for (marker in placedMarkers) {
            val fill = when (marker.side) {
                FinancialChartTradeSide.BUY -> buyColor
                FinancialChartTradeSide.SELL -> sellColor
            }
            val anchor = Offset(marker.anchorPoint.x, marker.anchorPoint.y)
            val center = Offset(marker.badgeCenter.x, marker.badgeCenter.y)

            scope.drawLine(
                color = fill.copy(alpha = 0.65f),
                start = anchor,
                end = center,
                strokeWidth = stemWidth,
            )
            scope.drawCircle(
                color = fill.copy(alpha = 0.9f),
                radius = with(scope) { 2.dp.toPx() },
                center = anchor,
            )
            scope.drawCircle(
                color = cutoutColor,
                radius = radius + ringWidth,
                center = center,
            )
            scope.drawCircle(
                color = fill,
                radius = radius,
                center = center,
            )

            val glyph = if (marker.side == FinancialChartTradeSide.BUY) "B" else "S"
            val label = if (marker.clusterCount > 1) "$glyph+" else glyph
            val measured = textMeasurer.measure(label, badgeLabelStyle)
            scope.drawText(
                textLayoutResult = measured,
                topLeft = Offset(
                    x = center.x - measured.size.width * 0.5f,
                    y = center.y - measured.size.height * 0.5f,
                ),
            )
        }
    }

    fun drawCrosshair(
        scope: DrawScope,
        coordinateSystem: FinancialChartCoordinateSystem,
        selectedPoint: FinancialChartPoint,
        showAnchorDot: Boolean,
        effectiveColor: Color,
        crosshairColor: Color,
        cutoutColor: Color,
    ) {
        val plot = coordinateSystem.plotRect
        val bottomY = coordinateSystem.volumeRect?.maxY ?: plot.maxY
        val cx = coordinateSystem.x(selectedPoint.x).coerceIn(plot.minX, plot.maxX)
        val cy = coordinateSystem.y(selectedPoint.close).coerceIn(plot.minY, plot.maxY)

        val dash = with(scope) { 3.5.dp.toPx() }
        val gap = with(scope) { 3.5.dp.toPx() }
        val lineWidth = with(scope) { 1.dp.toPx() }
        val dashEffect = PathEffect.dashPathEffect(floatArrayOf(dash, gap), 0f)

        scope.drawLine(
            color = crosshairColor,
            start = Offset(cx, plot.minY),
            end = Offset(cx, bottomY),
            strokeWidth = lineWidth,
            pathEffect = dashEffect,
        )
        scope.drawLine(
            color = crosshairColor.copy(alpha = crosshairColor.alpha * 0.72f),
            start = Offset(plot.minX, cy),
            end = Offset(plot.maxX, cy),
            strokeWidth = lineWidth,
            pathEffect = dashEffect,
        )

        if (showAnchorDot) {
            scope.drawCircle(
                color = effectiveColor.copy(alpha = 0.22f),
                radius = with(scope) { 9.dp.toPx() },
                center = Offset(cx, cy),
            )
            scope.drawCircle(
                color = cutoutColor,
                radius = with(scope) { 5.dp.toPx() },
                center = Offset(cx, cy),
            )
            scope.drawCircle(
                color = effectiveColor,
                radius = with(scope) { 3.5.dp.toPx() },
                center = Offset(cx, cy),
            )
        }
    }
}
