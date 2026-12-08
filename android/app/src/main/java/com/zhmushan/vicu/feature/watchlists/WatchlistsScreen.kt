package com.zhmushan.vicu.feature.watchlists

import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zhmushan.vicu.R
import com.zhmushan.vicu.WatchlistsUiState
import com.zhmushan.vicu.core.designsystem.VicuBannerTone
import com.zhmushan.vicu.core.designsystem.VicuCapsuleChip
import com.zhmushan.vicu.core.designsystem.VicuCard
import com.zhmushan.vicu.core.designsystem.VicuCardDivider
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuInlineBanner
import com.zhmushan.vicu.core.designsystem.VicuPositionListSkeleton
import com.zhmushan.vicu.core.designsystem.VicuStatusBadge
import com.zhmushan.vicu.core.designsystem.VicuStatusBarScrim
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.model.AppFormatting
import com.zhmushan.vicu.core.model.BigDecimalMath
import com.zhmushan.vicu.core.model.VicuLiveQuoteUpdate
import com.zhmushan.vicu.core.model.WatchlistChangeDisplay
import com.zhmushan.vicu.core.model.WatchlistSortOrder
import java.math.BigDecimal
import java.math.RoundingMode

@Composable
fun WatchlistsScreen(
    watchlistsState: WatchlistsUiState,
    heldSymbols: List<String>,
    suggestedSymbols: List<String>,
    resources: Resources,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onSelectWatchlist: (String) -> Unit,
    onSelectSortOrder: (WatchlistSortOrder) -> Unit,
    onToggleChangeDisplay: () -> Unit,
    onCreateWatchlist: (String, List<String>, (Boolean) -> Unit) -> Unit,
    onRenameWatchlist: (String, String, (Boolean) -> Unit) -> Unit,
    onDeleteWatchlist: (String, (Boolean) -> Unit) -> Unit,
    onAddSymbols: (String, List<String>, (Boolean) -> Unit) -> Unit,
    onRemoveSymbol: (String, String) -> Unit,
    onMoveSymbol: (String, Int, Int) -> Unit,
    onOpenAssetDetail: (String) -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val spacing = VicuTheme.spacing

    var isReordering by rememberSaveable { mutableStateOf(false) }
    var showCreateSheet by rememberSaveable { mutableStateOf(false) }
    var showRenameSheet by rememberSaveable { mutableStateOf(false) }
    var showAddSymbolsSheet by rememberSaveable { mutableStateOf(false) }
    var showDeleteSheet by rememberSaveable { mutableStateOf(false) }

    val selected = watchlistsState.selectedWatchlist
    val orderedSymbols = remember(
        selected,
        watchlistsState.sortOrder,
        watchlistsState.quotesBySymbol,
    ) {
        watchlistsState.orderedSymbolsForSelected()
    }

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
                        text = resources.getString(R.string.watchlists_title),
                        style = typography.pageTitle,
                        color = colors.textPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    if (watchlistsState.isLocalFallback) {
                        VicuStatusBadge(
                            text = resources.getString(R.string.android_watchlists_local_fallback_badge),
                            tint = colors.textSecondary,
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button) { showCreateSheet = true },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = VicuIcons.Action.Plus,
                            contentDescription = resources.getString(R.string.watchlists_create_title),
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

            if (watchlistsState.errorMessage != null) {
                item {
                    VicuInlineBanner(
                        message = watchlistsState.errorMessage,
                        tone = VicuBannerTone.Warning,
                        icon = VicuIcons.State.Warning,
                    )
                }
            }

            if (watchlistsState.watchlists.isNotEmpty()) {
                item {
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
                                onClick = {
                                    isReordering = false
                                    onSelectWatchlist(list.id)
                                },
                            )
                        }
                    }
                }
            }

            when {
                watchlistsState.isLoading && watchlistsState.watchlists.isEmpty() -> {
                    item { VicuPositionListSkeleton(rowCount = 4) }
                }
                watchlistsState.watchlists.isEmpty() -> {
                    item {
                        VicuCard {
                            WatchlistEmptyGuidance(
                                title = resources.getString(R.string.watchlists_empty_title),
                                message = resources.getString(R.string.watchlists_empty_description),
                                buttonLabel = resources.getString(R.string.watchlists_create_title),
                                icon = VicuIcons.Action.Plus,
                                onAction = { showCreateSheet = true },
                            )
                        }
                    }
                }
                selected != null -> {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            VicuCapsuleChip(
                                label = resources.getString(R.string.watchlists_add_symbol_title),
                                selected = false,
                                leadingIcon = VicuIcons.Action.CirclePlus,
                                onClick = { showAddSymbolsSheet = true },
                            )
                            VicuCapsuleChip(
                                label = resources.getString(R.string.watchlists_edit_title),
                                selected = false,
                                leadingIcon = VicuIcons.Action.Edit,
                                onClick = { showRenameSheet = true },
                            )
                            if (selected.symbols.size >= 2 && watchlistsState.sortOrder == WatchlistSortOrder.CUSTOM) {
                                VicuCapsuleChip(
                                    label = if (isReordering) {
                                        resources.getString(R.string.watchlists_reorder_done_action)
                                    } else {
                                        resources.getString(R.string.watchlists_reorder_action)
                                    },
                                    selected = isReordering,
                                    leadingIcon = VicuIcons.Action.DragHandle,
                                    onClick = { isReordering = !isReordering },
                                )
                            }
                            VicuCapsuleChip(
                                label = resources.getString(R.string.watchlists_delete_action),
                                selected = false,
                                leadingIcon = VicuIcons.Action.Trash,
                                onClick = { showDeleteSheet = true },
                            )
                        }
                    }

                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            WatchlistSortOrder.entries.forEach { order ->
                                val label = when (order) {
                                    WatchlistSortOrder.CUSTOM -> resources.getString(R.string.watchlists_sort_custom)
                                    WatchlistSortOrder.CHANGE_DESC -> resources.getString(R.string.watchlists_sort_gainers)
                                    WatchlistSortOrder.CHANGE_ASC -> resources.getString(R.string.watchlists_sort_losers)
                                    WatchlistSortOrder.SYMBOL_ASC -> resources.getString(R.string.watchlists_sort_symbol)
                                }
                                VicuCapsuleChip(
                                    label = label,
                                    selected = watchlistsState.sortOrder == order,
                                    onClick = {
                                        if (order != WatchlistSortOrder.CUSTOM) isReordering = false
                                        onSelectSortOrder(order)
                                    },
                                )
                            }
                            VicuCapsuleChip(
                                label = if (watchlistsState.changeDisplay == WatchlistChangeDisplay.PERCENT) {
                                    resources.getString(R.string.android_watchlists_change_percent_label)
                                } else {
                                    resources.getString(R.string.android_watchlists_change_amount_label)
                                },
                                selected = true,
                                onClick = onToggleChangeDisplay,
                            )
                        }
                    }

                    if (orderedSymbols.isEmpty()) {
                        item {
                            VicuCard {
                                WatchlistEmptyGuidance(
                                    title = resources.getString(R.string.watchlists_no_assets_title),
                                    message = resources.getString(R.string.watchlists_no_assets_description),
                                    buttonLabel = resources.getString(R.string.watchlists_add_symbol_title),
                                    icon = VicuIcons.Action.Plus,
                                    onAction = { showAddSymbolsSheet = true },
                                )
                            }
                        }
                    } else {
                        item {
                            VicuCard {
                                orderedSymbols.forEachIndexed { idx, sym ->
                                    WatchlistSymbolRow(
                                        symbol = sym,
                                        quote = watchlistsState.quotesBySymbol[sym],
                                        changeDisplay = watchlistsState.changeDisplay,
                                        isReordering = isReordering && watchlistsState.sortOrder == WatchlistSortOrder.CUSTOM,
                                        canMoveUp = idx > 0,
                                        canMoveDown = idx < orderedSymbols.lastIndex,
                                        resources = resources,
                                        onToggleDisplay = onToggleChangeDisplay,
                                        onMoveUp = { onMoveSymbol(selected.id, idx, idx - 1) },
                                        onMoveDown = { onMoveSymbol(selected.id, idx, idx + 1) },
                                        onRemove = { onRemoveSymbol(selected.id, sym) },
                                        onClick = { onOpenAssetDetail(sym) },
                                    )
                                    if (idx < orderedSymbols.lastIndex) {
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
        }
        VicuStatusBarScrim(modifier = Modifier.align(Alignment.TopCenter))
    }

    if (showCreateSheet) {
        CreateWatchlistSheet(
            suggestedPositionSymbols = heldSymbols,
            isSubmitting = watchlistsState.isMutating,
            resources = resources,
            onDismiss = { showCreateSheet = false },
            onSubmit = { name, symbols ->
                onCreateWatchlist(name, symbols) { ok ->
                    if (ok) showCreateSheet = false
                }
            },
        )
    }

    if (showRenameSheet && selected != null) {
        RenameWatchlistSheet(
            currentName = selected.name,
            isSubmitting = watchlistsState.isMutating,
            resources = resources,
            onDismiss = { showRenameSheet = false },
            onSubmit = { newName ->
                onRenameWatchlist(selected.id, newName) { ok ->
                    if (ok) showRenameSheet = false
                }
            },
        )
    }

    if (showAddSymbolsSheet && selected != null) {
        AddSymbolsSheet(
            watchlistName = selected.name,
            existingSymbols = selected.symbols.mapTo(HashSet()) { it.uppercase() },
            suggestedSymbols = (heldSymbols + suggestedSymbols).distinct(),
            isSubmitting = watchlistsState.isMutating,
            resources = resources,
            onDismiss = { showAddSymbolsSheet = false },
            onSubmit = { symbols ->
                onAddSymbols(selected.id, symbols) { ok ->
                    if (ok) showAddSymbolsSheet = false
                }
            },
        )
    }

    if (showDeleteSheet && selected != null) {
        DeleteWatchlistConfirmSheet(
            watchlistName = selected.name,
            assetCount = selected.symbols.size,
            isSubmitting = watchlistsState.isMutating,
            resources = resources,
            onDismiss = { showDeleteSheet = false },
            onConfirm = {
                onDeleteWatchlist(selected.id) { ok ->
                    if (ok) showDeleteSheet = false
                }
            },
        )
    }
}

/**
 * Empty watchlist guidance aligned with upstream `6cc1949` using a compact natural-width pill CTA
 * rather than an inflated full-width button.
 */
@Composable
private fun WatchlistEmptyGuidance(
    title: String,
    message: String,
    buttonLabel: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onAction: () -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 22.dp, horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = VicuIcons.Action.Star,
            contentDescription = null,
            tint = colors.textSecondary,
            modifier = Modifier.size(32.dp),
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = title,
            style = typography.sectionHeader,
            color = colors.textPrimary,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = message,
            style = typography.rowMeta,
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(14.dp))
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(colors.chipMutedFill)
                .border(0.75.dp, colors.divider, CircleShape)
                .clickable(role = Role.Button, onClick = onAction)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.textPrimary,
                modifier = Modifier.size(15.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = buttonLabel,
                style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textPrimary,
            )
        }
    }
}

@Composable
private fun WatchlistSymbolRow(
    symbol: String,
    quote: VicuLiveQuoteUpdate?,
    changeDisplay: WatchlistChangeDisplay,
    isReordering: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    resources: Resources,
    onToggleDisplay: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
    onClick: () -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val pct = quote?.changePercent
    val amt = quote?.change
    val deltaColor = when {
        pct == null || pct.compareTo(BigDecimal.ZERO) == 0 -> colors.textSecondary
        pct > BigDecimal.ZERO -> colors.positive
        else -> colors.negative
    }
    val deltaText = when (changeDisplay) {
        WatchlistChangeDisplay.PERCENT -> {
            val ratio = pct?.divide(BigDecimalMath.ONE_HUNDRED, 6, RoundingMode.HALF_UP)
            AppFormatting.signedPercent(ratio)
        }
        WatchlistChangeDisplay.AMOUNT -> AppFormatting.signedMoney(amt)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = symbol,
                style = typography.rowTitle,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (quote == null) {
                Text(
                    text = resources.getString(R.string.watchlists_price_unavailable),
                    style = typography.caption,
                    color = colors.textSecondary,
                )
            }
        }

        if (isReordering) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(enabled = canMoveUp, role = Role.Button, onClick = onMoveUp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = VicuIcons.Action.MoveTop,
                    contentDescription = resources.getString(R.string.android_watchlists_move_up),
                    tint = if (canMoveUp) colors.textPrimary else colors.textSecondary,
                    modifier = Modifier.size(16.dp),
                )
            }
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(enabled = canMoveDown, role = Role.Button, onClick = onMoveDown),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = VicuIcons.Action.MoveTop,
                    contentDescription = resources.getString(R.string.android_watchlists_move_down),
                    tint = if (canMoveDown) colors.textPrimary else colors.textSecondary,
                    modifier = Modifier
                        .size(16.dp)
                        .rotate(180f),
                )
            }
        } else {
            Text(
                text = AppFormatting.money(quote?.effectivePrice ?: quote?.lastDone),
                style = typography.rowValue,
                color = colors.textPrimary,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(deltaColor.copy(alpha = 0.14f))
                    .clickable(role = Role.Button, onClick = onToggleDisplay)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
            ) {
                Text(
                    text = deltaText,
                    style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
                    color = deltaColor,
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onRemove),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = VicuIcons.Action.CircleMinus,
                    contentDescription = resources.getString(R.string.watchlists_remove_symbol_action),
                    tint = colors.textSecondary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}
