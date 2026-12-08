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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zhmushan.vicu.R
import com.zhmushan.vicu.core.designsystem.VicuActionSheet
import com.zhmushan.vicu.core.designsystem.VicuCapsuleChip
import com.zhmushan.vicu.core.designsystem.VicuCard
import com.zhmushan.vicu.core.designsystem.VicuCardDivider
import com.zhmushan.vicu.core.designsystem.VicuEmptyStateView
import com.zhmushan.vicu.core.designsystem.VicuErrorStateView
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuSegmentedControl
import com.zhmushan.vicu.core.designsystem.VicuStatusBadge
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.model.AlpacaOptionContractType
import com.zhmushan.vicu.core.model.AppFormatting
import com.zhmushan.vicu.core.model.OptionFormatting

/**
 * Full-screen Options Chain route (`ASSET_OPTIONS`) pushed from Asset Detail.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssetOptionsScreen(
    store: AssetOptionsStore,
    hasFloatingBottomBar: Boolean = false,
    onNavigateBack: () -> Unit,
    onSelectContract: (AssetOptionRowModel) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by store.state.collectAsStateWithLifecycle()
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography

    LaunchedEffect(store) {
        store.start()
    }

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
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = stringResource(R.string.asset_detail_options_title_format, state.underlyingSymbol),
                            style = typography.sectionHeader.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val spotText = state.underlyingSpotPrice?.let { AppFormatting.money(it) }
                        Text(
                            text = spotText?.let { "${state.displayName.ifBlank { state.underlyingSymbol }} · $it" }
                                ?: state.displayName.ifBlank { state.underlyingSymbol },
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
            isRefreshing = state.isLoading && state.rows.isNotEmpty(),
            onRefresh = { store.refresh() },
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            AssetOptionsBody(
                state = state,
                hasFloatingBottomBar = hasFloatingBottomBar,
                onSelectType = store::selectTypeFilter,
                onSelectExpiration = store::selectExpiration,
                onSelectContract = onSelectContract,
                onRetry = { store.refresh() },
                onLoadMore = { store.loadMore() },
            )
        }
    }
}

/**
 * Reusable modal bottom sheet wrapper for viewing an asset's option chain inline.
 */
@Composable
fun AssetOptionsBottomSheet(
    store: AssetOptionsStore,
    onDismiss: () -> Unit,
    onSelectContract: (AssetOptionRowModel) -> Unit,
) {
    val state by store.state.collectAsStateWithLifecycle()

    LaunchedEffect(store) {
        store.start()
    }

    VicuActionSheet(
        title = stringResource(R.string.asset_detail_options_title_format, state.underlyingSymbol),
        onDismissRequest = onDismiss,
        closeContentDescription = stringResource(R.string.common_close),
    ) {
        AssetOptionsBody(
            state = state,
            hasFloatingBottomBar = false,
            onSelectType = store::selectTypeFilter,
            onSelectExpiration = store::selectExpiration,
            onSelectContract = { row ->
                onDismiss()
                onSelectContract(row)
            },
            onRetry = { store.refresh() },
            onLoadMore = { store.loadMore() },
            modifier = Modifier.height(520.dp),
        )
    }
}

@Composable
private fun AssetOptionsBody(
    state: AssetOptionsUiState,
    hasFloatingBottomBar: Boolean,
    onSelectType: (AssetOptionTypeFilter) -> Unit,
    onSelectExpiration: (String?) -> Unit,
    onSelectContract: (AssetOptionRowModel) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val spacing = VicuTheme.spacing
    var moreMenuExpanded by remember { mutableStateOf(false) }

    val allLabel = stringResource(R.string.android_options_all_types)
    val callsLabel = stringResource(R.string.android_options_calls)
    val putsLabel = stringResource(R.string.android_options_puts)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = spacing.pageHorizontal,
            end = spacing.pageHorizontal,
            top = 8.dp,
            bottom = if (hasFloatingBottomBar) 96.dp else 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "type_filter") {
            VicuSegmentedControl(
                items = AssetOptionTypeFilter.entries,
                selected = state.selectedTypeFilter,
                labelProvider = { filter ->
                    when (filter) {
                        AssetOptionTypeFilter.ALL -> allLabel
                        AssetOptionTypeFilter.CALLS -> callsLabel
                        AssetOptionTypeFilter.PUTS -> putsLabel
                    }
                },
                onSelect = onSelectType,
            )
        }

        if (state.expirations.isNotEmpty()) {
            item(key = "expiration_chips") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VicuCapsuleChip(
                        label = stringResource(R.string.asset_detail_options_all_expirations),
                        selected = state.selectedExpirationId == null,
                        onClick = { onSelectExpiration(null) },
                    )
                    state.quickExpirations.forEach { exp ->
                        VicuCapsuleChip(
                            label = exp.shortTitle,
                            selected = state.selectedExpirationId == exp.id,
                            onClick = { onSelectExpiration(exp.id) },
                        )
                    }
                    if (state.showMoreExpirationsButton) {
                        Box {
                            VicuCapsuleChip(
                                label = stringResource(R.string.asset_detail_options_more),
                                selected = false,
                                onClick = { moreMenuExpanded = true },
                            )
                            DropdownMenu(
                                expanded = moreMenuExpanded,
                                onDismissRequest = { moreMenuExpanded = false },
                            ) {
                                state.expirationMenuGroups.forEach { group ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = group.title,
                                                style = typography.caption.copy(fontWeight = FontWeight.Bold),
                                                color = colors.textSecondary,
                                            )
                                        },
                                        onClick = {},
                                        enabled = false,
                                    )
                                    group.expirations.forEach { exp ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = exp.menuTitle,
                                                    style = typography.withTabularNumbers(typography.rowTitle),
                                                )
                                            },
                                            onClick = {
                                                moreMenuExpanded = false
                                                onSelectExpiration(exp.id)
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        when {
            state.isLoading && state.rows.isEmpty() -> {
                item(key = "loading") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = colors.brand)
                    }
                }
            }
            state.errorMessage != null && state.rows.isEmpty() -> {
                item(key = "error") {
                    VicuErrorStateView(
                        title = stringResource(R.string.android_options_error_load_title),
                        message = state.errorMessage,
                        onRetry = onRetry,
                        retryLabel = stringResource(R.string.common_retry),
                    )
                }
            }
            state.rows.isEmpty() -> {
                item(key = "empty") {
                    VicuEmptyStateView(
                        icon = VicuIcons.Action.Search,
                        title = stringResource(R.string.asset_detail_empty_options_title),
                        message = stringResource(R.string.asset_detail_empty_options_description),
                    )
                }
            }
            else -> {
                item(key = "chain_list_card") {
                    VicuCard(contentPadding = PaddingValues(0.dp)) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            state.rows.forEachIndexed { index, row ->
                                OptionChainContractRow(
                                    row = row,
                                    onClick = { onSelectContract(row) },
                                )
                                if (index < state.rows.lastIndex) {
                                    VicuCardDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                }
                            }
                        }
                    }
                }

                if (state.canLoadMore) {
                    item(key = "load_more") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (state.isLoadingMore) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp),
                                    color = colors.brand,
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                VicuCapsuleChip(
                                    label = stringResource(R.string.android_asset_load_more),
                                    selected = false,
                                    onClick = onLoadMore,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OptionChainContractRow(
    row: AssetOptionRowModel,
    onClick: () -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val isPut = row.descriptor.type == AlpacaOptionContractType.PUT
    val typeTint = if (isPut) colors.negative else colors.positive
    val itmHighlight = if (row.isInTheMoney == true) {
        typeTint.copy(alpha = if (colors.isDark) 0.11f else 0.07f)
    } else {
        Color.Transparent
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(itmHighlight)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = row.descriptor.typeText,
                    style = typography.caption.copy(fontWeight = FontWeight.Bold),
                    color = typeTint,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(typeTint.copy(alpha = 0.14f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
                Text(
                    text = row.descriptor.strikeText,
                    style = typography.withTabularNumbers(typography.rowValue),
                    color = colors.textPrimary,
                )
                if (row.isInTheMoney == true) {
                    Text(
                        text = stringResource(R.string.android_options_itm),
                        style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.brandText,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.brand.copy(alpha = 0.14f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }

            val expiryPart = row.descriptor.expiration?.shortTitle ?: AppFormatting.PLACEHOLDER
            val dtePart = row.descriptor.dteText()
            val ivText = row.impliedVolatility?.let { OptionFormatting.impliedVol(it) }
            val deltaText = row.delta?.let { OptionFormatting.greek(it) }
            val metaParts = buildList {
                add("$expiryPart · $dtePart")
                ivText?.let { add("${stringResource(R.string.android_options_iv)} $it") }
                deltaText?.let { add("Δ $it") }
            }.joinToString(" · ")
            Text(
                text = metaParts,
                style = typography.withTabularNumbers(typography.caption),
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = OptionFormatting.optionMoney(row.displayPrice),
                style = typography.withTabularNumbers(typography.rowValue),
                color = colors.textPrimary,
                textAlign = TextAlign.End,
            )
            val bid = row.bidPrice?.let { OptionFormatting.optionMoney(it) }
            val ask = row.askPrice?.let { OptionFormatting.optionMoney(it) }
            val bidAskText = if (bid != null && ask != null) {
                "$bid / $ask"
            } else {
                row.openInterest?.let { oi -> "${stringResource(R.string.android_options_oi)} $oi" }
                    ?: AppFormatting.PLACEHOLDER
            }
            Text(
                text = bidAskText,
                style = typography.withTabularNumbers(typography.caption),
                color = colors.textSecondary,
                maxLines = 1,
            )
        }
    }
}
