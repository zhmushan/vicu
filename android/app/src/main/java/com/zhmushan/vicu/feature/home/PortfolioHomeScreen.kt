package com.zhmushan.vicu.feature.home

import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zhmushan.vicu.R
import com.zhmushan.vicu.VicuAppUiState
import com.zhmushan.vicu.WatchlistsUiState
import com.zhmushan.vicu.core.designsystem.VicuBannerTone
import com.zhmushan.vicu.core.designsystem.VicuBrandMark
import com.zhmushan.vicu.core.designsystem.VicuCapsuleChip
import com.zhmushan.vicu.core.designsystem.VicuCard
import com.zhmushan.vicu.core.designsystem.VicuCardDivider
import com.zhmushan.vicu.core.designsystem.VicuEmptyStateView
import com.zhmushan.vicu.core.designsystem.VicuErrorStateView
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuInlineBanner
import com.zhmushan.vicu.core.designsystem.VicuPortfolioSkeletonCard
import com.zhmushan.vicu.core.designsystem.VicuPositionListSkeleton
import com.zhmushan.vicu.core.designsystem.VicuPrimaryButton
import com.zhmushan.vicu.core.designsystem.VicuSecondaryButton
import com.zhmushan.vicu.core.designsystem.VicuSectionHeader
import com.zhmushan.vicu.core.designsystem.VicuStatusBadge
import com.zhmushan.vicu.core.designsystem.VicuStatusBarScrim
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.designsystem.vicuFloatingBarContentPadding
import com.zhmushan.vicu.core.model.AlpacaAccount
import com.zhmushan.vicu.core.model.AlpacaOrder
import com.zhmushan.vicu.core.model.AlpacaPosition
import com.zhmushan.vicu.core.model.AppFormatting
import com.zhmushan.vicu.core.model.HomePositionSortOrder
import com.zhmushan.vicu.core.model.NumberText
import com.zhmushan.vicu.core.model.PortfolioAllocationBreakdown
import com.zhmushan.vicu.core.model.PortfolioAllocationCalculator
import com.zhmushan.vicu.core.model.PortfolioAllocationCategory
import com.zhmushan.vicu.core.model.PositionAssetCategory
import com.zhmushan.vicu.core.model.TradeEnvironment
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PortfolioHomeScreen(
    uiState: VicuAppUiState,
    watchlistsState: WatchlistsUiState,
    resources: Resources,
    onRefresh: () -> Unit,
    onOpenLogin: () -> Unit,
    onEnterDemo: () -> Unit,
    onOpenAccountDetail: () -> Unit,
    onOpenWatchlists: () -> Unit,
    onOpenOrders: () -> Unit,
    onOpenOrder: (String) -> Unit = {},
    onOpenAssetDetail: (String) -> Unit,
    onSelectCategoryFilter: (PositionAssetCategory?) -> Unit,
    onSelectSortOrder: (HomePositionSortOrder) -> Unit,
    onOpenCopilot: () -> Unit = {},
    onOpenPositionsShare: () -> Unit = {},
    hideAmounts: Boolean = false,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val spacing = VicuTheme.spacing

    val portfolio = uiState.portfolio
    val allocation = remember(portfolio.account, portfolio.positions) {
        PortfolioAllocationCalculator.compute(portfolio.account, portfolio.positions)
    }
    val filteredPositions = remember(
        portfolio.positions,
        portfolio.positionCategoryFilter,
        portfolio.positionSortOrder,
    ) {
        PortfolioAllocationCalculator.filterAndSortPositions(
            positions = portfolio.positions,
            categoryFilter = portfolio.positionCategoryFilter,
            sortOrder = portfolio.positionSortOrder,
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.pageBackground),
    ) {
        PullToRefreshBox(
            isRefreshing = portfolio.isRefreshing,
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
                    HomeHeaderBar(
                        title = resources.getString(R.string.home_ai_cockpit_title),
                        environment = uiState.environment,
                        isDemoMode = uiState.isDemoMode,
                        isConnected = uiState.activeAccountContext != null,
                        showCopilotButton = uiState.isConnectedOrDemo,
                        showShareButton = uiState.isConnectedOrDemo && portfolio.positions.isNotEmpty(),
                        resources = resources,
                        onOpenCopilot = onOpenCopilot,
                        onOpenShare = onOpenPositionsShare,
                        onRefresh = onRefresh,
                    )
                }

                if (!uiState.isConnectedOrDemo) {
                    item {
                        VicuCard {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                VicuBrandMark(modifier = Modifier.size(56.dp))
                                Spacer(modifier = Modifier.height(14.dp))
                                Text(
                                    text = resources.getString(R.string.android_home_disconnected_title),
                                    style = typography.sectionHeader.copy(fontWeight = FontWeight.Bold),
                                    color = colors.textPrimary,
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = resources.getString(R.string.android_home_disconnected_message),
                                    style = typography.rowMeta,
                                    color = colors.textSecondary,
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                VicuPrimaryButton(
                                    text = resources.getString(R.string.android_home_connect_cta),
                                    leadingIcon = VicuIcons.Action.LogIn,
                                    onClick = onOpenLogin,
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                VicuSecondaryButton(
                                    text = resources.getString(R.string.android_demo_preview_action),
                                    leadingIcon = VicuIcons.State.TrendingUp,
                                    onClick = onEnterDemo,
                                )
                            }
                        }
                    }
                } else {
                    if (uiState.isDemoMode) {
                        item {
                            VicuInlineBanner(
                                message = resources.getString(R.string.android_demo_banner),
                                tone = VicuBannerTone.Neutral,
                                icon = VicuIcons.State.Sparkles,
                                actionLabel = resources.getString(R.string.android_demo_connect_button),
                                onAction = onOpenLogin,
                            )
                        }
                    } else if (portfolio.isFromCache && portfolio.cachedAtEpochMs != null) {
                        item {
                            val timeLabel = remember(portfolio.cachedAtEpochMs) {
                                SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(portfolio.cachedAtEpochMs))
                            }
                            VicuInlineBanner(
                                message = resources.getString(R.string.android_cache_offline_banner, timeLabel),
                                tone = if (portfolio.errorMessage != null) VicuBannerTone.Warning else VicuBannerTone.Neutral,
                                icon = VicuIcons.Account.Database,
                                actionLabel = if (portfolio.errorMessage != null) resources.getString(R.string.common_retry) else null,
                                onAction = if (portfolio.errorMessage != null) onRefresh else null,
                            )
                        }
                    }

                    when {
                        portfolio.isLoadingInitial && portfolio.account == null -> {
                            item { VicuPortfolioSkeletonCard() }
                            item { VicuPositionListSkeleton(rowCount = 4) }
                        }
                        portfolio.errorMessage != null && portfolio.account == null -> {
                            item {
                                VicuErrorStateView(
                                    title = resources.getString(R.string.android_home_error_title),
                                    message = portfolio.errorMessage,
                                    retryLabel = resources.getString(R.string.common_retry),
                                    onRetry = onRefresh,
                                )
                            }
                        }
                        portfolio.account != null -> {
                            item {
                                HomeOverviewMetricsCard(
                                    account = portfolio.account,
                                    positions = portfolio.positions,
                                    hideAmounts = hideAmounts,
                                    resources = resources,
                                    onOpenDetail = onOpenAccountDetail,
                                )
                            }

                            if (allocation.segments.isNotEmpty()) {
                                item {
                                    HomeAllocationCard(
                                        allocation = allocation,
                                        currency = portfolio.account.currency ?: "USD",
                                        hideAmounts = hideAmounts,
                                        resources = resources,
                                    )
                                }
                            }

                            item {
                                HomeWatchlistsQuickCard(
                                    watchlistsState = watchlistsState,
                                    resources = resources,
                                    onOpenWatchlists = onOpenWatchlists,
                                )
                            }

                            item {
                                PositionsFilterAndSortSectionHeader(
                                    positions = portfolio.positions,
                                    selectedCategory = portfolio.positionCategoryFilter,
                                    selectedSort = portfolio.positionSortOrder,
                                    resources = resources,
                                    onSelectCategory = onSelectCategoryFilter,
                                    onSelectSort = onSelectSortOrder,
                                )
                            }

                            if (filteredPositions.isEmpty()) {
                                item {
                                    VicuCard {
                                        VicuEmptyStateView(
                                            title = resources.getString(R.string.common_no_data),
                                            message = resources.getString(R.string.markets_pull_to_refresh),
                                            icon = VicuIcons.Account.Briefcase,
                                        )
                                    }
                                }
                            } else {
                                item {
                                    VicuCard {
                                        filteredPositions.forEachIndexed { index, position ->
                                            PositionRow(
                                                position = position,
                                                hideAmounts = hideAmounts,
                                                resources = resources,
                                                onClick = { onOpenAssetDetail(position.symbol) },
                                            )
                                            if (index < filteredPositions.lastIndex) {
                                                Spacer(modifier = Modifier.height(10.dp))
                                                VicuCardDivider()
                                                Spacer(modifier = Modifier.height(10.dp))
                                            }
                                        }
                                    }
                                }
                            }

                            item {
                                RecentOrdersSummaryCard(
                                    orders = portfolio.recentOrders,
                                    resources = resources,
                                    onOpenOrders = onOpenOrders,
                                    onOpenOrder = onOpenOrder,
                                )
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
private fun HomeHeaderBar(
    title: String,
    environment: TradeEnvironment,
    isDemoMode: Boolean,
    isConnected: Boolean,
    showCopilotButton: Boolean,
    showShareButton: Boolean,
    resources: Resources,
    onOpenCopilot: () -> Unit,
    onOpenShare: () -> Unit,
    onRefresh: () -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = typography.pageTitle,
            color = colors.textPrimary,
            modifier = Modifier.weight(1f),
        )
        if (isDemoMode) {
            VicuStatusBadge(
                text = resources.getString(R.string.android_demo_badge),
                tint = colors.textSecondary,
                showDot = true,
            )
            Spacer(modifier = Modifier.width(8.dp))
        } else if (isConnected) {
            VicuStatusBadge(
                text = if (environment == TradeEnvironment.PAPER) {
                    resources.getString(R.string.environment_paper)
                } else {
                    resources.getString(R.string.environment_live)
                },
                tint = if (environment == TradeEnvironment.LIVE) colors.warning else colors.brandText,
                showDot = true,
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        if (showShareButton) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onOpenShare),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = VicuIcons.Action.Share,
                    contentDescription = resources.getString(R.string.positions_share),
                    tint = colors.textSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        if (showCopilotButton) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onOpenCopilot),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = VicuIcons.State.Sparkles,
                    contentDescription = resources.getString(R.string.assistant_title),
                    tint = colors.brandText,
                    modifier = Modifier.size(19.dp),
                )
            }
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
private fun HomeOverviewMetricsCard(
    account: AlpacaAccount,
    positions: List<AlpacaPosition>,
    hideAmounts: Boolean,
    resources: Resources,
    onOpenDetail: () -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val currency = account.currency ?: "USD"
    val dayChange = account.dayChangeDecimal
    val dayPct = account.dayChangePercentDecimal
    val unrealizedTotal = positions.fold(BigDecimal.ZERO) { acc, p ->
        acc.add(p.unrealizedPlDecimal ?: BigDecimal.ZERO)
    }

    val changeColor = when {
        dayChange == null || dayChange.compareTo(BigDecimal.ZERO) == 0 -> colors.textSecondary
        dayChange > BigDecimal.ZERO -> colors.positive
        else -> colors.negative
    }
    val unrealizedColor = when {
        unrealizedTotal.compareTo(BigDecimal.ZERO) == 0 -> colors.textSecondary
        unrealizedTotal > BigDecimal.ZERO -> colors.positive
        else -> colors.negative
    }

    VicuCard(
        modifier = Modifier.clickable(role = Role.Button, onClick = onOpenDetail),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = resources.getString(R.string.home_ai_overview_section_title),
                style = typography.rowMeta,
                color = colors.textSecondary,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = resources.getString(R.string.account_section_title),
                style = typography.caption,
                color = colors.textSecondary,
            )
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = VicuIcons.Action.ChevronRight,
                contentDescription = null,
                tint = colors.textSecondary,
                modifier = Modifier.size(14.dp),
            )
        }
        val maskedAmount = "••••"
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (hideAmounts) maskedAmount else AppFormatting.money(account.equityDecimal, currencyCode = currency),
            style = typography.heroValue,
            color = colors.textPrimary,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            val changeText = buildString {
                append(if (hideAmounts) maskedAmount else AppFormatting.signedMoney(dayChange, currencyCode = currency))
                if (dayPct != null) {
                    append(" (")
                    append(AppFormatting.signedPercent(dayPct))
                    append(")")
                }
            }
            Text(
                text = changeText,
                style = typography.heroDelta,
                color = changeColor,
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = resources.getString(R.string.android_home_day_change_label),
                style = typography.caption,
                color = colors.textSecondary,
            )
        }
        Spacer(modifier = Modifier.height(14.dp))
        VicuCardDivider()
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MetricMiniCell(
                label = resources.getString(R.string.account_buying_power),
                value = if (hideAmounts) maskedAmount else AppFormatting.compactMoney(account.buyingPowerDecimal, currency),
                modifier = Modifier.weight(1f),
            )
            MetricMiniCell(
                label = resources.getString(R.string.account_cash),
                value = if (hideAmounts) maskedAmount else AppFormatting.compactMoney(account.cashDecimal, currency),
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MetricMiniCell(
                label = resources.getString(R.string.home_ai_overview_market_value),
                value = if (hideAmounts) maskedAmount else AppFormatting.compactMoney(account.longMarketValueDecimal, currency),
                modifier = Modifier.weight(1f),
            )
            MetricMiniCell(
                label = resources.getString(R.string.home_ai_metric_unrealized_pl),
                value = if (hideAmounts) maskedAmount else AppFormatting.signedMoney(unrealizedTotal, currency),
                valueColor = unrealizedColor,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun HomeAllocationCard(
    allocation: PortfolioAllocationBreakdown,
    currency: String,
    hideAmounts: Boolean,
    resources: Resources,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography

    fun segmentColor(category: PortfolioAllocationCategory): Color = when (category) {
        PortfolioAllocationCategory.STOCKS -> colors.textPrimary
        PortfolioAllocationCategory.ETFS -> colors.brandText
        PortfolioAllocationCategory.OPTIONS -> colors.warning
        PortfolioAllocationCategory.CRYPTO -> colors.textSecondary
        PortfolioAllocationCategory.CASH -> colors.textSecondary.copy(alpha = 0.55f)
    }

    fun segmentLabel(category: PortfolioAllocationCategory): String = when (category) {
        PortfolioAllocationCategory.STOCKS -> resources.getString(R.string.position_category_stock_title)
        PortfolioAllocationCategory.ETFS -> resources.getString(R.string.position_category_etf_title)
        PortfolioAllocationCategory.OPTIONS -> resources.getString(R.string.position_category_option_title)
        PortfolioAllocationCategory.CRYPTO -> resources.getString(R.string.position_category_crypto_title)
        PortfolioAllocationCategory.CASH -> resources.getString(R.string.account_cash)
    }

    VicuCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = resources.getString(R.string.android_home_allocation_title),
                style = typography.sectionHeader,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            if (allocation.isMarginActive) {
                VicuStatusBadge(
                    text = resources.getString(R.string.account_detail_margin),
                    tint = colors.warning,
                    showDot = true,
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(colors.chipMutedFill),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            allocation.segments.forEach { segment ->
                val weightFactor = segment.weight
                    .multiply(BigDecimal(1000))
                    .toInt()
                    .coerceAtLeast(25)
                    .toFloat()
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .weight(weightFactor)
                        .background(segmentColor(segment.category)),
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        allocation.segments.forEachIndexed { idx, segment ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(segmentColor(segment.category)),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = segmentLabel(segment.category),
                    style = typography.rowMeta,
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = if (hideAmounts) "••••" else AppFormatting.money(segment.grossValue, currency),
                    style = typography.withTabularNumbers(typography.rowMeta),
                    color = colors.textSecondary,
                )
                Spacer(modifier = Modifier.width(8.dp))
                val ratio = segment.weight
                Text(
                    text = AppFormatting.percent(ratio, fractionLength = 1),
                    style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary,
                )
            }
            if (idx < allocation.segments.lastIndex) {
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun HomeWatchlistsQuickCard(
    watchlistsState: WatchlistsUiState,
    resources: Resources,
    onOpenWatchlists: () -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val selected = watchlistsState.selectedWatchlist
    val symbolPreview = selected?.symbols?.take(4)?.joinToString(" · ")
        ?: resources.getString(R.string.android_home_watchlists_subtitle)

    VicuCard(
        modifier = Modifier.clickable(role = Role.Button, onClick = onOpenWatchlists),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = VicuIcons.Action.Star,
                contentDescription = null,
                tint = colors.brandText,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = resources.getString(R.string.watchlists_title),
                    style = typography.rowTitle,
                    color = colors.textPrimary,
                )
                Text(
                    text = if (selected != null) "${selected.name}: $symbolPreview" else symbolPreview,
                    style = typography.rowMeta,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (selected != null) {
                VicuStatusBadge(
                    text = resources.getString(R.string.watchlists_asset_count_format, selected.symbols.size),
                    tint = colors.textSecondary,
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Icon(
                imageVector = VicuIcons.Action.ChevronRight,
                contentDescription = null,
                tint = colors.textSecondary,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun PositionsFilterAndSortSectionHeader(
    positions: List<AlpacaPosition>,
    selectedCategory: PositionAssetCategory?,
    selectedSort: HomePositionSortOrder,
    resources: Resources,
    onSelectCategory: (PositionAssetCategory?) -> Unit,
    onSelectSort: (HomePositionSortOrder) -> Unit,
) {
    val availableCategories = remember(positions) {
        PositionAssetCategory.entries.filter { cat -> positions.any { it.assetCategory == cat } }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        VicuSectionHeader(
            title = resources.getString(R.string.positions_section_title),
        )
        if (availableCategories.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                VicuCapsuleChip(
                    label = "${resources.getString(R.string.android_home_positions_all)} (${positions.size})",
                    selected = selectedCategory == null,
                    onClick = { onSelectCategory(null) },
                )
                availableCategories.forEach { category ->
                    val count = positions.count { it.assetCategory == category }
                    val label = when (category) {
                        PositionAssetCategory.STOCK -> resources.getString(R.string.position_category_stock_chip)
                        PositionAssetCategory.ETF -> resources.getString(R.string.position_category_etf_chip)
                        PositionAssetCategory.OPTION -> resources.getString(R.string.position_category_option_chip)
                        PositionAssetCategory.CRYPTO -> resources.getString(R.string.position_category_crypto_chip)
                    }
                    VicuCapsuleChip(
                        label = "$label ($count)",
                        selected = selectedCategory == category,
                        onClick = { onSelectCategory(category) },
                    )
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            HomePositionSortOrder.entries.forEach { sortOrder ->
                val sortLabel = when (sortOrder) {
                    HomePositionSortOrder.DEFAULT -> resources.getString(R.string.android_home_sort_default)
                    HomePositionSortOrder.MARKET_VALUE_DESC -> resources.getString(R.string.android_home_sort_value)
                    HomePositionSortOrder.UNREALIZED_PL_DESC -> resources.getString(R.string.android_home_sort_pl)
                    HomePositionSortOrder.UNREALIZED_PL_PCT_DESC -> resources.getString(R.string.android_home_sort_pl_pct)
                    HomePositionSortOrder.SYMBOL_ASC -> resources.getString(R.string.android_home_sort_symbol)
                }
                VicuCapsuleChip(
                    label = sortLabel,
                    selected = selectedSort == sortOrder,
                    leadingIcon = if (sortOrder == selectedSort) VicuIcons.Action.Sort else null,
                    onClick = { onSelectSort(sortOrder) },
                )
            }
        }
    }
}

@Composable
private fun RecentOrdersSummaryCard(
    orders: List<AlpacaOrder>,
    resources: Resources,
    onOpenOrders: () -> Unit,
    onOpenOrder: (String) -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        VicuSectionHeader(
            title = resources.getString(R.string.orders_recent_title),
            trailing = {
                Text(
                    text = resources.getString(R.string.search_show_more_trending),
                    style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.brandText,
                    modifier = Modifier.clickable(role = Role.Button, onClick = onOpenOrders),
                )
            },
        )
        VicuCard(
            modifier = Modifier.clickable(role = Role.Button, onClick = onOpenOrders),
        ) {
            if (orders.isEmpty()) {
                VicuEmptyStateView(
                    title = resources.getString(R.string.orders_recent_empty_title),
                    message = resources.getString(R.string.orders_recent_empty_description),
                    icon = VicuIcons.Tab.Orders,
                )
            } else {
                val topOrders = orders.take(3)
                topOrders.forEachIndexed { idx, order ->
                    val sideBuy = order.side.equals("buy", ignoreCase = true)
                    val sideLabel = if (sideBuy) {
                        resources.getString(R.string.orders_detail_side_buy)
                    } else {
                        resources.getString(R.string.orders_detail_side_sell)
                    }
                    val statusLabel = localizeOrderStatus(order.status, resources)
                    val statusTint = when (order.status?.trim()?.lowercase()) {
                        "filled" -> colors.positive
                        "canceled", "expired", "rejected", "failed" -> colors.negative
                        else -> colors.warning
                    }
                    val qtyText = order.quantity?.let { NumberText.trimTrailingZeros(it) } ?: "—"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Button) { onOpenOrder(order.id) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = order.symbol,
                                    style = typography.rowTitle,
                                    color = colors.textPrimary,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                VicuStatusBadge(
                                    text = sideLabel,
                                    tint = if (sideBuy) colors.positive else colors.negative,
                                )
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "${localizeOrderType(order.type ?: order.orderType, resources)} · $qtyText sh",
                                style = typography.rowMeta,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        VicuStatusBadge(
                            text = statusLabel,
                            tint = statusTint,
                            showDot = true,
                        )
                    }
                    if (idx < topOrders.lastIndex) {
                        Spacer(modifier = Modifier.height(10.dp))
                        VicuCardDivider()
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                }
            }
        }
    }
}

private fun localizeOrderStatus(rawStatus: String?, resources: Resources): String =
    when (rawStatus?.trim()?.lowercase()) {
        "accepted", "new", "pending_new", "accepted_for_bidding" -> resources.getString(R.string.orders_detail_status_accepted)
        "canceled" -> resources.getString(R.string.orders_detail_status_canceled)
        "expired" -> resources.getString(R.string.orders_detail_status_expired)
        "failed", "rejected" -> resources.getString(R.string.orders_detail_status_failed)
        "filled" -> resources.getString(R.string.orders_detail_status_filled)
        "held" -> resources.getString(R.string.orders_detail_status_held)
        "partially_filled" -> resources.getString(R.string.orders_detail_status_partially_filled)
        "pending_cancel" -> resources.getString(R.string.orders_detail_status_pending_cancel)
        "pending_replace" -> resources.getString(R.string.orders_detail_status_pending_replace)
        "replaced" -> resources.getString(R.string.orders_detail_status_replaced)
        "stopped" -> resources.getString(R.string.orders_detail_status_stopped)
        "suspended" -> resources.getString(R.string.orders_detail_status_suspended)
        else -> rawStatus.orEmpty().ifBlank { "—" }
    }

private fun localizeOrderType(rawType: String?, resources: Resources): String =
    when (rawType?.trim()?.lowercase()) {
        "market" -> resources.getString(R.string.orders_detail_order_type_market)
        "limit" -> resources.getString(R.string.orders_detail_order_type_limit)
        "stop" -> resources.getString(R.string.orders_detail_order_type_stop)
        "stop_limit" -> resources.getString(R.string.orders_detail_order_type_stop_limit)
        "trailing_stop" -> resources.getString(R.string.orders_detail_order_type_trailing_stop)
        else -> rawType.orEmpty().ifBlank { "Order" }
    }

@Composable
private fun MetricMiniCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = VicuTheme.colors.textPrimary,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    Column(modifier = modifier) {
        Text(
            text = label,
            style = typography.caption,
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            style = typography.withTabularNumbers(typography.rowMeta).copy(fontWeight = FontWeight.SemiBold),
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PositionRow(
    position: AlpacaPosition,
    hideAmounts: Boolean,
    resources: Resources,
    onClick: () -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val qtyText = NumberText.trimTrailingZeros(position.quantity ?: "0")
    val pl = position.unrealizedPlDecimal
    val plPct = position.unrealizedPlpcDecimal
    val plColor = when {
        pl == null || pl.compareTo(BigDecimal.ZERO) == 0 -> colors.textSecondary
        pl > BigDecimal.ZERO -> colors.positive
        else -> colors.negative
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(colors.chipMutedFill),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = position.symbol.take(4),
                style = typography.caption.copy(fontWeight = FontWeight.Bold),
                color = colors.textPrimary,
                maxLines = 1,
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = position.symbol,
                style = typography.rowTitle,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "${resources.getString(R.string.android_home_shares_format, qtyText)} · ${AppFormatting.money(position.currentPriceDecimal)}",
                style = typography.rowMeta,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Column(horizontalAlignment = Alignment.End) {
            val maskedAmount = "••••"
            Text(
                text = if (hideAmounts) maskedAmount else AppFormatting.money(position.marketValueDecimal),
                style = typography.rowValue,
                color = colors.textPrimary,
            )
            Spacer(modifier = Modifier.height(2.dp))
            val plSummary = buildString {
                append(if (hideAmounts) maskedAmount else AppFormatting.signedMoney(pl))
                if (plPct != null) {
                    append(" (")
                    append(AppFormatting.signedPercent(plPct))
                    append(")")
                }
            }
            Text(
                text = plSummary,
                style = typography.rowMeta.copy(fontWeight = FontWeight.Medium),
                color = plColor,
            )
        }
    }
}
