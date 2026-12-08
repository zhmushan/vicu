package com.zhmushan.vicu.feature.options

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zhmushan.vicu.R
import com.zhmushan.vicu.core.charts.OptionPayoffChartCard
import com.zhmushan.vicu.core.designsystem.VicuCapsuleChip
import com.zhmushan.vicu.core.designsystem.VicuCard
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuPrimaryButton
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.model.AlpacaOptionContractType
import com.zhmushan.vicu.core.model.AppFormatting
import com.zhmushan.vicu.core.model.NumberText
import com.zhmushan.vicu.core.model.OptionFormatting
import com.zhmushan.vicu.core.model.OrderPositionIntent
import com.zhmushan.vicu.core.model.OrderSide
import com.zhmushan.vicu.feature.trade.TradeBlinkingCursor
import com.zhmushan.vicu.feature.trade.TradeNumberPadKey
import com.zhmushan.vicu.feature.trade.TradeNumericKeypad
import com.zhmushan.vicu.feature.trade.TradeSubmitOutcome
import kotlinx.coroutines.launch
import java.math.BigDecimal

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OptionTradeScreen(
    store: OptionTradeStore,
    onNavigateBack: () -> Unit,
    onOrderSubmitted: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by store.state.collectAsStateWithLifecycle()
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val spacing = VicuTheme.spacing
    val resources = LocalContext.current.resources
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var hasInteracted by remember(state.contractSymbol) { mutableStateOf(false) }

    LaunchedEffect(state.draft.quantityText) {
        if (state.draft.quantityText.isNotEmpty()) {
            hasInteracted = true
        }
    }

    val validation = remember(state) { store.validation() }
    val sideTint = if (state.intent.side == OrderSide.BUY) colors.positive else colors.negative
    val contractUnit = stringResource(R.string.trade_option_contract_unit)
    val desc = state.descriptor
    val titleText = "${desc.underlyingSymbol} ${desc.strikeText} ${desc.typeText}"
    val subtitleText = "${stringResource(R.string.trade_option_expiration_format, desc.expirationText)} · ${desc.dteText()}"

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
                            text = titleText,
                            style = typography.sectionHeader.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = subtitleText,
                            style = typography.withTabularNumbers(typography.caption),
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = spacing.pageHorizontal, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Position Intent Selector
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    store.availableIntents.forEach { intent ->
                        VicuCapsuleChip(
                            label = optionIntentLabel(intent, resources),
                            selected = state.intent == intent,
                            onClick = { store.selectIntent(intent) },
                        )
                    }
                }

                // Contracts Input Card
                val contractsFocused = state.activeField == OptionTradeInputField.CONTRACTS
                VicuCard(
                    modifier = Modifier.clickable(role = Role.Button) {
                        store.selectActiveField(OptionTradeInputField.CONTRACTS)
                    },
                    focusedBorderColor = if (contractsFocused) sideTint else null,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(R.string.trade_option_contracts),
                            style = typography.rowMeta,
                            color = colors.textSecondary,
                        )
                        Text(
                            text = stringResource(R.string.trade_option_multiplier_value),
                            style = typography.caption,
                            color = colors.textSecondary,
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = state.draft.quantityText.ifBlank { "0" },
                            style = typography.withTabularNumbers(typography.heroValue),
                            color = if (state.draft.quantityText.isBlank()) {
                                colors.textSecondary.copy(alpha = 0.45f)
                            } else {
                                colors.textPrimary
                            },
                        )
                        if (contractsFocused) {
                            Spacer(modifier = Modifier.width(3.dp))
                            TradeBlinkingCursor(tint = sideTint, height = 30.dp)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = contractUnit,
                            style = typography.heroLabel,
                            color = colors.textSecondary,
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    val availabilityText = when (state.intent) {
                        OrderPositionIntent.SELL_TO_CLOSE ->
                            "${stringResource(R.string.trade_option_long_available)}: ${NumberText.trimTrailingZeros(state.longContractsAvailable.toPlainString())}"
                        OrderPositionIntent.BUY_TO_CLOSE ->
                            "${stringResource(R.string.trade_option_short_available)}: ${NumberText.trimTrailingZeros(state.shortContractsAvailable.toPlainString())}"
                        OrderPositionIntent.SELL_TO_OPEN if desc.type == AlpacaOptionContractType.CALL ->
                            "${stringResource(R.string.trade_option_shares_available)}: ${NumberText.trimTrailingZeros(state.underlyingSharesAvailable.toPlainString())}"
                        else ->
                            "${stringResource(R.string.trade_option_buying_power)}: ${AppFormatting.money(state.effectiveOptionsBuyingPower, state.currencyCode)}"
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = availabilityText,
                            style = typography.withTabularNumbers(typography.caption),
                            color = colors.textSecondary,
                        )
                        val notionalText = state.estimatedNotional?.let {
                            "≈ ${AppFormatting.money(it, state.currencyCode)}"
                        } ?: "${stringResource(R.string.android_options_notional_label)} --"
                        Text(
                            text = notionalText,
                            style = typography.withTabularNumbers(typography.caption.copy(fontWeight = FontWeight.SemiBold)),
                            color = colors.textPrimary,
                        )
                    }
                }

                // Limit Price Card
                val priceFocused = state.activeField == OptionTradeInputField.LIMIT_PRICE
                VicuCard(
                    modifier = Modifier.clickable(role = Role.Button) {
                        store.selectActiveField(OptionTradeInputField.LIMIT_PRICE)
                    },
                    focusedBorderColor = if (priceFocused) sideTint else null,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(R.string.trade_limit_price),
                            style = typography.rowMeta,
                            color = colors.textSecondary,
                        )
                        state.limitPriceDeltaFraction?.let { frac ->
                            Text(
                                text = resources.getString(
                                    R.string.trade_limit_vs_market_format,
                                    AppFormatting.signedPercent(frac),
                                ),
                                style = typography.withTabularNumbers(typography.caption),
                                color = colors.textSecondary,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "$${state.draft.limitPriceText.ifBlank { "0.00" }}",
                                style = typography.withTabularNumbers(typography.heroValue.copy(fontSize = 26.sp)),
                                color = colors.textPrimary,
                            )
                            if (priceFocused) {
                                Spacer(modifier = Modifier.width(3.dp))
                                TradeBlinkingCursor(tint = sideTint, height = 24.dp)
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StepPriceButton(
                                symbol = "−",
                                contentDesc = stringResource(R.string.trade_limit_decrease_price),
                                onClick = { store.stepLimitPrice(-1) },
                            )
                            StepPriceButton(
                                symbol = "+",
                                contentDesc = stringResource(R.string.trade_limit_increase_price),
                                onClick = { store.stepLimitPrice(+1) },
                            )
                        }
                    }

                    if (state.bidPrice != null || state.midPrice != null || state.askPrice != null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            state.bidPrice?.let { bid ->
                                VicuCapsuleChip(
                                    label = "${stringResource(R.string.trade_limit_bid)} ${OptionFormatting.optionMoney(bid, state.currencyCode)}",
                                    selected = false,
                                    onClick = { store.applyLimitPreset(bid) },
                                )
                            }
                            state.midPrice?.let { mid ->
                                VicuCapsuleChip(
                                    label = "${stringResource(R.string.trade_limit_mid)} ${OptionFormatting.optionMoney(mid, state.currencyCode)}",
                                    selected = false,
                                    onClick = { store.applyLimitPreset(mid) },
                                )
                            }
                            state.askPrice?.let { ask ->
                                VicuCapsuleChip(
                                    label = "${stringResource(R.string.trade_limit_ask)} ${OptionFormatting.optionMoney(ask, state.currencyCode)}",
                                    selected = false,
                                    onClick = { store.applyLimitPreset(ask) },
                                )
                            }
                        }
                    }
                }

                // Live Payoff Preview Chart (for BTO / STO)
                state.payoffSpec?.let { spec ->
                    OptionPayoffChartCard(
                        spec = spec,
                        underlyingSymbol = desc.underlyingSymbol,
                        labels = rememberOptionPayoffLabels(desc.underlyingSymbol),
                    )
                }

                // Validation Banner
                val visibleError = state.submitErrorMessage
                    ?: if (hasInteracted || state.requestedContracts != null) validation.issues.firstOrNull()?.message else null
                if (!visibleError.isNullOrBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.negative.copy(alpha = 0.10f))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = VicuIcons.State.Error,
                            contentDescription = null,
                            tint = colors.negative,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = visibleError,
                            style = typography.caption,
                            color = colors.negative,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // Pinned Bottom Keypad + Review CTA
            HorizontalDivider(thickness = 0.5.dp, color = colors.divider)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.pageBackground)
                    .navigationBarsPadding()
                    .padding(horizontal = spacing.pageHorizontal, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (state.activeField == OptionTradeInputField.CONTRACTS && state.maxContractsAvailable > 0) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(
                            "25%" to BigDecimal("0.25"),
                            "50%" to BigDecimal("0.50"),
                            "75%" to BigDecimal("0.75"),
                            stringResource(R.string.trade_simple_max) to BigDecimal.ONE,
                        ).forEach { (label, fraction) ->
                            VicuCapsuleChip(
                                label = label,
                                selected = false,
                                onClick = {
                                    hasInteracted = true
                                    store.applyQuickPercent(fraction)
                                },
                            )
                        }
                    }
                }

                TradeNumericKeypad(
                    enabled = !state.isSubmitting,
                    decimalEnabled = state.activeField == OptionTradeInputField.LIMIT_PRICE,
                    resources = resources,
                    onKeyPress = { key ->
                        hasInteracted = true
                        store.pressKeypad(key)
                    },
                )

                val ctaLabel = when {
                    state.isSubmitting -> stringResource(R.string.trade_simple_submitting)
                    state.intent.side == OrderSide.BUY -> stringResource(R.string.android_options_review_buy)
                    else -> stringResource(R.string.android_options_review_sell)
                }

                VicuPrimaryButton(
                    text = ctaLabel,
                    enabled = validation.canSubmit && !state.isSubmitting,
                    loading = state.isSubmitting,
                    containerColor = sideTint,
                    contentColor = Color.White,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        hasInteracted = true
                        store.openReviewSheet()
                    },
                )
            }
        }
    }

    state.reviewSnapshot?.let { review ->
        OptionTradeConfirmationSheet(
            snapshot = review,
            isSubmitting = state.isSubmitting,
            submitErrorMessage = state.submitErrorMessage,
            onDismiss = store::dismissReviewSheet,
            onConfirmSubmit = {
                scope.launch {
                    when (val outcome = store.confirmAndSubmitAwait()) {
                        is TradeSubmitOutcome.Success -> {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onOrderSubmitted(outcome.order.id)
                        }
                        is TradeSubmitOutcome.Failure -> Unit
                    }
                }
            },
        )
    }
}

@Composable
private fun StepPriceButton(
    symbol: String,
    contentDesc: String,
    onClick: () -> Unit,
) {
    val colors = VicuTheme.colors
    Surface(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        shape = CircleShape,
        color = colors.chipMutedFill,
        border = BorderStroke(0.5.dp, colors.divider),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = symbol,
                style = VicuTheme.typography.sectionHeader,
                color = colors.textPrimary,
            )
        }
    }
}
