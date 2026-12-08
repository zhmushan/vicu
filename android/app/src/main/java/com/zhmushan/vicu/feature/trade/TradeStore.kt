package com.zhmushan.vicu.feature.trade

import com.zhmushan.vicu.core.model.AlpacaAccount
import com.zhmushan.vicu.core.model.AlpacaAsset
import com.zhmushan.vicu.core.model.AlpacaMarketDataFeed
import com.zhmushan.vicu.core.model.AlpacaOrder
import com.zhmushan.vicu.core.model.AlpacaPosition
import com.zhmushan.vicu.core.model.AlpacaStockQuote
import com.zhmushan.vicu.core.model.AlpacaStockSnapshot
import com.zhmushan.vicu.core.model.AlpacaStockTrade
import com.zhmushan.vicu.core.model.AssetRealtimeEvent
import com.zhmushan.vicu.core.model.BigDecimalMath
import com.zhmushan.vicu.core.model.DecimalParser
import com.zhmushan.vicu.core.model.MarketSessionKind
import com.zhmushan.vicu.core.model.NumberParser
import com.zhmushan.vicu.core.model.NumberText
import com.zhmushan.vicu.core.model.OrderDraft
import com.zhmushan.vicu.core.model.OrderSide
import com.zhmushan.vicu.core.model.OrderSizingValidator
import com.zhmushan.vicu.core.model.OrderType
import com.zhmushan.vicu.core.model.OrderValidationIssue
import com.zhmushan.vicu.core.model.OrderValidationIssueKind
import com.zhmushan.vicu.core.model.OrderValidationResult
import com.zhmushan.vicu.core.model.TimeInForce
import com.zhmushan.vicu.core.model.TradeEnvironment
import com.zhmushan.vicu.core.model.TradeSizingMode
import com.zhmushan.vicu.core.model.VicuLiveQuoteUpdate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

data class TradeContext(
    val account: AlpacaAccount,
    val asset: AlpacaAsset,
    val position: AlpacaPosition? = null,
    val snapshot: AlpacaStockSnapshot? = null,
    val feed: AlpacaMarketDataFeed = AlpacaMarketDataFeed.IEX,
    val activeSession: MarketSessionKind? = null,
)

data class TradeSeedContext(
    val account: AlpacaAccount? = null,
    val asset: AlpacaAsset? = null,
    val position: AlpacaPosition? = null,
    val latestQuote: AlpacaStockQuote? = null,
    val latestTrade: AlpacaStockTrade? = null,
    val referencePrice: BigDecimal? = null,
    val feed: AlpacaMarketDataFeed = AlpacaMarketDataFeed.IEX,
    val supportsBracketOrders: Boolean = true,
    val isDemoMode: Boolean = false,
)

enum class TradeInputField {
    SIZE,
    LIMIT_PRICE,
    STOP_PRICE,
    TAKE_PROFIT_PRICE,
    STOP_LOSS_PRICE,
}

enum class TradeExecutionPriceSource {
    LIMIT,
    STOP,
    ASK,
    BID,
    LAST,
}

sealed interface TradeQuickFillChip {
    val id: String

    data class FixedDollar(val amount: BigDecimal) : TradeQuickFillChip {
        override val id: String = "dollar_${amount.toPlainString()}"
    }

    data class Percent(val fraction: BigDecimal, val isMax: Boolean = false) : TradeQuickFillChip {
        override val id: String = if (isMax) "pct_max" else "pct_${fraction.toPlainString()}"
    }
}

sealed interface TradeSubmitOutcome {
    data class Success(val order: AlpacaOrder) : TradeSubmitOutcome
    data class Failure(val message: String) : TradeSubmitOutcome
}

data class TradeOrderConfirmationSnapshot(
    val clientOrderId: String,
    val originalOrderType: OrderType,
    val order: OrderDraft,
    val submissionOrder: OrderDraft,
    val protectiveLimitPrice: BigDecimal?,
    val assetName: String,
    val estimatedNotional: BigDecimal?,
    val estimatedQuantity: BigDecimal?,
    val estimatedExecutionPrice: BigDecimal?,
    val currencyCode: String,
    val environment: TradeEnvironment,
    val isDemoMode: Boolean,
    val isMarginEnabled: Boolean,
    val isShortSell: Boolean,
    val usesMarginBuyingPower: Boolean,
    val takeProfitReturnFraction: BigDecimal?,
    val stopLossReturnFraction: BigDecimal?,
    val warnings: List<String>,
)

interface TradeDataSource {
    suspend fun loadTradeContext(symbol: String, feed: AlpacaMarketDataFeed): TradeContext
    suspend fun submitOrder(
        originalOrderType: OrderType,
        wireDraft: OrderDraft,
        clientOrderId: String,
        referencePrice: BigDecimal?,
        confirmedEnvironment: TradeEnvironment,
    ): AlpacaOrder
}

data class TradeUiState(
    val draft: OrderDraft,
    val sizingMode: TradeSizingMode = TradeSizingMode.SHARES,
    val activeField: TradeInputField = TradeInputField.SIZE,
    val isMarginEnabled: Boolean = false,
    val allowsFractionalShares: Boolean = true,
    val supportsBracketOrders: Boolean = true,
    val isDemoMode: Boolean = false,
    val canTrade: Boolean = true,
    val environment: TradeEnvironment = TradeEnvironment.PAPER,
    val context: TradeContext? = null,
    val optimisticAccount: AlpacaAccount? = null,
    val optimisticAsset: AlpacaAsset? = null,
    val optimisticPosition: AlpacaPosition? = null,
    val realtimeQuote: AlpacaStockQuote? = null,
    val realtimeTrade: AlpacaStockTrade? = null,
    val seedReferencePrice: BigDecimal? = null,
    val feed: AlpacaMarketDataFeed = AlpacaMarketDataFeed.IEX,
    val isLoadingContext: Boolean = false,
    val isSubmitting: Boolean = false,
    val contextErrorMessage: String? = null,
    val statusNotice: String? = null,
    val fractionalAutoEnabledEventId: Long = 0L,
    val fractionalDayForcedEventId: Long = 0L,
    val activeQuickFillId: String? = null,
    val submittedOrder: AlpacaOrder? = null,
    val estimatedExecutionPrice: BigDecimal? = null,
    val estimatedExecutionPriceSource: TradeExecutionPriceSource? = null,
    val estimatedNotional: BigDecimal? = null,
    val estimatedQuantity: BigDecimal? = null,
    val validation: OrderValidationResult = OrderValidationResult(),
    val warnings: List<String> = emptyList(),
) {
    val normalizedSymbol: String
        get() = draft.normalizedSymbol

    val currentAccount: AlpacaAccount?
        get() = context?.account ?: optimisticAccount

    val currentAsset: AlpacaAsset?
        get() = context?.asset ?: optimisticAsset

    val currentPosition: AlpacaPosition?
        get() = context?.position ?: optimisticPosition

    val currencyCode: String
        get() = currentAccount?.currency?.takeIf { it.isNotBlank() } ?: "USD"

    val assetDisplayName: String
        get() {
            val raw = currentAsset?.name?.trim().orEmpty()
            if (raw.isEmpty()) return ""
            val suffix = " Common Stock"
            return if (raw.endsWith(suffix, ignoreCase = true)) {
                raw.dropLast(suffix.length).trim()
            } else {
                raw
            }
        }

    val bidPrice: BigDecimal?
        get() = (realtimeQuote?.bidPrice ?: context?.snapshot?.latestQuote?.bidPrice)
            ?.takeIf { it > BigDecimal.ZERO }

    val askPrice: BigDecimal?
        get() = (realtimeQuote?.askPrice ?: context?.snapshot?.latestQuote?.askPrice)
            ?.takeIf { it > BigDecimal.ZERO }

    val lastPrice: BigDecimal?
        get() = listOfNotNull(
            realtimeTrade?.price,
            context?.snapshot?.latestTrade?.price,
            context?.snapshot?.minuteBar?.close,
            context?.snapshot?.dailyBar?.close,
            context?.snapshot?.prevDailyBar?.close,
            currentPosition?.currentPriceDecimal,
            seedReferencePrice,
        ).firstOrNull { it > BigDecimal.ZERO }

    val defaultLimitReferencePrice: BigDecimal?
        get() {
            val bid = bidPrice
            val ask = askPrice
            if (bid != null && ask != null && bid <= ask) {
                val mid = bid.add(ask).divide(BigDecimal("2"), MathContext.DECIMAL128)
                if (isReasonableQuote(mid, lastPrice)) {
                    return mid
                }
            }
            return lastPrice ?: ask ?: bid
        }

    val marketReferencePrice: BigDecimal?
        get() = lastPrice ?: defaultLimitReferencePrice

    val cashBuyingPower: BigDecimal?
        get() = OrderSizingValidator.cashBuyingPower(currentAccount)

    val accountBuyingPower: BigDecimal?
        get() = OrderSizingValidator.accountBuyingPower(currentAccount, currentAsset)

    val accountSupportsMargin: Boolean
        get() {
            val mult = currentAccount?.multiplierDecimal
            if (mult != null && mult > BigDecimal.ONE) return true
            val accBp = accountBuyingPower ?: return false
            val cashBp = cashBuyingPower ?: return false
            return accBp > cashBp
        }

    val positionQuantity: BigDecimal
        get() {
            val pos = currentPosition ?: return BigDecimal.ZERO
            val raw = pos.quantityDecimal ?: return BigDecimal.ZERO
            return if (pos.side.equals("short", ignoreCase = true) && raw > BigDecimal.ZERO) raw.negate() else raw
        }

    val availableSellQuantity: BigDecimal
        get() = OrderSizingValidator.availableSellQuantity(currentPosition)

    val positionMarketValue: BigDecimal
        get() = currentPosition?.marketValueDecimal ?: BigDecimal.ZERO

    val availableSellMarketValue: BigDecimal
        get() {
            if (availableSellQuantity <= BigDecimal.ZERO) return BigDecimal.ZERO
            val price = estimatedExecutionPrice
            if (price != null && price > BigDecimal.ZERO) {
                return availableSellQuantity.multiply(price)
            }
            if (positionQuantity > BigDecimal.ZERO && positionMarketValue > BigDecimal.ZERO) {
                return positionMarketValue.multiply(availableSellQuantity)
                    .divide(positionQuantity, MathContext.DECIMAL128)
            }
            return BigDecimal.ZERO
        }

    val canOpenShortPosition: Boolean
        get() = currentAccount?.shortingEnabled == true && currentAsset?.shortable != false

    val canToggleMarginMode: Boolean
        get() = when (draft.side) {
            OrderSide.BUY -> accountSupportsMargin &&
                currentAsset?.marginable != false &&
                (accountBuyingPower ?: BigDecimal.ZERO) > (cashBuyingPower ?: BigDecimal.ZERO)
            OrderSide.SELL -> availableSellQuantity <= BigDecimal.ZERO &&
                canOpenShortPosition &&
                (accountBuyingPower ?: BigDecimal.ZERO) > BigDecimal.ZERO
        }

    val isShortSellModeActive: Boolean
        get() = draft.side == OrderSide.SELL &&
            isMarginEnabled &&
            availableSellQuantity <= BigDecimal.ZERO &&
            canOpenShortPosition

    val isClosingShortPosition: Boolean
        get() = draft.side == OrderSide.BUY &&
            positionQuantity < BigDecimal.ZERO &&
            estimatedQuantity != null &&
            estimatedQuantity <= positionQuantity.abs()

    val effectiveBuyingPower: BigDecimal?
        get() = OrderSizingValidator.effectiveBuyingPower(
            account = currentAccount,
            asset = currentAsset,
            isMarginEnabled = isMarginEnabled,
            isClosingShort = isClosingShortPosition,
        )

    val assetSupportsFractionalShares: Boolean
        get() = currentAsset?.fractionable ?: true

    val assetSupportsExtendedHoursFractionalShares: Boolean
        get() {
            if (!assetSupportsFractionalShares) return false
            val attrs = currentAsset?.attributes ?: return true
            return attrs.contains("fractional_eh_enabled")
        }

    val supportsNotionalOrder: Boolean
        get() = draft.orderType == OrderType.MARKET && draft.timeInForce == TimeInForce.DAY

    val canUseNotionalSizing: Boolean
        get() {
            if (!supportsNotionalOrder) return false
            if (draft.side == OrderSide.SELL && availableSellQuantity <= BigDecimal.ZERO) return false
            return if (draft.extendedHours) {
                assetSupportsExtendedHoursFractionalShares
            } else {
                assetSupportsFractionalShares
            }
        }

    val canToggleSizingMode: Boolean
        get() = when (sizingMode) {
            TradeSizingMode.NOTIONAL -> true
            TradeSizingMode.SHARES -> canUseNotionalSizing
        }

    val canLiquidateFractionalPositionOnSellMax: Boolean
        get() {
            if (draft.side != OrderSide.SELL ||
                availableSellQuantity <= BigDecimal.ZERO ||
                !availableSellQuantity.isFractional() ||
                !assetSupportsFractionalShares ||
                draft.takeProfitStopLossEnabled ||
                draft.timeInForce != TimeInForce.DAY
            ) {
                return false
            }
            return if (draft.extendedHours) assetSupportsExtendedHoursFractionalShares else true
        }

    private val orderShareInputScale: Int
        get() {
            if (!assetSupportsFractionalShares) return 0
            if (draft.takeProfitStopLossEnabled) return 0
            if (draft.orderType == OrderType.LIMIT || draft.orderType == OrderType.STOP || draft.orderType == OrderType.STOP_LIMIT) {
                if (draft.timeInForce != TimeInForce.DAY) return 0
            } else if (draft.timeInForce != TimeInForce.DAY) {
                return 0
            }
            if (draft.extendedHours && !assetSupportsExtendedHoursFractionalShares) return 0
            return 6
        }

    val maxShareInputScale: Int
        get() = if (allowsFractionalShares) orderShareInputScale else 0

    val manualShareInputScale: Int
        get() {
            if (!assetSupportsFractionalShares) return 0
            if (draft.takeProfitStopLossEnabled) return 0
            if (draft.extendedHours && !assetSupportsExtendedHoursFractionalShares) return 0
            return 6
        }

    val canEnableFractionalSharesByInput: Boolean
        get() = !allowsFractionalShares && manualShareInputScale > 0

    val canUseExtendedHours: Boolean
        get() = (draft.orderType == OrderType.MARKET || draft.orderType == OrderType.LIMIT) &&
            !draft.takeProfitStopLossEnabled

    val canUseTakeProfitStopLoss: Boolean
        get() {
            if (!supportsBracketOrders || draft.orderType != OrderType.LIMIT) return false
            return when (draft.side) {
                OrderSide.BUY -> !isClosingShortPosition
                OrderSide.SELL -> isShortSellModeActive
            }
        }

    val usesMarketExtendedHoursExecution: Boolean
        get() = draft.orderType == OrderType.MARKET && draft.extendedHours

    val marketExtendedHoursLimitPrice: BigDecimal?
        get() = if (usesMarketExtendedHoursExecution) {
            OrderSizingValidator.protectiveMarketLimitPrice(estimatedExecutionPrice, draft.side)
        } else {
            null
        }

    val usesWholeShareNotionalConversion: Boolean
        get() = !allowsFractionalShares &&
            draft.orderType == OrderType.MARKET &&
            positiveSizeDecimal(draft.notionalText) != null

    val limitPriceDecimal: BigDecimal?
        get() = positiveDecimal(draft.limitPriceText)

    val stopPriceDecimal: BigDecimal?
        get() = positiveDecimal(draft.stopPriceText)

    val takeProfitPriceDecimal: BigDecimal?
        get() = positiveDecimal(draft.takeProfitPriceText)

    val stopLossPriceDecimal: BigDecimal?
        get() = positiveDecimal(draft.stopLossPriceText)

    val limitPriceDeltaFraction: BigDecimal?
        get() {
            if (!draft.orderType.requiresLimitPrice) return null
            val limit = limitPriceDecimal ?: return null
            val ref = marketReferencePrice?.takeIf { it > BigDecimal.ZERO } ?: return null
            return BigDecimalMath.safeDivide(limit.subtract(ref), ref, scale = 6)
        }

    val stopPriceDeltaFraction: BigDecimal?
        get() {
            if (!draft.orderType.requiresStopPrice) return null
            val stop = stopPriceDecimal ?: return null
            val ref = marketReferencePrice?.takeIf { it > BigDecimal.ZERO } ?: return null
            return BigDecimalMath.safeDivide(stop.subtract(ref), ref, scale = 6)
        }

    val takeProfitReturnFraction: BigDecimal?
        get() {
            val limit = limitPriceDecimal ?: return null
            val tp = takeProfitPriceDecimal ?: return null
            val delta = if (draft.side == OrderSide.BUY) tp.subtract(limit) else limit.subtract(tp)
            return BigDecimalMath.safeDivide(delta, limit, scale = 6)
        }

    val stopLossReturnFraction: BigDecimal?
        get() {
            val limit = limitPriceDecimal ?: return null
            val sl = stopLossPriceDecimal ?: return null
            val delta = if (draft.side == OrderSide.BUY) sl.subtract(limit) else limit.subtract(sl)
            return BigDecimalMath.safeDivide(delta, limit, scale = 6)
        }

    val estimatedTakeProfitPnL: BigDecimal?
        get() {
            val qty = estimatedQuantity?.takeIf { it > BigDecimal.ZERO } ?: return null
            val limit = limitPriceDecimal ?: return null
            val tp = takeProfitPriceDecimal ?: return null
            val delta = if (draft.side == OrderSide.BUY) tp.subtract(limit) else limit.subtract(tp)
            return delta.multiply(qty)
        }

    val estimatedStopLossPnL: BigDecimal?
        get() {
            val qty = estimatedQuantity?.takeIf { it > BigDecimal.ZERO } ?: return null
            val limit = limitPriceDecimal ?: return null
            val sl = stopLossPriceDecimal ?: return null
            val delta = if (draft.side == OrderSide.BUY) sl.subtract(limit) else limit.subtract(sl)
            return delta.multiply(qty)
        }

    val takeProfitStopLossRiskRewardRatio: BigDecimal?
        get() {
            val limit = limitPriceDecimal ?: return null
            val tp = takeProfitPriceDecimal ?: return null
            val sl = stopLossPriceDecimal ?: return null
            val reward = if (draft.side == OrderSide.BUY) tp.subtract(limit) else limit.subtract(tp)
            val risk = if (draft.side == OrderSide.BUY) limit.subtract(sl) else sl.subtract(limit)
            if (reward <= BigDecimal.ZERO || risk <= BigDecimal.ZERO) return null
            return BigDecimalMath.safeDivide(reward, risk, scale = 4)
        }

    val activeSizeText: String
        get() = when (sizingMode) {
            TradeSizingMode.SHARES -> draft.quantityText
            TradeSizingMode.NOTIONAL -> draft.notionalText
        }

    val activeFocusedInputText: String
        get() = when (activeField) {
            TradeInputField.SIZE -> activeSizeText
            TradeInputField.LIMIT_PRICE -> draft.limitPriceText
            TradeInputField.STOP_PRICE -> draft.stopPriceText
            TradeInputField.TAKE_PROFIT_PRICE -> draft.takeProfitPriceText
            TradeInputField.STOP_LOSS_PRICE -> draft.stopLossPriceText
        }

    val buyQuickFillSharePrice: BigDecimal?
        get() {
            if (draft.orderType.requiresLimitPrice) {
                return limitPriceDecimal
            }
            if (draft.orderType.requiresStopPrice) {
                return stopPriceDecimal ?: estimatedExecutionPrice
            }
            marketExtendedHoursLimitPrice?.let { return it }
            val exec = estimatedExecutionPrice?.takeIf { it > BigDecimal.ZERO } ?: return null
            return exec.multiply(OrderSizingValidator.MARKET_BUY_COLLAR)
        }

    val quickFillAvailable: Boolean
        get() = when (sizingMode) {
            TradeSizingMode.NOTIONAL -> {
                if (!canUseNotionalSizing) {
                    false
                } else if (draft.side == OrderSide.BUY) {
                    val bp = effectiveBuyingPower ?: BigDecimal.ZERO
                    bp.setScale(2, RoundingMode.DOWN) >= OrderSizingValidator.MINIMUM_NOTIONAL
                } else {
                    availableSellQuantity > BigDecimal.ZERO &&
                        availableSellMarketValue.setScale(2, RoundingMode.DOWN) >= OrderSizingValidator.MINIMUM_NOTIONAL
                }
            }
            TradeSizingMode.SHARES -> when (draft.side) {
                OrderSide.BUY -> {
                    val bp = effectiveBuyingPower
                    val price = buyQuickFillSharePrice
                    bp != null && bp > BigDecimal.ZERO && price != null && price > BigDecimal.ZERO &&
                        bp.divide(price, maxShareInputScale, RoundingMode.DOWN) > BigDecimal.ZERO
                }
                OrderSide.SELL -> {
                    if (availableSellQuantity > BigDecimal.ZERO) {
                        val scale = if (canLiquidateFractionalPositionOnSellMax) 6 else maxShareInputScale
                        availableSellQuantity.setScale(scale, RoundingMode.DOWN) > BigDecimal.ZERO
                    } else if (isShortSellModeActive) {
                        val bp = accountBuyingPower
                        val ref = shortOrderReferencePrice()
                        bp != null && bp > BigDecimal.ZERO && ref != null && ref > BigDecimal.ZERO &&
                            bp.divide(ref, 0, RoundingMode.DOWN) > BigDecimal.ZERO
                    } else {
                        false
                    }
                }
            }
        }

    val quickFillChips: List<TradeQuickFillChip>
        get() = if (sizingMode == TradeSizingMode.NOTIONAL) {
            listOf(
                TradeQuickFillChip.FixedDollar(BigDecimal("100")),
                TradeQuickFillChip.FixedDollar(BigDecimal("500")),
                TradeQuickFillChip.Percent(BigDecimal("0.25")),
                TradeQuickFillChip.Percent(BigDecimal("0.50")),
                TradeQuickFillChip.Percent(BigDecimal("1.0"), isMax = true),
            )
        } else {
            listOf(
                TradeQuickFillChip.Percent(BigDecimal("0.25")),
                TradeQuickFillChip.Percent(BigDecimal("0.50")),
                TradeQuickFillChip.Percent(BigDecimal("0.75")),
                TradeQuickFillChip.Percent(BigDecimal("1.0"), isMax = true),
            )
        }

    fun shortOrderReferencePrice(): BigDecimal? {
        val validAsk = askPrice?.takeIf { isReasonableQuote(it, lastPrice) }
        val askWithBuffer = (validAsk ?: lastPrice)?.multiply(OrderSizingValidator.MARKET_BUY_COLLAR)
        if (draft.orderType.requiresLimitPrice) {
            val limit = limitPriceDecimal
            return if (limit != null && askWithBuffer != null) limit.max(askWithBuffer) else limit ?: askWithBuffer ?: estimatedExecutionPrice
        }
        if (draft.orderType.requiresStopPrice) {
            val stop = stopPriceDecimal
            return if (stop != null && askWithBuffer != null) stop.max(askWithBuffer) else stop ?: askWithBuffer ?: estimatedExecutionPrice
        }
        return askWithBuffer ?: estimatedExecutionPrice
    }

    fun isReasonableQuote(quotePrice: BigDecimal, reference: BigDecimal?): Boolean {
        if (quotePrice <= BigDecimal.ZERO) return false
        if (reference == null || reference <= BigDecimal.ZERO) return true
        val bid = bidPrice
        val ask = askPrice
        if (bid != null && ask != null && bid <= ask) {
            val maxSpread = bid.multiply(BigDecimal("0.05"))
            if (ask.subtract(bid) <= maxSpread) return true
        }
        val lower = reference.multiply(BigDecimal("0.85"))
        val upper = reference.multiply(BigDecimal("1.15"))
        return quotePrice >= lower && quotePrice <= upper
    }

    companion object {
        fun positiveSizeDecimal(text: String): BigDecimal? =
            NumberParser.decimal(OrderDraft.normalizedSizeText(text))?.takeIf { it > BigDecimal.ZERO }

        fun positiveDecimal(text: String): BigDecimal? =
            DecimalParser.parse(NumberText.trimTrailingZeros(text))?.takeIf { it > BigDecimal.ZERO }

        fun BigDecimal.isFractional(): Boolean =
            abs().stripTrailingZeros().scale() > 0
    }
}

/**
 * Pure [BigDecimal] Trade ticket state machine mirroring upstream `Features/Trade/TradeStore.swift`.
 * Supports Market / Limit / Stop / Stop Limit, Shares / Dollars, 0ms keypad input,
 * fractional auto-enable + DAY TIF linkage, ±3% extended-hours protective collar,
 * cash-first vs opt-in margin/shorting, and atomic double-submit protection.
 */
class TradeStore(
    symbol: String,
    initialSide: OrderSide = OrderSide.BUY,
    initialOrderType: OrderType = OrderType.MARKET,
    allowsFractionalShares: Boolean = true,
    environment: TradeEnvironment = TradeEnvironment.PAPER,
    canTrade: Boolean = true,
    seed: TradeSeedContext? = null,
    private val dataSource: TradeDataSource,
    private val scope: CoroutineScope,
    private val alpacaStreamEvents: Flow<AssetRealtimeEvent> = emptyFlow(),
    private val vicuStreamQuotes: Flow<VicuLiveQuoteUpdate> = emptyFlow(),
    private val onFractionalAutoEnabled: (() -> Unit)? = null,
) {
    private val normalizedTicker = symbol.trim().uppercase().ifEmpty { "NVDA" }
    private val submitLock = AtomicBoolean(false)

    private val _state: MutableStateFlow<TradeUiState>
    val state: StateFlow<TradeUiState>

    init {
        val initialDraft = OrderDraft(
            symbol = normalizedTicker,
            side = initialSide,
            orderType = initialOrderType,
            timeInForce = TimeInForce.DAY,
            extendedHours = false,
        )
        val seedContext = if (seed?.account != null && seed.asset != null) {
            TradeContext(
                account = seed.account,
                asset = seed.asset,
                position = seed.position,
                snapshot = null,
                feed = seed.feed,
            )
        } else {
            null
        }
        val initial = TradeUiState(
            draft = initialDraft,
            sizingMode = TradeSizingMode.SHARES,
            activeField = TradeInputField.SIZE,
            allowsFractionalShares = allowsFractionalShares,
            supportsBracketOrders = seed?.supportsBracketOrders ?: true,
            isDemoMode = seed?.isDemoMode ?: false,
            canTrade = canTrade,
            environment = environment,
            context = seedContext,
            optimisticAccount = seed?.account,
            optimisticAsset = seed?.asset,
            optimisticPosition = seed?.position,
            realtimeQuote = seed?.latestQuote,
            realtimeTrade = seed?.latestTrade,
            seedReferencePrice = seed?.referencePrice,
            feed = seed?.feed ?: AlpacaMarketDataFeed.IEX,
        )
        _state = MutableStateFlow(recalculateDerived(initial))
        state = _state.asStateFlow()
        observeRealtimeQuotes()
    }

    fun loadContext(force: Boolean = false) {
        val cur = _state.value
        if (!force && cur.context != null) return
        _state.update {
            it.copy(
                isLoadingContext = cur.context == null,
                contextErrorMessage = null,
            )
        }
        scope.launch {
            try {
                val loaded = dataSource.loadTradeContext(normalizedTicker, _state.value.feed)
                _state.update { current ->
                    var next = current.copy(
                        context = loaded,
                        optimisticAccount = loaded.account,
                        optimisticAsset = loaded.asset,
                        optimisticPosition = loaded.position,
                        feed = loaded.feed,
                        isLoadingContext = false,
                        contextErrorMessage = null,
                        realtimeQuote = current.realtimeQuote ?: loaded.snapshot?.latestQuote,
                        realtimeTrade = current.realtimeTrade ?: loaded.snapshot?.latestTrade,
                    )
                    if (!next.canToggleMarginMode && next.isMarginEnabled) {
                        next = next.copy(isMarginEnabled = false)
                    }
                    if (!next.canUseTakeProfitStopLoss && next.draft.takeProfitStopLossEnabled) {
                        next = next.copy(draft = next.draft.copy(takeProfitStopLossEnabled = false))
                    }
                    if (next.draft.orderType == OrderType.MARKET &&
                        next.sizingMode == TradeSizingMode.NOTIONAL &&
                        next.draft.notionalText.isEmpty() &&
                        next.draft.quantityText.isEmpty() &&
                        (loaded.asset.fractionable == false ||
                            (next.draft.side == OrderSide.SELL && next.availableSellQuantity <= BigDecimal.ZERO))
                    ) {
                        next = next.copy(sizingMode = TradeSizingMode.SHARES)
                    }
                    next = fillDefaultLimitOrStopPricesIfNeeded(next)
                    recalculateDerived(next)
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (err: Throwable) {
                _state.update { current ->
                    recalculateDerived(
                        current.copy(
                            isLoadingContext = false,
                            contextErrorMessage = err.message ?: "Failed to load trading context.",
                        ),
                    )
                }
            }
        }
    }

    fun updateAllowsFractionalShares(enabled: Boolean) {
        _state.update { current ->
            if (current.allowsFractionalShares == enabled) return@update current
            var nextDraft = current.draft
            if (!enabled) {
                val qty = TradeUiState.positiveSizeDecimal(nextDraft.quantityText)
                if (qty != null && qty.stripTrailingZeros().scale() > 0 &&
                    !(current.canLiquidateFractionalPositionOnSellMax && qty.compareTo(current.availableSellQuantity) == 0)
                ) {
                    val floored = qty.setScale(0, RoundingMode.DOWN)
                    nextDraft = nextDraft.copy(
                        quantityText = if (floored > BigDecimal.ZERO) floored.toPlainString() else "",
                    )
                }
            }
            recalculateDerived(
                current.copy(
                    allowsFractionalShares = enabled,
                    draft = nextDraft,
                    activeQuickFillId = if (!enabled) null else current.activeQuickFillId,
                ),
            )
        }
    }

    fun setSide(side: OrderSide) {
        _state.update { current ->
            if (current.draft.side == side) return@update current
            var nextDraft = current.draft.copy(side = side, positionIntent = null)
            var nextSizing = current.sizingMode
            var nextMargin = current.isMarginEnabled

            var candidate = current.copy(
                draft = nextDraft,
                sizingMode = nextSizing,
                isMarginEnabled = nextMargin,
                statusNotice = null,
                activeQuickFillId = null,
            )
            if (!candidate.canToggleMarginMode && nextMargin) {
                nextMargin = false
                candidate = candidate.copy(isMarginEnabled = false)
            }
            if (candidate.isShortSellModeActive && nextSizing == TradeSizingMode.NOTIONAL) {
                nextSizing = TradeSizingMode.SHARES
                nextDraft = nextDraft.copy(notionalText = "")
                candidate = candidate.copy(sizingMode = nextSizing, draft = nextDraft)
            }
            if (side == OrderSide.SELL && candidate.availableSellQuantity <= BigDecimal.ZERO &&
                nextSizing == TradeSizingMode.NOTIONAL
            ) {
                nextSizing = TradeSizingMode.SHARES
                nextDraft = nextDraft.copy(notionalText = "")
                candidate = candidate.copy(sizingMode = nextSizing, draft = nextDraft)
            }
            if (!candidate.canUseTakeProfitStopLoss && nextDraft.takeProfitStopLossEnabled) {
                nextDraft = nextDraft.copy(takeProfitStopLossEnabled = false)
                candidate = candidate.copy(draft = nextDraft)
            }
            recalculateDerived(candidate)
        }
    }

    fun setOrderType(orderType: OrderType) {
        _state.update { current ->
            if (current.draft.orderType == orderType) return@update current
            val prevNotional = TradeUiState.positiveSizeDecimal(current.draft.notionalText)
            val prevEstimatedQty = current.estimatedQuantity
            var nextSizing = current.sizingMode

            var nextDraft = current.draft.copy(
                orderType = orderType,
                limitPriceText = if (orderType.requiresLimitPrice) current.draft.limitPriceText else "",
                stopPriceText = if (orderType.requiresStopPrice) current.draft.stopPriceText else "",
                takeProfitStopLossEnabled = if (orderType == OrderType.LIMIT) current.draft.takeProfitStopLossEnabled else false,
                extendedHours = when (orderType) {
                    OrderType.MARKET, OrderType.LIMIT -> current.draft.extendedHours
                    OrderType.STOP, OrderType.STOP_LIMIT -> false
                },
                timeInForce = if (orderType == OrderType.MARKET) TimeInForce.DAY else current.draft.timeInForce,
            )

            var tempState = current.copy(draft = nextDraft)
            tempState = fillDefaultLimitOrStopPricesIfNeeded(tempState)
            nextDraft = tempState.draft

            if (orderType != OrderType.MARKET && nextSizing == TradeSizingMode.NOTIONAL) {
                nextSizing = TradeSizingMode.SHARES
                val scale = if (current.draft.side == OrderSide.SELL && current.availableSellQuantity <= BigDecimal.ZERO) {
                    0
                } else {
                    tempState.maxShareInputScale
                }
                val convPrice = tempState.limitPriceDecimal ?: tempState.stopPriceDecimal ?: current.estimatedExecutionPrice
                val rawQty = if (prevNotional != null && convPrice != null && convPrice > BigDecimal.ZERO) {
                    prevNotional.divide(convPrice, 8, RoundingMode.DOWN)
                } else {
                    prevEstimatedQty
                }
                val qtyStr = if (rawQty != null && rawQty > BigDecimal.ZERO) {
                    var floored = rawQty.setScale(scale, RoundingMode.DOWN)
                    if (current.draft.side == OrderSide.BUY && convPrice != null && convPrice > BigDecimal.ZERO) {
                        val bp = current.effectiveBuyingPower
                        if (bp != null && floored.multiply(convPrice) > bp) {
                            floored = bp.divide(convPrice, scale, RoundingMode.DOWN)
                        }
                    } else if (current.draft.side == OrderSide.SELL && current.availableSellQuantity > BigDecimal.ZERO &&
                        floored > current.availableSellQuantity
                    ) {
                        floored = current.availableSellQuantity.setScale(scale, RoundingMode.DOWN)
                    }
                    if (floored > BigDecimal.ZERO) NumberText.trimTrailingZeros(floored.toPlainString()) else ""
                } else {
                    ""
                }
                nextDraft = nextDraft.copy(quantityText = qtyStr, notionalText = "")
            }

            val nextFocus = when {
                current.activeField == TradeInputField.LIMIT_PRICE && !orderType.requiresLimitPrice -> TradeInputField.SIZE
                current.activeField == TradeInputField.STOP_PRICE && !orderType.requiresStopPrice -> TradeInputField.SIZE
                (current.activeField == TradeInputField.TAKE_PROFIT_PRICE ||
                    current.activeField == TradeInputField.STOP_LOSS_PRICE) && orderType != OrderType.LIMIT -> TradeInputField.SIZE
                else -> current.activeField
            }

            recalculateDerived(
                tempState.copy(
                    draft = nextDraft,
                    sizingMode = nextSizing,
                    activeField = nextFocus,
                    statusNotice = null,
                    activeQuickFillId = null,
                ),
            )
        }
    }

    fun selectActiveField(field: TradeInputField) {
        _state.update { current ->
            if (current.activeField == field) current else current.copy(activeField = field)
        }
    }

    fun toggleSizingMode() {
        val current = _state.value
        val nextMode = if (current.sizingMode == TradeSizingMode.NOTIONAL) {
            TradeSizingMode.SHARES
        } else {
            TradeSizingMode.NOTIONAL
        }
        if (nextMode == TradeSizingMode.NOTIONAL && !current.canUseNotionalSizing) return
        setSizingMode(nextMode, preserveValue = true)
    }

    fun setSizingMode(mode: TradeSizingMode, preserveValue: Boolean = true) {
        _state.update { current ->
            if (current.sizingMode == mode) return@update current
            if (mode == TradeSizingMode.NOTIONAL && !current.canUseNotionalSizing) return@update current

            val hadInput = current.activeSizeText.isNotEmpty()
            val prevNotional = current.estimatedNotional
            val prevQuantity = current.estimatedQuantity

            val nextDraft = when (mode) {
                TradeSizingMode.SHARES -> {
                    val qtyText = if (preserveValue && hadInput && prevQuantity != null && prevQuantity > BigDecimal.ZERO) {
                        val scale = if (current.draft.side == OrderSide.SELL && current.availableSellQuantity <= BigDecimal.ZERO) {
                            0
                        } else {
                            current.maxShareInputScale
                        }
                        var roundedQty = prevQuantity.setScale(scale, RoundingMode.DOWN)
                        if (current.draft.side == OrderSide.SELL && current.availableSellQuantity > BigDecimal.ZERO &&
                            roundedQty > current.availableSellQuantity
                        ) {
                            roundedQty = current.availableSellQuantity.setScale(scale, RoundingMode.DOWN)
                        } else if (current.draft.side == OrderSide.BUY) {
                            val bp = current.effectiveBuyingPower
                            val exec = current.estimatedExecutionPrice
                            if (bp != null && exec != null && exec > BigDecimal.ZERO && roundedQty.multiply(exec) > bp) {
                                roundedQty = bp.divide(exec, scale, RoundingMode.DOWN)
                            }
                        }
                        if (roundedQty > BigDecimal.ZERO) NumberText.trimTrailingZeros(roundedQty.toPlainString()) else ""
                    } else {
                        ""
                    }
                    current.draft.copy(quantityText = qtyText, notionalText = "")
                }
                TradeSizingMode.NOTIONAL -> {
                    val notionalText = if (preserveValue && hadInput && prevNotional != null && prevNotional > BigDecimal.ZERO) {
                        var rounded = prevNotional.setScale(2, RoundingMode.DOWN)
                        if (current.draft.side == OrderSide.BUY) {
                            val bp = current.effectiveBuyingPower
                            if (bp != null && rounded > bp) {
                                rounded = bp.setScale(2, RoundingMode.DOWN)
                            }
                        } else if (current.draft.side == OrderSide.SELL && current.availableSellQuantity > BigDecimal.ZERO &&
                            current.availableSellMarketValue > BigDecimal.ZERO
                        ) {
                            val maxNotional = current.availableSellMarketValue.setScale(2, RoundingMode.DOWN)
                            if (rounded > maxNotional) rounded = maxNotional
                        }
                        if (rounded > BigDecimal.ZERO) NumberText.trimTrailingZeros(rounded.toPlainString()) else ""
                    } else {
                        ""
                    }
                    current.draft.copy(quantityText = "", notionalText = notionalText)
                }
            }

            recalculateDerived(
                current.copy(
                    sizingMode = mode,
                    draft = nextDraft,
                    activeField = TradeInputField.SIZE,
                    statusNotice = null,
                    activeQuickFillId = null,
                ),
            )
        }
    }

    /**
     * Handles a 0ms custom keypad tap (`TradeNumberPadKey`) on the currently focused field.
     */
    fun onKeypadKey(key: TradeNumberPadKey) {
        var didAutoEnableFractional = false
        _state.update { current ->
            when (current.activeField) {
                TradeInputField.SIZE -> {
                    val raw = current.activeSizeText
                    val maxInt = if (current.sizingMode == TradeSizingMode.NOTIONAL) {
                        TradeInputLimit.NOTIONAL_MAX_INTEGER_DIGITS
                    } else {
                        TradeInputLimit.SHARES_MAX_INTEGER_DIGITS
                    }
                    val maxFrac = if (current.sizingMode == TradeSizingMode.NOTIONAL) {
                        2
                    } else if (key == TradeNumberPadKey.Decimal) {
                        current.manualShareInputScale
                    } else {
                        current.maxShareInputScale
                    }
                    val maxTotal = if (current.sizingMode == TradeSizingMode.NOTIONAL) {
                        TradeInputLimit.NOTIONAL_MAX_TOTAL_DIGITS
                    } else {
                        TradeInputLimit.SHARES_MAX_TOTAL_DIGITS
                    }
                    val updated = TradeInputFormat.applyKey(
                        key = key,
                        current = raw,
                        maxIntegerDigits = maxInt,
                        maxFractionDigits = maxFrac,
                        maxTotalDigits = maxTotal,
                    )
                    if (updated == raw) return@update current

                    var nextAllowsFractional = current.allowsFractionalShares
                    var fractionalBump = current.fractionalAutoEnabledEventId
                    var dayForcedBump = current.fractionalDayForcedEventId
                    var nextTif = current.draft.timeInForce

                    if (key == TradeNumberPadKey.Decimal && current.sizingMode == TradeSizingMode.SHARES) {
                        if (current.canEnableFractionalSharesByInput) {
                            nextAllowsFractional = true
                            fractionalBump += 1L
                            didAutoEnableFractional = true
                        }
                        if (nextTif != TimeInForce.DAY) {
                            nextTif = TimeInForce.DAY
                            dayForcedBump += 1L
                        }
                    } else if (current.sizingMode == TradeSizingMode.SHARES && updated.contains('.') && nextTif != TimeInForce.DAY) {
                        nextTif = TimeInForce.DAY
                        dayForcedBump += 1L
                    }

                    val nextDraft = when (current.sizingMode) {
                        TradeSizingMode.SHARES -> current.draft.copy(
                            quantityText = updated,
                            notionalText = "",
                            timeInForce = nextTif,
                        )
                        TradeSizingMode.NOTIONAL -> current.draft.copy(
                            notionalText = updated,
                            quantityText = "",
                        )
                    }
                    recalculateDerived(
                        current.copy(
                            draft = nextDraft,
                            allowsFractionalShares = nextAllowsFractional,
                            fractionalAutoEnabledEventId = fractionalBump,
                            fractionalDayForcedEventId = dayForcedBump,
                            statusNotice = null,
                            activeQuickFillId = null,
                        ),
                    )
                }
                TradeInputField.LIMIT_PRICE -> applyPriceKey(current, key, TradeInputField.LIMIT_PRICE)
                TradeInputField.STOP_PRICE -> applyPriceKey(current, key, TradeInputField.STOP_PRICE)
                TradeInputField.TAKE_PROFIT_PRICE -> applyPriceKey(current, key, TradeInputField.TAKE_PROFIT_PRICE)
                TradeInputField.STOP_LOSS_PRICE -> applyPriceKey(current, key, TradeInputField.STOP_LOSS_PRICE)
            }
        }
        if (didAutoEnableFractional) {
            onFractionalAutoEnabled?.invoke()
        }
    }

    private fun applyPriceKey(
        current: TradeUiState,
        key: TradeNumberPadKey,
        field: TradeInputField,
    ): TradeUiState {
        val raw = when (field) {
            TradeInputField.LIMIT_PRICE -> current.draft.limitPriceText
            TradeInputField.STOP_PRICE -> current.draft.stopPriceText
            TradeInputField.TAKE_PROFIT_PRICE -> current.draft.takeProfitPriceText
            TradeInputField.STOP_LOSS_PRICE -> current.draft.stopLossPriceText
            TradeInputField.SIZE -> return current
        }
        val parsed = DecimalParser.parse(raw)
        val maxFrac = if (parsed != null && parsed >= BigDecimal.ONE && !raw.startsWith("0.")) 2 else 4
        val updated = TradeInputFormat.applyKey(
            key = key,
            current = raw,
            maxIntegerDigits = TradeInputLimit.PRICE_MAX_INTEGER_DIGITS,
            maxFractionDigits = maxFrac,
            maxTotalDigits = TradeInputLimit.PRICE_MAX_TOTAL_DIGITS,
        )
        if (updated == raw) return current

        val nextDraft = when (field) {
            TradeInputField.LIMIT_PRICE -> current.draft.copy(limitPriceText = updated)
            TradeInputField.STOP_PRICE -> current.draft.copy(stopPriceText = updated)
            TradeInputField.TAKE_PROFIT_PRICE -> current.draft.copy(takeProfitPriceText = updated)
            TradeInputField.STOP_LOSS_PRICE -> current.draft.copy(stopLossPriceText = updated)
            TradeInputField.SIZE -> current.draft
        }
        return recalculateDerived(
            current.copy(
                draft = nextDraft,
                statusNotice = null,
                activeQuickFillId = if (field == TradeInputField.LIMIT_PRICE && current.draft.side == OrderSide.BUY) null else current.activeQuickFillId,
            ),
        )
    }

    fun setSimpleInputText(sanitizedText: String) {
        _state.update { current ->
            val nextDraft = when (current.sizingMode) {
                TradeSizingMode.SHARES -> {
                    val hasFrac = sanitizedText.contains('.')
                    current.draft.copy(
                        quantityText = sanitizedText,
                        notionalText = "",
                        timeInForce = if (hasFrac) TimeInForce.DAY else current.draft.timeInForce,
                    )
                }
                TradeSizingMode.NOTIONAL -> current.draft.copy(
                    notionalText = sanitizedText,
                    quantityText = "",
                )
            }
            recalculateDerived(current.copy(draft = nextDraft, statusNotice = null, activeQuickFillId = null))
        }
    }

    fun setExtendedHours(enabled: Boolean) {
        _state.update { current ->
            if (enabled && (!current.canUseExtendedHours || current.draft.takeProfitStopLossEnabled)) {
                return@update current
            }
            var nextDraft = current.draft.copy(extendedHours = enabled)
            var nextSizing = current.sizingMode
            if (enabled) {
                if (nextDraft.orderType == OrderType.MARKET) {
                    nextDraft = nextDraft.copy(timeInForce = TimeInForce.DAY)
                } else if (nextDraft.timeInForce != TimeInForce.DAY && nextDraft.timeInForce != TimeInForce.GTC) {
                    nextDraft = nextDraft.copy(timeInForce = TimeInForce.DAY)
                }
                if (!current.assetSupportsExtendedHoursFractionalShares) {
                    if (nextSizing == TradeSizingMode.NOTIONAL) {
                        nextSizing = TradeSizingMode.SHARES
                        nextDraft = nextDraft.copy(notionalText = "")
                    }
                    val qty = TradeUiState.positiveSizeDecimal(nextDraft.quantityText)
                    if (qty != null && qty.stripTrailingZeros().scale() > 0) {
                        val floored = qty.setScale(0, RoundingMode.DOWN)
                        nextDraft = nextDraft.copy(
                            quantityText = if (floored > BigDecimal.ZERO) floored.toPlainString() else "",
                        )
                    }
                }
            }
            recalculateDerived(
                current.copy(
                    draft = nextDraft,
                    sizingMode = nextSizing,
                    statusNotice = null,
                    activeQuickFillId = null,
                ),
            )
        }
    }

    fun setMarginEnabled(enabled: Boolean) {
        _state.update { current ->
            val nextValue = enabled && current.canToggleMarginMode
            if (current.isMarginEnabled == nextValue) return@update current
            var next = current.copy(
                isMarginEnabled = nextValue,
                statusNotice = null,
                activeQuickFillId = null,
            )
            if (next.isShortSellModeActive && next.sizingMode == TradeSizingMode.NOTIONAL) {
                next = next.copy(
                    sizingMode = TradeSizingMode.SHARES,
                    draft = next.draft.copy(notionalText = ""),
                )
            }
            if (!next.canUseTakeProfitStopLoss && next.draft.takeProfitStopLossEnabled) {
                next = next.copy(draft = next.draft.copy(takeProfitStopLossEnabled = false))
            }
            recalculateDerived(next)
        }
    }

    fun setTimeInForce(tif: TimeInForce) {
        _state.update { current ->
            var nextDraft = current.draft.copy(timeInForce = tif)
            if (tif != TimeInForce.DAY && tif != TimeInForce.GTC) {
                nextDraft = nextDraft.copy(extendedHours = false)
            }
            var clearQuick = current.activeQuickFillId
            if (tif != TimeInForce.DAY) {
                val qty = TradeUiState.positiveSizeDecimal(nextDraft.quantityText)
                if (qty != null && qty.stripTrailingZeros().scale() > 0) {
                    val floored = qty.setScale(0, RoundingMode.DOWN)
                    nextDraft = nextDraft.copy(
                        quantityText = if (floored > BigDecimal.ZERO) floored.toPlainString() else "",
                    )
                    clearQuick = null
                }
            }
            recalculateDerived(
                current.copy(
                    draft = nextDraft,
                    statusNotice = null,
                    activeQuickFillId = clearQuick,
                ),
            )
        }
    }

    fun stepLimitPrice(steps: Int) {
        if (steps == 0) return
        _state.update { current ->
            val base = current.limitPriceDecimal
                ?: current.defaultLimitReferencePrice
                ?: current.marketReferencePrice
                ?: return@update current
            if (base <= BigDecimal.ZERO) return@update current
            val nextPrice = OrderSizingValidator.stepPrice(base, steps)
            val formatted = OrderSizingValidator.apiPriceString(nextPrice)
            recalculateDerived(
                current.copy(
                    draft = current.draft.copy(limitPriceText = formatted),
                    statusNotice = null,
                    activeQuickFillId = if (current.draft.side == OrderSide.BUY) null else current.activeQuickFillId,
                ),
            )
        }
    }

    fun stepStopPrice(steps: Int) {
        if (steps == 0) return
        _state.update { current ->
            val base = current.stopPriceDecimal
                ?: current.marketReferencePrice
                ?: return@update current
            if (base <= BigDecimal.ZERO) return@update current
            val nextPrice = OrderSizingValidator.stepPrice(base, steps)
            val formatted = OrderSizingValidator.apiPriceString(nextPrice)
            recalculateDerived(
                current.copy(
                    draft = current.draft.copy(stopPriceText = formatted),
                    statusNotice = null,
                ),
            )
        }
    }

    fun fillLimitFromBid() = fillPriceFromBook { it.bidPrice }
    fun fillLimitFromMid() = fillPriceFromBook { it.defaultLimitReferencePrice }
    fun fillLimitFromAsk() = fillPriceFromBook { it.askPrice }

    private fun fillPriceFromBook(selector: (TradeUiState) -> BigDecimal?) {
        _state.update { current ->
            val target = selector(current)?.takeIf { it > BigDecimal.ZERO } ?: return@update current
            val formatted = OrderSizingValidator.apiPriceString(target)
            val nextDraft = when (current.activeField) {
                TradeInputField.STOP_PRICE -> current.draft.copy(stopPriceText = formatted)
                else -> if (current.draft.orderType.requiresLimitPrice) {
                    current.draft.copy(limitPriceText = formatted)
                } else {
                    current.draft.copy(stopPriceText = formatted)
                }
            }
            recalculateDerived(
                current.copy(
                    draft = nextDraft,
                    statusNotice = null,
                    activeQuickFillId = if (current.draft.side == OrderSide.BUY) null else current.activeQuickFillId,
                ),
            )
        }
    }

    fun setTakeProfitStopLossEnabled(enabled: Boolean) {
        _state.update { current ->
            val nextVal = enabled && current.canUseTakeProfitStopLoss
            if (current.draft.takeProfitStopLossEnabled == nextVal) return@update current
            var nextDraft = current.draft.copy(takeProfitStopLossEnabled = nextVal)
            if (nextVal) {
                nextDraft = nextDraft.copy(
                    extendedHours = false,
                    timeInForce = if (nextDraft.timeInForce == TimeInForce.DAY || nextDraft.timeInForce == TimeInForce.GTC) {
                        nextDraft.timeInForce
                    } else {
                        TimeInForce.DAY
                    },
                )
                val qty = TradeUiState.positiveSizeDecimal(nextDraft.quantityText)
                if (qty != null && qty.stripTrailingZeros().scale() > 0) {
                    val floored = qty.setScale(0, RoundingMode.DOWN)
                    nextDraft = nextDraft.copy(
                        quantityText = if (floored > BigDecimal.ZERO) floored.toPlainString() else "",
                    )
                }
            }
            recalculateDerived(
                current.copy(
                    draft = nextDraft,
                    activeField = if (!nextVal && (current.activeField == TradeInputField.TAKE_PROFIT_PRICE ||
                            current.activeField == TradeInputField.STOP_LOSS_PRICE)
                    ) {
                        TradeInputField.SIZE
                    } else {
                        current.activeField
                    },
                    statusNotice = null,
                    activeQuickFillId = null,
                ),
            )
        }
    }

    fun applyTakeProfitPreset(percent: BigDecimal) {
        _state.update { current ->
            val base = current.limitPriceDecimal ?: current.defaultLimitReferencePrice ?: current.marketReferencePrice
                ?: return@update current
            if (base <= BigDecimal.ZERO) return@update current
            val minPrice = BigDecimal("0.0001")
            val target = when (current.draft.side) {
                OrderSide.BUY -> {
                    val raw = base.multiply(BigDecimal.ONE.add(percent))
                    val scale = if (raw >= BigDecimal.ONE) 2 else 4
                    val rounded = raw.setScale(scale, RoundingMode.CEILING)
                    if (rounded > base) rounded else OrderSizingValidator.stepPrice(base, 1)
                }
                OrderSide.SELL -> {
                    val raw = base.multiply(BigDecimal.ONE.subtract(percent)).max(minPrice)
                    val scale = if (raw >= BigDecimal.ONE) 2 else 4
                    val rounded = raw.setScale(scale, RoundingMode.FLOOR)
                    if (rounded < base) rounded.max(minPrice) else OrderSizingValidator.stepPrice(base, -1)
                }
            }
            recalculateDerived(
                current.copy(
                    draft = current.draft.copy(takeProfitPriceText = OrderSizingValidator.apiPriceString(target)),
                    statusNotice = null,
                ),
            )
        }
    }

    fun applyStopLossPreset(percent: BigDecimal) {
        _state.update { current ->
            val base = current.limitPriceDecimal ?: current.defaultLimitReferencePrice ?: current.marketReferencePrice
                ?: return@update current
            if (base <= BigDecimal.ZERO) return@update current
            val minPrice = BigDecimal("0.0001")
            val target = when (current.draft.side) {
                OrderSide.BUY -> {
                    val raw = base.multiply(BigDecimal.ONE.subtract(percent)).max(minPrice)
                    val scale = if (raw >= BigDecimal.ONE) 2 else 4
                    val rounded = raw.setScale(scale, RoundingMode.FLOOR)
                    if (rounded < base) rounded.max(minPrice) else OrderSizingValidator.stepPrice(base, -1)
                }
                OrderSide.SELL -> {
                    val raw = base.multiply(BigDecimal.ONE.add(percent))
                    val scale = if (raw >= BigDecimal.ONE) 2 else 4
                    val rounded = raw.setScale(scale, RoundingMode.CEILING)
                    if (rounded > base) rounded else OrderSizingValidator.stepPrice(base, 1)
                }
            }
            recalculateDerived(
                current.copy(
                    draft = current.draft.copy(stopLossPriceText = OrderSizingValidator.apiPriceString(target)),
                    statusNotice = null,
                ),
            )
        }
    }

    fun applyQuickFill(chip: TradeQuickFillChip) {
        _state.update { current ->
            if (!current.quickFillAvailable) {
                return@update current.copy(activeQuickFillId = null)
            }
            when (chip) {
                is TradeQuickFillChip.FixedDollar -> {
                    if (!current.canUseNotionalSizing) return@update current
                    var target = chip.amount.setScale(2, RoundingMode.DOWN)
                    if (current.draft.side == OrderSide.BUY) {
                        val bp = current.effectiveBuyingPower?.setScale(2, RoundingMode.DOWN)
                        if (bp != null && target > bp) target = bp
                    } else if (current.availableSellQuantity > BigDecimal.ZERO && current.availableSellMarketValue > BigDecimal.ZERO) {
                        val maxSellVal = current.availableSellMarketValue.setScale(2, RoundingMode.DOWN)
                        if (target > maxSellVal) target = maxSellVal
                    }
                    if (target < OrderSizingValidator.MINIMUM_NOTIONAL) return@update current
                    recalculateDerived(
                        current.copy(
                            sizingMode = TradeSizingMode.NOTIONAL,
                            activeField = TradeInputField.SIZE,
                            draft = current.draft.copy(
                                quantityText = "",
                                notionalText = NumberText.trimTrailingZeros(target.toPlainString()),
                            ),
                            statusNotice = null,
                            activeQuickFillId = chip.id,
                        ),
                    )
                }
                is TradeQuickFillChip.Percent -> {
                    val clamped = chip.fraction.max(BigDecimal.ZERO).min(BigDecimal.ONE)
                    if (current.sizingMode == TradeSizingMode.NOTIONAL) {
                        if (current.draft.side == OrderSide.SELL && clamped >= BigDecimal.ONE) {
                            fillQuantityPercent(current, clamped, chip.id)
                        } else {
                            fillNotionalPercent(current, clamped, chip.id)
                        }
                    } else {
                        fillQuantityPercent(current, clamped, chip.id)
                    }
                }
            }
        }
    }

    private fun fillQuantityPercent(current: TradeUiState, percent: BigDecimal, chipId: String): TradeUiState {
        val scale: Int
        val rawQty: BigDecimal = when (current.draft.side) {
            OrderSide.BUY -> {
                val bp = current.effectiveBuyingPower ?: return current
                val price = current.buyQuickFillSharePrice ?: return current
                if (bp <= BigDecimal.ZERO || price <= BigDecimal.ZERO) return current
                scale = current.maxShareInputScale
                bp.multiply(percent).divide(price, scale + 2, RoundingMode.DOWN)
            }
            OrderSide.SELL -> {
                if (current.availableSellQuantity > BigDecimal.ZERO) {
                    if (percent >= BigDecimal.ONE && current.canLiquidateFractionalPositionOnSellMax) {
                        scale = 6
                        current.availableSellQuantity
                    } else {
                        scale = current.maxShareInputScale
                        if (percent >= BigDecimal.ONE) current.availableSellQuantity else current.availableSellQuantity.multiply(percent)
                    }
                } else if (current.isShortSellModeActive) {
                    val bp = current.accountBuyingPower ?: return current
                    val ref = current.shortOrderReferencePrice() ?: return current
                    if (bp <= BigDecimal.ZERO || ref <= BigDecimal.ZERO) return current
                    scale = 0
                    bp.divide(ref, MathContext.DECIMAL128).multiply(percent)
                } else {
                    return current
                }
            }
        }

        var floored = rawQty.setScale(scale, RoundingMode.DOWN)
        if (current.draft.side == OrderSide.BUY) {
            val bp = current.effectiveBuyingPower
            val price = current.buyQuickFillSharePrice
            if (bp != null && price != null && price > BigDecimal.ZERO && floored.multiply(price) > bp) {
                val step = if (scale <= 0) BigDecimal.ONE else BigDecimal.ONE.movePointLeft(scale)
                floored = floored.subtract(step).max(BigDecimal.ZERO)
            }
        } else if (current.availableSellQuantity > BigDecimal.ZERO && floored > current.availableSellQuantity) {
            floored = current.availableSellQuantity.setScale(scale, RoundingMode.DOWN)
        }

        if (floored <= BigDecimal.ZERO) return current

        return recalculateDerived(
            current.copy(
                sizingMode = TradeSizingMode.SHARES,
                activeField = TradeInputField.SIZE,
                draft = current.draft.copy(
                    notionalText = "",
                    quantityText = NumberText.trimTrailingZeros(floored.toPlainString()),
                ),
                statusNotice = null,
                activeQuickFillId = chipId,
            ),
        )
    }

    private fun fillNotionalPercent(current: TradeUiState, percent: BigDecimal, chipId: String): TradeUiState {
        if (!current.canUseNotionalSizing) return fillQuantityPercent(current, percent, chipId)
        val base = when (current.draft.side) {
            OrderSide.BUY -> current.effectiveBuyingPower
            OrderSide.SELL -> current.availableSellMarketValue.takeIf { it > BigDecimal.ZERO }
        } ?: return current
        if (base <= BigDecimal.ZERO) return current

        var floored = base.multiply(percent).setScale(2, RoundingMode.DOWN)
        if (current.draft.side == OrderSide.BUY) {
            val bp = current.effectiveBuyingPower
            if (bp != null && floored > bp) floored = bp.setScale(2, RoundingMode.DOWN)
        } else if (current.availableSellQuantity > BigDecimal.ZERO) {
            val exec = current.estimatedExecutionPrice
            if (exec != null && exec > BigDecimal.ZERO) {
                val maxNotional = current.availableSellQuantity.multiply(exec).setScale(2, RoundingMode.DOWN)
                if (floored > maxNotional) floored = maxNotional
            }
        }

        if (floored < OrderSizingValidator.MINIMUM_NOTIONAL) return current
        return recalculateDerived(
            current.copy(
                sizingMode = TradeSizingMode.NOTIONAL,
                activeField = TradeInputField.SIZE,
                draft = current.draft.copy(
                    quantityText = "",
                    notionalText = NumberText.trimTrailingZeros(floored.toPlainString()),
                ),
                statusNotice = null,
                activeQuickFillId = chipId,
            ),
        )
    }

    fun resolvedSubmissionDraft(orderDraft: OrderDraft = _state.value.draft): OrderDraft {
        val current = _state.value
        return OrderSizingValidator.resolveSubmissionDraft(
            draft = orderDraft,
            referencePrice = current.estimatedExecutionPrice,
            availableSellQty = current.availableSellQuantity,
            allowsFractionalShares = current.allowsFractionalShares,
            assetSupportsExtendedHoursFractional = current.assetSupportsExtendedHoursFractionalShares,
        )
    }

    fun buildConfirmationSnapshot(): TradeOrderConfirmationSnapshot? {
        val current = _state.value
        if (!current.validation.canSubmit) return null

        val wireDraft = resolvedSubmissionDraft(current.draft)
        val protectivePrice = current.marketExtendedHoursLimitPrice
        val estNotional = if (current.usesWholeShareNotionalConversion) {
            val wireQty = TradeUiState.positiveSizeDecimal(wireDraft.quantityText)
            val exec = current.estimatedExecutionPrice
            if (wireQty != null && exec != null && exec > BigDecimal.ZERO) wireQty.multiply(exec) else current.estimatedNotional
        } else {
            current.estimatedNotional
        }

        val requiredBuyNotional = if (protectivePrice != null) {
            TradeUiState.positiveSizeDecimal(wireDraft.quantityText)?.multiply(protectivePrice) ?: estNotional
        } else {
            estNotional
        }
        val usesMarginBuy = current.draft.side == OrderSide.BUY &&
            !current.isClosingShortPosition &&
            current.cashBuyingPower != null &&
            requiredBuyNotional != null &&
            requiredBuyNotional > current.cashBuyingPower!!

        val requestedQty = TradeUiState.positiveSizeDecimal(current.draft.quantityText) ?: current.estimatedQuantity
        val isShortSell = current.draft.side == OrderSide.SELL &&
            (TradeUiState.positiveSizeDecimal(current.draft.quantityText) != null ||
                TradeUiState.positiveSizeDecimal(current.draft.notionalText) != null) &&
            (current.availableSellQuantity <= BigDecimal.ZERO ||
                (requestedQty != null && requestedQty > current.availableSellQuantity))

        return TradeOrderConfirmationSnapshot(
            clientOrderId = "vicu-${UUID.randomUUID().toString().lowercase()}",
            originalOrderType = current.draft.orderType,
            order = current.draft,
            submissionOrder = wireDraft,
            protectiveLimitPrice = protectivePrice,
            assetName = current.assetDisplayName,
            estimatedNotional = estNotional,
            estimatedQuantity = current.estimatedQuantity,
            estimatedExecutionPrice = current.estimatedExecutionPrice,
            currencyCode = current.currencyCode,
            environment = current.environment,
            isDemoMode = current.isDemoMode,
            isMarginEnabled = current.isMarginEnabled,
            isShortSell = isShortSell,
            usesMarginBuyingPower = usesMarginBuy,
            takeProfitReturnFraction = if (current.draft.takeProfitStopLossEnabled) current.takeProfitReturnFraction else null,
            stopLossReturnFraction = if (current.draft.takeProfitStopLossEnabled) current.stopLossReturnFraction else null,
            warnings = current.warnings,
        )
    }

    suspend fun submit(snapshot: TradeOrderConfirmationSnapshot): TradeSubmitOutcome {
        if (!submitLock.compareAndSet(false, true)) {
            return TradeSubmitOutcome.Failure("Submitting...")
        }
        try {
            _state.update { it.copy(isSubmitting = true, statusNotice = null) }
            val current = _state.value
            if (!current.validation.canSubmit) {
                val msg = current.validation.issues.firstOrNull()?.message ?: "Order unavailable."
                _state.update { it.copy(isSubmitting = false, statusNotice = msg) }
                return TradeSubmitOutcome.Failure(msg)
            }
            val order = dataSource.submitOrder(
                originalOrderType = snapshot.originalOrderType,
                wireDraft = snapshot.submissionOrder,
                clientOrderId = snapshot.clientOrderId,
                referencePrice = snapshot.estimatedExecutionPrice,
                confirmedEnvironment = snapshot.environment,
            )
            _state.update {
                it.copy(
                    isSubmitting = false,
                    submittedOrder = order,
                    statusNotice = null,
                )
            }
            return TradeSubmitOutcome.Success(order)
        } catch (cancel: CancellationException) {
            _state.update { it.copy(isSubmitting = false) }
            throw cancel
        } catch (err: Throwable) {
            val msg = err.message?.takeIf { it.isNotBlank() } ?: "Order submission failed."
            _state.update { it.copy(isSubmitting = false, statusNotice = msg) }
            return TradeSubmitOutcome.Failure(msg)
        } finally {
            submitLock.set(false)
        }
    }

    private fun observeRealtimeQuotes() {
        scope.launch {
            alpacaStreamEvents.collect { event ->
                when (event) {
                    is AssetRealtimeEvent.Quote -> if (event.symbol.equals(normalizedTicker, ignoreCase = true)) {
                        _state.update { cur ->
                            val next = fillDefaultLimitOrStopPricesIfNeeded(cur.copy(realtimeQuote = event.quote))
                            recalculateDerived(next)
                        }
                    }
                    is AssetRealtimeEvent.Trade -> if (event.symbol.equals(normalizedTicker, ignoreCase = true)) {
                        _state.update { cur ->
                            val next = fillDefaultLimitOrStopPricesIfNeeded(cur.copy(realtimeTrade = event.trade))
                            recalculateDerived(next)
                        }
                    }
                    else -> Unit
                }
            }
        }
        scope.launch {
            vicuStreamQuotes.collect { update ->
                if (!update.symbol.equals(normalizedTicker, ignoreCase = true)) return@collect
                val price = update.effectivePrice ?: update.lastDone ?: return@collect
                val syntheticTrade = AlpacaStockTrade(
                    timestamp = update.effectiveTimestampIso ?: update.timestampIso,
                    price = price,
                )
                _state.update { cur ->
                    val next = fillDefaultLimitOrStopPricesIfNeeded(cur.copy(realtimeTrade = syntheticTrade))
                    recalculateDerived(next)
                }
            }
        }
    }

    private fun fillDefaultLimitOrStopPricesIfNeeded(current: TradeUiState): TradeUiState {
        var nextDraft = current.draft
        val ref = current.defaultLimitReferencePrice ?: current.marketReferencePrice ?: return current
        if (nextDraft.orderType.requiresLimitPrice && NumberText.trimTrailingZeros(nextDraft.limitPriceText).isEmpty()) {
            nextDraft = nextDraft.copy(limitPriceText = OrderSizingValidator.apiPriceString(ref))
        }
        if (nextDraft.orderType.requiresStopPrice && NumberText.trimTrailingZeros(nextDraft.stopPriceText).isEmpty()) {
            val stopDefault = current.marketReferencePrice ?: ref
            nextDraft = nextDraft.copy(stopPriceText = OrderSizingValidator.apiPriceString(stopDefault))
        }
        return if (nextDraft == current.draft) current else current.copy(draft = nextDraft)
    }

    private fun recalculateDerived(current: TradeUiState): TradeUiState {
        val (execPrice, execSource) = calculateEstimatedExecutionPrice(current)
        val wireDraft = OrderSizingValidator.resolveSubmissionDraft(
            draft = current.draft,
            referencePrice = execPrice,
            availableSellQty = current.availableSellQuantity,
            allowsFractionalShares = current.allowsFractionalShares,
            assetSupportsExtendedHoursFractional = current.assetSupportsExtendedHoursFractionalShares,
        )
        val estNotional = calculateEstimatedNotional(current.draft, execPrice)
        val estQty = calculateEstimatedQuantity(current, execPrice)

        val warnings = mutableListOf<String>()
        val baseValidation = if (current.context == null && !current.isLoadingContext && !current.isDemoMode) {
            OrderValidationResult(
                listOf(OrderValidationIssue(OrderValidationIssueKind.GENERIC, "Trading context is not loaded.")),
            )
        } else {
            OrderSizingValidator.validate(
                draft = current.draft,
                account = current.currentAccount,
                asset = current.currentAsset,
                position = current.currentPosition,
                executionPrice = execPrice,
                isMarginEnabled = current.isMarginEnabled,
                allowsFractionalShares = current.allowsFractionalShares,
            )
        }

        // Preserve accurate price-unavailable messaging when extended hours market cannot resolve reference price.
        val resolvedIssues = baseValidation.issues.map { issue ->
            if (current.usesMarketExtendedHoursExecution && execPrice == null &&
                issue.kind == OrderValidationIssueKind.GENERIC &&
                issue.message.contains("limit price", ignoreCase = true)
            ) {
                OrderValidationIssue(OrderValidationIssueKind.GENERIC, "Latest executable price is unavailable.")
            } else {
                issue
            }
        }

        if (execPrice == null) {
            warnings += "Latest executable price is unavailable."
        }
        if (wireDraft.orderType == OrderType.MARKET && !current.allowsFractionalShares &&
            TradeUiState.positiveSizeDecimal(current.draft.notionalText) != null &&
            estQty == BigDecimal.ZERO && execPrice != null
        ) {
            warnings += "Amount is less than 1 whole share."
        }

        return current.copy(
            estimatedExecutionPrice = execPrice,
            estimatedExecutionPriceSource = execSource,
            estimatedNotional = estNotional,
            estimatedQuantity = estQty,
            validation = OrderValidationResult(resolvedIssues.distinct()),
            warnings = warnings.distinct(),
        )
    }

    private fun calculateEstimatedExecutionPrice(current: TradeUiState): Pair<BigDecimal?, TradeExecutionPriceSource?> {
        if (current.draft.orderType.requiresLimitPrice) {
            val limit = current.limitPriceDecimal
            if (limit != null && limit > BigDecimal.ZERO) {
                return limit to TradeExecutionPriceSource.LIMIT
            }
        }
        if (current.draft.orderType == OrderType.STOP) {
            val stop = current.stopPriceDecimal
            if (stop != null && stop > BigDecimal.ZERO) {
                return stop to TradeExecutionPriceSource.STOP
            }
        }

        val refLast = current.lastPrice
        val bid = current.bidPrice
        val ask = current.askPrice
        return when (current.draft.side) {
            OrderSide.BUY -> when {
                ask != null && current.isReasonableQuote(ask, refLast) -> ask to TradeExecutionPriceSource.ASK
                refLast != null -> refLast to TradeExecutionPriceSource.LAST
                bid != null -> bid to TradeExecutionPriceSource.BID
                ask != null -> ask to TradeExecutionPriceSource.ASK
                else -> null to null
            }
            OrderSide.SELL -> when {
                bid != null && current.isReasonableQuote(bid, refLast) -> bid to TradeExecutionPriceSource.BID
                refLast != null -> refLast to TradeExecutionPriceSource.LAST
                ask != null -> ask to TradeExecutionPriceSource.ASK
                bid != null -> bid to TradeExecutionPriceSource.BID
                else -> null to null
            }
        }
    }

    private fun calculateEstimatedNotional(draft: OrderDraft, executionPrice: BigDecimal?): BigDecimal? {
        TradeUiState.positiveSizeDecimal(draft.notionalText)?.let { return it }
        val qty = TradeUiState.positiveSizeDecimal(draft.quantityText) ?: return null
        if (executionPrice == null || executionPrice <= BigDecimal.ZERO) return null
        return qty.multiply(executionPrice)
    }

    private fun calculateEstimatedQuantity(current: TradeUiState, executionPrice: BigDecimal?): BigDecimal? {
        TradeUiState.positiveSizeDecimal(current.draft.quantityText)?.let { return it }
        val notional = TradeUiState.positiveSizeDecimal(current.draft.notionalText) ?: return null
        if (executionPrice == null || executionPrice <= BigDecimal.ZERO) return null

        val scale = if (current.allowsFractionalShares) 6 else 0
        val conversionPrice = if (!current.allowsFractionalShares &&
            current.draft.orderType == OrderType.MARKET &&
            current.draft.side == OrderSide.BUY
        ) {
            OrderSizingValidator.protectiveMarketLimitPrice(executionPrice, OrderSide.BUY) ?: executionPrice
        } else {
            executionPrice
        }
        if (conversionPrice <= BigDecimal.ZERO) return null
        var qty = notional.divide(conversionPrice, scale, RoundingMode.DOWN)
        if (current.draft.side == OrderSide.SELL && current.availableSellQuantity > BigDecimal.ZERO &&
            qty > current.availableSellQuantity
        ) {
            qty = current.availableSellQuantity.setScale(scale, RoundingMode.DOWN)
        }
        return qty
    }
}
