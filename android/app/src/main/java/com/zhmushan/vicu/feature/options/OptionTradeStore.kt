package com.zhmushan.vicu.feature.options

import android.content.res.Resources
import com.zhmushan.vicu.R
import com.zhmushan.vicu.core.charts.OptionPayoffSide
import com.zhmushan.vicu.core.charts.OptionPayoffSpec
import com.zhmushan.vicu.core.model.AlpacaAccount
import com.zhmushan.vicu.core.model.AlpacaOptionContractType
import com.zhmushan.vicu.core.model.AlpacaOptionSnapshot
import com.zhmushan.vicu.core.model.AlpacaOrder
import com.zhmushan.vicu.core.model.AlpacaPosition
import com.zhmushan.vicu.core.model.BigDecimalMath
import com.zhmushan.vicu.core.model.NumberParser
import com.zhmushan.vicu.core.model.NumberText
import com.zhmushan.vicu.core.model.OptionContractDescriptor
import com.zhmushan.vicu.core.model.OrderDraft
import com.zhmushan.vicu.core.model.OrderDraftError
import com.zhmushan.vicu.core.model.OrderPositionIntent
import com.zhmushan.vicu.core.model.OrderSide
import com.zhmushan.vicu.core.model.OrderSizingValidator
import com.zhmushan.vicu.core.model.OrderType
import com.zhmushan.vicu.core.model.OrderValidationIssue
import com.zhmushan.vicu.core.model.OrderValidationIssueKind
import com.zhmushan.vicu.core.model.OrderValidationResult
import com.zhmushan.vicu.core.model.TimeInForce
import com.zhmushan.vicu.core.model.TradeEnvironment
import com.zhmushan.vicu.feature.trade.TradeNumberPadKey
import com.zhmushan.vicu.feature.trade.TradeSubmitOutcome
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.UUID

enum class OptionTradeInputField {
    CONTRACTS,
    LIMIT_PRICE,
}

data class OptionOrderConfirmationSnapshot(
    val clientOrderId: String,
    val order: OrderDraft,
    val contractSymbol: String,
    val descriptor: OptionContractDescriptor,
    val intent: OrderPositionIntent,
    val requestedContracts: Int,
    val limitPrice: BigDecimal,
    val estimatedNotional: BigDecimal,
    val currencyCode: String,
    val environment: TradeEnvironment,
    val isDemoMode: Boolean,
    val payoffSpec: OptionPayoffSpec?,
)

data class OptionTradeUiState(
    val contractSymbol: String,
    val descriptor: OptionContractDescriptor,
    val draft: OrderDraft,
    val intent: OrderPositionIntent,
    val activeField: OptionTradeInputField = OptionTradeInputField.CONTRACTS,
    val account: AlpacaAccount? = null,
    val optionPosition: AlpacaPosition? = null,
    val underlyingPosition: AlpacaPosition? = null,
    val underlyingSpotPrice: BigDecimal? = null,
    val snapshot: AlpacaOptionSnapshot? = null,
    val environment: TradeEnvironment = TradeEnvironment.PAPER,
    val isDemoMode: Boolean = false,
    val isSubmitting: Boolean = false,
    val submitErrorMessage: String? = null,
    val statusMessage: String? = null,
    val reviewSnapshot: OptionOrderConfirmationSnapshot? = null,
) {
    val currencyCode: String
        get() = account?.currency?.takeIf { it.isNotBlank() } ?: "USD"

    val optionsTradingLevel: Int
        get() = account?.optionsTradingLevel ?: 0

    val optionsApprovedLevel: Int
        get() = account?.optionsApprovedLevel ?: 0

    val bidPrice: BigDecimal?
        get() = snapshot?.bidPrice?.takeIf { it > BigDecimal.ZERO }

    val askPrice: BigDecimal?
        get() = snapshot?.askPrice?.takeIf { it > BigDecimal.ZERO }

    val midPrice: BigDecimal?
        get() = snapshot?.midPrice?.takeIf { it > BigDecimal.ZERO }

    val lastPrice: BigDecimal?
        get() = snapshot?.lastPrice?.takeIf { it > BigDecimal.ZERO }

    val marketReferencePrice: BigDecimal?
        get() = midPrice ?: lastPrice ?: askPrice ?: bidPrice

    val defaultLimitReferencePrice: BigDecimal?
        get() = when (intent.side) {
            OrderSide.BUY -> askPrice ?: midPrice ?: lastPrice ?: bidPrice
            OrderSide.SELL -> bidPrice ?: midPrice ?: lastPrice ?: askPrice
        }

    val limitPrice: BigDecimal?
        get() = NumberParser.decimal(OrderDraft.normalizeLocaleDecimalText(draft.limitPriceText))
            ?.takeIf { it > BigDecimal.ZERO }

    val limitPriceDeltaFraction: BigDecimal?
        get() {
            val limit = limitPrice ?: return null
            val ref = marketReferencePrice ?: return null
            return BigDecimalMath.fractionalChange(limit, ref)
        }

    val requestedContracts: Int?
        get() {
            val cleaned = draft.quantityText.trim()
            if (cleaned.isEmpty() || !cleaned.all { it in '0'..'9' }) return null
            val parsed = cleaned.toIntOrNull() ?: return null
            return parsed.takeIf { it > 0 }
        }

    val estimatedNotional: BigDecimal?
        get() {
            val count = requestedContracts ?: return null
            val price = limitPrice ?: return null
            return BigDecimal(count)
                .multiply(price)
                .multiply(OptionTradeStore.CONTRACT_MULTIPLIER)
                .setScale(2, RoundingMode.HALF_UP)
        }

    val cashOptionsBuyingPower: BigDecimal?
        get() {
            val acc = account ?: return null
            val totalBp = acc.buyingPowerDecimal
            val bounds = listOfNotNull(
                NumberParser.decimal(acc.optionsBuyingPower),
                acc.nonMarginableBuyingPowerDecimal,
                acc.cashDecimal,
            )
            val minBound = bounds.minOrNull()
            return when {
                minBound != null && totalBp != null -> minBound.min(totalBp).max(BigDecimal.ZERO)
                minBound != null -> minBound.max(BigDecimal.ZERO)
                else -> totalBp?.max(BigDecimal.ZERO)
            }
        }

    val closingOptionsBuyingPower: BigDecimal?
        get() = NumberParser.decimal(account?.optionsBuyingPower)?.max(BigDecimal.ZERO) ?: cashOptionsBuyingPower

    val effectiveOptionsBuyingPower: BigDecimal?
        get() = if (intent == OrderPositionIntent.BUY_TO_CLOSE) closingOptionsBuyingPower else cashOptionsBuyingPower

    val availableOptionQuantity: BigDecimal
        get() = optionPosition?.quantityAvailableDecimal
            ?: optionPosition?.quantityDecimal
            ?: BigDecimal.ZERO

    val longContractsAvailable: BigDecimal
        get() = availableOptionQuantity.max(BigDecimal.ZERO)

    val shortContractsAvailable: BigDecimal
        get() = availableOptionQuantity.negate().max(BigDecimal.ZERO)

    val underlyingSharesAvailable: BigDecimal
        get() = (underlyingPosition?.quantityAvailableDecimal
            ?: underlyingPosition?.quantityDecimal
            ?: BigDecimal.ZERO).max(BigDecimal.ZERO)

    val maxContractsAvailable: Int
        get() = when (intent) {
            OrderPositionIntent.BUY_TO_OPEN -> {
                val bp = effectiveOptionsBuyingPower
                val price = limitPrice ?: defaultLimitReferencePrice
                if (bp == null || price == null || price <= BigDecimal.ZERO) {
                    0
                } else {
                    val costPerContract = price.multiply(OptionTradeStore.CONTRACT_MULTIPLIER)
                    if (costPerContract <= BigDecimal.ZERO) 0 else bp.divideToIntegralValue(costPerContract).toInt().coerceAtLeast(0)
                }
            }
            OrderPositionIntent.SELL_TO_CLOSE -> longContractsAvailable.toBigInteger().toInt().coerceAtLeast(0)
            OrderPositionIntent.BUY_TO_CLOSE -> {
                val shortMax = shortContractsAvailable.toBigInteger().toInt().coerceAtLeast(0)
                val bp = effectiveOptionsBuyingPower
                val price = limitPrice ?: defaultLimitReferencePrice
                if (shortMax <= 0) {
                    0
                } else if (bp != null && price != null && price > BigDecimal.ZERO) {
                    val costPerContract = price.multiply(OptionTradeStore.CONTRACT_MULTIPLIER)
                    val bpMax = if (costPerContract > BigDecimal.ZERO) {
                        bp.divideToIntegralValue(costPerContract).toInt().coerceAtLeast(0)
                    } else {
                        0
                    }
                    minOf(shortMax, bpMax)
                } else {
                    shortMax
                }
            }
            OrderPositionIntent.SELL_TO_OPEN -> when (descriptor.type) {
                AlpacaOptionContractType.PUT -> {
                    val bp = effectiveOptionsBuyingPower
                    val strike = descriptor.strike?.takeIf { it > BigDecimal.ZERO }
                    if (bp == null || strike == null) 0 else {
                        val reqPerContract = strike.multiply(OptionTradeStore.CONTRACT_MULTIPLIER)
                        bp.divideToIntegralValue(reqPerContract).toInt().coerceAtLeast(0)
                    }
                }
                AlpacaOptionContractType.CALL -> {
                    underlyingSharesAvailable
                        .divideToIntegralValue(OptionTradeStore.CONTRACT_MULTIPLIER)
                        .toInt()
                        .coerceAtLeast(0)
                }
                null -> 0
            }
        }

    val payoffSpec: OptionPayoffSpec?
        get() {
            if (intent != OrderPositionIntent.BUY_TO_OPEN && intent != OrderPositionIntent.SELL_TO_OPEN) {
                return null
            }
            val contractType = descriptor.type ?: return null
            val strike = descriptor.strike?.takeIf { it > BigDecimal.ZERO } ?: return null
            val premium = (limitPrice ?: defaultLimitReferencePrice)?.takeIf { it > BigDecimal.ZERO } ?: return null
            val contracts = requestedContracts ?: 1
            val isPreview = requestedContracts == null
            val side = if (intent.side == OrderSide.BUY) OptionPayoffSide.LONG else OptionPayoffSide.SHORT
            return OptionPayoffSpec(
                contractType = contractType,
                side = side,
                strike = strike,
                premium = premium,
                contracts = contracts,
                multiplier = OptionTradeStore.CONTRACT_MULTIPLIER,
                underlyingPrice = underlyingSpotPrice,
                currencyCode = currencyCode,
                isSimulatedPreview = isPreview,
            )
        }
}

/**
 * Option trade ticket state machine & institution-grade validator matching upstream
 * `Features/OptionDetail/OptionTradeView.swift` (`OptionTradeStore`):
 * - Integer contracts only (fractions forbidden)
 * - Fixed `LIMIT` + `DAY` execution (`extendedHours = false`)
 * - 100x contract multiplier
 * - Options level 1/2, Cash-Secured Put (CSP), Covered Call, Buy-to-Close & Sell-to-Close guardrails
 */
class OptionTradeStore(
    contractSymbol: String,
    initialSide: OrderSide,
    initialLimitPrice: BigDecimal? = null,
    initialUnderlyingPrice: BigDecimal? = null,
    initialSnapshot: AlpacaOptionSnapshot? = null,
    initialAccount: AlpacaAccount? = null,
    initialOptionPosition: AlpacaPosition? = null,
    initialUnderlyingPosition: AlpacaPosition? = null,
    environment: TradeEnvironment = TradeEnvironment.PAPER,
    isDemoMode: Boolean = false,
    private val resources: Resources? = null,
    private val submitHandler: suspend (
        wireDraft: OrderDraft,
        clientOrderId: String,
        referencePrice: BigDecimal?,
        environment: TradeEnvironment,
    ) -> AlpacaOrder,
    private val scope: CoroutineScope,
) {
    private val normalizedSymbol = contractSymbol.trim().uppercase()
    private val descriptor = OptionContractDescriptor.parse(normalizedSymbol)

    private val _state = MutableStateFlow(
        createInitialState(
            contractSymbol = normalizedSymbol,
            descriptor = descriptor,
            initialSide = initialSide,
            initialLimitPrice = initialLimitPrice,
            initialUnderlyingPrice = initialUnderlyingPrice,
            initialSnapshot = initialSnapshot,
            initialAccount = initialAccount,
            initialOptionPosition = initialOptionPosition,
            initialUnderlyingPosition = initialUnderlyingPosition,
            environment = environment,
            isDemoMode = isDemoMode,
        ),
    )
    val state: StateFlow<OptionTradeUiState> = _state.asStateFlow()

    val availableIntents: List<OrderPositionIntent> = listOf(
        OrderPositionIntent.BUY_TO_OPEN,
        OrderPositionIntent.SELL_TO_OPEN,
        OrderPositionIntent.SELL_TO_CLOSE,
        OrderPositionIntent.BUY_TO_CLOSE,
    )

    fun selectIntent(intent: OrderPositionIntent) {
        _state.update { cur ->
            val updatedDraft = cur.draft.copy(
                side = intent.side,
                positionIntent = intent,
                orderType = OrderType.LIMIT,
                timeInForce = TimeInForce.DAY,
                extendedHours = false,
                notionalText = "",
            )
            cur.copy(
                intent = intent,
                draft = fillDefaultLimitIfEmpty(updatedDraft, cur.copy(intent = intent)),
                submitErrorMessage = null,
                statusMessage = null,
            )
        }
    }

    fun selectActiveField(field: OptionTradeInputField) {
        _state.update { it.copy(activeField = field, submitErrorMessage = null) }
    }

    fun applyQuickPercent(fraction: BigDecimal) {
        val cur = _state.value
        val maxQty = cur.maxContractsAvailable
        if (maxQty <= 0) return
        val scaled = BigDecimal(maxQty)
            .multiply(fraction)
            .setScale(0, RoundingMode.DOWN)
            .toInt()
            .coerceAtLeast(1)
            .coerceAtMost(maxQty)
        _state.update {
            it.copy(
                activeField = OptionTradeInputField.CONTRACTS,
                draft = it.draft.copy(quantityText = scaled.toString()),
                submitErrorMessage = null,
            )
        }
    }

    fun applyLimitPreset(price: BigDecimal) {
        if (price <= BigDecimal.ZERO) return
        val formatted = OrderSizingValidator.apiPriceString(price)
        _state.update {
            it.copy(
                activeField = OptionTradeInputField.LIMIT_PRICE,
                draft = it.draft.copy(limitPriceText = formatted),
                submitErrorMessage = null,
            )
        }
    }

    fun stepLimitPrice(deltaSteps: Int) {
        val cur = _state.value
        val current = cur.limitPrice ?: cur.defaultLimitReferencePrice ?: BigDecimal("0.05")
        val next = OrderSizingValidator.stepPrice(current, deltaSteps).max(BigDecimal("0.01"))
        applyLimitPriceText(OrderSizingValidator.apiPriceString(next))
    }

    private fun applyLimitPriceText(text: String) {
        _state.update {
            it.copy(
                draft = it.draft.copy(limitPriceText = text),
                submitErrorMessage = null,
            )
        }
    }

    fun pressKeypad(key: TradeNumberPadKey) {
        val cur = _state.value
        when (cur.activeField) {
            OptionTradeInputField.CONTRACTS -> {
                val updated = applyIntegerKey(cur.draft.quantityText, key)
                _state.update {
                    it.copy(
                        draft = it.draft.copy(quantityText = updated),
                        submitErrorMessage = null,
                    )
                }
            }
            OptionTradeInputField.LIMIT_PRICE -> {
                val updated = applyDecimalKey(cur.draft.limitPriceText, key, maxDecimals = 2)
                applyLimitPriceText(updated)
            }
        }
    }

    fun updateAccountContext(
        account: AlpacaAccount?,
        optionPosition: AlpacaPosition?,
        underlyingPosition: AlpacaPosition?,
        underlyingSpotPrice: BigDecimal?,
        snapshot: AlpacaOptionSnapshot? = null,
    ) {
        _state.update { cur ->
            val merged = cur.copy(
                account = account ?: cur.account,
                optionPosition = optionPosition,
                underlyingPosition = underlyingPosition,
                underlyingSpotPrice = underlyingSpotPrice ?: cur.underlyingSpotPrice,
                snapshot = snapshot ?: cur.snapshot,
            )
            merged.copy(draft = fillDefaultLimitIfEmpty(merged.draft, merged))
        }
    }

    fun validation(): OrderValidationResult {
        val cur = _state.value
        val issues = mutableListOf<OrderValidationIssue>()

        try {
            cur.draft.requestPayload()
        } catch (err: OrderDraftError) {
            issues += OrderValidationIssue(
                kind = issueKindFor(err),
                message = messageForDraftError(err),
            )
        }

        if (cur.requestedContracts == null) {
            val cleaned = cur.draft.quantityText.trim()
            if (cleaned.isNotEmpty()) {
                issues += OrderValidationIssue(
                    kind = OrderValidationIssueKind.GENERIC,
                    message = str(R.string.trade_simple_whole_shares_only, "Whole contracts only"),
                )
            }
        }

        val account = cur.account
        if (account == null) {
            issues += OrderValidationIssue(
                kind = OrderValidationIssueKind.GENERIC,
                message = str(R.string.trade_error_context_not_loaded, "Trading context is not loaded."),
            )
        } else {
            permissionIssue(cur, account)?.let { msg ->
                issues += OrderValidationIssue(kind = OrderValidationIssueKind.GENERIC, message = msg)
            }
            cur.requestedContracts?.let { requested ->
                issues += optionIntentIssues(cur, requested)
            }
        }

        return OrderValidationResult(issues = issues.distinctBy { it.message })
    }

    fun openReviewSheet() {
        val cur = _state.value
        val v = validation()
        if (!v.canSubmit) {
            _state.update { it.copy(submitErrorMessage = v.issues.firstOrNull()?.message) }
            return
        }
        val contracts = cur.requestedContracts ?: return
        val limit = cur.limitPrice ?: return
        val notional = cur.estimatedNotional ?: return

        val snapshot = OptionOrderConfirmationSnapshot(
            clientOrderId = UUID.randomUUID().toString(),
            order = cur.draft.copy(
                orderType = OrderType.LIMIT,
                timeInForce = TimeInForce.DAY,
                extendedHours = false,
                side = cur.intent.side,
                positionIntent = cur.intent,
            ),
            contractSymbol = cur.contractSymbol,
            descriptor = cur.descriptor,
            intent = cur.intent,
            requestedContracts = contracts,
            limitPrice = limit,
            estimatedNotional = notional,
            currencyCode = cur.currencyCode,
            environment = cur.environment,
            isDemoMode = cur.isDemoMode,
            payoffSpec = cur.payoffSpec,
        )
        _state.update { it.copy(reviewSnapshot = snapshot, submitErrorMessage = null) }
    }

    fun dismissReviewSheet() {
        if (_state.value.isSubmitting) return
        _state.update { it.copy(reviewSnapshot = null) }
    }

    fun confirmAndSubmit(onSuccess: (AlpacaOrder) -> Unit = {}) {
        val cur = _state.value
        val review = cur.reviewSnapshot ?: return
        if (cur.isSubmitting) return

        scope.launch {
            _state.update { it.copy(isSubmitting = true, submitErrorMessage = null) }
            try {
                val order = submitHandler(
                    review.order,
                    review.clientOrderId,
                    review.limitPrice,
                    review.environment,
                )
                _state.update {
                    it.copy(
                        isSubmitting = false,
                        reviewSnapshot = null,
                        draft = it.draft.copy(quantityText = ""),
                        statusMessage = str(R.string.trade_order_submitted, "Order submitted."),
                    )
                }
                onSuccess(order)
            } catch (err: Throwable) {
                _state.update {
                    it.copy(
                        isSubmitting = false,
                        submitErrorMessage = err.message ?: str(R.string.trade_simple_order_unavailable, "Order Unavailable"),
                    )
                }
            }
        }
    }

    suspend fun confirmAndSubmitAwait(): TradeSubmitOutcome {
        val cur = _state.value
        val review = cur.reviewSnapshot ?: return TradeSubmitOutcome.Failure(
            validation().issues.firstOrNull()?.message ?: str(R.string.trade_simple_order_unavailable, "Order Unavailable"),
        )
        _state.update { it.copy(isSubmitting = true, submitErrorMessage = null) }
        return try {
            val order = submitHandler(
                review.order,
                review.clientOrderId,
                review.limitPrice,
                review.environment,
            )
            _state.update {
                it.copy(
                    isSubmitting = false,
                    reviewSnapshot = null,
                    draft = it.draft.copy(quantityText = ""),
                    statusMessage = str(R.string.trade_order_submitted, "Order submitted."),
                )
            }
            TradeSubmitOutcome.Success(order)
        } catch (err: Throwable) {
            val msg = err.message ?: str(R.string.trade_simple_order_unavailable, "Order Unavailable")
            _state.update { it.copy(isSubmitting = false, submitErrorMessage = msg) }
            TradeSubmitOutcome.Failure(msg)
        }
    }

    private fun permissionIssue(cur: OptionTradeUiState, account: AlpacaAccount): String? {
        if (account.tradingBlocked == true || account.accountBlocked == true || account.tradeSuspendedByUser == true) {
            return str(R.string.trade_error_account_trading_blocked, "Account trading is blocked.")
        }
        val level = cur.optionsTradingLevel
        if (level <= 0) {
            return str(R.string.trade_option_error_disabled, "Options trading is disabled for this account.")
        }
        return when (cur.intent) {
            OrderPositionIntent.BUY_TO_OPEN ->
                if (level >= 2) null else str(R.string.trade_option_error_level2_required, "Buying calls and puts requires options level 2.")
            OrderPositionIntent.SELL_TO_OPEN ->
                if (level < 1) {
                    str(R.string.trade_option_error_level1_required, "Selling covered calls or cash-secured puts requires options level 1.")
                } else if (cur.descriptor.type == null) {
                    str(R.string.trade_simple_order_unavailable, "Order Unavailable")
                } else {
                    null
                }
            OrderPositionIntent.BUY_TO_CLOSE, OrderPositionIntent.SELL_TO_CLOSE ->
                if (level >= 1) null else str(R.string.trade_option_error_close_requires_access, "Closing option positions requires options trading access.")
        }
    }

    private fun optionIntentIssues(
        cur: OptionTradeUiState,
        requestedContracts: Int,
    ): List<OrderValidationIssue> {
        val requested = BigDecimal(requestedContracts)
        return when (cur.intent) {
            OrderPositionIntent.BUY_TO_OPEN -> {
                val notional = cur.estimatedNotional ?: return emptyList()
                buyingPowerIssues(
                    cur = cur,
                    required = notional,
                    kind = OrderValidationIssueKind.BUY_EXCEEDS_BUYING_POWER,
                    exceededMsg = str(R.string.trade_error_buy_exceeds_buying_power, "Buy order value exceeds buying power."),
                )
            }
            OrderPositionIntent.SELL_TO_OPEN -> sellToOpenIssues(cur, requested)
            OrderPositionIntent.BUY_TO_CLOSE -> {
                if (requested > cur.shortContractsAvailable) {
                    return listOf(
                        OrderValidationIssue(
                            kind = OrderValidationIssueKind.SELL_EXCEEDS_POSITION,
                            message = str(R.string.trade_option_error_buy_to_close_exceeds_short, "Buy to close quantity exceeds available short contracts."),
                        ),
                    )
                }
                val notional = cur.estimatedNotional ?: return emptyList()
                buyingPowerIssues(
                    cur = cur,
                    required = notional,
                    kind = OrderValidationIssueKind.BUY_EXCEEDS_BUYING_POWER,
                    exceededMsg = str(R.string.trade_error_buy_exceeds_buying_power, "Buy order value exceeds buying power."),
                )
            }
            OrderPositionIntent.SELL_TO_CLOSE -> {
                if (requested > cur.longContractsAvailable) {
                    listOf(
                        OrderValidationIssue(
                            kind = OrderValidationIssueKind.SELL_EXCEEDS_POSITION,
                            message = str(R.string.trade_option_error_sell_to_close_exceeds_long, "Sell to close quantity exceeds available long contracts."),
                        ),
                    )
                } else {
                    emptyList()
                }
            }
        }
    }

    private fun sellToOpenIssues(
        cur: OptionTradeUiState,
        requested: BigDecimal,
    ): List<OrderValidationIssue> = when (cur.descriptor.type) {
        AlpacaOptionContractType.PUT -> {
            val strike = cur.descriptor.strike?.takeIf { it > BigDecimal.ZERO }
            if (strike == null) {
                listOf(OrderValidationIssue(OrderValidationIssueKind.GENERIC, str(R.string.trade_simple_order_unavailable, "Order Unavailable")))
            } else {
                val requirement = strike.multiply(CONTRACT_MULTIPLIER).multiply(requested)
                buyingPowerIssues(
                    cur = cur,
                    required = requirement,
                    kind = OrderValidationIssueKind.SHORT_EXCEEDS_BUYING_POWER,
                    exceededMsg = str(
                        R.string.trade_option_error_csp_exceeds_buying_power,
                        "Cash-secured put requirement exceeds options buying power.",
                    ),
                )
            }
        }
        AlpacaOptionContractType.CALL -> {
            val requiredShares = requested.multiply(CONTRACT_MULTIPLIER)
            if (cur.underlyingSharesAvailable < requiredShares) {
                val sharesText = NumberText.trimTrailingZeros(requiredShares.toPlainString())
                val formatted = resources?.getString(
                    R.string.trade_option_error_covered_call_shares_format,
                    sharesText,
                    cur.descriptor.underlyingSymbol,
                ) ?: "Covered call requires $sharesText available ${cur.descriptor.underlyingSymbol} shares."
                listOf(OrderValidationIssue(OrderValidationIssueKind.SELL_EXCEEDS_POSITION, formatted))
            } else {
                emptyList()
            }
        }
        null -> listOf(
            OrderValidationIssue(OrderValidationIssueKind.GENERIC, str(R.string.trade_simple_order_unavailable, "Order Unavailable")),
        )
    }

    private fun buyingPowerIssues(
        cur: OptionTradeUiState,
        required: BigDecimal,
        kind: OrderValidationIssueKind,
        exceededMsg: String,
    ): List<OrderValidationIssue> {
        val bp = cur.effectiveOptionsBuyingPower
            ?: return listOf(
                OrderValidationIssue(
                    OrderValidationIssueKind.GENERIC,
                    str(R.string.trade_error_context_not_loaded, "Trading context is not loaded."),
                ),
            )
        return if (required > bp) listOf(OrderValidationIssue(kind, exceededMsg)) else emptyList()
    }

    private fun issueKindFor(err: OrderDraftError): OrderValidationIssueKind = when (err) {
        OrderDraftError.MissingSize, OrderDraftError.MissingLimitPrice -> OrderValidationIssueKind.MISSING_INPUT
        else -> OrderValidationIssueKind.GENERIC
    }

    private fun messageForDraftError(err: OrderDraftError): String = err.message ?: "Invalid order"

    private fun str(resId: Int, fallback: String): String =
        runCatching { resources?.getString(resId) }.getOrNull() ?: fallback

    private fun applyIntegerKey(current: String, key: TradeNumberPadKey): String = when (key) {
        TradeNumberPadKey.Clear -> ""
        TradeNumberPadKey.Backspace -> current.dropLast(1)
        TradeNumberPadKey.Decimal -> current // whole contracts only
        is TradeNumberPadKey.Digit -> {
            val candidate = if (current == "0") key.value else current + key.value
            if (candidate.length <= 5) candidate else current
        }
    }

    private fun applyDecimalKey(current: String, key: TradeNumberPadKey, maxDecimals: Int): String = when (key) {
        TradeNumberPadKey.Clear -> ""
        TradeNumberPadKey.Backspace -> current.dropLast(1)
        TradeNumberPadKey.Decimal -> when {
            current.isEmpty() -> "0."
            current.contains('.') -> current
            else -> "$current."
        }
        is TradeNumberPadKey.Digit -> {
            val candidate = if (current == "0") key.value else current + key.value
            val dotIdx = candidate.indexOf('.')
            val decimals = if (dotIdx >= 0) candidate.length - dotIdx - 1 else 0
            if (decimals <= maxDecimals && candidate.length <= 9) candidate else current
        }
    }

    companion object {
        val CONTRACT_MULTIPLIER: BigDecimal = BigDecimal("100")

        fun createInitialState(
            contractSymbol: String,
            descriptor: OptionContractDescriptor,
            initialSide: OrderSide,
            initialLimitPrice: BigDecimal?,
            initialUnderlyingPrice: BigDecimal?,
            initialSnapshot: AlpacaOptionSnapshot?,
            initialAccount: AlpacaAccount?,
            initialOptionPosition: AlpacaPosition?,
            initialUnderlyingPosition: AlpacaPosition?,
            environment: TradeEnvironment,
            isDemoMode: Boolean,
        ): OptionTradeUiState {
            val qty = initialOptionPosition?.quantityAvailableDecimal
                ?: initialOptionPosition?.quantityDecimal
                ?: BigDecimal.ZERO
            val resolvedIntent = when (initialSide) {
                OrderSide.BUY -> if (qty < BigDecimal.ZERO) OrderPositionIntent.BUY_TO_CLOSE else OrderPositionIntent.BUY_TO_OPEN
                OrderSide.SELL -> if (qty > BigDecimal.ZERO) OrderPositionIntent.SELL_TO_CLOSE else OrderPositionIntent.SELL_TO_OPEN
            }
            val seedState = OptionTradeUiState(
                contractSymbol = contractSymbol,
                descriptor = descriptor,
                draft = OrderDraft(
                    symbol = contractSymbol,
                    side = resolvedIntent.side,
                    orderType = OrderType.LIMIT,
                    timeInForce = TimeInForce.DAY,
                    quantityText = "",
                    notionalText = "",
                    limitPriceText = initialLimitPrice?.takeIf { it > BigDecimal.ZERO }
                        ?.let { OrderSizingValidator.apiPriceString(it) }
                        .orEmpty(),
                    extendedHours = false,
                    positionIntent = resolvedIntent,
                ),
                intent = resolvedIntent,
                account = initialAccount,
                optionPosition = initialOptionPosition,
                underlyingPosition = initialUnderlyingPosition,
                underlyingSpotPrice = initialUnderlyingPrice,
                snapshot = initialSnapshot,
                environment = environment,
                isDemoMode = isDemoMode,
            )
            return seedState.copy(draft = fillDefaultLimitIfEmpty(seedState.draft, seedState))
        }

        private fun fillDefaultLimitIfEmpty(draft: OrderDraft, state: OptionTradeUiState): OrderDraft {
            if (draft.limitPriceText.isNotBlank()) return draft
            val defaultRef = state.defaultLimitReferencePrice ?: return draft
            return draft.copy(limitPriceText = OrderSizingValidator.apiPriceString(defaultRef))
        }
    }
}
