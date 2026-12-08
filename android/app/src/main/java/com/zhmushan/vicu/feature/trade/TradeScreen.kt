package com.zhmushan.vicu.feature.trade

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zhmushan.vicu.R
import com.zhmushan.vicu.core.designsystem.VicuCapsuleChip
import com.zhmushan.vicu.core.designsystem.VicuCard
import com.zhmushan.vicu.core.designsystem.VicuCardDivider
import com.zhmushan.vicu.core.designsystem.VicuErrorStateView
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuPrimaryButton
import com.zhmushan.vicu.core.designsystem.VicuSegmentedControl
import com.zhmushan.vicu.core.designsystem.VicuStatusBadge
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.model.AppFormatting
import com.zhmushan.vicu.core.model.NumberText
import com.zhmushan.vicu.core.model.OrderSide
import com.zhmushan.vicu.core.model.OrderType
import com.zhmushan.vicu.core.model.TimeInForce
import com.zhmushan.vicu.core.model.TradeEnvironment
import com.zhmushan.vicu.core.model.TradeSizingMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.math.BigDecimal

/**
 * Full stock trade ticket aligned with upstream `Features/Trade/TradeView.swift`.
 * Uses custom 0ms [TradeNumericKeypad] with tap-to-focus cards and never raises the system IME.
 */
@Composable
fun TradeScreen(
    store: TradeStore,
    resources: Resources,
    onSubscribeStream: (String) -> Unit,
    onUnsubscribeStream: (String) -> Unit,
    onBack: () -> Unit,
    onOrderSubmitted: (String) -> Unit,
) {
    val state by store.state.collectAsStateWithLifecycle()
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val spacing = VicuTheme.spacing
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var showOrderTypeMenu by remember { mutableStateOf(false) }
    var confirmationSnapshot by remember { mutableStateOf<TradeOrderConfirmationSnapshot?>(null) }
    var confirmErrorMessage by remember { mutableStateOf<String?>(null) }
    var toastMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(state.normalizedSymbol) {
        store.loadContext(force = false)
    }

    DisposableEffect(state.normalizedSymbol) {
        onSubscribeStream(state.normalizedSymbol)
        onDispose {
            onUnsubscribeStream(state.normalizedSymbol)
        }
    }

    LaunchedEffect(state.fractionalAutoEnabledEventId) {
        if (state.fractionalAutoEnabledEventId > 0L) {
            toastMessage = resources.getString(R.string.trade_toast_fractional_enabled)
        }
    }

    LaunchedEffect(state.fractionalDayForcedEventId) {
        if (state.fractionalDayForcedEventId > 0L) {
            toastMessage = resources.getString(R.string.android_trade_fractional_day_forced_hint)
        }
    }

    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            delay(2_400L)
            toastMessage = null
        }
    }

    val isBuy = state.draft.side == OrderSide.BUY
    val sideTint = if (isBuy) colors.positive else colors.negative
    val sideLabel = if (isBuy) {
        resources.getString(R.string.orders_detail_side_buy)
    } else {
        resources.getString(R.string.orders_detail_side_sell)
    }

    val reviewButtonText = resources.getString(R.string.trade_simple_review_side_format, sideLabel)
    val orderTypeShortLabel = when (state.draft.orderType) {
        OrderType.MARKET -> resources.getString(R.string.orders_detail_order_type_market)
        OrderType.LIMIT -> resources.getString(R.string.orders_detail_order_type_limit)
        OrderType.STOP -> resources.getString(R.string.orders_detail_order_type_stop)
        OrderType.STOP_LIMIT -> resources.getString(R.string.orders_detail_order_type_stop_limit)
    }

    val hasEnteredAnySize = state.activeSizeText.isNotBlank()
    val firstBlockingIssue = state.validation.issues.firstOrNull()
    val canOpenConfirmation = !state.isLoadingContext &&
        !state.isSubmitting &&
        state.contextErrorMessage == null &&
        state.currentAccount != null &&
        state.currentAsset != null &&
        state.validation.canSubmit

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.pageBackground),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top bar with Back, live symbol/price context, and Order Type switcher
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
                        .padding(horizontal = 10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = resources.getString(
                                R.string.trade_limit_title_format,
                                sideLabel,
                                state.normalizedSymbol,
                            ),
                            style = typography.sectionHeader.copy(fontWeight = FontWeight.Bold),
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (state.isDemoMode) {
                            VicuStatusBadge(
                                text = resources.getString(R.string.android_demo_badge),
                                tint = colors.brandText,
                            )
                        } else if (state.environment == TradeEnvironment.LIVE) {
                            VicuStatusBadge(
                                text = "LIVE",
                                tint = colors.warning,
                            )
                        }
                    }
                    val lastPriceStr = state.lastPrice?.let {
                        AppFormatting.money(it, state.currencyCode)
                    } ?: "—"
                    Text(
                        text = resources.getString(R.string.trade_limit_market_price_format, lastPriceStr),
                        style = typography.caption.copy(fontFeatureSettings = "tnum"),
                        color = colors.textSecondary,
                        maxLines = 1,
                    )
                }

                Box {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.groupedSurface)
                            .clickable(role = Role.Button) { showOrderTypeMenu = true }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = orderTypeShortLabel,
                            style = typography.chip.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.textPrimary,
                            maxLines = 1,
                        )
                        Icon(
                            imageVector = VicuIcons.Action.ChevronDown,
                            contentDescription = null,
                            tint = colors.textSecondary,
                            modifier = Modifier.size(16.dp),
                        )
                    }

                    DropdownMenu(
                        expanded = showOrderTypeMenu,
                        onDismissRequest = { showOrderTypeMenu = false },
                        containerColor = colors.groupedSurface,
                    ) {
                        val supportedTypes = listOf(
                            OrderType.MARKET,
                            OrderType.LIMIT,
                            OrderType.STOP,
                            OrderType.STOP_LIMIT,
                        )
                        supportedTypes.forEach { orderType ->
                            val itemLabel = localizeOrderType(orderType, resources)
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = itemLabel,
                                        style = typography.rowTitle,
                                        color = if (orderType == state.draft.orderType) {
                                            colors.brandText
                                        } else {
                                            colors.textPrimary
                                        },
                                    )
                                },
                                trailingIcon = if (orderType == state.draft.orderType) {
                                    {
                                        Icon(
                                            imageVector = VicuIcons.Action.Check,
                                            contentDescription = null,
                                            tint = colors.brandText,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                } else {
                                    null
                                },
                                onClick = {
                                    showOrderTypeMenu = false
                                    store.setOrderType(orderType)
                                },
                            )
                        }
                    }
                }
            }

            if (state.contextErrorMessage != null && state.currentAccount == null) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = spacing.pageHorizontal),
                    contentAlignment = Alignment.Center,
                ) {
                    VicuErrorStateView(
                        title = resources.getString(R.string.orders_detail_error_title),
                        message = state.contextErrorMessage.orEmpty(),
                        retryLabel = resources.getString(R.string.orders_detail_retry),
                        onRetry = { store.loadContext(force = true) },
                    )
                }
            } else {
                // Scrollable ticket body above the pinned keypad & CTA
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = spacing.pageHorizontal, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    VicuSegmentedControl(
                        items = listOf(OrderSide.BUY, OrderSide.SELL),
                        selected = state.draft.side,
                        labelProvider = { side ->
                            when (side) {
                                OrderSide.BUY -> resources.getString(R.string.orders_detail_side_buy)
                                OrderSide.SELL -> resources.getString(R.string.orders_detail_side_sell)
                            }
                        },
                        onSelect = { store.setSide(it) },
                    )

                    // Primary Size Input Card (Shares or Dollars)
                    TradeSizeInputCard(
                        state = state,
                        isFocused = state.activeField == TradeInputField.SIZE,
                        sideTint = sideTint,
                        resources = resources,
                        onFocus = { store.selectActiveField(TradeInputField.SIZE) },
                        onToggleSizingMode = { store.toggleSizingMode() },
                        onClearSize = {
                            if (state.activeField != TradeInputField.SIZE) {
                                store.selectActiveField(TradeInputField.SIZE)
                            }
                            store.onKeypadKey(TradeNumberPadKey.Clear)
                        },
                    )

                    // Limit Price Card (Limit & Stop Limit)
                    if (state.draft.orderType.requiresLimitPrice) {
                        TradePriceInputCard(
                            label = resources.getString(R.string.trade_limit_price),
                            rawText = state.draft.limitPriceText,
                            deltaFraction = state.limitPriceDeltaFraction,
                            isFocused = state.activeField == TradeInputField.LIMIT_PRICE,
                            currencyCode = state.currencyCode,
                            resources = resources,
                            showBookChips = true,
                            hasBid = state.bidPrice != null,
                            hasMid = state.defaultLimitReferencePrice != null,
                            hasAsk = state.askPrice != null,
                            decreaseDesc = resources.getString(R.string.trade_limit_decrease_price),
                            increaseDesc = resources.getString(R.string.trade_limit_increase_price),
                            onFocus = { store.selectActiveField(TradeInputField.LIMIT_PRICE) },
                            onStep = { steps -> store.stepLimitPrice(steps) },
                            onFillBid = { store.fillLimitFromBid() },
                            onFillMid = { store.fillLimitFromMid() },
                            onFillAsk = { store.fillLimitFromAsk() },
                        )
                    }

                    // Stop Price Card (Stop & Stop Limit)
                    if (state.draft.orderType.requiresStopPrice) {
                        TradePriceInputCard(
                            label = resources.getString(R.string.android_trade_stop_price),
                            rawText = state.draft.stopPriceText,
                            deltaFraction = state.stopPriceDeltaFraction,
                            isFocused = state.activeField == TradeInputField.STOP_PRICE,
                            currencyCode = state.currencyCode,
                            resources = resources,
                            showBookChips = !state.draft.orderType.requiresLimitPrice,
                            hasBid = state.bidPrice != null,
                            hasMid = state.defaultLimitReferencePrice != null,
                            hasAsk = state.askPrice != null,
                            decreaseDesc = resources.getString(R.string.android_trade_decrease_stop_price),
                            increaseDesc = resources.getString(R.string.android_trade_increase_stop_price),
                            onFocus = { store.selectActiveField(TradeInputField.STOP_PRICE) },
                            onStep = { steps -> store.stepStopPrice(steps) },
                            onFillBid = {
                                store.selectActiveField(TradeInputField.STOP_PRICE)
                                store.fillLimitFromBid()
                            },
                            onFillMid = {
                                store.selectActiveField(TradeInputField.STOP_PRICE)
                                store.fillLimitFromMid()
                            },
                            onFillAsk = {
                                store.selectActiveField(TradeInputField.STOP_PRICE)
                                store.fillLimitFromAsk()
                            },
                        )
                    }

                    // Execution Options, Buying Power, Extended Hours & Margin Toggle
                    TradeExecutionOptionsCard(
                        state = state,
                        resources = resources,
                        onSelectTimeInForce = { store.setTimeInForce(it) },
                        onToggleExtendedHours = { store.setExtendedHours(it) },
                        onToggleMargin = { store.setMarginEnabled(it) },
                    )

                    // Optional Bracket TP / SL (Limit orders on Direct/Demo)
                    if (state.canUseTakeProfitStopLoss) {
                        TradeBracketCard(
                            state = state,
                            resources = resources,
                            onToggleBracket = { store.setTakeProfitStopLossEnabled(it) },
                            onFocusTakeProfit = { store.selectActiveField(TradeInputField.TAKE_PROFIT_PRICE) },
                            onFocusStopLoss = { store.selectActiveField(TradeInputField.STOP_LOSS_PRICE) },
                            onApplyTakeProfitPreset = { store.applyTakeProfitPreset(it) },
                            onApplyStopLossPreset = { store.applyStopLossPreset(it) },
                        )
                    }

                    // Inline validation or warning notice
                    val noticeMessage = when {
                        !state.statusNotice.isNullOrBlank() -> state.statusNotice
                        hasEnteredAnySize && firstBlockingIssue != null -> firstBlockingIssue.message
                        !hasEnteredAnySize && state.currentAccount?.tradingBlocked == true -> firstBlockingIssue?.message
                        state.warnings.isNotEmpty() -> state.warnings.first()
                        else -> null
                    }
                    if (!noticeMessage.isNullOrBlank()) {
                        val isErrorNotice = hasEnteredAnySize && firstBlockingIssue != null ||
                            !state.statusNotice.isNullOrBlank() ||
                            state.currentAccount?.tradingBlocked == true
                        val tint = if (isErrorNotice) colors.negative else colors.warning
                        VicuCard {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = if (isErrorNotice) VicuIcons.State.Error else VicuIcons.State.Warning,
                                    contentDescription = null,
                                    tint = tint,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = noticeMessage,
                                    style = typography.caption,
                                    color = tint,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                }
            }

            // Pinned Bottom Dock: Quick-Fills + 0ms Custom Keypad + Review CTA
            HorizontalDivider(thickness = 0.5.dp, color = colors.divider)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.pageBackground)
                    .navigationBarsPadding()
                    .padding(horizontal = spacing.pageHorizontal, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (state.activeField == TradeInputField.SIZE && state.quickFillAvailable) {
                    TradeQuickFillRow(
                        chips = state.quickFillChips,
                        activeChipId = state.activeQuickFillId,
                        currencyCode = state.currencyCode,
                        resources = resources,
                        onSelect = { chip -> store.applyQuickFill(chip) },
                    )
                }

                val decimalKeyEnabled = when (state.activeField) {
                    TradeInputField.SIZE -> state.sizingMode == TradeSizingMode.NOTIONAL ||
                        state.maxShareInputScale > 0 ||
                        state.canEnableFractionalSharesByInput
                    else -> true
                }

                TradeNumericKeypad(
                    enabled = !state.isSubmitting,
                    decimalEnabled = decimalKeyEnabled,
                    resources = resources,
                    onKeyPress = { key -> store.onKeypadKey(key) },
                )

                VicuPrimaryButton(
                    text = if (state.isSubmitting) {
                        resources.getString(R.string.trade_simple_submitting)
                    } else {
                        reviewButtonText
                    },
                    enabled = canOpenConfirmation,
                    loading = state.isSubmitting,
                    containerColor = sideTint,
                    contentColor = Color.White,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        confirmErrorMessage = null
                        confirmationSnapshot = store.buildConfirmationSnapshot()
                    },
                )
            }
        }

        // Non-blocking floating toast (fractional enabled / DAY TIF notice)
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

    val pendingSnapshot = confirmationSnapshot
    if (pendingSnapshot != null) {
        TradeOrderConfirmationSheet(
            snapshot = pendingSnapshot,
            isSubmitting = state.isSubmitting,
            submitErrorMessage = confirmErrorMessage,
            resources = resources,
            onConfirmSubmit = {
                confirmErrorMessage = null
                scope.launch {
                    when (val outcome = store.submit(pendingSnapshot)) {
                        is TradeSubmitOutcome.Success -> {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            confirmationSnapshot = null
                            onOrderSubmitted(outcome.order.id)
                        }
                        is TradeSubmitOutcome.Failure -> {
                            confirmErrorMessage = outcome.message
                        }
                    }
                }
            },
            onDismiss = {
                if (!state.isSubmitting) {
                    confirmationSnapshot = null
                    confirmErrorMessage = null
                }
            },
        )
    }
}

@Composable
private fun TradeSizeInputCard(
    state: TradeUiState,
    isFocused: Boolean,
    sideTint: Color,
    resources: Resources,
    onFocus: () -> Unit,
    onToggleSizingMode: () -> Unit,
    onClearSize: () -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val isDollars = state.sizingMode == TradeSizingMode.NOTIONAL
    val rawText = state.activeSizeText

    val formattedSize = if (rawText.isEmpty()) {
        if (isDollars) "$0" else "0"
    } else if (isDollars) {
        "$" + TradeInputFormat.formattedDisplay(rawText)
    } else {
        TradeInputFormat.formattedDisplay(rawText)
    }

    val titleLabel = if (isDollars) {
        resources.getString(R.string.trade_simple_enter_amount)
    } else {
        resources.getString(R.string.trade_limit_number_of_shares)
    }

    val secondaryEstimate = when {
        isDollars -> {
            val estQty = state.estimatedQuantity
            if (estQty != null && estQty > BigDecimal.ZERO) {
                "≈ " + resources.getString(
                    R.string.android_home_shares_format,
                    NumberText.trimTrailingZeros(estQty.toPlainString()),
                )
            } else {
                resources.getString(R.string.trade_simple_shares)
            }
        }
        else -> {
            val estNotional = state.estimatedNotional
            if (estNotional != null && estNotional > BigDecimal.ZERO) {
                "≈ ${AppFormatting.money(estNotional, state.currencyCode)}"
            } else {
                resources.getString(R.string.android_trade_confirm_estimated_total)
            }
        }
    }

    VicuCard(
        modifier = Modifier.clickable(role = Role.Button, onClick = onFocus),
        focusedBorderColor = if (isFocused) colors.brandText else null,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = titleLabel,
                style = typography.rowMeta,
                color = colors.textSecondary,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (rawText.isNotEmpty()) {
                Text(
                    text = resources.getString(R.string.android_trade_clear_input),
                    style = typography.caption.copy(fontWeight = FontWeight.Medium),
                    color = colors.textSecondary,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onClearSize)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            if (state.canToggleSizingMode) {
                VicuCapsuleChip(
                    label = if (isDollars) {
                        resources.getString(R.string.android_trade_sizing_dollars)
                    } else {
                        resources.getString(R.string.trade_simple_shares)
                    },
                    selected = false,
                    leadingIcon = VicuIcons.Action.Sort,
                    onClick = onToggleSizingMode,
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = formattedSize,
                style = typography.heroValue.copy(
                    fontSize = 34.sp,
                    lineHeight = 40.sp,
                    fontFeatureSettings = "tnum",
                ),
                color = if (rawText.isEmpty()) colors.textSecondary.copy(alpha = 0.45f) else colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (isFocused) {
                Spacer(modifier = Modifier.width(4.dp))
                TradeBlinkingCursor(tint = sideTint, height = 30.dp)
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = secondaryEstimate,
                style = typography.caption.copy(fontFeatureSettings = "tnum"),
                color = colors.textSecondary,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val execPrice = state.estimatedExecutionPrice
            if (execPrice != null) {
                val tag = when (state.estimatedExecutionPriceSource) {
                    TradeExecutionPriceSource.ASK -> resources.getString(R.string.trade_limit_ask)
                    TradeExecutionPriceSource.BID -> resources.getString(R.string.trade_limit_bid)
                    TradeExecutionPriceSource.LIMIT -> resources.getString(R.string.orders_detail_order_type_limit)
                    TradeExecutionPriceSource.STOP -> resources.getString(R.string.orders_detail_order_type_stop)
                    else -> resources.getString(R.string.trade_limit_mid)
                }
                Text(
                    text = "$tag ${AppFormatting.money(execPrice, state.currencyCode)}",
                    style = typography.caption.copy(fontFeatureSettings = "tnum"),
                    color = colors.textSecondary,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun TradePriceInputCard(
    label: String,
    rawText: String,
    deltaFraction: BigDecimal?,
    isFocused: Boolean,
    currencyCode: String,
    resources: Resources,
    showBookChips: Boolean,
    hasBid: Boolean,
    hasMid: Boolean,
    hasAsk: Boolean,
    decreaseDesc: String,
    increaseDesc: String,
    onFocus: () -> Unit,
    onStep: (Int) -> Unit,
    onFillBid: () -> Unit,
    onFillMid: () -> Unit,
    onFillAsk: () -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val haptics = LocalHapticFeedback.current

    val prefix = if (currencyCode.equals("USD", ignoreCase = true)) "$" else "$currencyCode "
    val formattedPrice = if (rawText.isEmpty()) {
        "${prefix}0.00"
    } else {
        prefix + TradeInputFormat.formattedDisplay(rawText)
    }

    VicuCard(
        modifier = Modifier.clickable(role = Role.Button, onClick = onFocus),
        focusedBorderColor = if (isFocused) colors.brandText else null,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = typography.rowMeta,
                    color = colors.textSecondary,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = formattedPrice,
                        style = typography.heroValue.copy(
                            fontSize = 24.sp,
                            lineHeight = 30.sp,
                            fontFeatureSettings = "tnum",
                        ),
                        color = if (rawText.isEmpty()) colors.textSecondary.copy(alpha = 0.45f) else colors.textPrimary,
                        maxLines = 1,
                    )
                    if (isFocused) {
                        Spacer(modifier = Modifier.width(3.dp))
                        TradeBlinkingCursor(tint = colors.brandText, height = 22.dp)
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(colors.chipMutedFill)
                        .clickable(role = Role.Button) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onFocus()
                            onStep(-1)
                        }
                        .semantics { contentDescription = decreaseDesc },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = VicuIcons.Action.Minus,
                        contentDescription = null,
                        tint = colors.textPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                }

                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(colors.chipMutedFill)
                        .clickable(role = Role.Button) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onFocus()
                            onStep(1)
                        }
                        .semantics { contentDescription = increaseDesc },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = VicuIcons.Action.Plus,
                        contentDescription = null,
                        tint = colors.textPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        if (deltaFraction != null || showBookChips) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (deltaFraction != null) {
                    val deltaColor = when {
                        deltaFraction > BigDecimal.ZERO -> colors.positive
                        deltaFraction < BigDecimal.ZERO -> colors.negative
                        else -> colors.textSecondary
                    }
                    Text(
                        text = resources.getString(
                            R.string.trade_limit_vs_market_format,
                            AppFormatting.signedPercent(deltaFraction),
                        ),
                        style = typography.caption.copy(fontFeatureSettings = "tnum"),
                        color = deltaColor,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }

                if (showBookChips) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        VicuCapsuleChip(
                            label = resources.getString(R.string.trade_limit_bid),
                            selected = false,
                            enabled = hasBid,
                            onClick = {
                                onFocus()
                                onFillBid()
                            },
                        )
                        VicuCapsuleChip(
                            label = resources.getString(R.string.trade_limit_mid),
                            selected = false,
                            enabled = hasMid,
                            onClick = {
                                onFocus()
                                onFillMid()
                            },
                        )
                        VicuCapsuleChip(
                            label = resources.getString(R.string.trade_limit_ask),
                            selected = false,
                            enabled = hasAsk,
                            onClick = {
                                onFocus()
                                onFillAsk()
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TradeExecutionOptionsCard(
    state: TradeUiState,
    resources: Resources,
    onSelectTimeInForce: (TimeInForce) -> Unit,
    onToggleExtendedHours: (Boolean) -> Unit,
    onToggleMargin: (Boolean) -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography

    val availableTifs = when (state.draft.orderType) {
        OrderType.MARKET -> listOf(TimeInForce.DAY)
        OrderType.LIMIT -> listOf(TimeInForce.DAY, TimeInForce.GTC, TimeInForce.IOC, TimeInForce.FOK)
        OrderType.STOP, OrderType.STOP_LIMIT -> listOf(TimeInForce.DAY, TimeInForce.GTC)
    }

    VicuCard {
        // Buying Power or Available Position Summary
        if (state.draft.side == OrderSide.BUY) {
            val bpLabel = if (state.isMarginEnabled || state.isClosingShortPosition) {
                resources.getString(R.string.trade_simple_margin_buying_power)
            } else {
                resources.getString(R.string.trade_simple_cash_buying_power)
            }
            val bpValue = state.effectiveBuyingPower?.let {
                AppFormatting.money(it, state.currencyCode)
            } ?: "—"
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = bpLabel,
                    style = typography.rowMeta,
                    color = colors.textSecondary,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = bpValue,
                    style = typography.rowValue.copy(fontFeatureSettings = "tnum"),
                    color = colors.textPrimary,
                )
            }
        } else {
            val availValue = resources.getString(
                R.string.android_home_shares_format,
                NumberText.trimTrailingZeros(state.availableSellQuantity.toPlainString()),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = resources.getString(R.string.trade_simple_available_position),
                    style = typography.rowMeta,
                    color = colors.textSecondary,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = availValue,
                    style = typography.rowValue.copy(fontFeatureSettings = "tnum"),
                    color = colors.textPrimary,
                )
            }
        }

        // Time in Force selector
        if (availableTifs.size > 1) {
            Spacer(modifier = Modifier.height(10.dp))
            VicuCardDivider()
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = resources.getString(R.string.trade_limit_time_in_force),
                    style = typography.rowMeta,
                    color = colors.textSecondary,
                )
                Spacer(modifier = Modifier.width(12.dp))
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                ) {
                    availableTifs.forEach { tif ->
                        VicuCapsuleChip(
                            label = localizeTimeInForce(tif, resources),
                            selected = state.draft.timeInForce == tif,
                            onClick = { onSelectTimeInForce(tif) },
                        )
                    }
                }
            }
        }

        // Extended Hours toggle
        if (state.canUseExtendedHours) {
            Spacer(modifier = Modifier.height(10.dp))
            VicuCardDivider()
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = resources.getString(R.string.trade_limit_extended_hours),
                        style = typography.rowMeta,
                        color = colors.textPrimary,
                    )
                    if (state.draft.orderType == OrderType.MARKET) {
                        Text(
                            text = resources.getString(R.string.android_trade_extended_hours_protective_hint),
                            style = typography.caption,
                            color = colors.textSecondary,
                        )
                    }
                }
                Switch(
                    checked = state.draft.extendedHours,
                    onCheckedChange = onToggleExtendedHours,
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = colors.brand,
                        checkedThumbColor = colors.brandForeground,
                    ),
                )
            }
        }

        // Margin / Short Sell opt-in toggle
        if (state.canToggleMarginMode) {
            Spacer(modifier = Modifier.height(10.dp))
            VicuCardDivider()
            Spacer(modifier = Modifier.height(8.dp))
            val marginLabel = if (state.draft.side == OrderSide.BUY) {
                resources.getString(R.string.trade_margin_toggle_buy)
            } else {
                resources.getString(R.string.trade_margin_toggle_sell)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = marginLabel,
                    style = typography.rowMeta,
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = state.isMarginEnabled,
                    onCheckedChange = onToggleMargin,
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = colors.warning,
                        checkedThumbColor = Color.White,
                    ),
                )
            }
        }
    }
}

@Composable
private fun TradeBracketCard(
    state: TradeUiState,
    resources: Resources,
    onToggleBracket: (Boolean) -> Unit,
    onFocusTakeProfit: () -> Unit,
    onFocusStopLoss: () -> Unit,
    onApplyTakeProfitPreset: (BigDecimal) -> Unit,
    onApplyStopLossPreset: (BigDecimal) -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val tpPresets = listOf(BigDecimal("0.05"), BigDecimal("0.10"), BigDecimal("0.20"))
    val slPresets = listOf(BigDecimal("0.03"), BigDecimal("0.05"), BigDecimal("0.10"))

    VicuCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = resources.getString(R.string.trade_limit_take_profit_stop_loss),
                    style = typography.rowTitle,
                    color = colors.textPrimary,
                )
                Text(
                    text = resources.getString(R.string.trade_limit_take_profit_stop_loss_hint),
                    style = typography.caption,
                    color = colors.textSecondary,
                )
            }
            Switch(
                checked = state.draft.takeProfitStopLossEnabled,
                onCheckedChange = onToggleBracket,
                colors = SwitchDefaults.colors(
                    checkedTrackColor = colors.brand,
                    checkedThumbColor = colors.brandForeground,
                ),
            )
        }

        if (state.draft.takeProfitStopLossEnabled) {
            Spacer(modifier = Modifier.height(10.dp))
            VicuCardDivider()
            Spacer(modifier = Modifier.height(10.dp))

            // Take Profit leg
            val tpFocused = state.activeField == TradeInputField.TAKE_PROFIT_PRICE
            val prefix = if (state.currencyCode.equals("USD", ignoreCase = true)) "$" else "${state.currencyCode} "
            VicuCard(
                modifier = Modifier.clickable(role = Role.Button, onClick = onFocusTakeProfit),
                focusedBorderColor = if (tpFocused) colors.positive else null,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = resources.getString(R.string.trade_limit_take_profit_price),
                        style = typography.caption,
                        color = colors.textSecondary,
                        modifier = Modifier.weight(1f),
                    )
                    state.estimatedTakeProfitPnL?.let { pnl ->
                        Text(
                            text = AppFormatting.signedMoney(pnl, state.currencyCode),
                            style = typography.caption.copy(fontFeatureSettings = "tnum"),
                            color = if (pnl >= BigDecimal.ZERO) colors.positive else colors.negative,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (state.draft.takeProfitPriceText.isBlank()) {
                            resources.getString(R.string.trade_limit_optional_price_placeholder)
                        } else {
                            prefix + TradeInputFormat.formattedDisplay(state.draft.takeProfitPriceText)
                        },
                        style = typography.rowTitle.copy(fontFeatureSettings = "tnum"),
                        color = if (state.draft.takeProfitPriceText.isBlank()) {
                            colors.textSecondary.copy(alpha = 0.55f)
                        } else {
                            colors.textPrimary
                        },
                    )
                    if (tpFocused) {
                        Spacer(modifier = Modifier.width(3.dp))
                        TradeBlinkingCursor(tint = colors.positive, height = 18.dp)
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    tpPresets.forEach { pct ->
                        val signPrefix = if (state.draft.side == OrderSide.BUY) "+" else "-"
                        val pctText = pct.multiply(BigDecimal("100")).toInt()
                        VicuCapsuleChip(
                            label = "$signPrefix$pctText%",
                            selected = false,
                            onClick = {
                                onFocusTakeProfit()
                                onApplyTakeProfitPreset(pct)
                            },
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Stop Loss leg
            val slFocused = state.activeField == TradeInputField.STOP_LOSS_PRICE
            VicuCard(
                modifier = Modifier.clickable(role = Role.Button, onClick = onFocusStopLoss),
                focusedBorderColor = if (slFocused) colors.negative else null,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = resources.getString(R.string.trade_limit_stop_loss_price),
                        style = typography.caption,
                        color = colors.textSecondary,
                        modifier = Modifier.weight(1f),
                    )
                    state.estimatedStopLossPnL?.let { pnl ->
                        Text(
                            text = AppFormatting.signedMoney(pnl, state.currencyCode),
                            style = typography.caption.copy(fontFeatureSettings = "tnum"),
                            color = if (pnl >= BigDecimal.ZERO) colors.positive else colors.negative,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (state.draft.stopLossPriceText.isBlank()) {
                            resources.getString(R.string.trade_limit_optional_price_placeholder)
                        } else {
                            prefix + TradeInputFormat.formattedDisplay(state.draft.stopLossPriceText)
                        },
                        style = typography.rowTitle.copy(fontFeatureSettings = "tnum"),
                        color = if (state.draft.stopLossPriceText.isBlank()) {
                            colors.textSecondary.copy(alpha = 0.55f)
                        } else {
                            colors.textPrimary
                        },
                    )
                    if (slFocused) {
                        Spacer(modifier = Modifier.width(3.dp))
                        TradeBlinkingCursor(tint = colors.negative, height = 18.dp)
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    slPresets.forEach { pct ->
                        val signPrefix = if (state.draft.side == OrderSide.BUY) "-" else "+"
                        val pctText = pct.multiply(BigDecimal("100")).toInt()
                        VicuCapsuleChip(
                            label = "$signPrefix$pctText%",
                            selected = false,
                            onClick = {
                                onFocusStopLoss()
                                onApplyStopLossPreset(pct)
                            },
                        )
                    }
                }
            }

            state.takeProfitStopLossRiskRewardRatio?.let { ratio ->
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = resources.getString(R.string.trade_limit_risk_reward_ratio),
                        style = typography.caption,
                        color = colors.textSecondary,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "1 : ${NumberText.trimTrailingZeros(ratio.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString())}",
                        style = typography.caption.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = colors.textPrimary,
                    )
                }
            }
        }
    }
}
