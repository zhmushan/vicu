package com.zhmushan.vicu.feature.asset

import android.content.res.Configuration
import android.content.res.Resources
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zhmushan.vicu.R
import com.zhmushan.vicu.core.charts.FinancialChartAreaFillStyle
import com.zhmushan.vicu.core.charts.FinancialChartInsets
import com.zhmushan.vicu.core.charts.FinancialChartKind
import com.zhmushan.vicu.core.charts.FinancialChartLayoutMetrics
import com.zhmushan.vicu.core.charts.FinancialChartSelection
import com.zhmushan.vicu.core.charts.FinancialChartStyle
import com.zhmushan.vicu.core.charts.ui.FinancialChartView
import com.zhmushan.vicu.core.designsystem.VicuCapsuleChip
import com.zhmushan.vicu.core.designsystem.VicuCard
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuStatusBadge
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.model.AppFormatting
import com.zhmushan.vicu.core.model.AssetChartRange
import com.zhmushan.vicu.core.model.MarketSessionKind
import com.zhmushan.vicu.feature.asset.store.AssetDetailHeroSnapshot
import com.zhmushan.vicu.feature.asset.store.AssetDetailUiState
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val NY_ZONE: ZoneId = ZoneId.of("America/New_York")

@Composable
fun AssetDetailHeroAndChartCard(
    state: AssetDetailUiState,
    hero: AssetDetailHeroSnapshot,
    isChineseLocale: Boolean,
    resources: Resources,
    onSelectRange: (AssetChartRange) -> Unit,
    onToggleChartKind: () -> Unit,
    onToggleTradeMarkers: () -> Unit,
    onSelectionChanged: (FinancialChartSelection?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val spacing = VicuTheme.spacing
    val haptic = LocalHapticFeedback.current
    val configuration = LocalConfiguration.current

    val accentColor by animateColorAsState(
        targetValue = if (hero.isPositive) colors.positive else colors.negative,
        label = "assetChartAccent",
    )

    val subtitleName = remember(state.companyBrief, state.asset, state.symbol, isChineseLocale) {
        val briefName = state.companyBrief?.resolvedDisplayName(isChineseLocale)
        briefName?.takeIf { it.isNotBlank() }
            ?: state.asset?.name?.takeIf { it.isNotBlank() }
            ?: state.symbol
    }

    val isCandles = state.chartKind == FinancialChartKind.CANDLES
    val chartHeightDp = remember(configuration.screenWidthDp, isCandles) {
        FinancialChartLayoutMetrics.recommendedHeightDp(
            widthDp = configuration.screenWidthDp.toFloat(),
            showsVolume = isCandles,
            minHeightDp = 216f,
            maxHeightDp = 256f,
        ).dp
    }

    val chartStyle = remember(accentColor, isCandles, state.selectedRange, colors) {
        FinancialChartStyle(
            lineColor = accentColor,
            positiveColor = colors.positive,
            negativeColor = colors.negative,
            areaFillStyle = FinancialChartAreaFillStyle.DotMatrix(),
            areaTopOpacity = 0.24f,
            areaBottomOpacity = 0.02f,
            lineWidthDp = 2.4f,
            glowRadiusDp = 4f,
            glowOpacity = 0.14f,
            gridColor = colors.divider.copy(alpha = 0.45f),
            referenceLineColor = colors.textSecondary.copy(alpha = 0.55f),
            crosshairColor = colors.textSecondary.copy(alpha = 0.85f),
            preMarketShadeColor = colors.warning.copy(alpha = if (colors.isDark) 0.11f else 0.08f),
            afterHoursShadeColor = colors.brand.copy(alpha = if (colors.isDark) 0.10f else 0.07f),
            overnightShadeColor = colors.textSecondary.copy(alpha = if (colors.isDark) 0.11f else 0.07f),
            showsGrid = isCandles,
            showsVolume = isCandles,
            showsEndpointPulse = !isCandles,
            showsHighLowCallouts = isCandles,
            showsSessionBands = state.selectedRange == AssetChartRange.ONE_DAY,
        )
    }

    val axisFormatter = remember(state.selectedRange) {
        val pattern = assetChartAxisPattern(state.selectedRange)
        val dtf = DateTimeFormatter.ofPattern(pattern, Locale.US).withZone(NY_ZONE)
        val formatter: (Long) -> String = { epochMs -> dtf.format(Instant.ofEpochMilli(epochMs)) }
        formatter
    }

    val scrubFormatter = remember(state.selectedRange) {
        val pattern = assetChartScrubPattern(state.selectedRange)
        val dtf = DateTimeFormatter.ofPattern(pattern, Locale.US).withZone(NY_ZONE)
        val formatter: (Long) -> String = { epochMs -> dtf.format(Instant.ofEpochMilli(epochMs)) }
        formatter
    }

    VicuCard(modifier = modifier) {
        // 1. Price Hero header (reserved single-line company subtitle -> zero layout shift)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = state.symbol,
                        style = typography.heroLabel.copy(fontWeight = FontWeight.Bold),
                        color = colors.textPrimary,
                    )
                    state.asset?.exchange?.takeIf { it.isNotBlank() }?.let { ex ->
                        VicuStatusBadge(
                            text = ex,
                            tint = colors.textSecondary,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitleName,
                    style = typography.rowMeta,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Active session indicator
            val sessionBadgeText = sessionDisplayLabel(state.activeSession, resources)
            if (sessionBadgeText != null) {
                VicuStatusBadge(
                    text = sessionBadgeText,
                    tint = if (state.activeSession == MarketSessionKind.REGULAR) colors.brandText else colors.warning,
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = AppFormatting.money(hero.price),
            style = typography.withTabularNumbers(typography.heroValue),
            color = colors.textPrimary,
            maxLines = 1,
        )

        Spacer(modifier = Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = if (hero.isPositive) VicuIcons.Action.ArrowUpRight else VicuIcons.Action.ArrowDownRight,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = AppFormatting.signedMoney(hero.delta),
                style = typography.withTabularNumbers(typography.heroDelta),
                color = accentColor,
                maxLines = 1,
            )
            Text(
                text = "(${AppFormatting.signedPercent(hero.deltaPercent)})",
                style = typography.withTabularNumbers(typography.heroDelta),
                color = accentColor,
                maxLines = 1,
            )
            val contextSuffix = if (hero.isScrubbing && hero.timestampEpochMillis != null) {
                scrubFormatter(hero.timestampEpochMillis)
            } else {
                rangeDescriptionLabel(state.selectedRange, resources)
            }
            Text(
                text = "· $contextSuffix",
                style = typography.caption,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // Compact OHLC readout while scrubbing in Candles mode
        val scrubbedCandle = hero.ohlcPoint
        if (hero.isScrubbing && scrubbedCandle != null) {
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.chipMutedFill)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                MiniOhlcStat("O", AppFormatting.money(BigDecimal.valueOf(scrubbedCandle.open)), colors.textPrimary)
                MiniOhlcStat("H", AppFormatting.money(BigDecimal.valueOf(scrubbedCandle.high)), colors.positive)
                MiniOhlcStat("L", AppFormatting.money(BigDecimal.valueOf(scrubbedCandle.low)), colors.negative)
                MiniOhlcStat("C", AppFormatting.money(BigDecimal.valueOf(scrubbedCandle.close)), colors.textPrimary)
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 2. Interactive Compose Canvas Financial Chart
        FinancialChartView(
            series = state.chartSeries,
            style = chartStyle,
            insets = FinancialChartInsets.Standard,
            isLoading = state.isLoading || state.isLoadingRange,
            showsTimeAxisStrip = true,
            axisTimeFormatter = axisFormatter,
            scrubTimeFormatter = scrubFormatter,
            accessibilityLabel = "${state.symbol} ${state.selectedRange.title} price chart",
            onSelectionChanged = onSelectionChanged,
            modifier = Modifier
                .fillMaxWidth()
                .height(chartHeightDp),
        )

        Spacer(modifier = Modifier.height(12.dp))

        // 3. Timeframe Pills + Line/Candles Toggle + Trade Markers Toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AssetChartRange.entries.forEach { range ->
                val selected = state.selectedRange == range
                VicuCapsuleChip(
                    label = range.title,
                    selected = selected,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelectRange(range)
                    },
                )
            }

            Spacer(modifier = Modifier.width(2.dp))

            // Line / OHLC Candles toggle button (48dp touch target)
            Row(
                modifier = Modifier
                    .heightIn(min = 38.dp)
                    .clip(CircleShape)
                    .background(if (isCandles) colors.actionPrimary else colors.chipMutedFill)
                    .clickable(role = Role.Button) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onToggleChartKind()
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                val fg = if (isCandles) colors.actionPrimaryForeground else colors.textPrimary
                Icon(
                    imageVector = if (isCandles) VicuIcons.State.LineChart else VicuIcons.State.Candlestick,
                    contentDescription = if (isCandles) {
                        resources.getString(R.string.chart_style_line)
                    } else {
                        resources.getString(R.string.chart_style_candles)
                    },
                    tint = fg,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = if (isCandles) {
                        resources.getString(R.string.chart_style_candles)
                    } else {
                        resources.getString(R.string.chart_style_line)
                    },
                    style = typography.chip,
                    color = fg,
                    maxLines = 1,
                )
            }

            if (!state.tradeMarkerSet.isEmpty) {
                VicuCapsuleChip(
                    label = "B/S (${state.tradeMarkerSet.markers.size})",
                    selected = state.showsTradeMarkers,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onToggleTradeMarkers()
                    },
                )
            }
        }
    }
}

@Composable
private fun MiniOhlcStat(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
            color = colors.textSecondary,
        )
        Text(
            text = value,
            style = typography.withTabularNumbers(typography.caption).copy(fontWeight = FontWeight.SemiBold),
            color = valueColor,
            maxLines = 1,
        )
    }
}

private fun sessionDisplayLabel(session: MarketSessionKind?, resources: Resources): String? =
    when (session) {
        MarketSessionKind.REGULAR -> resources.getString(R.string.asset_detail_status_live_regular)
        MarketSessionKind.PRE_MARKET -> resources.getString(R.string.chart_session_pre_market)
        MarketSessionKind.AFTER_HOURS -> resources.getString(R.string.chart_session_after_hours)
        MarketSessionKind.OVERNIGHT -> resources.getString(R.string.chart_session_overnight)
        null -> null
    }

private fun rangeDescriptionLabel(range: AssetChartRange, resources: Resources): String =
    when (range) {
        AssetChartRange.ONE_DAY -> resources.getString(R.string.chart_range_today)
        AssetChartRange.ONE_WEEK -> resources.getString(R.string.chart_range_past_week)
        AssetChartRange.ONE_MONTH -> resources.getString(R.string.chart_range_past_month)
        AssetChartRange.THREE_MONTHS -> resources.getString(R.string.chart_range_past_three_months)
        AssetChartRange.ONE_YEAR -> resources.getString(R.string.chart_range_past_year)
        AssetChartRange.ALL -> resources.getString(R.string.android_asset_all_time_range)
    }

internal fun assetChartAxisPattern(range: AssetChartRange): String = when (range) {
    AssetChartRange.ONE_DAY -> "HH:mm"
    AssetChartRange.ONE_WEEK -> "MM/dd"
    AssetChartRange.ONE_MONTH, AssetChartRange.THREE_MONTHS -> "MM/dd"
    AssetChartRange.ONE_YEAR, AssetChartRange.ALL -> "yy/MM"
}

internal fun assetChartScrubPattern(range: AssetChartRange): String = when (range) {
    AssetChartRange.ONE_DAY -> "HH:mm 'ET'"
    AssetChartRange.ONE_WEEK -> "MMM d, HH:mm"
    AssetChartRange.ONE_MONTH, AssetChartRange.THREE_MONTHS -> "MMM d, yyyy"
    AssetChartRange.ONE_YEAR, AssetChartRange.ALL -> "MMM d, yyyy"
}
