package com.zhmushan.vicu.feature.options

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zhmushan.vicu.R
import com.zhmushan.vicu.core.charts.FinancialChartAreaFillStyle
import com.zhmushan.vicu.core.charts.FinancialChartInsets
import com.zhmushan.vicu.core.charts.FinancialChartKind
import com.zhmushan.vicu.core.charts.FinancialChartPoint
import com.zhmushan.vicu.core.charts.FinancialChartSeries
import com.zhmushan.vicu.core.charts.FinancialChartStyle
import com.zhmushan.vicu.core.charts.OptionPayoffChartCard
import com.zhmushan.vicu.core.charts.OptionPayoffSide
import com.zhmushan.vicu.core.charts.ui.FinancialChartView
import com.zhmushan.vicu.core.designsystem.VicuCapsuleChip
import com.zhmushan.vicu.core.designsystem.VicuCard
import com.zhmushan.vicu.core.designsystem.VicuCardDivider
import com.zhmushan.vicu.core.designsystem.VicuEmptyStateView
import com.zhmushan.vicu.core.designsystem.VicuErrorStateView
import com.zhmushan.vicu.core.designsystem.VicuGlassPillBar
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuMetricRow
import com.zhmushan.vicu.core.designsystem.VicuSegmentedControl
import com.zhmushan.vicu.core.designsystem.VicuStatusBadge
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.designsystem.rememberVicuGlassSupported
import com.zhmushan.vicu.core.model.AlpacaDateParser
import com.zhmushan.vicu.core.model.AlpacaOptionSnapshot
import com.zhmushan.vicu.core.model.AppFormatting
import com.zhmushan.vicu.core.model.AssetChartRange
import com.zhmushan.vicu.core.model.OptionFormatting
import com.zhmushan.vicu.core.model.OrderSide
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val OPTION_NY_ZONE: ZoneId = ZoneId.of("America/New_York")
private val OPTION_CHART_RANGES = listOf(
    AssetChartRange.ONE_DAY,
    AssetChartRange.ONE_WEEK,
    AssetChartRange.ONE_MONTH,
    AssetChartRange.THREE_MONTHS,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OptionDetailScreen(
    store: OptionDetailStore,
    onNavigateBack: () -> Unit,
    onOpenTrade: (contractSymbol: String, side: OrderSide, limitPrice: BigDecimal?, snapshot: AlpacaOptionSnapshot?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by store.state.collectAsStateWithLifecycle()
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val spacing = VicuTheme.spacing
    val haptic = LocalHapticFeedback.current
    val hazeState = rememberHazeState()
    val glassSupported = rememberVicuGlassSupported()

    LaunchedEffect(store) {
        store.start()
    }

    val desc = state.descriptor
    val titleText = "${desc.underlyingSymbol} ${desc.strikeText} ${desc.typeText}"
    val subtitleText = "${stringResource(R.string.trade_option_expiration_format, desc.expirationText)} · ${desc.dteText()}"
    val delta = state.periodChange
    val isPositive = (delta ?: BigDecimal.ZERO) >= BigDecimal.ZERO
    val accentColor = if (isPositive) colors.positive else colors.negative

    val chartSeries = remember(state.bars, state.selectedRange) {
        val points = state.bars.mapIndexedNotNull { idx, bar ->
            val epochMs = AlpacaDateParser.parseEpochMillis(bar.timestamp) ?: return@mapIndexedNotNull null
            val close = bar.close?.toDouble() ?: return@mapIndexedNotNull null
            FinancialChartPoint(
                epochMillis = epochMs,
                x = idx.toDouble(),
                open = bar.open?.toDouble() ?: close,
                high = bar.high?.toDouble() ?: close,
                low = bar.low?.toDouble() ?: close,
                close = close,
                volume = bar.volume?.toDouble() ?: 0.0,
            )
        }
        FinancialChartSeries.create(kind = FinancialChartKind.LINE, points = points)
    }

    val chartStyle = remember(accentColor, colors) {
        FinancialChartStyle(
            lineColor = accentColor,
            positiveColor = colors.positive,
            negativeColor = colors.negative,
            areaFillStyle = FinancialChartAreaFillStyle.DotMatrix(),
            lineWidthDp = 2.2f,
            gridColor = colors.divider.copy(alpha = 0.45f),
            referenceLineColor = colors.textSecondary.copy(alpha = 0.55f),
            crosshairColor = colors.textSecondary.copy(alpha = 0.85f),
            preMarketShadeColor = colors.warning.copy(alpha = 0.08f),
            afterHoursShadeColor = colors.brand.copy(alpha = 0.08f),
            overnightShadeColor = colors.textSecondary.copy(alpha = 0.07f),
            showsGrid = false,
            showsVolume = false,
            showsEndpointPulse = true,
            showsHighLowCallouts = false,
            showsSessionBands = false,
        )
    }

    val axisFormatter = remember(state.selectedRange) {
        val pattern = when (state.selectedRange) {
            AssetChartRange.ONE_DAY -> "HH:mm"
            AssetChartRange.ONE_WEEK -> "MM/dd"
            else -> "MMM d"
        }
        val dtf = DateTimeFormatter.ofPattern(pattern, Locale.US).withZone(OPTION_NY_ZONE)
        val fn: (Long) -> String = { epochMs -> dtf.format(Instant.ofEpochMilli(epochMs)) }
        fn
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.pageBackground),
    ) {
        Scaffold(
            containerColor = colors.pageBackground,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = colors.pageBackground,
                        titleContentColor = colors.textPrimary,
                    ),
                    navigationIcon = {
                        IconButton(onClick = onNavigateBack) {
                            Icon(
                                imageVector = VicuIcons.Action.ChevronLeft,
                                contentDescription = stringResource(R.string.common_back),
                            )
                        }
                    },
                    title = {
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = titleText,
                                style = typography.sectionHeader.copy(fontWeight = FontWeight.Bold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = subtitleText,
                                style = typography.withTabularNumbers(typography.caption),
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    },
                    actions = {
                        VicuStatusBadge(
                            text = stringResource(R.string.asset_detail_options_delayed_quotes),
                            tint = colors.warning,
                            modifier = Modifier.padding(end = 12.dp),
                        )
                    },
                )
            },
        ) { innerPadding ->
            PullToRefreshBox(
                isRefreshing = state.isLoading && state.snapshot != null,
                onRefresh = { store.refresh() },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (state.isLoading && state.snapshot == null && state.bars.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = colors.brand)
                    }
                } else if (state.errorMessage != null && state.snapshot == null && state.bars.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(spacing.pageHorizontal),
                        contentAlignment = Alignment.Center,
                    ) {
                        VicuErrorStateView(
                            title = stringResource(R.string.android_options_error_load_title),
                            message = state.errorMessage.orEmpty(),
                            onRetry = { store.refresh() },
                            retryLabel = stringResource(R.string.common_retry),
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .hazeSource(hazeState),
                        contentPadding = PaddingValues(
                            start = spacing.pageHorizontal,
                            end = spacing.pageHorizontal,
                            top = 8.dp,
                            bottom = 112.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(spacing.group),
                    ) {
                        item(key = "hero_chart") {
                            VicuCard {
                                Text(
                                    text = OptionFormatting.optionMoney(state.displayPrice),
                                    style = typography.withTabularNumbers(typography.heroValue),
                                    color = colors.textPrimary,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                if (delta != null) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = "${AppFormatting.signedMoney(delta)} (${AppFormatting.signedPercent(state.periodChangeFraction)})",
                                            style = typography.withTabularNumbers(typography.heroDelta),
                                            color = accentColor,
                                        )
                                        Text(
                                            text = "· ${state.selectedRange.title}",
                                            style = typography.caption,
                                            color = colors.textSecondary,
                                        )
                                    }
                                } else {
                                    Text(
                                        text = stringResource(R.string.asset_detail_option_detail_delayed_notice),
                                        style = typography.caption,
                                        color = colors.textSecondary,
                                    )
                                }

                                Spacer(modifier = Modifier.height(12.dp))

                                FinancialChartView(
                                    series = chartSeries,
                                    style = chartStyle,
                                    insets = FinancialChartInsets.Standard,
                                    isLoading = state.isLoadingChart,
                                    showsTimeAxisStrip = true,
                                    axisTimeFormatter = axisFormatter,
                                    scrubTimeFormatter = axisFormatter,
                                    accessibilityLabel = titleText,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(188.dp),
                                )

                                Spacer(modifier = Modifier.height(10.dp))

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    OPTION_CHART_RANGES.forEach { range ->
                                        VicuCapsuleChip(
                                            label = range.title,
                                            selected = state.selectedRange == range,
                                            onClick = { store.selectRange(range) },
                                        )
                                    }
                                }
                            }
                        }

                        // L1 Quote Card
                        item(key = "l1_quote") {
                            val quote = state.snapshot?.latestQuote
                            VicuCard {
                                VicuMetricRow(
                                    label = stringResource(R.string.trade_limit_bid),
                                    value = OptionFormatting.optionMoney(quote?.bidPrice),
                                    isMonospaced = true,
                                )
                                VicuCardDivider()
                                VicuMetricRow(
                                    label = stringResource(R.string.trade_limit_ask),
                                    value = OptionFormatting.optionMoney(quote?.askPrice),
                                    isMonospaced = true,
                                )
                                VicuCardDivider()
                                VicuMetricRow(
                                    label = stringResource(R.string.trade_limit_mid),
                                    value = OptionFormatting.optionMoney(quote?.midpoint),
                                    isMonospaced = true,
                                )
                                VicuCardDivider()
                                VicuMetricRow(
                                    label = stringResource(
                                        R.string.asset_detail_l1_spread_format,
                                        OptionFormatting.optionMoney(quote?.spread),
                                    ),
                                    value = "${OptionFormatting.contractSize(quote?.bidSize)} / ${OptionFormatting.contractSize(quote?.askSize)}",
                                    isMonospaced = true,
                                )
                            }
                        }

                        // Expiration Payoff Preview Chart with Long/Short toggle
                        state.previewPayoffSpec?.let { spec ->
                            item(key = "payoff_preview") {
                                val longLabel = stringResource(R.string.android_options_payoff_long_preview)
                                val shortLabel = stringResource(R.string.android_options_payoff_short_preview)
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    VicuSegmentedControl(
                                        items = OptionPayoffSide.entries,
                                        selected = state.payoffPreviewSide,
                                        labelProvider = { side ->
                                            when (side) {
                                                OptionPayoffSide.LONG -> longLabel
                                                OptionPayoffSide.SHORT -> shortLabel
                                            }
                                        },
                                        onSelect = store::selectPayoffPreviewSide,
                                    )
                                    OptionPayoffChartCard(
                                        spec = spec,
                                        underlyingSymbol = desc.underlyingSymbol,
                                        labels = rememberOptionPayoffLabels(desc.underlyingSymbol),
                                    )
                                }
                            }
                        }

                        // Greeks & Volatility Card
                        item(key = "greeks") {
                            val greeks = state.snapshot?.greeks
                            VicuCard {
                                Text(
                                    text = stringResource(R.string.android_options_greeks_title),
                                    style = typography.sectionHeader,
                                    color = colors.textPrimary,
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                VicuMetricRow(
                                    label = stringResource(R.string.android_options_iv),
                                    value = OptionFormatting.impliedVol(state.snapshot?.impliedVolatility),
                                    isMonospaced = true,
                                )
                                VicuCardDivider()
                                VicuMetricRow(label = "Delta", value = OptionFormatting.greek(greeks?.delta), isMonospaced = true)
                                VicuCardDivider()
                                VicuMetricRow(label = "Gamma", value = OptionFormatting.greek(greeks?.gamma), isMonospaced = true)
                                VicuCardDivider()
                                VicuMetricRow(label = "Theta", value = OptionFormatting.greek(greeks?.theta), isMonospaced = true)
                                VicuCardDivider()
                                VicuMetricRow(label = "Vega", value = OptionFormatting.greek(greeks?.vega), isMonospaced = true)
                                VicuCardDivider()
                                VicuMetricRow(label = "Rho", value = OptionFormatting.greek(greeks?.rho), isMonospaced = true)
                                state.snapshot?.openInterest?.let { oi ->
                                    VicuCardDivider()
                                    VicuMetricRow(
                                        label = stringResource(R.string.android_options_oi),
                                        value = oi.toString(),
                                        isMonospaced = true,
                                    )
                                }
                            }
                        }

                        // Contract Specifications Card
                        item(key = "specs") {
                            VicuCard {
                                Text(
                                    text = stringResource(R.string.android_options_specs_title),
                                    style = typography.sectionHeader,
                                    color = colors.textPrimary,
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                VicuMetricRow(
                                    label = stringResource(R.string.trade_option_contract_symbol),
                                    value = state.contractSymbol,
                                    isMonospaced = true,
                                )
                                VicuCardDivider()
                                VicuMetricRow(
                                    label = stringResource(R.string.trade_option_multiplier),
                                    value = stringResource(R.string.trade_option_multiplier_value),
                                )
                                VicuCardDivider()
                                VicuMetricRow(
                                    label = stringResource(R.string.android_options_dte_label),
                                    value = "${desc.expirationText} (${desc.dteText()})",
                                    isMonospaced = true,
                                )
                                val itmFlag = desc.isInTheMoney(state.underlyingSpotPrice)
                                if (itmFlag != null) {
                                    VicuCardDivider()
                                    VicuMetricRow(
                                        label = stringResource(R.string.android_options_intrinsic),
                                        value = OptionFormatting.optionMoney(state.intrinsicValue),
                                        valueColor = if (itmFlag) colors.brandText else colors.textSecondary,
                                        isMonospaced = true,
                                    )
                                    VicuCardDivider()
                                    VicuMetricRow(
                                        label = stringResource(R.string.android_options_extrinsic),
                                        value = OptionFormatting.optionMoney(state.extrinsicValue),
                                        isMonospaced = true,
                                    )
                                }
                            }
                        }

                        // Delayed Trades Card
                        item(key = "delayed_trades") {
                            VicuCard {
                                Text(
                                    text = stringResource(R.string.android_options_recent_trades_title),
                                    style = typography.sectionHeader,
                                    color = colors.textPrimary,
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                if (state.trades.isEmpty()) {
                                    VicuEmptyStateView(
                                        icon = VicuIcons.State.LineChart,
                                        title = stringResource(R.string.asset_detail_empty_option_trades_title),
                                        message = stringResource(R.string.asset_detail_empty_option_trades_description),
                                    )
                                } else {
                                    state.trades.take(8).forEachIndexed { idx, trade ->
                                        val tradeTime = trade.timestamp?.let { AlpacaDateParser.parseEpochMillis(it) }
                                            ?.let { epoch ->
                                                DateTimeFormatter.ofPattern("HH:mm:ss", Locale.US)
                                                    .withZone(OPTION_NY_ZONE)
                                                    .format(Instant.ofEpochMilli(epoch))
                                            } ?: AppFormatting.PLACEHOLDER
                                        val sizeStr = OptionFormatting.contractSize(trade.size)
                                        VicuMetricRow(
                                            label = "${trade.exchange ?: "OPRA"} · $tradeTime",
                                            value = "${OptionFormatting.optionMoney(trade.price)} × $sizeStr",
                                            isMonospaced = true,
                                        )
                                        if (idx < minOf(7, state.trades.lastIndex)) {
                                            VicuCardDivider()
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Floating Bottom Buy / Sell Bar
        VicuGlassPillBar(
            hazeState = hazeState,
            glassEnabled = glassSupported,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 46.dp)
                        .clip(CircleShape)
                        .background(colors.negative)
                        .clickable(role = Role.Button) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenTrade(
                                state.contractSymbol,
                                OrderSide.SELL,
                                state.snapshot?.bidPrice ?: state.displayPrice,
                                state.snapshot,
                            )
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.android_options_sell_cta),
                        style = typography.control,
                        color = colors.brandForeground,
                        maxLines = 1,
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 46.dp)
                        .clip(CircleShape)
                        .background(colors.positive)
                        .clickable(role = Role.Button) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenTrade(
                                state.contractSymbol,
                                OrderSide.BUY,
                                state.snapshot?.askPrice ?: state.displayPrice,
                                state.snapshot,
                            )
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.android_options_buy_cta),
                        style = typography.control,
                        color = colors.brandForeground,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
