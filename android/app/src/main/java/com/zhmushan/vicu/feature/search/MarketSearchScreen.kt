package com.zhmushan.vicu.feature.search

import android.content.res.Resources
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zhmushan.vicu.MarketSearchUiState
import com.zhmushan.vicu.MarketsUiState
import com.zhmushan.vicu.R
import com.zhmushan.vicu.core.designsystem.VicuCapsuleChip
import com.zhmushan.vicu.core.designsystem.VicuCard
import com.zhmushan.vicu.core.designsystem.VicuCardDivider
import com.zhmushan.vicu.core.designsystem.VicuEmptyStateView
import com.zhmushan.vicu.core.designsystem.VicuErrorStateView
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuSectionHeader
import com.zhmushan.vicu.core.designsystem.VicuSegmentedControl
import com.zhmushan.vicu.core.designsystem.VicuStatusBadge
import com.zhmushan.vicu.core.designsystem.VicuStatusBarScrim
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.model.AppFormatting
import com.zhmushan.vicu.core.model.BigDecimalMath
import com.zhmushan.vicu.core.model.MarketMostActiveSort
import com.zhmushan.vicu.core.model.MarketSearchScope
import com.zhmushan.vicu.core.model.SearchableAssetRecord
import java.math.BigDecimal
import java.math.RoundingMode

@Composable
fun MarketSearchScreen(
    searchState: MarketSearchUiState,
    marketsState: MarketsUiState,
    heldSymbols: Set<String>,
    favoriteSymbols: Set<String>,
    resources: Resources,
    onQueryChange: (String) -> Unit,
    onScopeChange: (MarketSearchScope) -> Unit,
    onRetryRemote: () -> Unit,
    onClearRecent: () -> Unit,
    onToggleFavorite: (String) -> Unit,
    onSelectAsset: (String) -> Unit,
    onSelectTheme: (String) -> Unit,
    onBack: () -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val spacing = VicuTheme.spacing
    var popularSort by rememberSaveable { mutableStateOf(MarketMostActiveSort.TRADES) }
    val overview = marketsState.overview
    val activeList = remember(overview, popularSort) {
        when (popularSort) {
            MarketMostActiveSort.TRADES -> overview?.mostActivesByTrades.orEmpty()
            MarketMostActiveSort.VOLUME -> overview?.mostActivesByVolume.orEmpty()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.pageBackground),
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .imePadding(),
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
                        text = resources.getString(R.string.markets_search_title),
                        style = typography.pageTitle,
                        color = colors.textPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    if (searchState.isSearchingRemote) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = colors.brandText,
                        )
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.groupedSurface)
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
                    Box(modifier = Modifier.weight(1f)) {
                        if (searchState.query.isEmpty()) {
                            Text(
                                text = resources.getString(R.string.search_prompt),
                                style = typography.rowTitle,
                                color = colors.textSecondary.copy(alpha = 0.72f),
                            )
                        }
                        BasicTextField(
                            value = searchState.query,
                            onValueChange = onQueryChange,
                            singleLine = true,
                            textStyle = typography.rowTitle.copy(color = colors.textPrimary),
                            cursorBrush = SolidColor(colors.brandText),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (searchState.query.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .clickable(role = Role.Button) { onQueryChange("") },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = VicuIcons.Action.Close,
                                contentDescription = resources.getString(R.string.common_clear),
                                tint = colors.textSecondary,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
            }

            item {
                val scopes = listOf(
                    MarketSearchScope.ALL to resources.getString(R.string.search_scope_all),
                    MarketSearchScope.SAVED to resources.getString(R.string.search_scope_saved),
                    MarketSearchScope.ETF to resources.getString(R.string.markets_category_etf),
                    MarketSearchScope.FRACTIONAL to resources.getString(R.string.search_scope_fractional),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    scopes.forEach { (scope, label) ->
                        VicuCapsuleChip(
                            label = label,
                            selected = searchState.scope == scope,
                            onClick = { onScopeChange(scope) },
                        )
                    }
                }
            }

            if (searchState.isLoadingCatalog) {
                item {
                    Text(
                        text = resources.getString(R.string.search_syncing_catalog),
                        style = typography.caption,
                        color = colors.textSecondary,
                    )
                }
            }

            val trimmedQuery = searchState.query.trim()
            if (trimmedQuery.isEmpty() && searchState.scope == MarketSearchScope.ALL) {
                if (searchState.recentSymbols.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            VicuSectionHeader(
                                title = resources.getString(R.string.search_recent_title),
                                trailing = {
                                    Text(
                                        text = resources.getString(R.string.common_clear),
                                        style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.textSecondary,
                                        modifier = Modifier.clickable(role = Role.Button, onClick = onClearRecent),
                                    )
                                },
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                searchState.recentSymbols.forEach { sym ->
                                    VicuCapsuleChip(
                                        label = sym,
                                        selected = false,
                                        onClick = { onSelectAsset(sym) },
                                    )
                                }
                            }
                        }
                    }
                }

                if (activeList.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            VicuSectionHeader(
                                title = resources.getString(R.string.markets_popular),
                                trailing = {
                                    Text(
                                        text = if (popularSort == MarketMostActiveSort.TRADES) {
                                            resources.getString(R.string.markets_search_popular_subtitle_trades)
                                        } else {
                                            resources.getString(R.string.markets_search_popular_subtitle_volume)
                                        },
                                        style = typography.caption,
                                        color = colors.textSecondary,
                                    )
                                },
                            )
                            VicuSegmentedControl(
                                items = MarketMostActiveSort.entries,
                                selected = popularSort,
                                labelProvider = { mode ->
                                    when (mode) {
                                        MarketMostActiveSort.TRADES -> resources.getString(R.string.markets_sort_trades)
                                        MarketMostActiveSort.VOLUME -> resources.getString(R.string.markets_sort_volume)
                                    }
                                },
                                onSelect = { popularSort = it },
                            )
                        }
                    }

                    item {
                        VicuCard {
                            activeList.forEachIndexed { idx, active ->
                                val pct = active.changePercent
                                val pctColor = when {
                                    pct == null || pct.compareTo(BigDecimal.ZERO) == 0 -> colors.textSecondary
                                    pct > BigDecimal.ZERO -> colors.positive
                                    else -> colors.negative
                                }
                                val isFav = active.symbol.uppercase() in favoriteSymbols
                                val isHeld = active.symbol.uppercase() in heldSymbols
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(role = Role.Button) { onSelectAsset(active.symbol) },
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = active.symbol,
                                                style = typography.rowTitle,
                                                color = colors.textPrimary,
                                            )
                                            if (isHeld) {
                                                Spacer(modifier = Modifier.width(6.dp))
                                                VicuStatusBadge(
                                                    text = resources.getString(R.string.search_badge_held),
                                                    tint = colors.brandText,
                                                )
                                            }
                                        }
                                        val meta = buildString {
                                            if (!active.name.isNullOrBlank()) append(active.name)
                                            val trades = active.tradeCount
                                            val vol = active.volume
                                            if (popularSort == MarketMostActiveSort.TRADES && trades != null) {
                                                if (isNotEmpty()) append(" · ")
                                                append(
                                                    "${AppFormatting.compactNumber(BigDecimal.valueOf(trades))} ${resources.getString(R.string.android_search_trades_unit)}",
                                                )
                                            } else if (vol != null) {
                                                if (isNotEmpty()) append(" · ")
                                                append(
                                                    "${AppFormatting.compactNumber(vol)} ${resources.getString(R.string.android_search_volume_unit)}",
                                                )
                                            }
                                        }
                                        if (meta.isNotBlank()) {
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = meta,
                                                style = typography.rowMeta,
                                                color = colors.textSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = AppFormatting.money(active.lastPrice),
                                            style = typography.rowValue,
                                            color = colors.textPrimary,
                                        )
                                        val ratio = pct?.divide(BigDecimalMath.ONE_HUNDRED, 6, RoundingMode.HALF_UP)
                                        Text(
                                            text = AppFormatting.signedPercent(ratio),
                                            style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
                                            color = pctColor,
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    FavoriteHeartButton(
                                        isFavorite = isFav,
                                        contentDescription = resources.getString(R.string.android_asset_favorite_label),
                                        onClick = { onToggleFavorite(active.symbol) },
                                    )
                                }
                                if (idx < activeList.lastIndex) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    VicuCardDivider()
                                    Spacer(modifier = Modifier.height(10.dp))
                                }
                            }
                        }
                    }
                }
            }

            if (searchState.matchingThemes.isNotEmpty()) {
                item {
                    VicuSectionHeader(title = resources.getString(R.string.android_search_themes_section))
                }
                item {
                    VicuCard {
                        searchState.matchingThemes.forEachIndexed { idx, theme ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(role = Role.Button) { onSelectTheme(theme.id) },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                theme.heat?.let { heat ->
                                    VicuStatusBadge(
                                        text = resources.getString(R.string.markets_themes_heat_rank_format, heat.rank),
                                        tint = colors.brandText,
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = theme.title,
                                        style = typography.rowTitle,
                                        color = colors.textPrimary,
                                    )
                                    Text(
                                        text = theme.sampleTickers.joinToString(" · "),
                                        style = typography.rowMeta,
                                        color = colors.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Icon(
                                    imageVector = VicuIcons.Action.ChevronRight,
                                    contentDescription = null,
                                    tint = colors.textSecondary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            if (idx < searchState.matchingThemes.lastIndex) {
                                Spacer(modifier = Modifier.height(10.dp))
                                VicuCardDivider()
                                Spacer(modifier = Modifier.height(10.dp))
                            }
                        }
                    }
                }
            }

            if (searchState.showDirectTickerJump) {
                val directSym = trimmedQuery.uppercase()
                item {
                    VicuCard(
                        modifier = Modifier.clickable(role = Role.Button) { onSelectAsset(directSym) },
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = VicuIcons.Action.Plus,
                                contentDescription = null,
                                tint = colors.brandText,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = resources.getString(R.string.search_direct_open_title_format, directSym),
                                    style = typography.rowTitle,
                                    color = colors.textPrimary,
                                )
                                Text(
                                    text = resources.getString(R.string.search_direct_open_subtitle),
                                    style = typography.rowMeta,
                                    color = colors.textSecondary,
                                )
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
            }

            when {
                searchState.catalogLoadFailed -> {
                    item {
                        VicuErrorStateView(
                            title = resources.getString(R.string.search_load_failed_title),
                            message = resources.getString(R.string.search_load_failed_description),
                            retryLabel = resources.getString(R.string.common_retry),
                            onRetry = onRetryRemote,
                        )
                    }
                }
                searchState.results.isEmpty() && (trimmedQuery.isNotEmpty() || searchState.scope != MarketSearchScope.ALL) -> {
                    item {
                        VicuCard {
                            VicuEmptyStateView(
                                title = resources.getString(R.string.markets_search_no_results),
                                message = resources.getString(R.string.markets_search_no_results_description),
                                icon = VicuIcons.Action.Search,
                                actionLabel = if (searchState.scope != MarketSearchScope.ALL) {
                                    resources.getString(R.string.search_reset_scope)
                                } else {
                                    null
                                },
                                onAction = if (searchState.scope != MarketSearchScope.ALL) {
                                    { onScopeChange(MarketSearchScope.ALL) }
                                } else {
                                    null
                                },
                            )
                        }
                    }
                }
                trimmedQuery.isNotEmpty() || searchState.scope != MarketSearchScope.ALL -> {
                    item {
                        VicuCard {
                            searchState.results.forEachIndexed { idx, record ->
                                val hit = searchState.serverHitsBySymbol[record.symbol.uppercase()]
                                val quote = marketsState.liveQuotesBySymbol[record.symbol.uppercase()]
                                SearchResultRow(
                                    record = record,
                                    price = quote?.effectivePrice ?: hit?.lastPrice,
                                    changePercent = quote?.changePercent ?: hit?.changePercent,
                                    isHeld = record.symbol.uppercase() in heldSymbols,
                                    isFavorite = record.symbol.uppercase() in favoriteSymbols,
                                    resources = resources,
                                    onToggleFavorite = { onToggleFavorite(record.symbol) },
                                    onClick = { onSelectAsset(record.symbol) },
                                )
                                if (idx < searchState.results.lastIndex) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    VicuCardDivider()
                                    Spacer(modifier = Modifier.height(10.dp))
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
private fun SearchResultRow(
    record: SearchableAssetRecord,
    price: BigDecimal?,
    changePercent: BigDecimal?,
    isHeld: Boolean,
    isFavorite: Boolean,
    resources: Resources,
    onToggleFavorite: () -> Unit,
    onClick: () -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val pctColor = when {
        changePercent == null || changePercent.compareTo(BigDecimal.ZERO) == 0 -> colors.textSecondary
        changePercent > BigDecimal.ZERO -> colors.positive
        else -> colors.negative
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = record.symbol,
                    style = typography.rowTitle,
                    color = colors.textPrimary,
                )
                if (record.isEtf) {
                    VicuStatusBadge(
                        text = resources.getString(R.string.android_search_etf_tag),
                        tint = colors.textSecondary,
                    )
                }
                if (isHeld) {
                    VicuStatusBadge(
                        text = resources.getString(R.string.search_badge_held),
                        tint = colors.brandText,
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            val sub = listOf(record.name, record.exchange).filter { it.isNotBlank() }.joinToString(" · ")
            Text(
                text = sub.ifBlank { record.assetClass },
                style = typography.rowMeta,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (price != null) {
            Spacer(modifier = Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = AppFormatting.money(price),
                    style = typography.rowValue,
                    color = colors.textPrimary,
                )
                val ratio = changePercent?.divide(BigDecimalMath.ONE_HUNDRED, 6, RoundingMode.HALF_UP)
                Text(
                    text = AppFormatting.signedPercent(ratio),
                    style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
                    color = pctColor,
                )
            }
        }
        Spacer(modifier = Modifier.width(6.dp))
        FavoriteHeartButton(
            isFavorite = isFavorite,
            contentDescription = resources.getString(R.string.android_asset_favorite_label),
            onClick = onToggleFavorite,
        )
    }
}

@Composable
internal fun FavoriteHeartButton(
    isFavorite: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val colors = VicuTheme.colors
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = VicuIcons.Action.Heart,
            contentDescription = contentDescription,
            tint = if (isFavorite) colors.brandText else colors.textSecondary,
            modifier = Modifier.size(18.dp),
        )
    }
}
