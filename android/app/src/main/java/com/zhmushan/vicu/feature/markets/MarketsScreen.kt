package com.zhmushan.vicu.feature.markets

import android.content.res.Resources
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zhmushan.vicu.MarketsSegment
import com.zhmushan.vicu.MarketsUiState
import com.zhmushan.vicu.R
import com.zhmushan.vicu.ThemesUiState
import com.zhmushan.vicu.VicuAppUiState
import com.zhmushan.vicu.WatchlistsUiState
import com.zhmushan.vicu.core.designsystem.VicuBannerTone
import com.zhmushan.vicu.core.designsystem.VicuCapsuleChip
import com.zhmushan.vicu.core.designsystem.VicuCard
import com.zhmushan.vicu.core.designsystem.VicuCardDivider
import com.zhmushan.vicu.core.designsystem.VicuEmptyStateView
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuInlineBanner
import com.zhmushan.vicu.core.designsystem.VicuPositionListSkeleton
import com.zhmushan.vicu.core.designsystem.VicuSecondaryButton
import com.zhmushan.vicu.core.designsystem.VicuSectionHeader
import com.zhmushan.vicu.core.designsystem.VicuSegmentedControl
import com.zhmushan.vicu.core.designsystem.VicuStatusBadge
import com.zhmushan.vicu.core.designsystem.VicuStatusBarScrim
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.designsystem.vicuFloatingBarContentPadding
import com.zhmushan.vicu.core.model.AppFormatting
import com.zhmushan.vicu.core.model.BigDecimalMath
import com.zhmushan.vicu.core.model.CloudMarketPulse
import com.zhmushan.vicu.core.model.CloudMarketTemperature
import com.zhmushan.vicu.core.model.InvestmentTheme
import com.zhmushan.vicu.core.model.InvestmentThemeSort
import com.zhmushan.vicu.core.model.MarketDisplaySession
import com.zhmushan.vicu.core.model.MarketIndexQuote
import com.zhmushan.vicu.core.model.MarketSessionSnapshot
import com.zhmushan.vicu.core.model.MarketTemperatureLevel
import com.zhmushan.vicu.core.model.ThemeQuoteSummary
import com.zhmushan.vicu.core.network.vicuserver.VicuMarketStreamState
import java.math.BigDecimal
import java.math.RoundingMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MarketsScreen(
    uiState: VicuAppUiState,
    themesState: ThemesUiState,
    watchlistsState: WatchlistsUiState,
    resources: Resources,
    onRefresh: () -> Unit,
    onSelectSegment: (MarketsSegment) -> Unit,
    onSelectThemeSort: (InvestmentThemeSort) -> Unit,
    onSelectWatchlist: (String) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenTemperatureDetail: () -> Unit,
    onOpenThemesDirectory: () -> Unit,
    onOpenThemeDetail: (String) -> Unit,
    onOpenWatchlists: () -> Unit,
    onOpenAssetDetail: (String) -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val spacing = VicuTheme.spacing
    val markets = uiState.markets
    val heldSymbols = remember(uiState.portfolio.positions) {
        uiState.portfolio.positions.mapTo(HashSet()) { it.symbol.uppercase() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.pageBackground),
    ) {
        PullToRefreshBox(
            isRefreshing = markets.isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = vicuFloatingBarContentPadding(),
                verticalArrangement = Arrangement.spacedBy(spacing.group),
            ) {
                item {
                    Spacer(modifier = Modifier.statusBarsPadding())
                    MarketsHeaderBar(
                        isDemoMode = uiState.isDemoMode,
                        streamState = markets.streamState,
                        resources = resources,
                        onOpenSearch = onOpenSearch,
                        onRefresh = onRefresh,
                    )
                }

                item {
                    SearchTriggerBar(
                        prompt = resources.getString(R.string.search_prompt),
                        onClick = onOpenSearch,
                    )
                }

                item {
                    VicuSegmentedControl(
                        items = MarketsSegment.entries,
                        selected = markets.segment,
                        labelProvider = { seg ->
                            when (seg) {
                                MarketsSegment.DISCOVER -> resources.getString(R.string.markets_segment_discover)
                                MarketsSegment.WATCHLIST -> resources.getString(R.string.markets_segment_watchlist)
                            }
                        },
                        onSelect = onSelectSegment,
                    )
                }

                if (markets.segment == MarketsSegment.WATCHLIST) {
                    item {
                        MarketsWatchlistSection(
                            watchlistsState = watchlistsState,
                            resources = resources,
                            onSelectWatchlist = onSelectWatchlist,
                            onOpenWatchlists = onOpenWatchlists,
                            onOpenAssetDetail = onOpenAssetDetail,
                        )
                    }
                } else {
                    if (markets.isFromCache && markets.overview?.lastUpdatedLabel != null) {
                        item {
                            VicuInlineBanner(
                                message = resources.getString(
                                    R.string.markets_cached_as_of_format,
                                    markets.overview.lastUpdatedLabel,
                                ),
                                tone = VicuBannerTone.Neutral,
                                icon = VicuIcons.Account.Database,
                            )
                        }
                    }

                    item {
                        MarketSessionCard(
                            snapshot = markets.sessionSnapshot,
                            resources = resources,
                        )
                    }

                    if (markets.isLoading && markets.indexQuotes.isEmpty()) {
                        item { VicuPositionListSkeleton(rowCount = 3) }
                    } else if (markets.indexQuotes.isNotEmpty()) {
                        item {
                            MarketIndexProxyPanel(
                                quotes = markets.indexQuotes,
                                resources = resources,
                                onOpenAssetDetail = onOpenAssetDetail,
                            )
                        }
                    }

                    item {
                        MarketTemperatureCard(
                            temperature = markets.temperature,
                            resources = resources,
                            onClick = onOpenTemperatureDetail,
                        )
                    }

                    item {
                        MarketPulseCompactCard(
                            pulse = markets.pulse,
                            resources = resources,
                        )
                    }

                    item {
                        val quickSortOptions = listOf(
                            InvestmentThemeSort.HOT,
                            InvestmentThemeSort.GAINERS,
                            InvestmentThemeSort.LOSERS,
                        )
                        val activeThemes = themesState.sortedThemes
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            VicuSectionHeader(
                                title = resources.getString(R.string.markets_themes_title),
                                trailing = {
                                    Text(
                                        text = resources.getString(R.string.markets_themes_all_format, activeThemes.size),
                                        style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.brandText,
                                        modifier = Modifier.clickable(role = Role.Button, onClick = onOpenThemesDirectory),
                                    )
                                },
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                quickSortOptions.forEach { order ->
                                    VicuCapsuleChip(
                                        label = themeSortLabel(order, resources),
                                        selected = themesState.sortOrder == order,
                                        leadingIcon = if (order == InvestmentThemeSort.HOT) VicuIcons.State.Flame else null,
                                        onClick = { onSelectThemeSort(order) },
                                    )
                                }
                            }
                        }
                    }

                    val previewThemes = themesState.sortedThemes.take(6)
                    if (themesState.isLoadingCatalog && previewThemes.isEmpty()) {
                        item { VicuPositionListSkeleton(rowCount = 3) }
                    } else if (previewThemes.isEmpty()) {
                        item {
                            VicuCard {
                                VicuEmptyStateView(
                                    title = resources.getString(R.string.markets_themes_empty),
                                    message = themesState.catalogErrorMessage ?: resources.getString(R.string.markets_pull_to_refresh),
                                    icon = VicuIcons.State.Layers,
                                    actionLabel = resources.getString(R.string.common_retry),
                                    onAction = onRefresh,
                                )
                            }
                        }
                    } else {
                        val rows = previewThemes.chunked(2)
                        items(rows.size) { rowIndex ->
                            val pair = rows[rowIndex]
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                pair.forEach { theme ->
                                    ThemeGridTile(
                                        theme = theme,
                                        quote = themesState.quoteFor(theme),
                                        heldCount = theme.heldMembers(heldSymbols).size,
                                        resources = resources,
                                        modifier = Modifier.weight(1f),
                                        onClick = { onOpenThemeDetail(theme.id) },
                                    )
                                }
                                if (pair.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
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
private fun MarketsHeaderBar(
    isDemoMode: Boolean,
    streamState: VicuMarketStreamState,
    resources: Resources,
    onOpenSearch: () -> Unit,
    onRefresh: () -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val streamBadgeText = when {
        isDemoMode -> resources.getString(R.string.android_demo_badge)
        streamState == VicuMarketStreamState.CONNECTED -> resources.getString(R.string.android_markets_stream_live)
        else -> resources.getString(R.string.android_markets_stream_polling)
    }
    val streamBadgeTint = when {
        isDemoMode -> colors.textSecondary
        streamState == VicuMarketStreamState.CONNECTED -> colors.brandText
        else -> colors.textSecondary
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = resources.getString(R.string.markets_title),
            style = typography.pageTitle,
            color = colors.textPrimary,
            modifier = Modifier.weight(1f),
        )
        VicuStatusBadge(
            text = streamBadgeText,
            tint = streamBadgeTint,
            showDot = streamState == VicuMarketStreamState.CONNECTED && !isDemoMode,
        )
        Spacer(modifier = Modifier.width(6.dp))
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onOpenSearch),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = VicuIcons.Action.Search,
                contentDescription = resources.getString(R.string.markets_search_title),
                tint = colors.textPrimary,
                modifier = Modifier.size(18.dp),
            )
        }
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

@Composable
private fun SearchTriggerBar(
    prompt: String,
    onClick: () -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.groupedSurface)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = VicuIcons.Action.Search,
            contentDescription = null,
            tint = colors.textSecondary,
            modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = prompt,
            style = typography.rowTitle,
            color = colors.textSecondary.copy(alpha = 0.72f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun MarketSessionCard(
    snapshot: MarketSessionSnapshot?,
    resources: Resources,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val session = snapshot?.session ?: MarketDisplaySession.CLOSED
    val sessionLabel = when (session) {
        MarketDisplaySession.REGULAR -> resources.getString(R.string.markets_open)
        MarketDisplaySession.PRE_MARKET -> resources.getString(R.string.markets_pre_market)
        MarketDisplaySession.AFTER_HOURS -> resources.getString(R.string.markets_after_hours)
        MarketDisplaySession.OVERNIGHT -> resources.getString(R.string.markets_overnight)
        MarketDisplaySession.CLOSED -> resources.getString(R.string.markets_closed)
    }
    val sessionTint = when (session) {
        MarketDisplaySession.REGULAR -> colors.positive
        MarketDisplaySession.PRE_MARKET, MarketDisplaySession.AFTER_HOURS, MarketDisplaySession.OVERNIGHT -> colors.warning
        MarketDisplaySession.CLOSED -> colors.textSecondary
    }

    VicuCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = VicuIcons.State.Clock,
                contentDescription = null,
                tint = sessionTint,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = resources.getString(R.string.android_markets_session_label),
                style = typography.rowTitle,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            VicuStatusBadge(
                text = sessionLabel,
                tint = sessionTint,
                showDot = true,
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        val stages = listOf(
            MarketDisplaySession.OVERNIGHT to resources.getString(R.string.markets_overnight),
            MarketDisplaySession.PRE_MARKET to resources.getString(R.string.markets_pre_market),
            MarketDisplaySession.REGULAR to resources.getString(R.string.markets_open),
            MarketDisplaySession.AFTER_HOURS to resources.getString(R.string.markets_after_hours),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            stages.forEach { (stage, label) ->
                val active = stage == session
                Column(modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (active) sessionTint else colors.chipMutedFill),
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = label,
                        style = typography.caption,
                        color = if (active) colors.textPrimary else colors.textSecondary.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun MarketIndexProxyPanel(
    quotes: List<MarketIndexQuote>,
    resources: Resources,
    onOpenAssetDetail: (String) -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        VicuSectionHeader(
            title = resources.getString(R.string.markets_index_proxy_source),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            quotes.take(3).forEach { quote ->
                val pct = quote.changePercent
                val changeColor = when {
                    pct == null || pct.compareTo(BigDecimal.ZERO) == 0 -> colors.textSecondary
                    pct > BigDecimal.ZERO -> colors.positive
                    else -> colors.negative
                }
                val shortTitle = when (quote.symbol.uppercase()) {
                    "SPY" -> resources.getString(R.string.android_markets_index_sp500_short)
                    "QQQ" -> resources.getString(R.string.android_markets_index_ndx_short)
                    "DIA" -> resources.getString(R.string.android_markets_index_dow_short)
                    else -> quote.symbol
                }
                VicuCard(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(role = Role.Button) { onOpenAssetDetail(quote.symbol) },
                ) {
                    Text(
                        text = shortTitle,
                        style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.textSecondary,
                        maxLines = 1,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = AppFormatting.money(quote.price),
                        style = typography.rowValue,
                        color = colors.textPrimary,
                        maxLines = 1,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    val pctRatio = pct?.divide(BigDecimalMath.ONE_HUNDRED, 6, RoundingMode.HALF_UP)
                    Text(
                        text = AppFormatting.signedPercent(pctRatio),
                        style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
                        color = changeColor,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun MarketTemperatureCard(
    temperature: CloudMarketTemperature?,
    resources: Resources,
    onClick: () -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography

    VicuCard(
        modifier = Modifier.clickable(role = Role.Button, onClick = onClick),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = VicuIcons.State.Thermometer,
                contentDescription = null,
                tint = colors.brandText,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = resources.getString(R.string.markets_temperature_title),
                style = typography.sectionHeader,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            if (temperature != null) {
                VicuStatusBadge(
                    text = temperatureLevelLabel(temperature.level, resources),
                    tint = temperatureTint(temperature.level, colors),
                    showDot = true,
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = VicuIcons.Action.ChevronRight,
                contentDescription = null,
                tint = colors.textSecondary,
                modifier = Modifier.size(16.dp),
            )
        }

        if (temperature == null) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = resources.getString(R.string.markets_temperature_unavailable),
                style = typography.rowMeta,
                color = colors.textSecondary,
            )
        } else {
            val scoreInt = temperature.score.setScale(0, RoundingMode.HALF_UP).toInt().coerceIn(0, 100)
            val a11yLabel = resources.getString(R.string.markets_temperature_score_a11y_format, scoreInt)
            val fraction = temperature.score
                .divide(BigDecimalMath.ONE_HUNDRED, 4, RoundingMode.HALF_UP)
                .coerceIn(BigDecimal.ZERO, BigDecimal.ONE)
                .toFloat()

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier.semantics { contentDescription = a11yLabel },
            ) {
                Text(
                    text = temperature.score.setScale(1, RoundingMode.HALF_UP).toPlainString(),
                    style = typography.heroValue,
                    color = colors.textPrimary,
                )
                Spacer(modifier = Modifier.width(8.dp))
                temperature.previousScore?.let { prev ->
                    val prevInt = prev.setScale(0, RoundingMode.HALF_UP).toInt()
                    Text(
                        text = resources.getString(R.string.markets_temperature_previous_format, prevInt),
                        style = typography.caption,
                        color = colors.textSecondary,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp),
            ) {
                drawRoundRect(
                    color = colors.chipMutedFill,
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                )
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        listOf(colors.textSecondary, colors.warning, colors.positive),
                    ),
                    size = Size(size.width * fraction, size.height),
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                )
                drawCircle(
                    color = colors.textPrimary,
                    radius = 5.dp.toPx(),
                    center = Offset((size.width * fraction).coerceIn(5.dp.toPx(), size.width - 5.dp.toPx()), size.height / 2f),
                )
            }
            if (temperature.summary.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = temperature.summary,
                    style = typography.rowMeta,
                    color = colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun MarketPulseCompactCard(
    pulse: CloudMarketPulse?,
    resources: Resources,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography

    VicuCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = VicuIcons.State.Sparkles,
                contentDescription = null,
                tint = colors.brandText,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = resources.getString(R.string.markets_pulse_title),
                style = typography.sectionHeader,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            VicuStatusBadge(text = "Phase 3A", tint = colors.textSecondary)
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = pulse?.headline?.ifBlank { null } ?: resources.getString(R.string.markets_pulse_unavailable),
            style = typography.rowTitle,
            color = colors.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = pulse?.summary?.ifBlank { null } ?: resources.getString(R.string.android_markets_pulse_phase3a_hint),
            style = typography.rowMeta,
            color = colors.textSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ThemeGridTile(
    theme: InvestmentTheme,
    quote: ThemeQuoteSummary?,
    heldCount: Int,
    resources: Resources,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val pct = quote?.changePercent
    val changeColor = when {
        pct == null || pct.compareTo(BigDecimal.ZERO) == 0 -> colors.textSecondary
        pct > BigDecimal.ZERO -> colors.positive
        else -> colors.negative
    }

    VicuCard(
        modifier = modifier.clickable(role = Role.Button, onClick = onClick),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            theme.heat?.let { heat ->
                VicuStatusBadge(
                    text = resources.getString(R.string.markets_themes_heat_rank_format, heat.rank),
                    tint = colors.brandText,
                )
            } ?: Text(
                text = resources.getString(R.string.markets_themes_member_count_format, theme.memberCount),
                style = typography.caption,
                color = colors.textSecondary,
            )
            Spacer(modifier = Modifier.weight(1f))
            if (heldCount > 0) {
                VicuStatusBadge(
                    text = resources.getString(R.string.markets_themes_held_badge_format, heldCount),
                    tint = colors.textSecondary,
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = theme.title,
            style = typography.rowTitle,
            color = colors.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(6.dp))
        val ratio = pct?.divide(BigDecimalMath.ONE_HUNDRED, 6, RoundingMode.HALF_UP)
        Text(
            text = AppFormatting.signedPercent(ratio),
            style = typography.rowValue,
            color = changeColor,
        )
        Spacer(modifier = Modifier.height(4.dp))
        val breadthText = if (quote != null) {
            resources.getString(R.string.markets_themes_breadth_format, quote.advancers, quote.decliners)
        } else {
            resources.getString(R.string.markets_themes_member_count_format, theme.memberCount)
        }
        Text(
            text = breadthText,
            style = typography.caption,
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun MarketsWatchlistSection(
    watchlistsState: WatchlistsUiState,
    resources: Resources,
    onSelectWatchlist: (String) -> Unit,
    onOpenWatchlists: () -> Unit,
    onOpenAssetDetail: (String) -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val selected = watchlistsState.selectedWatchlist
    val orderedSymbols = remember(
        selected,
        watchlistsState.sortOrder,
        watchlistsState.quotesBySymbol,
    ) {
        watchlistsState.orderedSymbolsForSelected()
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (watchlistsState.watchlists.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                watchlistsState.watchlists.forEach { list ->
                    VicuCapsuleChip(
                        label = "${list.name} (${list.symbols.size})",
                        selected = list.id == selected?.id,
                        onClick = { onSelectWatchlist(list.id) },
                    )
                }
            }
        }

        if (selected == null || orderedSymbols.isEmpty()) {
            VicuCard {
                VicuEmptyStateView(
                    title = resources.getString(R.string.watchlists_empty_title),
                    message = resources.getString(R.string.watchlists_empty_description),
                    icon = VicuIcons.Action.Star,
                    actionLabel = resources.getString(R.string.watchlists_title),
                    onAction = onOpenWatchlists,
                )
            }
        } else {
            VicuCard {
                orderedSymbols.forEachIndexed { idx, sym ->
                    val quote = watchlistsState.quotesBySymbol[sym]
                    val pct = quote?.changePercent
                    val color = when {
                        pct == null || pct.compareTo(BigDecimal.ZERO) == 0 -> colors.textSecondary
                        pct > BigDecimal.ZERO -> colors.positive
                        else -> colors.negative
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Button) { onOpenAssetDetail(sym) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = sym,
                            style = typography.rowTitle,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = AppFormatting.money(quote?.effectivePrice ?: quote?.lastDone),
                                style = typography.rowValue,
                                color = colors.textPrimary,
                            )
                            val ratio = pct?.divide(BigDecimalMath.ONE_HUNDRED, 6, RoundingMode.HALF_UP)
                            Text(
                                text = AppFormatting.signedPercent(ratio),
                                style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
                                color = color,
                            )
                        }
                    }
                    if (idx < orderedSymbols.lastIndex) {
                        Spacer(modifier = Modifier.height(10.dp))
                        VicuCardDivider()
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                }
            }
            VicuSecondaryButton(
                text = resources.getString(R.string.watchlists_title),
                leadingIcon = VicuIcons.Action.Edit,
                onClick = onOpenWatchlists,
            )
        }
    }
}

internal fun themeSortLabel(order: InvestmentThemeSort, resources: Resources): String = when (order) {
    InvestmentThemeSort.HOT -> resources.getString(R.string.markets_themes_sort_hot)
    InvestmentThemeSort.GAINERS -> resources.getString(R.string.markets_themes_sort_gainers)
    InvestmentThemeSort.LOSERS -> resources.getString(R.string.markets_themes_sort_losers)
    InvestmentThemeSort.BREADTH -> resources.getString(R.string.markets_themes_sort_breadth)
    InvestmentThemeSort.FEATURED -> resources.getString(R.string.markets_themes_sort_featured)
}

internal fun temperatureLevelLabel(level: MarketTemperatureLevel, resources: Resources): String = when (level) {
    MarketTemperatureLevel.FREEZING -> resources.getString(R.string.markets_temperature_level_freezing)
    MarketTemperatureLevel.COLD -> resources.getString(R.string.markets_temperature_level_cold)
    MarketTemperatureLevel.MILD -> resources.getString(R.string.markets_temperature_level_mild)
    MarketTemperatureLevel.WARM -> resources.getString(R.string.markets_temperature_level_warm)
    MarketTemperatureLevel.HOT -> resources.getString(R.string.markets_temperature_level_hot)
}

internal fun temperatureTint(
    level: MarketTemperatureLevel,
    colors: com.zhmushan.vicu.core.designsystem.VicuColors,
): Color = when (level) {
    MarketTemperatureLevel.FREEZING, MarketTemperatureLevel.COLD -> colors.textSecondary
    MarketTemperatureLevel.MILD -> colors.brandText
    MarketTemperatureLevel.WARM -> colors.warning
    MarketTemperatureLevel.HOT -> colors.positive
}
