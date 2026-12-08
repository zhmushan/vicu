package com.zhmushan.vicu.feature.orders

import android.content.res.Resources
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zhmushan.vicu.PortfolioUiState
import com.zhmushan.vicu.R
import com.zhmushan.vicu.core.designsystem.VicuCapsuleChip
import com.zhmushan.vicu.core.designsystem.VicuCard
import com.zhmushan.vicu.core.designsystem.VicuEmptyStateView
import com.zhmushan.vicu.core.designsystem.VicuErrorStateView
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuPositionListSkeleton
import com.zhmushan.vicu.core.designsystem.VicuStatusBadge
import com.zhmushan.vicu.core.designsystem.VicuStatusBarScrim
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.designsystem.vicuFloatingBarContentPadding
import com.zhmushan.vicu.core.model.AlpacaOrder
import com.zhmushan.vicu.core.model.AlpacaReplaceOrderRequest
import com.zhmushan.vicu.core.model.AssetRealtimeConnectionStatus
import com.zhmushan.vicu.core.model.VicuLiveQuoteUpdate
import com.zhmushan.vicu.feature.asset.store.DemoAssetDetailFixture
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.math.BigDecimal

/**
 * Full Orders management screen aligned with upstream `Features/Orders/OrdersView.swift`.
 * Supports Open/Filled/Closed/All tabs, multi-dimensional filter sheet, ticker/ID search,
 * pull-to-refresh, realtime `trade_updates`, single-sheet modification & cancel confirmation.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrdersScreen(
    portfolio: PortfolioUiState,
    tradeUpdateStatus: AssetRealtimeConnectionStatus,
    liveQuotesBySymbol: Map<String, VicuLiveQuoteUpdate>,
    isDemoMode: Boolean,
    hazeState: HazeState,
    resources: Resources,
    onRefresh: () -> Unit,
    onOpenOrderDetail: (String) -> Unit,
    onReplaceOrder: suspend (AlpacaOrder, AlpacaReplaceOrderRequest) -> Result<AlpacaOrder>,
    onCancelOrder: suspend (AlpacaOrder) -> Result<AlpacaOrder?>,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val spacing = VicuTheme.spacing
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    var filterCriteria by remember { mutableStateOf(OrdersFilterCriteria()) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var modifyingOrder by remember { mutableStateOf<AlpacaOrder?>(null) }
    var cancelingOrder by remember { mutableStateOf<AlpacaOrder?>(null) }
    var isSheetSubmitting by remember { mutableStateOf(false) }
    var sheetErrorMessage by remember { mutableStateOf<String?>(null) }
    var toastMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            delay(2_600L)
            toastMessage = null
        }
    }

    val allOrders = portfolio.recentOrders
    val tabCounts = remember(allOrders) { OrdersFilterCriteria.countByTab(allOrders) }
    val filteredOrders = remember(allOrders, filterCriteria) {
        val nowMs = System.currentTimeMillis()
        allOrders.filter { filterCriteria.matches(it, nowMs) }
    }

    val contentPadding = vicuFloatingBarContentPadding(
        horizontal = spacing.pageHorizontal,
        top = spacing.pageTop,
        extraBottom = 16.dp,
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.pageBackground),
    ) {
        PullToRefreshBox(
            isRefreshing = portfolio.isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier
                .fillMaxSize()
                .hazeSource(state = hazeState),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = contentPadding.calculateLeftPadding(androidx.compose.ui.unit.LayoutDirection.Ltr),
                    end = contentPadding.calculateRightPadding(androidx.compose.ui.unit.LayoutDirection.Ltr),
                    top = 0.dp,
                    bottom = contentPadding.calculateBottomPadding(),
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "orders_header") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(top = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = resources.getString(R.string.orders_title),
                                style = typography.pageTitle,
                                color = colors.textPrimary,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )

                            val streamText = when {
                                isDemoMode -> resources.getString(R.string.android_orders_stream_demo)
                                tradeUpdateStatus == AssetRealtimeConnectionStatus.AUTHENTICATED ->
                                    resources.getString(R.string.android_orders_stream_live)
                                else -> null
                            }
                            if (streamText != null) {
                                VicuStatusBadge(
                                    text = streamText,
                                    tint = colors.positive,
                                    showDot = true,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                            }

                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (filterCriteria.activeAdvancedFilterCount > 0) {
                                            colors.actionPrimary
                                        } else {
                                            colors.groupedSurface
                                        },
                                    )
                                    .clickable(role = Role.Button) { showFilterSheet = true }
                                    .semantics {
                                        contentDescription = resources.getString(R.string.orders_filter_title)
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = VicuIcons.Action.Filter,
                                    contentDescription = null,
                                    tint = if (filterCriteria.activeAdvancedFilterCount > 0) {
                                        colors.actionPrimaryForeground
                                    } else {
                                        colors.textPrimary
                                    },
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }

                        // Ticker / Order ID Search Field
                        VicuCard(
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = VicuIcons.Action.Search,
                                    contentDescription = null,
                                    tint = colors.textSecondary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Box(modifier = Modifier.weight(1f)) {
                                    if (filterCriteria.query.isEmpty()) {
                                        Text(
                                            text = resources.getString(R.string.android_orders_search_placeholder),
                                            style = typography.rowMeta,
                                            color = colors.textSecondary.copy(alpha = 0.7f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    BasicTextField(
                                        value = filterCriteria.query,
                                        onValueChange = { next ->
                                            filterCriteria = filterCriteria.copy(query = next)
                                        },
                                        singleLine = true,
                                        textStyle = typography.rowTitle.copy(color = colors.textPrimary),
                                        cursorBrush = SolidColor(colors.brandText),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                if (filterCriteria.query.isNotEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .clickable(role = Role.Button) {
                                                filterCriteria = filterCriteria.copy(query = "")
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = VicuIcons.Action.Close,
                                            contentDescription = resources.getString(R.string.android_trade_clear_input),
                                            tint = colors.textSecondary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                        }

                        // Status Group Filter Bar with Live Counts
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OrdersStatusTab.entries.forEach { tab ->
                                val baseLabel = when (tab) {
                                    OrdersStatusTab.OPEN -> resources.getString(R.string.android_orders_filter_open)
                                    OrdersStatusTab.FILLED -> resources.getString(R.string.orders_filter_filled)
                                    OrdersStatusTab.CLOSED -> resources.getString(R.string.android_orders_filter_closed)
                                    OrdersStatusTab.ALL -> resources.getString(R.string.orders_filter_all)
                                }
                                val count = tabCounts[tab] ?: 0
                                VicuCapsuleChip(
                                    label = "$baseLabel ($count)",
                                    selected = filterCriteria.statusTab == tab,
                                    onClick = { filterCriteria = filterCriteria.copy(statusTab = tab) },
                                )
                            }
                        }

                        if (filterCriteria.activeAdvancedFilterCount > 0) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = resources.getString(
                                        R.string.orders_filter_active_count_format,
                                        filterCriteria.activeAdvancedFilterCount,
                                    ),
                                    style = typography.caption,
                                    color = colors.brandText,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = resources.getString(R.string.orders_filter_reset),
                                    style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.textSecondary,
                                    modifier = Modifier.clickable(role = Role.Button) {
                                        filterCriteria = filterCriteria.resetAdvanced()
                                    },
                                )
                            }
                        }
                    }
                }

                when {
                    portfolio.isLoadingInitial && allOrders.isEmpty() -> {
                        item(key = "orders_loading_skeleton") {
                            VicuPositionListSkeleton(rowCount = 4)
                        }
                    }
                    portfolio.errorMessage != null && allOrders.isEmpty() -> {
                        item(key = "orders_error") {
                            VicuErrorStateView(
                                title = resources.getString(R.string.orders_detail_error_title),
                                message = portfolio.errorMessage,
                                retryLabel = resources.getString(R.string.orders_detail_retry),
                                onRetry = onRefresh,
                            )
                        }
                    }
                    allOrders.isEmpty() -> {
                        item(key = "orders_empty") {
                            VicuEmptyStateView(
                                title = resources.getString(R.string.orders_empty_title),
                                message = resources.getString(R.string.orders_empty_description),
                                icon = VicuIcons.Tab.Orders,
                            )
                        }
                    }
                    filteredOrders.isEmpty() -> {
                        item(key = "orders_filtered_empty") {
                            VicuEmptyStateView(
                                title = resources.getString(R.string.orders_filtered_empty_title),
                                message = resources.getString(R.string.orders_filtered_empty_description),
                                icon = VicuIcons.Action.Filter,
                                actionLabel = if (filterCriteria.hasAnyFilter) {
                                    resources.getString(R.string.orders_filter_reset)
                                } else {
                                    null
                                },
                                onAction = if (filterCriteria.hasAnyFilter) {
                                    { filterCriteria = filterCriteria.resetAll() }
                                } else {
                                    null
                                },
                            )
                        }
                    }
                    else -> {
                        items(filteredOrders, key = { it.id }) { order ->
                            OrderSummaryListCard(
                                order = order,
                                resources = resources,
                                onOpenDetail = { onOpenOrderDetail(order.id) },
                                onRequestModify = if (order.supportsPriceReplacement) {
                                    {
                                        sheetErrorMessage = null
                                        modifyingOrder = order
                                    }
                                } else {
                                    null
                                },
                                onRequestCancel = if (order.supportsCancellation) {
                                    {
                                        sheetErrorMessage = null
                                        cancelingOrder = order
                                    }
                                } else {
                                    null
                                },
                            )
                        }
                    }
                }
            }
        }

        VicuStatusBarScrim(modifier = Modifier.align(Alignment.TopCenter))

        AnimatedVisibility(
            visible = toastMessage != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 62.dp, start = 24.dp, end = 24.dp),
        ) {
            VicuStatusBadge(
                text = toastMessage.orEmpty(),
                tint = colors.brandText,
                showDot = true,
            )
        }
    }

    if (showFilterSheet) {
        OrdersFilterSheet(
            currentCriteria = filterCriteria,
            resources = resources,
            onApply = { updated -> filterCriteria = updated },
            onDismiss = { showFilterSheet = false },
        )
    }

    val targetModify = modifyingOrder
    if (targetModify != null) {
        val quote = liveQuotesBySymbol[targetModify.symbol.uppercase()]
        val demoSnap = if (isDemoMode) DemoAssetDetailFixture.demoSnapshot(targetModify.symbol) else null
        val refPrice = quote?.effectivePrice ?: quote?.lastDone ?: demoSnap?.effectivePrice
        val bidPrice: BigDecimal? = demoSnap?.latestQuote?.bidPrice
        val askPrice: BigDecimal? = demoSnap?.latestQuote?.askPrice

        OrderModificationSheet(
            order = targetModify,
            referencePrice = refPrice,
            bidPrice = bidPrice,
            askPrice = askPrice,
            isSubmitting = isSheetSubmitting,
            submitErrorMessage = sheetErrorMessage,
            resources = resources,
            onSubmitReplace = { req ->
                isSheetSubmitting = true
                sheetErrorMessage = null
                scope.launch {
                    val result = onReplaceOrder(targetModify, req)
                    isSheetSubmitting = false
                    result.onSuccess {
                        modifyingOrder = null
                        toastMessage = resources.getString(
                            R.string.orders_toast_price_replaced_format,
                            targetModify.symbol,
                        )
                    }.onFailure { err ->
                        sheetErrorMessage = err.message ?: "Failed to modify order."
                    }
                }
            },
            onDismiss = {
                if (!isSheetSubmitting) {
                    modifyingOrder = null
                    sheetErrorMessage = null
                }
            },
        )
    }

    val targetCancel = cancelingOrder
    if (targetCancel != null) {
        OrderCancellationSheet(
            order = targetCancel,
            isSubmitting = isSheetSubmitting,
            errorMessage = sheetErrorMessage,
            resources = resources,
            onConfirmCancel = {
                isSheetSubmitting = true
                sheetErrorMessage = null
                scope.launch {
                    val result = onCancelOrder(targetCancel)
                    isSheetSubmitting = false
                    result.onSuccess {
                        cancelingOrder = null
                        toastMessage = resources.getString(
                            R.string.orders_toast_cancel_requested_format,
                            targetCancel.symbol,
                        )
                    }.onFailure { err ->
                        sheetErrorMessage = err.message ?: "Failed to cancel order."
                    }
                }
            },
            onDismiss = {
                if (!isSheetSubmitting) {
                    cancelingOrder = null
                    sheetErrorMessage = null
                }
            },
        )
    }
}
