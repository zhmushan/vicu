package com.zhmushan.vicu.feature.markets

import android.content.res.Resources
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zhmushan.vicu.MarketsUiState
import com.zhmushan.vicu.R
import com.zhmushan.vicu.core.designsystem.VicuCard
import com.zhmushan.vicu.core.designsystem.VicuCardDivider
import com.zhmushan.vicu.core.designsystem.VicuEmptyStateView
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuSectionHeader
import com.zhmushan.vicu.core.designsystem.VicuStatusBadge
import com.zhmushan.vicu.core.designsystem.VicuStatusBarScrim
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.model.BigDecimalMath
import com.zhmushan.vicu.core.model.MarketTemperatureComponent
import com.zhmushan.vicu.core.model.MarketTemperatureKind
import com.zhmushan.vicu.core.model.MarketTemperaturePoint
import java.math.BigDecimal
import java.math.RoundingMode

@Composable
fun MarketTemperatureDetailScreen(
    marketsState: MarketsUiState,
    resources: Resources,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val spacing = VicuTheme.spacing
    val temp = marketsState.temperature
    val validHistory = remember(temp) { temp?.validHistory.orEmpty() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.pageBackground),
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(
                start = spacing.pageHorizontal,
                end = spacing.pageHorizontal,
                top = spacing.pageTop,
                bottom = 28.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(spacing.group),
        ) {
            item {
                Spacer(modifier = Modifier.statusBarsPadding())
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button, onClick = onBack),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = VicuIcons.Action.ChevronLeft,
                            contentDescription = resources.getString(R.string.common_back),
                            tint = colors.textPrimary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = resources.getString(R.string.markets_temperature_title),
                        style = typography.pageTitle,
                        color = colors.textPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button, onClick = onRefresh),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = VicuIcons.Action.Refresh,
                            contentDescription = resources.getString(R.string.common_refresh),
                            tint = colors.textSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            if (temp == null) {
                item {
                    VicuCard {
                        VicuEmptyStateView(
                            title = resources.getString(R.string.markets_temperature_unavailable),
                            message = marketsState.temperatureErrorMessage ?: resources.getString(R.string.markets_pull_to_refresh),
                            icon = VicuIcons.State.Thermometer,
                            actionLabel = resources.getString(R.string.common_retry),
                            onAction = onRefresh,
                        )
                    }
                }
            } else {
                val levelTint = temperatureTint(temp.level, colors)
                item {
                    VicuCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = temp.score.setScale(1, RoundingMode.HALF_UP).toPlainString(),
                                style = typography.heroValue,
                                color = colors.textPrimary,
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                VicuStatusBadge(
                                    text = temperatureLevelLabel(temp.level, resources),
                                    tint = levelTint,
                                    showDot = true,
                                )
                                temp.previousScore?.let { prev ->
                                    Spacer(modifier = Modifier.height(4.dp))
                                    val prevInt = prev.setScale(0, RoundingMode.HALF_UP).toInt()
                                    val deltaStr = BigDecimalMath.formatSignedFigure(temp.deltaScore, decimals = 1)
                                    Text(
                                        text = "${resources.getString(R.string.markets_temperature_previous_format, prevInt)} ($deltaStr)",
                                        style = typography.rowMeta,
                                        color = colors.textSecondary,
                                    )
                                }
                            }
                        }
                        if (temp.summary.isNotBlank()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = temp.summary,
                                style = typography.rowTitle,
                                color = colors.textPrimary,
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = resources.getString(R.string.markets_temperature_scale_note),
                            style = typography.caption,
                            color = colors.textSecondary,
                        )
                    }
                }

                if (validHistory.size >= 2) {
                    item {
                        VicuSectionHeader(title = resources.getString(R.string.markets_temperature_section_history))
                    }
                    item {
                        TemperatureHistoryChartCard(
                            points = validHistory,
                            accentColor = levelTint,
                        )
                    }
                }

                if (temp.components.isNotEmpty()) {
                    item {
                        VicuSectionHeader(title = resources.getString(R.string.markets_temperature_section_dimensions))
                    }
                    item {
                        VicuCard {
                            temp.components.forEachIndexed { idx, component ->
                                TemperatureDimensionRow(
                                    component = component,
                                    resources = resources,
                                )
                                if (idx < temp.components.lastIndex) {
                                    Spacer(modifier = Modifier.height(12.dp))
                                    VicuCardDivider()
                                    Spacer(modifier = Modifier.height(12.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
        VicuStatusBarScrim(modifier = Modifier.align(Alignment.TopCenter))
    }
}

@Composable
private fun TemperatureHistoryChartCard(
    points: List<MarketTemperaturePoint>,
    accentColor: Color,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val firstDate = points.first().dateIso
    val lastDate = points.last().dateIso

    VicuCard {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(136.dp),
        ) {
            val w = size.width
            val h = size.height
            val padY = 12.dp.toPx()
            val usableH = (h - padY * 2f).coerceAtLeast(1f)
            val stepX = if (points.size > 1) w / (points.size - 1) else w

            val coords = points.mapIndexed { idx, pt ->
                val clamped = pt.score.divide(BigDecimalMath.ONE_HUNDRED, 4, RoundingMode.HALF_UP)
                    .coerceIn(BigDecimal.ZERO, BigDecimal.ONE)
                    .toFloat()
                Offset(
                    x = idx * stepX,
                    y = padY + usableH * (1f - clamped),
                )
            }

            // Neutral 50 baseline
            val midY = padY + usableH * 0.5f
            drawLine(
                color = colors.divider,
                start = Offset(0f, midY),
                end = Offset(w, midY),
                strokeWidth = 1.dp.toPx(),
            )

            val linePath = Path().apply {
                coords.forEachIndexed { idx, offset ->
                    if (idx == 0) moveTo(offset.x, offset.y) else lineTo(offset.x, offset.y)
                }
            }
            val fillPath = Path().apply {
                addPath(linePath)
                lineTo(coords.last().x, h)
                lineTo(coords.first().x, h)
                close()
            }
            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    listOf(accentColor.copy(alpha = 0.24f), Color.Transparent),
                ),
            )
            drawPath(
                path = linePath,
                color = accentColor,
                style = Stroke(
                    width = 2.5.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
            coords.lastOrNull()?.let { last ->
                drawCircle(color = accentColor, radius = 4.5.dp.toPx(), center = last)
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(text = firstDate, style = typography.caption, color = colors.textSecondary)
            Text(text = lastDate, style = typography.caption, color = colors.textSecondary)
        }
    }
}

@Composable
private fun TemperatureDimensionRow(
    component: MarketTemperatureComponent,
    resources: Resources,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val kindTitle = when (component.kind) {
        MarketTemperatureKind.FEAR -> resources.getString(R.string.markets_temperature_kind_fear)
        MarketTemperatureKind.TREND -> resources.getString(R.string.markets_temperature_kind_trend)
        MarketTemperatureKind.BREADTH -> resources.getString(R.string.markets_temperature_kind_breadth)
        MarketTemperatureKind.FLOW -> resources.getString(R.string.markets_temperature_kind_flow)
        MarketTemperatureKind.OPTIONS -> resources.getString(R.string.markets_temperature_kind_options)
        MarketTemperatureKind.HAVEN -> resources.getString(R.string.markets_temperature_kind_haven)
    }
    val valueDesc = component.rawValue?.let { raw ->
        val fig = BigDecimalMath.formatSignedFigure(
            raw,
            decimals = if (component.kind == MarketTemperatureKind.OPTIONS) 2 else 1,
            includePlus = component.kind in setOf(MarketTemperatureKind.TREND, MarketTemperatureKind.FLOW, MarketTemperatureKind.HAVEN),
            suffix = if (component.kind in setOf(MarketTemperatureKind.TREND, MarketTemperatureKind.BREADTH, MarketTemperatureKind.FLOW)) "%" else "",
        )
        when (component.kind) {
            MarketTemperatureKind.FEAR -> if (component.isRealizedVolatilityFallback) {
                resources.getString(R.string.markets_temperature_value_realized_vol_format, fig)
            } else {
                resources.getString(R.string.markets_temperature_value_vix_format, fig)
            }
            MarketTemperatureKind.TREND -> resources.getString(R.string.markets_temperature_value_trend_format, fig)
            MarketTemperatureKind.BREADTH -> resources.getString(R.string.markets_temperature_value_breadth_format, fig)
            MarketTemperatureKind.FLOW -> resources.getString(R.string.markets_temperature_value_flow_format, fig)
            MarketTemperatureKind.OPTIONS -> resources.getString(R.string.markets_temperature_value_options_format, fig)
            MarketTemperatureKind.HAVEN -> resources.getString(R.string.markets_temperature_value_haven_format, fig)
        }
    } ?: component.detail.orEmpty()

    val scoreFraction = component.score
        .divide(BigDecimalMath.ONE_HUNDRED, 4, RoundingMode.HALF_UP)
        .coerceIn(BigDecimal.ZERO, BigDecimal.ONE)
        .toFloat()

    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = kindTitle,
                style = typography.rowTitle,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = component.score.setScale(0, RoundingMode.HALF_UP).toPlainString(),
                style = typography.rowValue,
                color = colors.brandText,
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(colors.chipMutedFill),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(scoreFraction)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(colors.brandText),
            )
        }
        if (valueDesc.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = valueDesc,
                style = typography.rowMeta,
                color = colors.textSecondary,
            )
        }
    }
}
