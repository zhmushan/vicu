package com.zhmushan.vicu.feature.markets

import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zhmushan.vicu.MarketsUiState
import com.zhmushan.vicu.R
import com.zhmushan.vicu.core.designsystem.VicuCapsuleChip
import com.zhmushan.vicu.core.designsystem.VicuCard
import com.zhmushan.vicu.core.designsystem.VicuCardDivider
import com.zhmushan.vicu.core.designsystem.VicuEmptyStateView
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuPrimaryButton
import com.zhmushan.vicu.core.designsystem.VicuSectionHeader
import com.zhmushan.vicu.core.designsystem.VicuSegmentedControl
import com.zhmushan.vicu.core.designsystem.VicuStatusBarScrim
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.model.AppFormatting
import com.zhmushan.vicu.core.model.CloudMarketPulse
import com.zhmushan.vicu.core.model.CloudMarketTemperature
import com.zhmushan.vicu.core.model.InvestmentTheme
import com.zhmushan.vicu.core.model.MarketDynamicsMeta
import com.zhmushan.vicu.core.model.MarketPulseThemeFlow
import com.zhmushan.vicu.core.model.MarketPulseThemeNote
import com.zhmushan.vicu.core.model.ThemeQuoteSummary
import com.zhmushan.vicu.core.model.VersionedThemeQuote
import kotlinx.coroutines.launch
import java.math.BigDecimal

private enum class MarketDynamicsSegment {
    INSIGHTS,
    TEMPERATURE,
}

/**
 * Unified Market Dynamics detail screen aligned with upstream
 * `Features/Markets/MarketDynamicsDetailView.swift`.
 * Combines market insights (key points, indices, unified themes, capital flows, news, watch)
 * and Market Temperature breakdown behind one contextual segmented control.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MarketDynamicsDetailScreen(
    marketsState: MarketsUiState,
    themesBySlug: Map<String, InvestmentTheme>,
    quotesBySlug: Map<String, VersionedThemeQuote>,
    isChineseLocale: Boolean,
    resources: Resources,
    onRefreshAll: suspend () -> Unit,
    onOpenThemeDetail: (String) -> Unit,
    onOpenAssetDetail: (String) -> Unit,
    onAskCopilot: () -> Unit,
    onNavigateBack: () -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val spacing = VicuTheme.spacing
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current

    val pulse: CloudMarketPulse? = marketsState.pulse
    val temperature: CloudMarketTemperature? = marketsState.temperature
    val hasInsights = pulse?.hasDetail == true
    val hasTemperature = temperature != null

    var selectedSegment by rememberSaveable { mutableStateOf(MarketDynamicsSegment.INSIGHTS) }
    var isRefreshing by remember { mutableStateOf(false) }

    LaunchedEffect(hasInsights, hasTemperature) {
        if (hasInsights && !hasTemperature) {
            selectedSegment = MarketDynamicsSegment.INSIGHTS
        } else if (!hasInsights && hasTemperature) {
            selectedSegment = MarketDynamicsSegment.TEMPERATURE
        }
    }

    val activeSegment = when {
        !hasInsights && hasTemperature -> MarketDynamicsSegment.TEMPERATURE
        hasInsights && !hasTemperature -> MarketDynamicsSegment.INSIGHTS
        else -> selectedSegment
    }

    fun themeTitle(slug: String): String = themesBySlug[slug]?.title ?: slug

    fun themeLiveQuote(slug: String): ThemeQuoteSummary? =
        if (quotesBySlug.containsKey(slug)) quotesBySlug[slug]?.quote else themesBySlug[slug]?.quote

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.pageBackground),
    ) {
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = {
                scope.launch {
                    isRefreshing = true
                    runCatching { onRefreshAll() }
                    isRefreshing = false
                }
            },
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(
                    start = spacing.pageHorizontal,
                    end = spacing.pageHorizontal,
                    top = spacing.pageTop,
                    bottom = 32.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(spacing.group),
            ) {
                item(key = "top_bar") {
                    Spacer(modifier = Modifier.statusBarsPadding())
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .clickable(role = Role.Button, onClick = onNavigateBack),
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
                            text = resources.getString(R.string.markets_dynamics_title),
                            style = typography.pageTitle,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .clickable(role = Role.Button) {
                                    scope.launch {
                                        isRefreshing = true
                                        runCatching { onRefreshAll() }
                                        isRefreshing = false
                                    }
                                },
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

                if (!hasInsights && !hasTemperature) {
                    item(key = "empty") {
                        VicuCard {
                            VicuEmptyStateView(
                                title = resources.getString(R.string.markets_dynamics_unavailable),
                                message = marketsState.temperatureErrorMessage
                                    ?: resources.getString(R.string.markets_pull_to_refresh),
                                icon = VicuIcons.State.Sparkles,
                                actionLabel = resources.getString(R.string.common_retry),
                                onAction = {
                                    scope.launch {
                                        isRefreshing = true
                                        runCatching { onRefreshAll() }
                                        isRefreshing = false
                                    }
                                },
                            )
                        }
                    }
                } else {
                    item(key = "unified_header") {
                        val summary = pulse?.localizedSummary(isChineseLocale).orEmpty()
                        val meta = MarketDynamicsMeta.resolve(pulse = pulse, temperature = temperature)
                        val metaText = formatDynamicsMetaLine(meta, resources)
                        VicuCard {
                            if (summary.isNotBlank()) {
                                Text(
                                    text = summary,
                                    style = typography.sectionHeader,
                                    color = colors.textPrimary,
                                )
                            }
                            if (temperature != null) {
                                if (summary.isNotBlank()) Spacer(modifier = Modifier.height(12.dp))
                                MarketTemperatureReadout(temperature = temperature, resources = resources)
                            }
                            if (metaText.isNotBlank()) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = metaText,
                                    style = typography.withTabularNumbers(typography.caption),
                                    color = colors.textSecondary,
                                )
                            }
                        }
                    }

                    if (hasInsights && hasTemperature) {
                        item(key = "segment_picker") {
                            VicuSegmentedControl(
                                items = MarketDynamicsSegment.entries,
                                selected = activeSegment,
                                labelProvider = { seg ->
                                    when (seg) {
                                        MarketDynamicsSegment.INSIGHTS ->
                                            resources.getString(R.string.markets_dynamics_segment_insights)
                                        MarketDynamicsSegment.TEMPERATURE ->
                                            resources.getString(R.string.markets_dynamics_segment_temperature)
                                    }
                                },
                                onSelect = { selectedSegment = it },
                            )
                        }
                    }

                    when (activeSegment) {
                        MarketDynamicsSegment.INSIGHTS -> {
                            if (pulse != null) {
                                val points = pulse.points
                                if (points.isNotEmpty()) {
                                    item(key = "points_hdr") {
                                        VicuSectionHeader(title = resources.getString(R.string.markets_pulse_section_points))
                                    }
                                    item(key = "points_card") {
                                        VicuCard {
                                            MarketPulsePointList(
                                                points = points,
                                                isChineseLocale = isChineseLocale,
                                                resources = resources,
                                                lineLimit = null,
                                            )
                                        }
                                    }
                                }

                                val indices = pulse.indices
                                if (indices.isNotEmpty()) {
                                    item(key = "indices_hdr") {
                                        VicuSectionHeader(title = resources.getString(R.string.markets_pulse_section_indices))
                                    }
                                    item(key = "indices_card") {
                                        VicuCard {
                                            indices.forEachIndexed { idx, index ->
                                                val pctTint = if ((index.changePercent ?: BigDecimal.ZERO) >= BigDecimal.ZERO) {
                                                    colors.positive
                                                } else {
                                                    colors.negative
                                                }
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable(role = Role.Button) { onOpenAssetDetail(index.symbol) }
                                                        .padding(vertical = 8.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = index.symbol,
                                                            style = typography.rowValue,
                                                            color = colors.textPrimary,
                                                        )
                                                        index.vsMa20Percent?.let { ma ->
                                                            Text(
                                                                text = "${resources.getString(R.string.markets_pulse_index_vs_ma20)} ${AppFormatting.signedPercentFromPoints(ma)}",
                                                                style = typography.withTabularNumbers(typography.caption),
                                                                color = colors.textSecondary,
                                                            )
                                                        }
                                                    }
                                                    Column(horizontalAlignment = Alignment.End) {
                                                        Text(
                                                            text = resources.getString(R.string.markets_dynamics_index_change),
                                                            style = typography.caption,
                                                            color = colors.textSecondary,
                                                        )
                                                        Text(
                                                            text = AppFormatting.signedPercentFromPoints(index.changePercent),
                                                            style = typography.withTabularNumbers(typography.rowValue),
                                                            color = pctTint,
                                                        )
                                                    }
                                                }
                                                if (idx < indices.lastIndex) {
                                                    VicuCardDivider()
                                                }
                                            }
                                        }
                                    }
                                }

                                val themeNotes: List<MarketPulseThemeNote> = pulse.leaders + pulse.laggards
                                if (themeNotes.isNotEmpty()) {
                                    item(key = "themes_hdr") {
                                        VicuSectionHeader(title = resources.getString(R.string.markets_dynamics_section_themes))
                                    }
                                    item(key = "themes_card") {
                                        VicuCard {
                                            themeNotes.forEachIndexed { idx, note ->
                                                val livePct = themeLiveQuote(note.slug)?.changePercent ?: note.changePercent
                                                val tint = if (livePct >= BigDecimal.ZERO) {
                                                    colors.positive
                                                } else {
                                                    colors.negative
                                                }
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable(role = Role.Button) { onOpenThemeDetail(note.slug) }
                                                        .padding(vertical = 8.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                ) {
                                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                        Text(
                                                            text = themeTitle(note.slug),
                                                            style = typography.rowValue,
                                                            color = colors.textPrimary,
                                                        )
                                                        note.localizedReason(isChineseLocale)?.let { reason ->
                                                            Text(
                                                                text = reason,
                                                                style = typography.rowMeta,
                                                                color = colors.textSecondary,
                                                            )
                                                        }
                                                    }
                                                    Text(
                                                        text = AppFormatting.signedPercentFromPoints(livePct),
                                                        style = typography.withTabularNumbers(typography.rowValue),
                                                        color = tint,
                                                    )
                                                }
                                                if (idx < themeNotes.lastIndex) {
                                                    VicuCardDivider()
                                                }
                                            }
                                        }
                                    }
                                }

                                val flows: List<MarketPulseThemeFlow> = pulse.inflows + pulse.outflows
                                if (flows.isNotEmpty()) {
                                    item(key = "flows_hdr") {
                                        VicuSectionHeader(title = resources.getString(R.string.markets_dynamics_section_flows))
                                    }
                                    item(key = "flows_card") {
                                        VicuCard {
                                            flows.forEachIndexed { idx, flow ->
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable(role = Role.Button) { onOpenThemeDetail(flow.slug) }
                                                        .padding(vertical = 8.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Text(
                                                        text = themeTitle(flow.slug),
                                                        style = typography.rowValue,
                                                        color = colors.textPrimary,
                                                        modifier = Modifier.weight(1f),
                                                    )
                                                    // Monochrome flow value per upstream MarketDynamicsDetailView
                                                    Text(
                                                        text = AppFormatting.signedCompactMoney(
                                                            value = flow.netInflow,
                                                            threshold = BigDecimal("1000"),
                                                        ),
                                                        style = typography.withTabularNumbers(typography.rowValue),
                                                        color = colors.textSecondary,
                                                    )
                                                }
                                                if (idx < flows.lastIndex) {
                                                    VicuCardDivider()
                                                }
                                            }
                                        }
                                    }
                                }

                                val news = pulse.news
                                if (news.isNotEmpty()) {
                                    item(key = "news_hdr") {
                                        VicuSectionHeader(title = resources.getString(R.string.markets_pulse_section_news))
                                    }
                                    item(key = "news_card") {
                                        VicuCard {
                                            news.forEachIndexed { idx, entry ->
                                                Column(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .then(
                                                            if (!entry.source.url.isNullOrBlank()) {
                                                                Modifier.clickable(role = Role.Button) {
                                                                    runCatching { uriHandler.openUri(entry.source.url!!) }
                                                                }
                                                            } else {
                                                                Modifier
                                                            },
                                                        )
                                                        .padding(vertical = 8.dp),
                                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    Text(
                                                        text = entry.source.headline,
                                                        style = typography.rowValue,
                                                        color = colors.textPrimary,
                                                    )
                                                    entry.localizedWhy(isChineseLocale)?.let { why ->
                                                        Text(
                                                            text = why,
                                                            style = typography.rowMeta,
                                                            color = colors.textSecondary,
                                                        )
                                                    }
                                                    if (entry.source.symbols.isNotEmpty() || entry.source.source.isNotBlank()) {
                                                        FlowRow(
                                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                                        ) {
                                                            if (entry.source.source.isNotBlank()) {
                                                                Text(
                                                                    text = entry.source.source,
                                                                    style = typography.caption,
                                                                    color = colors.textSecondary,
                                                                    modifier = Modifier.align(Alignment.CenterVertically),
                                                                )
                                                            }
                                                            entry.source.symbols.forEach { sym ->
                                                                VicuCapsuleChip(
                                                                    label = sym,
                                                                    selected = false,
                                                                    onClick = { onOpenAssetDetail(sym) },
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                                if (idx < news.lastIndex) {
                                                    VicuCardDivider()
                                                }
                                            }
                                        }
                                    }
                                }

                                val watch = pulse.localizedWatch(isChineseLocale)
                                if (watch.isNotEmpty()) {
                                    item(key = "watch_hdr") {
                                        VicuSectionHeader(title = resources.getString(R.string.markets_pulse_section_watch))
                                    }
                                    item(key = "watch_card") {
                                        VicuCard {
                                            watch.forEachIndexed { idx, line ->
                                                Text(
                                                    text = "• $line",
                                                    style = typography.rowMeta,
                                                    color = colors.textPrimary,
                                                    modifier = Modifier.padding(vertical = 5.dp),
                                                )
                                                if (idx < watch.lastIndex) {
                                                    VicuCardDivider()
                                                }
                                            }
                                        }
                                    }
                                }

                                item(key = "ask_ai") {
                                    VicuPrimaryButton(
                                        text = resources.getString(R.string.markets_pulse_ask_copilot),
                                        leadingIcon = VicuIcons.State.Sparkles,
                                        containerColor = colors.brand,
                                        contentColor = colors.brandForeground,
                                        onClick = onAskCopilot,
                                    )
                                }
                            }
                        }

                        MarketDynamicsSegment.TEMPERATURE -> {
                            if (temperature != null) {
                                item(key = "temp_breakdown") {
                                    MarketTemperatureBreakdownContent(
                                        temp = temperature,
                                        resources = resources,
                                    )
                                }
                            }
                        }
                    }

                    item(key = "disclaimer") {
                        Text(
                            text = resources.getString(R.string.markets_theme_brief_disclaimer),
                            style = typography.caption,
                            color = colors.textSecondary,
                        )
                    }
                }
            }
        }
        VicuStatusBarScrim(modifier = Modifier.align(Alignment.TopCenter))
    }
}
