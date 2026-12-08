package com.zhmushan.vicu.feature.asset

import android.content.res.Resources
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zhmushan.vicu.R
import com.zhmushan.vicu.core.charts.FinancialChartSelection
import com.zhmushan.vicu.core.designsystem.VicuCard
import com.zhmushan.vicu.core.designsystem.VicuErrorStateView
import com.zhmushan.vicu.core.designsystem.VicuGlassPillBar
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuPositionListSkeleton
import com.zhmushan.vicu.core.designsystem.VicuSkeletonBlock
import com.zhmushan.vicu.core.designsystem.VicuStatusBarScrim
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.designsystem.rememberVicuGlassSupported
import com.zhmushan.vicu.core.model.AlpacaDateParser
import com.zhmushan.vicu.core.model.AlpacaNewsArticle
import com.zhmushan.vicu.core.model.AppFormatting
import com.zhmushan.vicu.core.model.OptionContractDescriptor
import com.zhmushan.vicu.core.model.StockInsightFetch
import com.zhmushan.vicu.core.model.SymbolFifoSummary
import com.zhmushan.vicu.feature.asset.store.AssetDetailStore
import com.zhmushan.vicu.feature.intelligence.AssetInsightPanel
import com.zhmushan.vicu.feature.share.AssetPositionSharePayload
import com.zhmushan.vicu.feature.share.AssetSharePayload
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import java.math.BigDecimal

@Composable
fun AssetDetailScreen(
    store: AssetDetailStore,
    isFavorite: Boolean,
    isChineseLocale: Boolean,
    resources: Resources,
    onToggleFavorite: () -> Unit,
    onBack: () -> Unit,
    onOpenTrade: (symbol: String, side: String, lastPrice: BigDecimal?) -> Unit,
    stockInsightFetch: StockInsightFetch = StockInsightFetch.Unavailable,
    fifoSummary: SymbolFifoSummary? = null,
    hideAmounts: Boolean = false,
    onOpenOptionsChain: (symbol: String, displayName: String, underlyingSpot: BigDecimal?) -> Unit = { _, _, _ -> },
    onOpenStockInsight: (symbol: String) -> Unit = {},
    onOpenAssetShare: (AssetSharePayload) -> Unit = {},
    onOpenPositionShare: (AssetPositionSharePayload) -> Unit = {},
) {
    val state by store.state.collectAsStateWithLifecycle()
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val spacing = VicuTheme.spacing
    val haptic = LocalHapticFeedback.current

    val listState = rememberLazyListState()
    val hazeState = rememberHazeState()
    val glassSupported = rememberVicuGlassSupported()

    var activeSelection by remember(state.symbol, state.selectedRange, state.chartKind) {
        mutableStateOf<FinancialChartSelection?>(null)
    }
    var showNewsSheet by remember { mutableStateOf(false) }
    var selectedArticle by remember { mutableStateOf<AlpacaNewsArticle?>(null) }
    var showQuoteHistorySheet by remember { mutableStateOf(false) }

    val hero = remember(state, activeSelection) {
        state.heroMetrics(activeSelection)
    }

    val showCompactNavPrice by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 140 }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.pageBackground),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Fixed native-style top bar with Back + compact Ticker on scroll + Star favorite toggle
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.pageBackground)
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button, onClick = onBack),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = VicuIcons.Action.ChevronLeft,
                            contentDescription = resources.getString(R.string.common_back),
                            tint = colors.textPrimary,
                            modifier = Modifier.size(22.dp),
                        )
                    }

                    AnimatedVisibility(
                        visible = showCompactNavPrice,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier.weight(1f),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = state.symbol,
                                style = typography.rowValue.copy(fontWeight = FontWeight.Bold),
                                color = colors.textPrimary,
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = AppFormatting.money(hero.price),
                                style = typography.withTabularNumbers(typography.rowValue),
                                color = if (hero.isPositive) colors.positive else colors.negative,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (!showCompactNavPrice) {
                        Spacer(modifier = Modifier.weight(1f))
                    }

                    val isEquityForOptions = !OptionContractDescriptor.isOccSymbol(state.symbol) &&
                        state.asset?.assetClass?.contains("option", ignoreCase = true) != true
                    if (isEquityForOptions) {
                        val spotForOptions = hero.price ?: state.snapshot?.effectivePrice
                        val displayNameForOptions = state.companyBrief?.resolvedDisplayName(isChineseLocale)
                            ?: state.asset?.name
                            ?: state.symbol
                        Text(
                            text = resources.getString(R.string.asset_detail_capabilities_options),
                            style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.brandText,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(colors.brand.copy(alpha = 0.14f))
                                .clickable(role = Role.Button) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onOpenOptionsChain(state.symbol, displayNameForOptions, spotForOptions)
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                    }

                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                val displayName = state.companyBrief?.resolvedDisplayName(isChineseLocale)
                                    ?: state.asset?.name
                                    ?: state.symbol
                                val dailyBar = state.snapshot?.dailyBar
                                val points = state.chartSeries.points
                                val resolvedHigh = dailyBar?.high ?: points
                                    .maxOfOrNull { it.sanitizedHigh }
                                    ?.takeIf { it.isFinite() && it > 0.0 }
                                    ?.let { BigDecimal.valueOf(it) }
                                val resolvedLow = dailyBar?.low ?: points
                                    .minOfOrNull { it.sanitizedLow }
                                    ?.takeIf { it.isFinite() && it > 0.0 }
                                    ?.let { BigDecimal.valueOf(it) }
                                val resolvedOpen = dailyBar?.open ?: points.firstOrNull()?.open
                                    ?.takeIf { it.isFinite() && it > 0.0 }
                                    ?.let { BigDecimal.valueOf(it) }
                                val resolvedVolume = dailyBar?.volume ?: points
                                    .sumOf { it.sanitizedVolume }
                                    .takeIf { it.isFinite() && it > 0.0 }
                                    ?.let { BigDecimal.valueOf(it) }
                                val updatedMs = hero.timestampEpochMillis
                                    ?: state.snapshot?.updatedAtIso?.let { AlpacaDateParser.parseEpochMillis(it) }
                                    ?: System.currentTimeMillis()
                                onOpenAssetShare(
                                    AssetSharePayload(
                                        symbol = state.symbol,
                                        displayName = displayName,
                                        exchange = state.asset?.exchange.orEmpty(),
                                        assetClass = state.asset?.assetClass ?: if (OptionContractDescriptor.isOccSymbol(state.symbol)) {
                                            "us_option"
                                        } else {
                                            "us_equity"
                                        },
                                        range = state.selectedRange,
                                        points = points,
                                        tradeMarkers = state.tradeMarkerSet.markers,
                                        showsTradeMarkers = state.showsTradeMarkers,
                                        currentPrice = hero.price,
                                        priceChange = hero.delta,
                                        percentChangeFraction = hero.deltaPercent,
                                        isPositive = hero.isPositive,
                                        open = resolvedOpen,
                                        high = resolvedHigh,
                                        low = resolvedLow,
                                        volume = resolvedVolume,
                                        updatedAtEpochMs = updatedMs,
                                    ),
                                )
                            }
                            .semantics {
                                contentDescription = resources.getString(R.string.asset_share_title)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = VicuIcons.Action.Share,
                            contentDescription = resources.getString(R.string.asset_share_title),
                            tint = colors.textSecondary,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onToggleFavorite()
                            }
                            .semantics {
                                contentDescription = resources.getString(R.string.android_asset_favorite_label)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = VicuIcons.Action.Star,
                            contentDescription = resources.getString(R.string.android_asset_favorite_label),
                            tint = if (isFavorite) colors.warning else colors.textSecondary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }

            if (state.errorMessage != null && state.barsByRange.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = spacing.pageHorizontal, vertical = spacing.section),
                ) {
                    VicuErrorStateView(
                        title = resources.getString(R.string.asset_detail_empty_asset_unavailable_title),
                        message = state.errorMessage ?: resources.getString(R.string.asset_detail_empty_asset_unavailable_description),
                        retryLabel = resources.getString(R.string.common_retry),
                        onRetry = { store.loadInitial(forceRefresh = true) },
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .hazeSource(hazeState),
                    contentPadding = PaddingValues(
                        start = spacing.pageHorizontal,
                        end = spacing.pageHorizontal,
                        top = 6.dp,
                        bottom = 116.dp, // Safe clearance above floating Haze trade action bar
                    ),
                    verticalArrangement = Arrangement.spacedBy(spacing.group),
                ) {
                    item(key = "hero_chart") {
                        if (state.isLoading && state.barsByRange.isEmpty()) {
                            AssetDetailHeroSkeleton()
                        } else {
                            AssetDetailHeroAndChartCard(
                                state = state,
                                hero = hero,
                                isChineseLocale = isChineseLocale,
                                resources = resources,
                                onSelectRange = { range ->
                                    activeSelection = null
                                    store.selectRange(range)
                                },
                                onToggleChartKind = {
                                    activeSelection = null
                                    store.toggleChartKind()
                                },
                                onToggleTradeMarkers = { store.toggleTradeMarkers() },
                                onSelectionChanged = { activeSelection = it },
                            )
                        }
                    }

                    item(key = "l1_book") {
                        if (state.isLoading && !state.levelOneBook.hasValidQuote) {
                            VicuPositionListSkeleton(rowCount = 2)
                        } else {
                            AssetLevelOneBookCard(
                                book = state.levelOneBook,
                                supportsQuoteHistory = true,
                                resources = resources,
                                onOpenQuoteHistory = {
                                    showQuoteHistorySheet = true
                                    store.loadQuoteHistory(reset = true)
                                },
                            )
                        }
                    }

                    val position = state.position
                    if (position != null) {
                        item(key = "position") {
                            AssetPositionSummaryCard(
                                position = position,
                                resources = resources,
                                fifoSummary = fifoSummary,
                                hideAmounts = hideAmounts,
                                onSharePosition = {
                                    val displayName = state.companyBrief?.resolvedDisplayName(isChineseLocale)
                                        ?: state.asset?.name
                                        ?: state.symbol
                                    onOpenPositionShare(
                                        AssetPositionSharePayload(
                                            symbol = state.symbol,
                                            displayName = displayName,
                                            exchange = state.asset?.exchange.orEmpty(),
                                            position = position,
                                        ),
                                    )
                                },
                            )
                        }
                    }

                    item(key = "stats") {
                        AssetKeyStatsCard(
                            snapshot = state.snapshot,
                            companyBrief = state.companyBrief,
                            previousClose = state.previousClose,
                            resources = resources,
                        )
                    }

                    item(key = "ai_insight_slot") {
                        AssetInsightPanel(
                            symbol = state.symbol,
                            fetch = stockInsightFetch,
                            isChineseLocale = isChineseLocale,
                            resources = resources,
                            onOpenDetail = { onOpenStockInsight(state.symbol) },
                        )
                    }

                    item(key = "about_capabilities") {
                        val spotForOptions = hero.price ?: state.snapshot?.effectivePrice
                        val displayNameForOptions = state.companyBrief?.resolvedDisplayName(isChineseLocale)
                            ?: state.asset?.name
                            ?: state.symbol
                        AssetAboutAndCapabilitiesCard(
                            asset = state.asset,
                            companyBrief = state.companyBrief,
                            resources = resources,
                            onOpenOptionsChain = if (!OptionContractDescriptor.isOccSymbol(state.symbol)) {
                                { onOpenOptionsChain(state.symbol, displayNameForOptions, spotForOptions) }
                            } else {
                                null
                            },
                        )
                    }

                    item(key = "news_preview") {
                        AssetNewsPreviewCard(
                            symbol = state.symbol,
                            articles = state.newsArticles,
                            isLoading = state.isLoadingNews,
                            resources = resources,
                            onSelectArticle = { article ->
                                selectedArticle = article
                                showNewsSheet = true
                            },
                            onViewAllNews = {
                                selectedArticle = null
                                showNewsSheet = true
                            },
                        )
                    }
                }
            }
        }

        VicuStatusBarScrim(modifier = Modifier.align(Alignment.TopCenter))

        // Floating Bottom Haze Buy / Sell / News Trade Bar (never glass-on-glass)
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
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(colors.chipMutedFill)
                        .clickable(role = Role.Button) {
                            selectedArticle = null
                            showNewsSheet = true
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = VicuIcons.Action.Newspaper,
                        contentDescription = resources.getString(R.string.asset_detail_more_news),
                        tint = colors.textPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                }

                // Sell button
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 46.dp)
                        .clip(CircleShape)
                        .background(
                            if (state.position != null) colors.negative else colors.actionPrimary,
                        )
                        .clickable(role = Role.Button) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenTrade(state.symbol, "sell", hero.price)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = resources.getString(R.string.order_side_sell),
                        style = typography.control,
                        color = if (state.position != null) colors.brandForeground else colors.actionPrimaryForeground,
                        maxLines = 1,
                    )
                }

                // Buy button (Emerald Brand Accent)
                Box(
                    modifier = Modifier
                        .weight(1.15f)
                        .heightIn(min = 46.dp)
                        .clip(CircleShape)
                        .background(colors.brand)
                        .clickable(role = Role.Button) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenTrade(state.symbol, "buy", hero.price)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = resources.getString(R.string.order_side_buy),
                        style = typography.control,
                        color = colors.brandForeground,
                        maxLines = 1,
                    )
                }
            }
        }
    }

    if (showNewsSheet) {
        AssetNewsSheet(
            symbol = state.symbol,
            articles = state.newsArticles,
            selectedArticle = selectedArticle,
            hasMore = state.newsNextPageToken != null,
            isLoadingMore = state.isLoadingNews,
            resources = resources,
            onSelectArticle = { selectedArticle = it },
            onLoadMore = { store.loadMoreNews() },
            onDismiss = { showNewsSheet = false },
        )
    }

    if (showQuoteHistorySheet) {
        AssetQuoteHistorySheet(
            symbol = state.symbol,
            quotes = state.quoteHistory,
            isLoading = state.isLoadingQuoteHistory,
            errorMessage = state.quoteHistoryError,
            hasMore = state.quoteHistoryNextPageToken != null,
            resources = resources,
            onRetry = { store.loadQuoteHistory(reset = true) },
            onLoadMore = { store.loadQuoteHistory(reset = false) },
            onDismiss = { showQuoteHistorySheet = false },
        )
    }
}

@Composable
private fun AssetDetailHeroSkeleton() {
    VicuCard {
        VicuSkeletonBlock(modifier = Modifier.width(84.dp).height(18.dp))
        Spacer(modifier = Modifier.height(6.dp))
        VicuSkeletonBlock(modifier = Modifier.width(160.dp).height(14.dp))
        Spacer(modifier = Modifier.height(12.dp))
        VicuSkeletonBlock(modifier = Modifier.width(180.dp).height(38.dp), cornerRadius = 10)
        Spacer(modifier = Modifier.height(8.dp))
        VicuSkeletonBlock(modifier = Modifier.width(140.dp).height(16.dp))
        Spacer(modifier = Modifier.height(18.dp))
        VicuSkeletonBlock(modifier = Modifier.fillMaxWidth().height(216.dp), cornerRadius = 14)
        Spacer(modifier = Modifier.height(12.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(6) {
                VicuSkeletonBlock(modifier = Modifier.weight(1f).height(32.dp), cornerRadius = 16)
            }
        }
    }
}
