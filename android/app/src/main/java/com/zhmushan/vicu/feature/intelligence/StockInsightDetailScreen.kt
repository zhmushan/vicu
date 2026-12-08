package com.zhmushan.vicu.feature.intelligence

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zhmushan.vicu.R
import com.zhmushan.vicu.core.designsystem.VicuCard
import com.zhmushan.vicu.core.designsystem.VicuCardDivider
import com.zhmushan.vicu.core.designsystem.VicuEmptyStateView
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuMetricRow
import com.zhmushan.vicu.core.designsystem.VicuSectionHeader
import com.zhmushan.vicu.core.designsystem.VicuStatusBadge
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.model.AppFormatting
import com.zhmushan.vicu.core.model.StockInsightFetch
import com.zhmushan.vicu.core.model.StockInsightLevelKind
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StockInsightDetailScreen(
    symbol: String,
    initialFetch: StockInsightFetch,
    isChineseLocale: Boolean,
    onRefresh: suspend (String) -> StockInsightFetch,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cleanSymbol = symbol.trim().uppercase()
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val spacing = VicuTheme.spacing
    val resources = LocalContext.current.resources
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()

    var fetch by remember(cleanSymbol) { mutableStateOf(initialFetch) }
    var isRefreshing by remember { mutableStateOf(false) }

    LaunchedEffect(cleanSymbol) {
        if (fetch is StockInsightFetch.Unavailable) {
            isRefreshing = true
            runCatching { onRefresh(cleanSymbol) }.onSuccess { fetch = it }
            isRefreshing = false
        }
    }

    val snapshot = (fetch as? StockInsightFetch.Ready)?.insight?.snapshot(isChineseLocale)

    Scaffold(
        modifier = modifier.fillMaxSize(),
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
                    Text(
                        text = "$cleanSymbol ${stringResource(R.string.markets_insight_title)}",
                        style = typography.sectionHeader.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
        },
    ) { innerPadding ->
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = {
                scope.launch {
                    isRefreshing = true
                    runCatching { onRefresh(cleanSymbol) }.onSuccess { fetch = it }
                    isRefreshing = false
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(
                    start = spacing.pageHorizontal,
                    end = spacing.pageHorizontal,
                    top = 8.dp,
                    bottom = 32.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(spacing.group),
            ) {
                when {
                    fetch is StockInsightFetch.Pending && snapshot == null -> {
                        item(key = "pending") {
                            VicuCard {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    CircularProgressIndicator(color = colors.brand)
                                    Text(
                                        text = stringResource(R.string.markets_insight_pending),
                                        style = typography.rowTitle,
                                        color = colors.textSecondary,
                                    )
                                }
                            }
                        }
                    }
                    snapshot == null -> {
                        item(key = "unavailable") {
                            VicuEmptyStateView(
                                icon = VicuIcons.State.Sparkles,
                                title = stringResource(R.string.markets_insight_unavailable),
                                message = stringResource(R.string.markets_pull_to_refresh),
                            )
                        }
                    }
                    else -> {
                        item(key = "hero") {
                            VicuCard {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    slotLabel(snapshot.slot, resources)?.let { slot ->
                                        VicuStatusBadge(text = slot, tint = colors.brandText, showDot = true)
                                    }
                                    formatUpdatedMeta(snapshot.generatedAtIso, resources)?.let { meta ->
                                        Text(
                                            text = meta,
                                            style = typography.caption,
                                            color = colors.textSecondary,
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = snapshot.headline,
                                    style = typography.heroLabel.copy(fontWeight = FontWeight.Bold),
                                    color = colors.textPrimary,
                                )
                            }
                        }

                        snapshot.drivers?.takeIf { it.isNotBlank() }?.let { drivers ->
                            item(key = "drivers_h") { VicuSectionHeader(stringResource(R.string.markets_insight_section_drivers)) }
                            item(key = "drivers") {
                                VicuCard {
                                    Text(text = drivers, style = typography.rowMeta, color = colors.textPrimary)
                                }
                            }
                        }

                        snapshot.valuation?.takeIf { it.isNotBlank() }?.let { valuation ->
                            item(key = "val_h") { VicuSectionHeader(stringResource(R.string.markets_insight_section_valuation)) }
                            item(key = "val") {
                                VicuCard {
                                    Text(text = valuation, style = typography.rowMeta, color = colors.textPrimary)
                                }
                            }
                        }

                        val keyLevels = snapshot.metrics.keyLevels(perSide = 2)
                        if (keyLevels.isNotEmpty() || !snapshot.levels.isNullOrBlank()) {
                            item(key = "levels_h") { VicuSectionHeader(stringResource(R.string.markets_insight_section_levels)) }
                            item(key = "levels") {
                                VicuCard {
                                    snapshot.levels?.takeIf { it.isNotBlank() }?.let { lvlText ->
                                        Text(text = lvlText, style = typography.rowMeta, color = colors.textSecondary)
                                        if (keyLevels.isNotEmpty()) Spacer(modifier = Modifier.height(10.dp))
                                    }
                                    keyLevels.forEachIndexed { idx, lvl ->
                                        val isSpot = lvl.kind == StockInsightLevelKind.PRICE
                                        val distText = lvl.distanceFraction?.let { " (${AppFormatting.signedPercent(it)})" }.orEmpty()
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(
                                                    if (isSpot) colors.brand.copy(alpha = 0.12f) else colors.groupedSurface,
                                                )
                                                .padding(vertical = 8.dp, horizontal = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = stockLevelLabel(lvl.kind, resources),
                                                style = typography.rowMeta.copy(
                                                    fontWeight = if (isSpot) FontWeight.Bold else FontWeight.Normal,
                                                ),
                                                color = if (isSpot) colors.brandText else colors.textSecondary,
                                                modifier = Modifier.weight(1f),
                                            )
                                            Text(
                                                text = AppFormatting.money(lvl.value) + distText,
                                                style = typography.withTabularNumbers(typography.rowValue),
                                                color = if (isSpot) colors.brandText else colors.textPrimary,
                                            )
                                        }
                                        if (idx < keyLevels.lastIndex) {
                                            VicuCardDivider()
                                        }
                                    }
                                }
                            }
                        }

                        val m = snapshot.metrics
                        item(key = "trend_figures_h") { VicuSectionHeader(stringResource(R.string.markets_insight_section_trend_figures)) }
                        item(key = "trend_figures") {
                            VicuCard {
                                VicuMetricRow(
                                    label = stringResource(R.string.markets_insight_figure_price),
                                    value = AppFormatting.money(m.price),
                                    isMonospaced = true,
                                )
                                VicuCardDivider()
                                VicuMetricRow(
                                    label = stringResource(R.string.markets_insight_figure_day_change),
                                    value = AppFormatting.signedPercentFromPoints(m.changePercent),
                                    valueColor = if ((m.changePercent ?: BigDecimal.ZERO) >= BigDecimal.ZERO) colors.positive else colors.negative,
                                    isMonospaced = true,
                                )
                                VicuCardDivider()
                                VicuMetricRow(
                                    label = stringResource(R.string.markets_insight_figure_ma20),
                                    value = AppFormatting.money(m.ma20),
                                    isMonospaced = true,
                                )
                                VicuCardDivider()
                                VicuMetricRow(
                                    label = stringResource(R.string.markets_insight_figure_ma50),
                                    value = AppFormatting.money(m.ma50),
                                    isMonospaced = true,
                                )
                                VicuCardDivider()
                                VicuMetricRow(
                                    label = stringResource(R.string.markets_insight_figure_range_20),
                                    value = "${AppFormatting.money(m.low20d)} – ${AppFormatting.money(m.high20d)}",
                                    isMonospaced = true,
                                )
                                VicuCardDivider()
                                VicuMetricRow(
                                    label = stringResource(R.string.markets_insight_figure_change_5),
                                    value = AppFormatting.signedPercentFromPoints(m.change5dPercent),
                                    isMonospaced = true,
                                )
                                VicuCardDivider()
                                VicuMetricRow(
                                    label = stringResource(R.string.markets_insight_figure_change_ytd),
                                    value = AppFormatting.signedPercentFromPoints(m.changeYtdPercent),
                                    isMonospaced = true,
                                )
                            }
                        }

                        item(key = "val_figures_h") { VicuSectionHeader(stringResource(R.string.markets_insight_section_valuation_figures)) }
                        item(key = "val_figures") {
                            VicuCard {
                                VicuMetricRow(
                                    label = stringResource(R.string.markets_insight_figure_market_cap),
                                    value = AppFormatting.compactMoney(m.marketCap),
                                    isMonospaced = true,
                                )
                                VicuCardDivider()
                                VicuMetricRow(
                                    label = stringResource(R.string.markets_insight_figure_pe),
                                    value = m.peTtm?.let { AppFormatting.numberText(it.setScale(2, RoundingMode.HALF_UP).toPlainString()) }
                                        ?: AppFormatting.PLACEHOLDER,
                                    isMonospaced = true,
                                )
                                VicuCardDivider()
                                VicuMetricRow(
                                    label = stringResource(R.string.markets_insight_figure_pb),
                                    value = m.pb?.let { AppFormatting.numberText(it.setScale(2, RoundingMode.HALF_UP).toPlainString()) }
                                        ?: AppFormatting.PLACEHOLDER,
                                    isMonospaced = true,
                                )
                                VicuCardDivider()
                                VicuMetricRow(
                                    label = stringResource(R.string.markets_insight_figure_volume_ratio),
                                    value = m.volumeRatio?.let { "${AppFormatting.numberText(it.setScale(2, RoundingMode.HALF_UP).toPlainString())}x" }
                                        ?: AppFormatting.PLACEHOLDER,
                                    isMonospaced = true,
                                )
                                VicuCardDivider()
                                VicuMetricRow(
                                    label = stringResource(R.string.markets_insight_figure_net_inflow),
                                    value = AppFormatting.signedCompactMoney(m.netInflow, threshold = BigDecimal("1000")),
                                    valueColor = if ((m.netInflow ?: BigDecimal.ZERO) >= BigDecimal.ZERO) colors.positive else colors.negative,
                                    isMonospaced = true,
                                )
                                VicuCardDivider()
                                VicuMetricRow(
                                    label = stringResource(R.string.markets_insight_figure_large_net_inflow),
                                    value = AppFormatting.signedCompactMoney(m.largeNetInflow, threshold = BigDecimal("1000")),
                                    valueColor = if ((m.largeNetInflow ?: BigDecimal.ZERO) >= BigDecimal.ZERO) colors.positive else colors.negative,
                                    isMonospaced = true,
                                )
                            }
                        }

                        if (snapshot.sources.isNotEmpty()) {
                            item(key = "sources_h") { VicuSectionHeader(stringResource(R.string.markets_theme_brief_section_sources)) }
                            item(key = "sources") {
                                VicuCard {
                                    snapshot.sources.forEachIndexed { idx, src ->
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .then(
                                                    if (!src.url.isNullOrBlank()) {
                                                        Modifier.clickable(role = Role.Button) {
                                                            runCatching { uriHandler.openUri(src.url!!) }
                                                        }
                                                    } else {
                                                        Modifier
                                                    },
                                                )
                                                .padding(vertical = 8.dp),
                                            verticalArrangement = Arrangement.spacedBy(3.dp),
                                        ) {
                                            Text(text = src.headline, style = typography.rowValue, color = colors.textPrimary)
                                            if (src.source.isNotBlank()) {
                                                Text(text = src.source, style = typography.caption, color = colors.textSecondary)
                                            }
                                        }
                                        if (idx < snapshot.sources.lastIndex) {
                                            VicuCardDivider()
                                        }
                                    }
                                }
                            }
                        }

                        item(key = "disclaimer") {
                            Text(
                                text = stringResource(R.string.markets_theme_brief_disclaimer),
                                style = typography.caption,
                                color = colors.textSecondary,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
