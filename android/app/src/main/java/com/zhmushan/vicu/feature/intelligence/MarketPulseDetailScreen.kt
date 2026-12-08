package com.zhmushan.vicu.feature.intelligence

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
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
import com.zhmushan.vicu.core.designsystem.VicuCapsuleChip
import com.zhmushan.vicu.core.designsystem.VicuCard
import com.zhmushan.vicu.core.designsystem.VicuCardDivider
import com.zhmushan.vicu.core.designsystem.VicuEmptyStateView
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuPrimaryButton
import com.zhmushan.vicu.core.designsystem.VicuSectionHeader
import com.zhmushan.vicu.core.designsystem.VicuStatusBadge
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.model.AlpacaDateParser
import com.zhmushan.vicu.core.model.AppFormatting
import com.zhmushan.vicu.core.model.BigDecimalMath
import com.zhmushan.vicu.core.model.CloudMarketPulse
import com.zhmushan.vicu.core.model.InvestmentTheme
import com.zhmushan.vicu.core.model.MarketPulsePointTag
import com.zhmushan.vicu.core.model.MarketPulseSnapshot
import com.zhmushan.vicu.core.model.ThemeBriefSlot
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MarketPulseDetailScreen(
    pulse: CloudMarketPulse?,
    snapshot: MarketPulseSnapshot?,
    themesBySlug: Map<String, InvestmentTheme>,
    isChineseLocale: Boolean,
    onRefresh: suspend () -> Unit,
    onOpenThemeDetail: (String) -> Unit,
    onOpenAssetDetail: (String) -> Unit,
    onAskCopilot: () -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val spacing = VicuTheme.spacing
    val resources = LocalContext.current.resources
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var isRefreshing by remember { mutableStateOf(false) }

    fun themeTitle(slug: String): String =
        themesBySlug[slug]?.title ?: slug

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
                        text = stringResource(R.string.markets_pulse_title),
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
                    runCatching { onRefresh() }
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
                if (pulse == null && snapshot == null) {
                    item(key = "empty") {
                        VicuEmptyStateView(
                            icon = VicuIcons.State.Sparkles,
                            title = stringResource(R.string.markets_pulse_unavailable),
                            message = stringResource(R.string.markets_pull_to_refresh),
                        )
                    }
                } else {
                    item(key = "hero") {
                        VicuCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                slotLabel(pulse?.slot, resources)?.let { slot ->
                                    VicuStatusBadge(text = slot, tint = colors.brandText, showDot = true)
                                }
                                if (pulse != null && pulse.totalThemes > 0) {
                                    VicuStatusBadge(
                                        text = stringResource(
                                            R.string.markets_pulse_breadth_format,
                                            pulse.risingThemes,
                                            pulse.totalThemes,
                                        ),
                                        tint = colors.textSecondary,
                                    )
                                } else if (snapshot?.breadthSummary?.isNotBlank() == true) {
                                    VicuStatusBadge(text = snapshot.breadthSummary, tint = colors.textSecondary)
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            val summary = pulse?.localizedSummary(isChineseLocale)?.takeIf { it.isNotBlank() }
                                ?: snapshot?.summaryText.orEmpty()
                            Text(
                                text = summary,
                                style = typography.rowTitle,
                                color = colors.textPrimary,
                            )

                            formatUpdatedMeta(pulse?.effectiveGeneratedAtIso, resources)?.let { meta ->
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = meta,
                                    style = typography.caption,
                                    color = colors.textSecondary,
                                )
                            }
                        }
                    }

                    val points = pulse?.points.orEmpty()
                    if (points.isNotEmpty()) {
                        item(key = "points_header") {
                            VicuSectionHeader(title = stringResource(R.string.markets_pulse_section_points))
                        }
                        item(key = "points") {
                            VicuCard {
                                points.forEachIndexed { idx, pt ->
                                    val text = pt.localizedText(isChineseLocale)
                                    if (!text.isNullOrBlank()) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 8.dp),
                                            verticalAlignment = Alignment.Top,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            VicuStatusBadge(
                                                text = pulseTagLabel(pt.tag, resources),
                                                tint = colors.brandText,
                                            )
                                            Text(
                                                text = text,
                                                style = typography.rowMeta,
                                                color = colors.textPrimary,
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                        if (idx < points.lastIndex) {
                                            VicuCardDivider()
                                        }
                                    }
                                }
                            }
                        }
                    }

                    val indices = pulse?.indices.orEmpty()
                    if (indices.isNotEmpty()) {
                        item(key = "indices_header") {
                            VicuSectionHeader(title = stringResource(R.string.markets_pulse_section_indices))
                        }
                        item(key = "indices") {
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
                                            .padding(vertical = 10.dp),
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
                                                    text = "${stringResource(R.string.markets_pulse_index_vs_ma20)} ${AppFormatting.signedPercentFromPoints(ma)}",
                                                    style = typography.withTabularNumbers(typography.caption),
                                                    color = colors.textSecondary,
                                                )
                                            }
                                        }
                                        Text(
                                            text = AppFormatting.signedPercentFromPoints(index.changePercent),
                                            style = typography.withTabularNumbers(typography.rowValue),
                                            color = pctTint,
                                        )
                                    }
                                    if (idx < indices.lastIndex) {
                                        VicuCardDivider()
                                    }
                                }
                            }
                        }
                    }

                    val leaders = pulse?.leaders.orEmpty()
                    if (leaders.isNotEmpty()) {
                        item(key = "leaders_header") {
                            VicuSectionHeader(title = stringResource(R.string.markets_pulse_section_leaders))
                        }
                        item(key = "leaders") {
                            ThemeNotesCard(
                                notes = leaders,
                                isPositive = true,
                                isChineseLocale = isChineseLocale,
                                titleProvider = ::themeTitle,
                                onSelectTheme = onOpenThemeDetail,
                            )
                        }
                    }

                    val laggards = pulse?.laggards.orEmpty()
                    if (laggards.isNotEmpty()) {
                        item(key = "laggards_header") {
                            VicuSectionHeader(title = stringResource(R.string.markets_pulse_section_laggards))
                        }
                        item(key = "laggards") {
                            ThemeNotesCard(
                                notes = laggards,
                                isPositive = false,
                                isChineseLocale = isChineseLocale,
                                titleProvider = ::themeTitle,
                                onSelectTheme = onOpenThemeDetail,
                            )
                        }
                    }

                    val inflows = pulse?.inflows.orEmpty()
                    if (inflows.isNotEmpty()) {
                        item(key = "inflows_header") {
                            VicuSectionHeader(title = stringResource(R.string.markets_pulse_section_inflows))
                        }
                        item(key = "inflows") {
                            ThemeFlowsCard(
                                flows = inflows,
                                isPositive = true,
                                titleProvider = ::themeTitle,
                                onSelectTheme = onOpenThemeDetail,
                            )
                        }
                    }

                    val outflows = pulse?.outflows.orEmpty()
                    if (outflows.isNotEmpty()) {
                        item(key = "outflows_header") {
                            VicuSectionHeader(title = stringResource(R.string.markets_pulse_section_outflows))
                        }
                        item(key = "outflows") {
                            ThemeFlowsCard(
                                flows = outflows,
                                isPositive = false,
                                titleProvider = ::themeTitle,
                                onSelectTheme = onOpenThemeDetail,
                            )
                        }
                    }

                    val news = pulse?.news.orEmpty()
                    if (news.isNotEmpty()) {
                        item(key = "news_header") {
                            VicuSectionHeader(title = stringResource(R.string.markets_pulse_section_news))
                        }
                        item(key = "news") {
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

                    val watchItems = pulse?.localizedWatch(isChineseLocale).orEmpty()
                    if (watchItems.isNotEmpty()) {
                        item(key = "watch_header") {
                            VicuSectionHeader(title = stringResource(R.string.markets_pulse_section_watch))
                        }
                        item(key = "watch") {
                            VicuCard {
                                watchItems.forEachIndexed { idx, line ->
                                    Text(
                                        text = "• $line",
                                        style = typography.rowMeta,
                                        color = colors.textPrimary,
                                        modifier = Modifier.padding(vertical = 5.dp),
                                    )
                                    if (idx < watchItems.lastIndex) {
                                        VicuCardDivider()
                                    }
                                }
                            }
                        }
                    }

                    item(key = "ask_ai") {
                        VicuPrimaryButton(
                            text = stringResource(R.string.markets_pulse_ask_copilot),
                            leadingIcon = VicuIcons.State.Sparkles,
                            containerColor = colors.brand,
                            contentColor = colors.brandForeground,
                            onClick = onAskCopilot,
                        )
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

@Composable
private fun ThemeNotesCard(
    notes: List<com.zhmushan.vicu.core.model.MarketPulseThemeNote>,
    isPositive: Boolean,
    isChineseLocale: Boolean,
    titleProvider: (String) -> String,
    onSelectTheme: (String) -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val tint = if (isPositive) colors.positive else colors.negative

    VicuCard {
        notes.forEachIndexed { idx, note ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { onSelectTheme(note.slug) }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = titleProvider(note.slug),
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
                    text = AppFormatting.signedPercentFromPoints(note.changePercent),
                    style = typography.withTabularNumbers(typography.rowValue),
                    color = tint,
                )
            }
            if (idx < notes.lastIndex) {
                VicuCardDivider()
            }
        }
    }
}

@Composable
private fun ThemeFlowsCard(
    flows: List<com.zhmushan.vicu.core.model.MarketPulseThemeFlow>,
    isPositive: Boolean,
    titleProvider: (String) -> String,
    onSelectTheme: (String) -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val tint = if (isPositive) colors.positive else colors.negative

    VicuCard {
        flows.forEachIndexed { idx, flow ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { onSelectTheme(flow.slug) }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = titleProvider(flow.slug),
                    style = typography.rowValue,
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = AppFormatting.signedCompactMoney(
                        value = flow.netInflow,
                        threshold = BigDecimal("1000"),
                    ),
                    style = typography.withTabularNumbers(typography.rowValue),
                    color = tint,
                )
            }
            if (idx < flows.lastIndex) {
                VicuCardDivider()
            }
        }
    }
}

internal fun pulseTagLabel(tag: MarketPulsePointTag, resources: android.content.res.Resources): String = when (tag) {
    MarketPulsePointTag.INDEX -> resources.getString(R.string.markets_pulse_tag_index)
    MarketPulsePointTag.FLOW -> resources.getString(R.string.markets_pulse_tag_flow)
    MarketPulsePointTag.THEMES -> resources.getString(R.string.markets_pulse_tag_themes)
    MarketPulsePointTag.NEWS -> resources.getString(R.string.markets_pulse_tag_news)
    MarketPulsePointTag.EVENT -> resources.getString(R.string.markets_pulse_tag_event)
}

internal fun slotLabel(slot: ThemeBriefSlot?, resources: android.content.res.Resources): String? = when (slot) {
    ThemeBriefSlot.PRE_MARKET -> resources.getString(R.string.markets_theme_brief_slot_pre_market)
    ThemeBriefSlot.INTRADAY -> resources.getString(R.string.markets_theme_brief_slot_intraday)
    ThemeBriefSlot.POST_MARKET -> resources.getString(R.string.markets_theme_brief_slot_post_market)
    null -> null
}

internal fun formatUpdatedMeta(iso: String?, resources: android.content.res.Resources): String? {
    val epoch = AlpacaDateParser.parseEpochMillis(iso) ?: return null
    val formatted = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
        .withZone(ZoneId.of("America/New_York"))
        .format(Instant.ofEpochMilli(epoch))
    return resources.getString(R.string.markets_theme_brief_updated_format, "$formatted ET")
}
