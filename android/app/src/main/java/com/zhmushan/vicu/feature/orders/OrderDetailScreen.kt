package com.zhmushan.vicu.feature.orders

import android.content.res.Resources
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhmushan.vicu.R
import com.zhmushan.vicu.core.designsystem.VicuCapsuleChip
import com.zhmushan.vicu.core.designsystem.VicuCard
import com.zhmushan.vicu.core.designsystem.VicuCardDivider
import com.zhmushan.vicu.core.designsystem.VicuErrorStateView
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuMetricRow
import com.zhmushan.vicu.core.designsystem.VicuPrimaryButton
import com.zhmushan.vicu.core.designsystem.VicuSecondaryButton
import com.zhmushan.vicu.core.designsystem.VicuSectionHeader
import com.zhmushan.vicu.core.designsystem.VicuStatusBadge
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.model.AlpacaOrder
import com.zhmushan.vicu.core.model.AlpacaReplaceOrderRequest
import com.zhmushan.vicu.core.model.AppFormatting
import com.zhmushan.vicu.core.model.NumberParser
import com.zhmushan.vicu.core.model.NumberText
import com.zhmushan.vicu.core.model.VicuLiveQuoteUpdate
import com.zhmushan.vicu.feature.asset.store.DemoAssetDetailFixture
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.math.BigDecimal

/**
 * Complete Order Detail screen aligned with upstream `Features/Orders/OrderDetailView.swift`.
 * Displays fill progress, status timeline, execution parameters, commission/fees, FIFO P&L breakdown,
 * bracket legs, copyable IDs, linked asset navigation, and single-sheet Modify / Cancel actions.
 */
@Composable
fun OrderDetailScreen(
    orderId: String,
    cachedOrder: AlpacaOrder?,
    liveQuotesBySymbol: Map<String, VicuLiveQuoteUpdate>,
    isDemoMode: Boolean,
    resources: Resources,
    onFetchOrder: suspend (String) -> AlpacaOrder?,
    onFetchSymbolOrders: suspend (String) -> List<AlpacaOrder>,
    onReplaceOrder: suspend (AlpacaOrder, AlpacaReplaceOrderRequest) -> Result<AlpacaOrder>,
    onCancelOrder: suspend (AlpacaOrder) -> Result<AlpacaOrder?>,
    onOpenOrderDetail: (String) -> Unit,
    onOpenAssetDetail: (String) -> Unit,
    onBack: () -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val spacing = VicuTheme.spacing
    val scope = rememberCoroutineScope()
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current

    var fetchedOrder by remember(orderId) { mutableStateOf<AlpacaOrder?>(cachedOrder) }
    var symbolHistory by remember(orderId) { mutableStateOf<List<AlpacaOrder>>(emptyList()) }
    var isLoading by remember(orderId) { mutableStateOf(cachedOrder == null) }
    var showModifySheet by remember { mutableStateOf(false) }
    var showCancelSheet by remember { mutableStateOf(false) }
    var isMutating by remember { mutableStateOf(false) }
    var sheetErrorMessage by remember { mutableStateOf<String?>(null) }
    var toastMessage by remember { mutableStateOf<String?>(null) }

    val resolvedOrder = remember(cachedOrder, fetchedOrder, orderId) {
        when {
            cachedOrder != null && cachedOrder.id == orderId -> cachedOrder
            fetchedOrder != null && fetchedOrder?.id == orderId -> fetchedOrder
            else -> cachedOrder ?: fetchedOrder
        }
    }

    LaunchedEffect(orderId) {
        isLoading = resolvedOrder == null
        val remote = onFetchOrder(orderId)
        if (remote != null) {
            fetchedOrder = remote
        }
        isLoading = false
        val sym = (remote ?: cachedOrder)?.symbol
        if (!sym.isNullOrBlank()) {
            symbolHistory = onFetchSymbolOrders(sym)
        }
    }

    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            delay(2_600L)
            toastMessage = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.pageBackground),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(colors.groupedSurface)
                        .clickable(role = Role.Button, onClick = onBack)
                        .semantics { contentDescription = "Back" },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = VicuIcons.Action.ChevronLeft,
                        contentDescription = null,
                        tint = colors.textPrimary,
                        modifier = Modifier.size(22.dp),
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp),
                ) {
                    Text(
                        text = resolvedOrder?.symbol ?: resources.getString(R.string.orders_detail_navigation_title),
                        style = typography.sectionHeader.copy(fontWeight = FontWeight.Bold),
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    resolvedOrder?.let { ord ->
                        val side = OrderDisplayFormatters.sideLabel(ord.side, resources)
                        val type = OrderDisplayFormatters.orderTypeLabel(ord.type ?: ord.orderType, resources)
                        Text(
                            text = "$side · $type",
                            style = typography.caption,
                            color = colors.textSecondary,
                            maxLines = 1,
                        )
                    }
                }

                if (resolvedOrder != null) {
                    VicuCapsuleChip(
                        label = resources.getString(R.string.android_orders_detail_view_asset),
                        selected = false,
                        leadingIcon = VicuIcons.Action.ArrowUpRight,
                        onClick = { onOpenAssetDetail(resolvedOrder.symbol) },
                    )
                }
            }

            if (isLoading && resolvedOrder == null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(spacing.pageHorizontal),
                    contentAlignment = Alignment.Center,
                ) {
                    androidx.compose.material3.CircularProgressIndicator(color = colors.brandText)
                }
            } else if (resolvedOrder == null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(spacing.pageHorizontal),
                    contentAlignment = Alignment.Center,
                ) {
                    VicuErrorStateView(
                        title = resources.getString(R.string.orders_detail_error_title),
                        message = resources.getString(R.string.android_orders_error_unavailable),
                        retryLabel = resources.getString(R.string.orders_detail_retry),
                        onRetry = {
                            scope.launch {
                                isLoading = true
                                fetchedOrder = onFetchOrder(orderId)
                                isLoading = false
                            }
                        },
                    )
                }
            } else {
                val order = resolvedOrder
                val isBuy = order.side.equals("buy", ignoreCase = true)
                val sideTint = if (isBuy) colors.positive else colors.negative
                val statusLabel = OrderDisplayFormatters.statusLabel(order.status, resources)
                val statusTint = OrderDisplayFormatters.statusTint(order.status, colors)
                val fifoPerformance = remember(order, symbolHistory) {
                    OrderPerformanceCalculator.evaluateOrderPnl(order, symbolHistory)
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = spacing.pageHorizontal, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    // Hero Summary Card
                    VicuCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${OrderDisplayFormatters.sideLabel(order.side, resources)} ${order.symbol}",
                                    style = typography.heroValue.copy(fontSize = 24.sp),
                                    color = colors.textPrimary,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "${OrderDisplayFormatters.orderTypeLabel(order.type ?: order.orderType, resources)} · ${OrderDisplayFormatters.tifLabel(order.timeInForce, resources)}",
                                    style = typography.rowMeta,
                                    color = colors.textSecondary,
                                )
                            }
                            VicuStatusBadge(
                                text = statusLabel,
                                tint = statusTint,
                                showDot = true,
                            )
                        }

                        val progressText = OrderDisplayFormatters.fillProgressText(order, resources)
                        if (progressText != null) {
                            Spacer(modifier = Modifier.height(14.dp))
                            LinearProgressIndicator(
                                progress = { order.fillProgressFraction },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(CircleShape),
                                color = if (order.status.equals("filled", ignoreCase = true)) {
                                    colors.positive
                                } else {
                                    sideTint
                                },
                                trackColor = colors.chipMutedFill,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = progressText,
                                    style = typography.caption.copy(fontFeatureSettings = "tnum"),
                                    color = colors.textSecondary,
                                    modifier = Modifier.weight(1f),
                                )
                                order.filledAveragePrice?.let { avgStr ->
                                    NumberParser.decimal(avgStr)?.let { avg ->
                                        Text(
                                            text = "@ ${AppFormatting.money(avg)}",
                                            style = typography.caption.copy(fontFeatureSettings = "tnum"),
                                            color = colors.textPrimary,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // FIFO P&L Card when closed against prior lots
                    if (fifoPerformance != null) {
                        val realized = fifoPerformance.realizedPnl
                        val pnlTint = when {
                            realized != null && realized > BigDecimal.ZERO -> colors.positive
                            realized != null && realized < BigDecimal.ZERO -> colors.negative
                            else -> colors.textPrimary
                        }
                        VicuSectionHeader(title = resources.getString(R.string.orders_detail_realized_pl))
                        VicuCard {
                            if (realized != null) {
                                val pctSuffix = fifoPerformance.returnFraction?.let {
                                    " (${AppFormatting.signedPercent(it)})"
                                }.orEmpty()
                                VicuMetricRow(
                                    label = resources.getString(R.string.orders_detail_realized_pl),
                                    value = AppFormatting.signedMoney(realized) + pctSuffix,
                                    valueColor = pnlTint,
                                    isMonospaced = true,
                                )
                            }
                            fifoPerformance.matchedQuantity?.let { matched ->
                                VicuCardDivider()
                                VicuMetricRow(
                                    label = resources.getString(
                                        R.string.orders_detail_matched_quantity_format,
                                        NumberText.trimTrailingZeros(matched.toPlainString()),
                                    ),
                                    value = resources.getString(
                                        R.string.android_home_shares_format,
                                        NumberText.trimTrailingZeros(matched.toPlainString()),
                                    ),
                                    isMonospaced = true,
                                )
                            }
                            fifoPerformance.avgEntryPrice?.let { entry ->
                                VicuCardDivider()
                                VicuMetricRow(
                                    label = resources.getString(R.string.orders_detail_avg_entry_price),
                                    value = AppFormatting.money(entry),
                                    isMonospaced = true,
                                )
                            }
                            fifoPerformance.avgExitPrice?.let { exit ->
                                VicuCardDivider()
                                VicuMetricRow(
                                    label = resources.getString(R.string.orders_detail_avg_exit_price),
                                    value = AppFormatting.money(exit),
                                    isMonospaced = true,
                                )
                            }
                        }
                    }

                    // Order Parameters Card
                    VicuSectionHeader(title = resources.getString(R.string.orders_detail_additional_details))
                    VicuCard {
                        order.quantity?.let { q ->
                            NumberParser.decimal(q)?.let { qty ->
                                VicuMetricRow(
                                    label = resources.getString(R.string.orders_detail_quantity),
                                    value = resources.getString(
                                        R.string.android_home_shares_format,
                                        NumberText.trimTrailingZeros(qty.toPlainString()),
                                    ),
                                    isMonospaced = true,
                                )
                                VicuCardDivider()
                            }
                        }
                        order.notional?.let { n ->
                            NumberParser.decimal(n)?.let { notional ->
                                VicuMetricRow(
                                    label = resources.getString(R.string.orders_detail_notional),
                                    value = AppFormatting.money(notional),
                                    isMonospaced = true,
                                )
                                VicuCardDivider()
                            }
                        }
                        order.limitPrice?.let { lp ->
                            NumberParser.decimal(lp)?.let { limit ->
                                VicuMetricRow(
                                    label = resources.getString(R.string.orders_detail_limit_price),
                                    value = AppFormatting.money(limit),
                                    isMonospaced = true,
                                )
                                VicuCardDivider()
                            }
                        }
                        order.stopPrice?.let { sp ->
                            NumberParser.decimal(sp)?.let { stop ->
                                VicuMetricRow(
                                    label = resources.getString(R.string.orders_detail_stop_price),
                                    value = AppFormatting.money(stop),
                                    isMonospaced = true,
                                )
                                VicuCardDivider()
                            }
                        }
                        order.filledAveragePrice?.let { avgStr ->
                            NumberParser.decimal(avgStr)?.let { avg ->
                                VicuMetricRow(
                                    label = resources.getString(R.string.orders_detail_average_fill_price),
                                    value = AppFormatting.money(avg),
                                    isMonospaced = true,
                                )
                                VicuCardDivider()
                            }
                        }
                        val filledQty = NumberParser.decimal(order.filledQuantity)
                        val filledAvg = NumberParser.decimal(order.filledAveragePrice)
                        if (filledQty != null && filledAvg != null && filledQty > BigDecimal.ZERO && filledAvg > BigDecimal.ZERO) {
                            VicuMetricRow(
                                label = resources.getString(R.string.orders_detail_filled_amount),
                                value = AppFormatting.money(filledQty.multiply(filledAvg)),
                                isMonospaced = true,
                            )
                            VicuCardDivider()
                        }

                        VicuMetricRow(
                            label = resources.getString(R.string.orders_detail_session),
                            value = if (order.extendedHours == true) {
                                resources.getString(R.string.orders_detail_session_extended)
                            } else {
                                resources.getString(R.string.orders_detail_session_regular)
                            },
                        )

                        OrderDisplayFormatters.positionIntentLabel(order.positionIntent, resources)?.let { intent ->
                            VicuCardDivider()
                            VicuMetricRow(
                                label = resources.getString(R.string.orders_detail_position_intent),
                                value = intent,
                            )
                        }

                        OrderDisplayFormatters.orderClassLabel(order.orderClass, resources)?.let { cls ->
                            VicuCardDivider()
                            VicuMetricRow(
                                label = resources.getString(R.string.orders_detail_order_class),
                                value = cls,
                            )
                        }

                        VicuCardDivider()
                        VicuMetricRow(
                            label = resources.getString(R.string.android_orders_detail_commission),
                            value = resources.getString(R.string.android_orders_detail_commission_zero),
                            isMonospaced = true,
                        )
                    }

                    // Linked Bracket Legs if any
                    val legs = order.legs.orEmpty()
                    if (legs.isNotEmpty()) {
                        VicuSectionHeader(title = resources.getString(R.string.orders_detail_linked_legs))
                        legs.forEach { leg ->
                            OrderSummaryListCard(
                                order = leg,
                                resources = resources,
                                onOpenDetail = { onOpenOrderDetail(leg.id) },
                            )
                        }
                    }

                    // Status Timeline Card
                    val timelineEntries = buildList {
                        OrderDisplayFormatters.fullTimestampEt(order.createdAt)?.let {
                            add(resources.getString(R.string.android_orders_timeline_created) to it)
                        }
                        OrderDisplayFormatters.fullTimestampEt(order.submittedAt)?.let {
                            add(resources.getString(R.string.android_orders_timeline_submitted) to it)
                        }
                        OrderDisplayFormatters.fullTimestampEt(order.filledAt)?.let {
                            add(resources.getString(R.string.android_orders_timeline_filled) to it)
                        }
                        OrderDisplayFormatters.fullTimestampEt(order.canceledAt)?.let {
                            add(resources.getString(R.string.android_orders_timeline_canceled) to it)
                        }
                        OrderDisplayFormatters.fullTimestampEt(order.expiredAt)?.let {
                            add(resources.getString(R.string.android_orders_timeline_expired) to it)
                        }
                        OrderDisplayFormatters.fullTimestampEt(order.replacedAt)?.let {
                            add(resources.getString(R.string.android_orders_timeline_replaced) to it)
                        }
                        OrderDisplayFormatters.fullTimestampEt(order.failedAt)?.let {
                            add(resources.getString(R.string.android_orders_timeline_failed) to it)
                        }
                    }
                    if (timelineEntries.isNotEmpty()) {
                        VicuSectionHeader(title = resources.getString(R.string.android_orders_timeline_title))
                        VicuCard {
                            timelineEntries.forEachIndexed { idx, (label, ts) ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(colors.brandText),
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = label,
                                        style = typography.rowMeta,
                                        color = colors.textSecondary,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = ts,
                                        style = typography.caption.copy(fontFeatureSettings = "tnum"),
                                        color = colors.textPrimary,
                                    )
                                }
                                if (idx < timelineEntries.lastIndex) {
                                    VicuCardDivider()
                                }
                            }
                        }
                    }

                    // Order Identifiers & Replacement Chain
                    VicuCard {
                        CopyableIdentifierRow(
                            label = resources.getString(R.string.orders_detail_order_id),
                            value = order.id,
                            onCopy = {
                                clipboard.setText(AnnotatedString(order.id))
                                toastMessage = resources.getString(
                                    R.string.android_orders_detail_copied_format,
                                    resources.getString(R.string.orders_detail_order_id),
                                )
                            },
                        )
                        order.clientOrderId?.takeIf { it.isNotBlank() }?.let { cid ->
                            VicuCardDivider()
                            CopyableIdentifierRow(
                                label = resources.getString(R.string.orders_detail_client_order_id),
                                value = cid,
                                onCopy = {
                                    clipboard.setText(AnnotatedString(cid))
                                    toastMessage = resources.getString(
                                        R.string.android_orders_detail_copied_format,
                                        resources.getString(R.string.orders_detail_client_order_id),
                                    )
                                },
                            )
                        }
                        order.replacedBy?.takeIf { it.isNotBlank() }?.let { nextId ->
                            VicuCardDivider()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(role = Role.Button) { onOpenOrderDetail(nextId) }
                                    .padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = resources.getString(R.string.orders_detail_replaced_by),
                                    style = typography.rowMeta,
                                    color = colors.textSecondary,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = nextId.take(12),
                                    style = typography.rowValue.copy(fontFamily = FontFamily.Monospace),
                                    color = colors.brandText,
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    imageVector = VicuIcons.Action.ChevronRight,
                                    contentDescription = null,
                                    tint = colors.brandText,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                        order.replaces?.takeIf { it.isNotBlank() }?.let { prevId ->
                            VicuCardDivider()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(role = Role.Button) { onOpenOrderDetail(prevId) }
                                    .padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = resources.getString(R.string.orders_detail_replaces),
                                    style = typography.rowMeta,
                                    color = colors.textSecondary,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = prevId.take(12),
                                    style = typography.rowValue.copy(fontFamily = FontFamily.Monospace),
                                    color = colors.brandText,
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    imageVector = VicuIcons.Action.ChevronRight,
                                    contentDescription = null,
                                    tint = colors.brandText,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                }

                // Bottom Action Bar when order can be modified or canceled
                if (order.hasRowActions) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.pageBackground)
                            .navigationBarsPadding()
                            .padding(horizontal = spacing.pageHorizontal, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (order.supportsPriceReplacement) {
                            VicuPrimaryButton(
                                text = resources.getString(R.string.orders_action_replace_price),
                                enabled = !isMutating,
                                onClick = {
                                    sheetErrorMessage = null
                                    showModifySheet = true
                                },
                            )
                        }
                        if (order.supportsCancellation) {
                            if (order.supportsPriceReplacement) {
                                VicuSecondaryButton(
                                    text = resources.getString(R.string.orders_action_cancel),
                                    enabled = !isMutating,
                                    onClick = {
                                        sheetErrorMessage = null
                                        showCancelSheet = true
                                    },
                                )
                            } else {
                                VicuPrimaryButton(
                                    text = resources.getString(R.string.orders_action_cancel),
                                    containerColor = colors.negative,
                                    contentColor = Color.White,
                                    enabled = !isMutating,
                                    onClick = {
                                        sheetErrorMessage = null
                                        showCancelSheet = true
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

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

    val currentOrder = resolvedOrder
    if (showModifySheet && currentOrder != null) {
        val quote = liveQuotesBySymbol[currentOrder.symbol.uppercase()]
        val demoSnap = if (isDemoMode) DemoAssetDetailFixture.demoSnapshot(currentOrder.symbol) else null
        val refPrice = quote?.effectivePrice ?: quote?.lastDone ?: demoSnap?.effectivePrice
        OrderModificationSheet(
            order = currentOrder,
            referencePrice = refPrice,
            bidPrice = demoSnap?.latestQuote?.bidPrice,
            askPrice = demoSnap?.latestQuote?.askPrice,
            isSubmitting = isMutating,
            submitErrorMessage = sheetErrorMessage,
            resources = resources,
            onSubmitReplace = { req ->
                isMutating = true
                sheetErrorMessage = null
                scope.launch {
                    val result = onReplaceOrder(currentOrder, req)
                    isMutating = false
                    result.onSuccess { replacement ->
                        showModifySheet = false
                        fetchedOrder = replacement
                        toastMessage = resources.getString(
                            R.string.orders_toast_price_replaced_format,
                            currentOrder.symbol,
                        )
                        if (replacement.id != orderId) {
                            onOpenOrderDetail(replacement.id)
                        }
                    }.onFailure { err ->
                        sheetErrorMessage = err.message ?: "Failed to modify order."
                    }
                }
            },
            onDismiss = {
                if (!isMutating) {
                    showModifySheet = false
                    sheetErrorMessage = null
                }
            },
        )
    }

    if (showCancelSheet && currentOrder != null) {
        OrderCancellationSheet(
            order = currentOrder,
            isSubmitting = isMutating,
            errorMessage = sheetErrorMessage,
            resources = resources,
            onConfirmCancel = {
                isMutating = true
                sheetErrorMessage = null
                scope.launch {
                    val result = onCancelOrder(currentOrder)
                    isMutating = false
                    result.onSuccess { updated ->
                        showCancelSheet = false
                        if (updated != null) {
                            fetchedOrder = updated
                        }
                        toastMessage = resources.getString(
                            R.string.orders_toast_cancel_requested_format,
                            currentOrder.symbol,
                        )
                    }.onFailure { err ->
                        sheetErrorMessage = err.message ?: "Failed to cancel order."
                    }
                }
            },
            onDismiss = {
                if (!isMutating) {
                    showCancelSheet = false
                    sheetErrorMessage = null
                }
            },
        )
    }
}

@Composable
private fun CopyableIdentifierRow(
    label: String,
    value: String,
    onCopy: () -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onCopy)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = typography.caption,
                color = colors.textSecondary,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = typography.rowValue.copy(fontFamily = FontFamily.Monospace),
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Icon(
            imageVector = VicuIcons.Action.Copy,
            contentDescription = label,
            tint = colors.textSecondary,
            modifier = Modifier.size(16.dp),
        )
    }
}
