package com.zhmushan.vicu.core.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhmushan.vicu.core.charts.ui.ChartGestureArbiter
import com.zhmushan.vicu.core.designsystem.VicuCard
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.model.AppFormatting
import com.zhmushan.vicu.core.model.BigDecimalMath
import java.math.BigDecimal
import java.math.RoundingMode

@Immutable
data class OptionPayoffLabels(
    val title: String = "Expiration P&L",
    val previewBadge: String = "1 ct preview",
    val scrubHint: String = "Drag to inspect expiry P&L",
    val atCurrentSpot: String = "At current price",
    val atExpiryPriceText: (String) -> String = { price -> "At expiry $price" },
    val maxProfit: String = "Max profit",
    val breakeven: String = "Breakeven",
    val maxLoss: String = "Max loss",
    val unlimited: String = "Unlimited",
)

private val PAYOFF_ZERO_TOLERANCE = BigDecimal("0.005")
private val COMPACT_PAYOFF_THRESHOLD = BigDecimal("100000")

/**
 * Interactive US-equity single-leg option expiration payoff diagram rendered on Compose [Canvas]
 * with directional gesture arbitration (left 24dp edge reserved for predictive back) and
 * magnetic landmark snapping.
 */
@Composable
fun OptionPayoffChartCard(
    spec: OptionPayoffSpec,
    underlyingSymbol: String,
    modifier: Modifier = Modifier,
    labels: OptionPayoffLabels = OptionPayoffLabels(),
    headerTrailingContent: (@Composable () -> Unit)? = null,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val metrics = remember(spec) { OptionPayoffEngine.computeMetrics(spec) }
    var scrubSample by remember(spec) { mutableStateOf<OptionPayoffScrubSample?>(null) }

    VicuCard(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 38.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = labels.title,
                            style = typography.rowValue,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (spec.isSimulatedPreview) {
                            Text(
                                text = labels.previewBadge,
                                style = typography.caption.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                                color = colors.textSecondary,
                                maxLines = 1,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(colors.chipMutedFill)
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                    }

                    val sample = scrubSample
                    val subtitle = if (sample != null) {
                        val formattedPrice = formatPayoffPrice(sample.underlyingPrice, spec.currencyCode)
                        labels.atExpiryPriceText(formattedPrice)
                    } else {
                        labels.scrubHint
                    }
                    Text(
                        text = subtitle,
                        style = if (sample != null) typography.withTabularNumbers(typography.caption) else typography.caption,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (headerTrailingContent != null && scrubSample == null) {
                        headerTrailingContent()
                    }
                    val sample = scrubSample
                    if (sample != null) {
                        val tint = pnlTint(sample.expirationPnL, colors.positive, colors.negative, colors.textSecondary)
                        Text(
                            text = formatSignedPayoffMoney(sample.expirationPnL, spec.currencyCode),
                            style = typography.withTabularNumbers(typography.rowValue),
                            color = tint,
                            maxLines = 1,
                        )
                        sample.returnFraction?.let { ret ->
                            Text(
                                text = AppFormatting.signedPercent(ret, fractionLength = 1),
                                style = typography.withTabularNumbers(typography.caption.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold)),
                                color = tint,
                                maxLines = 1,
                            )
                        }
                    } else if (metrics.spotPnL != null) {
                        val tint = pnlTint(metrics.spotPnL, colors.positive, colors.negative, colors.textSecondary)
                        Text(
                            text = formatSignedPayoffMoney(metrics.spotPnL, spec.currencyCode),
                            style = typography.withTabularNumbers(typography.rowValue),
                            color = tint,
                            maxLines = 1,
                        )
                        Text(
                            text = labels.atCurrentSpot,
                            style = typography.caption.copy(fontSize = 11.sp),
                            color = colors.textSecondary,
                            maxLines = 1,
                        )
                    }
                }
            }

            OptionPayoffCanvasPlot(
                spec = spec,
                metrics = metrics,
                scrubSample = scrubSample,
                onScrubChanged = { scrubSample = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(176.dp),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                PayoffMetricColumn(
                    title = labels.maxProfit,
                    value = formatPayoffBound(metrics.maxProfit, spec.currencyCode, labels.unlimited),
                    tint = colors.positive,
                    alignment = Alignment.Start,
                    modifier = Modifier.weight(1f),
                )
                PayoffMetricColumn(
                    title = labels.breakeven,
                    value = metrics.breakeven?.let { formatPayoffPrice(it, spec.currencyCode) }
                        ?: AppFormatting.PLACEHOLDER,
                    tint = colors.textPrimary,
                    alignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f),
                )
                PayoffMetricColumn(
                    title = labels.maxLoss,
                    value = formatPayoffBound(metrics.maxLoss, spec.currencyCode, labels.unlimited),
                    tint = colors.negative,
                    alignment = Alignment.End,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun PayoffMetricColumn(
    title: String,
    value: String,
    tint: Color,
    alignment: Alignment.Horizontal,
    modifier: Modifier = Modifier,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    Column(
        modifier = modifier,
        horizontalAlignment = alignment,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            text = title,
            style = typography.caption.copy(fontSize = 11.sp),
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = typography.withTabularNumbers(typography.caption.copy(fontWeight = FontWeight.Bold)),
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun OptionPayoffCanvasPlot(
    spec: OptionPayoffSpec,
    metrics: OptionPayoffMetrics,
    scrubSample: OptionPayoffScrubSample?,
    onScrubChanged: (OptionPayoffScrubSample?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VicuTheme.colors
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val viewConfig = LocalViewConfiguration.current
    val haptics = LocalHapticFeedback.current

    val currentSpec by rememberUpdatedState(spec)
    val currentMetrics by rememberUpdatedState(metrics)
    val currentOnScrubChanged by rememberUpdatedState(onScrubChanged)

    val vertices = remember(spec, metrics) { OptionPayoffEngine.exactVertices(spec, metrics) }
    val plotLeftPx = with(density) { 6.dp.toPx() }
    val plotRightPx = with(density) { 6.dp.toPx() }
    val plotTopPx = with(density) { 14.dp.toPx() }
    val plotBottomPx = with(density) { 26.dp.toPx() }
    val edgeExclusionPx = with(density) { 24.dp.toPx() }

    Box(
        modifier = modifier.pointerInput(spec, metrics) {
            var lastSnappedAnchor: OptionPayoffAnchor? = null
            val touchSlopPx = viewConfig.touchSlop

            fun emitScrub(xPx: Float) {
                val plotWidth = (size.width - plotLeftPx - plotRightPx).coerceAtLeast(1f)
                val normX = ((xPx - plotLeftPx) / plotWidth).coerceIn(0f, 1f)
                val next = OptionPayoffEngine.scrubSample(
                    spec = currentSpec,
                    metrics = currentMetrics,
                    normalizedX = normX,
                )
                if (next.snappedAnchor != null && next.snappedAnchor != lastSnappedAnchor) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                lastSnappedAnchor = next.snappedAnchor
                currentOnScrubChanged(next)
            }

            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val startPos = down.position
                if (startPos.x <= edgeExclusionPx) {
                    return@awaitEachGesture
                }

                val holdThresholdMs = 140L
                val downTimeMs = System.currentTimeMillis()
                var claiming = false

                while (true) {
                    val event = if (!claiming) {
                        val elapsed = System.currentTimeMillis() - downTimeMs
                        val remaining = (holdThresholdMs - elapsed).coerceAtLeast(1L)
                        withTimeoutOrNull(remaining) {
                            awaitPointerEvent(PointerEventPass.Main)
                        }
                    } else {
                        awaitPointerEvent(PointerEventPass.Main)
                    }

                    if (event == null) {
                        if (!claiming) {
                            claiming = true
                            emitScrub(startPos.x)
                        }
                        continue
                    }

                    val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                    if (change == null || change.changedToUpIgnoreConsumed()) {
                        if (claiming) {
                            lastSnappedAnchor = null
                            currentOnScrubChanged(null)
                        }
                        break
                    }

                    if (!claiming) {
                        val dx = change.position.x - startPos.x
                        val dy = change.position.y - startPos.y
                        when (ChartGestureArbiter.classifyDrag(
                            startX = startPos.x,
                            dx = dx,
                            dy = dy,
                            edgeExclusionPx = edgeExclusionPx,
                            touchSlopPx = touchSlopPx,
                        )) {
                            ChartGestureArbiter.DragIntent.YIELD_TO_SYSTEM_BACK,
                            ChartGestureArbiter.DragIntent.YIELD_TO_VERTICAL_SCROLL -> {
                                break
                            }
                            ChartGestureArbiter.DragIntent.CLAIM_HORIZONTAL -> {
                                claiming = true
                                change.consume()
                                emitScrub(change.position.x)
                            }
                            ChartGestureArbiter.DragIntent.UNDECIDED -> Unit
                        }
                    } else {
                        if (change.positionChange() != Offset.Zero) {
                            change.consume()
                        }
                        emitScrub(change.position.x)
                    }
                }
            }
        },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (vertices.size < 2) return@Canvas
            val plotRect = Rect(
                left = plotLeftPx,
                top = plotTopPx,
                right = (size.width - plotRightPx).coerceAtLeast(plotLeftPx + 1f),
                bottom = (size.height - plotBottomPx).coerceAtLeast(plotTopPx + 1f),
            )
            val priceSpan = metrics.priceMax.subtract(metrics.priceMin).max(BigDecimal("0.01"))
            val pnlSpan = metrics.pnlMax.subtract(metrics.pnlMin).max(BigDecimal("0.01"))

            fun xForPrice(price: BigDecimal): Float {
                val ratio = BigDecimalMath.safeDivide(price.subtract(metrics.priceMin), priceSpan, scale = 6)
                    ?.toFloat()?.coerceIn(0f, 1f) ?: 0f
                return plotRect.left + ratio * plotRect.width
            }

            fun yForPnl(pnl: BigDecimal): Float {
                val ratio = BigDecimalMath.safeDivide(pnl.subtract(metrics.pnlMin), pnlSpan, scale = 6)
                    ?.toFloat()?.coerceIn(0f, 1f) ?: 0f
                return plotRect.bottom - ratio * plotRect.height
            }

            val points = vertices.map { v -> Offset(xForPrice(v.price), yForPnl(v.pnl)) }
            val zeroY = yForPnl(BigDecimal.ZERO)

            // 1. Subtle horizontal $0 reference line
            drawLine(
                color = colors.divider.copy(alpha = 0.7f),
                start = Offset(plotRect.left, zeroY),
                end = Offset(plotRect.right, zeroY),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())),
            )

            // 2. Profit & loss gradient areas + piecewise payoff strokes
            for (i in 0 until points.lastIndex) {
                val p0 = points[i]
                val p1 = points[i + 1]
                val v0 = vertices[i].pnl
                val v1 = vertices[i + 1].pnl
                val isProfit = v0.add(v1) >= BigDecimal.ZERO
                val segColor = if (isProfit) colors.positive else colors.negative

                val fillPath = Path().apply {
                    moveTo(p0.x, zeroY)
                    lineTo(p0.x, p0.y)
                    lineTo(p1.x, p1.y)
                    lineTo(p1.x, zeroY)
                    close()
                }
                val brush = if (isProfit) {
                    Brush.verticalGradient(
                        colors = listOf(segColor.copy(alpha = 0.24f), segColor.copy(alpha = 0.03f)),
                        startY = plotRect.top,
                        endY = zeroY,
                    )
                } else {
                    Brush.verticalGradient(
                        colors = listOf(segColor.copy(alpha = 0.03f), segColor.copy(alpha = 0.24f)),
                        startY = zeroY,
                        endY = plotRect.bottom,
                    )
                }
                drawPath(path = fillPath, brush = brush)

                drawLine(
                    color = segColor,
                    start = p0,
                    end = p1,
                    strokeWidth = 2.4.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }

            // 3. Strike vertical hairline
            if (spec.strike > metrics.priceMin && spec.strike < metrics.priceMax) {
                val strikeX = xForPrice(spec.strike)
                drawLine(
                    color = colors.divider.copy(alpha = 0.55f),
                    start = Offset(strikeX, plotRect.top),
                    end = Offset(strikeX, plotRect.bottom),
                    strokeWidth = 0.8.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 3.dp.toPx())),
                )
            }

            // 4. Current spot vertical reference + dot
            spec.safeUnderlyingPrice?.takeIf { it >= metrics.priceMin && it <= metrics.priceMax }?.let { spot ->
                val spotX = xForPrice(spot)
                val spotY = yForPnl(OptionPayoffEngine.expirationPnL(spec, spot))
                drawLine(
                    color = colors.textPrimary.copy(alpha = 0.28f),
                    start = Offset(spotX, plotRect.top),
                    end = Offset(spotX, plotRect.bottom),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())),
                )
                drawCircle(
                    color = colors.groupedSurface,
                    radius = 5.5.dp.toPx(),
                    center = Offset(spotX, spotY),
                )
                drawCircle(
                    color = colors.textPrimary,
                    radius = 4.dp.toPx(),
                    center = Offset(spotX, spotY),
                )
            }

            // 5. Breakeven dot on $0 line
            metrics.breakeven?.takeIf { it >= metrics.priceMin && it <= metrics.priceMax }?.let { be ->
                val beX = xForPrice(be)
                drawCircle(
                    color = colors.groupedSurface,
                    radius = 5.dp.toPx(),
                    center = Offset(beX, zeroY),
                )
                drawCircle(
                    color = colors.textPrimary.copy(alpha = 0.65f),
                    radius = 5.dp.toPx(),
                    center = Offset(beX, zeroY),
                    style = Stroke(width = 1.5.dp.toPx()),
                )
                drawCircle(
                    color = colors.textPrimary,
                    radius = 2.6.dp.toPx(),
                    center = Offset(beX, zeroY),
                )
            }

            // 6. Crisp X-axis price ticks (Min / BE or K / Max)
            drawAxisLabels(
                textMeasurer = textMeasurer,
                spec = spec,
                metrics = metrics,
                plotRect = plotRect,
                xForPrice = ::xForPrice,
                primaryColor = colors.textPrimary,
                secondaryColor = colors.textSecondary,
                canvasHeight = size.height,
            )

            // 7. Interactive crosshair overlay
            scrubSample?.let { sample ->
                val scrubX = plotRect.left + sample.normalizedX * plotRect.width
                val scrubY = yForPnl(sample.expirationPnL)
                val accent = pnlTint(sample.expirationPnL, colors.positive, colors.negative, colors.textPrimary)

                drawLine(
                    color = accent.copy(alpha = 0.45f),
                    start = Offset(scrubX, plotRect.top),
                    end = Offset(scrubX, plotRect.bottom),
                    strokeWidth = 1.1.dp.toPx(),
                )
                drawCircle(
                    color = accent.copy(alpha = 0.18f),
                    radius = 9.dp.toPx(),
                    center = Offset(scrubX, scrubY),
                )
                drawCircle(
                    color = colors.groupedSurface,
                    radius = 5.dp.toPx(),
                    center = Offset(scrubX, scrubY),
                )
                drawCircle(
                    color = accent,
                    radius = 4.2.dp.toPx(),
                    center = Offset(scrubX, scrubY),
                )
            }
        }
    }
}

private fun DrawScope.drawAxisLabels(
    textMeasurer: TextMeasurer,
    spec: OptionPayoffSpec,
    metrics: OptionPayoffMetrics,
    plotRect: Rect,
    xForPrice: (BigDecimal) -> Float,
    primaryColor: Color,
    secondaryColor: Color,
    canvasHeight: Float,
) {
    val captionStyle = TextStyle(
        color = secondaryColor,
        fontSize = 11.sp,
        fontFamily = FontFamily.Monospace,
    )
    val anchorStyle = TextStyle(
        color = primaryColor.copy(alpha = 0.78f),
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        fontFamily = FontFamily.Monospace,
    )

    val minLayout = textMeasurer.measure(formatCompactAxisPrice(metrics.priceMin), captionStyle)
    val labelTopY = (canvasHeight - minLayout.size.height - 2.dp.toPx()).coerceAtLeast(plotRect.bottom + 2f)
    drawText(
        textLayoutResult = minLayout,
        topLeft = Offset(plotRect.left, labelTopY),
    )

    val maxLayout = textMeasurer.measure(formatCompactAxisPrice(metrics.priceMax), captionStyle)
    drawText(
        textLayoutResult = maxLayout,
        topLeft = Offset((plotRect.right - maxLayout.size.width).coerceAtLeast(plotRect.left), labelTopY),
    )

    val centerPrice = metrics.breakeven ?: spec.strike
    if (centerPrice > metrics.priceMin && centerPrice < metrics.priceMax) {
        val centerX = xForPrice(centerPrice)
        val safeMinX = plotRect.left + 56.dp.toPx()
        val safeMaxX = plotRect.right - 56.dp.toPx()
        if (centerX in safeMinX..safeMaxX) {
            val prefix = if (metrics.breakeven != null) "BE " else "K "
            val centerLayout = textMeasurer.measure("$prefix${formatCompactAxisPrice(centerPrice)}", anchorStyle)
            drawText(
                textLayoutResult = centerLayout,
                topLeft = Offset(centerX - centerLayout.size.width / 2f, labelTopY),
            )
        }
    }
}

private fun pnlTint(
    value: BigDecimal,
    positive: Color,
    negative: Color,
    neutral: Color,
): Color {
    if (value.abs() < PAYOFF_ZERO_TOLERANCE) return neutral
    return if (value > BigDecimal.ZERO) positive else negative
}

private fun formatPayoffPrice(value: BigDecimal, currencyCode: String): String {
    val absVal = value.abs()
    val decimals = if (absVal > BigDecimal.ZERO && absVal < BigDecimal.ONE) 4 else 2
    return AppFormatting.money(value, currencyCode = currencyCode, fractionLength = decimals)
}

private fun formatCompactAxisPrice(value: BigDecimal): String {
    val decimals = when {
        value >= BigDecimal("1000") -> 0
        value < BigDecimal.ONE -> 3
        else -> 2
    }
    return AppFormatting.money(value, currencyCode = "USD", fractionLength = decimals)
}

private fun formatSignedPayoffMoney(value: BigDecimal, currencyCode: String): String {
    if (value.abs() < PAYOFF_ZERO_TOLERANCE) {
        return AppFormatting.money(BigDecimal.ZERO, currencyCode = currencyCode)
    }
    return AppFormatting.signedCompactMoney(
        value = value,
        currencyCode = currencyCode,
        threshold = COMPACT_PAYOFF_THRESHOLD,
    )
}

private fun formatPayoffBound(
    bound: OptionPayoffBound,
    currencyCode: String,
    unlimitedLabel: String,
): String = when (bound) {
    OptionPayoffBound.Unlimited -> unlimitedLabel
    is OptionPayoffBound.Finite -> {
        if (bound.value > BigDecimal.ZERO) {
            AppFormatting.signedCompactMoney(
                value = bound.value,
                currencyCode = currencyCode,
                threshold = COMPACT_PAYOFF_THRESHOLD,
            )
        } else {
            AppFormatting.compactMoney(
                value = bound.value,
                currencyCode = currencyCode,
                threshold = COMPACT_PAYOFF_THRESHOLD,
            )
        }
    }
}
