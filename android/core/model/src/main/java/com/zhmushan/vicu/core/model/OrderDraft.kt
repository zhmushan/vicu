package com.zhmushan.vicu.core.model

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

enum class OrderSide(val rawValue: String) {
    BUY("buy"),
    SELL("sell"),
}

enum class OrderPositionIntent(val rawValue: String) {
    BUY_TO_OPEN("buy_to_open"),
    BUY_TO_CLOSE("buy_to_close"),
    SELL_TO_OPEN("sell_to_open"),
    SELL_TO_CLOSE("sell_to_close"),
    ;

    val side: OrderSide
        get() = when (this) {
            BUY_TO_OPEN, BUY_TO_CLOSE -> OrderSide.BUY
            SELL_TO_OPEN, SELL_TO_CLOSE -> OrderSide.SELL
        }
}

enum class OrderType(val rawValue: String) {
    MARKET("market"),
    LIMIT("limit"),
    STOP("stop"),
    STOP_LIMIT("stop_limit"),
    ;

    val requiresLimitPrice: Boolean
        get() = this == LIMIT || this == STOP_LIMIT

    val requiresStopPrice: Boolean
        get() = this == STOP || this == STOP_LIMIT
}

enum class TimeInForce(val rawValue: String) {
    DAY("day"),
    GTC("gtc"),
    OPG("opg"),
    CLS("cls"),
    IOC("ioc"),
    FOK("fok"),
    ;

    val title: String
        get() = rawValue.uppercase()
}

enum class TradeSizingMode(val rawValue: String) {
    SHARES("shares"),
    NOTIONAL("notional"),
}

sealed class OrderDraftError(message: String) : IllegalArgumentException(message) {
    data object MissingSymbol : OrderDraftError("Enter a stock symbol.")
    data object MissingSize : OrderDraftError("Enter a share quantity or dollar amount.")
    data object ConflictingSize : OrderDraftError("Enter either quantity or notional amount, not both.")
    data object InvalidQuantity : OrderDraftError("Quantity must be greater than 0.")
    data object InvalidQuantityFormat : OrderDraftError("Quantity format is invalid. Use up to 6 decimal places.")
    data object InvalidNotional : OrderDraftError("Amount must be greater than 0.")
    data object MissingLimitPrice : OrderDraftError("Enter a limit price.")
    data object InvalidLimitPrice : OrderDraftError("Limit price must be greater than 0.")
    data object InvalidLimitPriceIncrement :
        OrderDraftError("Limit price supports up to 2 decimals at $1+, or 4 decimals below $1.")
    data object MissingStopPrice : OrderDraftError("Enter a stop price.")
    data object InvalidStopPrice : OrderDraftError("Stop price must be greater than 0.")
    data object InvalidStopPriceIncrement :
        OrderDraftError("Stop price supports up to 2 decimals at $1+, or 4 decimals below $1.")
    data object NotionalRequiresDay : OrderDraftError("Notional orders require DAY time in force.")
    data object ExtendedHoursRequiresLimitDayOrGtc :
        OrderDraftError("Extended hours requires a limit order with DAY or GTC time in force.")
    data object TakeProfitStopLossRequiresLimitOrder :
        OrderDraftError("Take profit / stop loss is only supported for limit orders.")
    data object TakeProfitStopLossIncompatibleWithExtendedHours :
        OrderDraftError("Take profit / stop loss cannot be used with extended hours.")
    data object TakeProfitStopLossRequiresDayOrGtc :
        OrderDraftError("Take profit / stop loss requires DAY or GTC time in force.")
    data object TakeProfitStopLossRequiresWholeShares :
        OrderDraftError("Take profit / stop loss requires whole shares.")
    data object MissingTakeProfitOrStopLoss :
        OrderDraftError("Enter a take-profit or stop-loss price.")
    data object InvalidTakeProfitPrice : OrderDraftError("Enter a valid take-profit price.")
    data object InvalidTakeProfitPriceIncrement :
        OrderDraftError("Take-profit price must use valid price increments.")
    data object TakeProfitMustBeAboveLimitPrice :
        OrderDraftError("Take-profit price must be above the buy limit price.")
    data object TakeProfitMustBeBelowLimitPrice :
        OrderDraftError("Take-profit price must be below the sell limit price.")
    data object InvalidStopLossPrice : OrderDraftError("Enter a valid stop-loss price.")
    data object InvalidStopLossPriceIncrement :
        OrderDraftError("Stop-loss price must use valid price increments.")
    data object StopLossMustBeBelowLimitPrice :
        OrderDraftError("Stop-loss price must be below the buy limit price.")
    data object StopLossMustBeAboveLimitPrice :
        OrderDraftError("Stop-loss price must be above the sell limit price.")
}

data class OrderDraft(
    val symbol: String = "AAPL",
    val side: OrderSide = OrderSide.BUY,
    val orderType: OrderType = OrderType.MARKET,
    val timeInForce: TimeInForce = TimeInForce.DAY,
    val quantityText: String = "",
    val notionalText: String = "",
    val limitPriceText: String = "",
    val stopPriceText: String = "",
    val extendedHours: Boolean = false,
    val positionIntent: OrderPositionIntent? = null,
    val takeProfitStopLossEnabled: Boolean = false,
    val takeProfitPriceText: String = "",
    val stopLossPriceText: String = "",
) {
    val normalizedSymbol: String
        get() = symbol.trim().uppercase()

    val estimatedNotional: BigDecimal?
        get() = NumberParser.decimal(notionalText)

    val hasTakeProfitPrice: Boolean
        get() {
            if (!takeProfitStopLossEnabled) return false
            val value = NumberParser.decimal(NumberText.trimTrailingZeros(takeProfitPriceText)) ?: return false
            return value > BigDecimal.ZERO
        }

    val hasStopLossPrice: Boolean
        get() {
            if (!takeProfitStopLossEnabled) return false
            val value = NumberParser.decimal(NumberText.trimTrailingZeros(stopLossPriceText)) ?: return false
            return value > BigDecimal.ZERO
        }

    val resolvedOrderClass: String?
        get() = if (!takeProfitStopLossEnabled) {
            null
        } else {
            when {
                hasTakeProfitPrice && hasStopLossPrice -> "bracket"
                hasTakeProfitPrice || hasStopLossPrice -> "oto"
                else -> null
            }
        }

    fun requestPayload(clientOrderId: String? = null): AlpacaOrderRequest {
        val cleanSymbol = normalizedSymbol
        if (cleanSymbol.isEmpty()) throw OrderDraftError.MissingSymbol

        val quantity = normalizedSizeText(quantityText)
        val notional = normalizedSizeText(notionalText)
        val limitPrice = if (orderType.requiresLimitPrice) {
            normalizeLocaleDecimalText(limitPriceText)
        } else {
            ""
        }
        val stopPrice = if (orderType.requiresStopPrice) {
            normalizeLocaleDecimalText(stopPriceText)
        } else {
            ""
        }

        if (quantity.isEmpty() && notional.isEmpty()) {
            throw OrderDraftError.MissingSize
        }
        if (quantity.isNotEmpty() && notional.isNotEmpty()) {
            throw OrderDraftError.ConflictingSize
        }

        if (quantity.isNotEmpty()) {
            requirePositiveDecimal(quantity, OrderDraftError.InvalidQuantity)
            requireValidStockQuantity(quantity)
        }

        if (notional.isNotEmpty()) {
            requirePositiveDecimal(notional, OrderDraftError.InvalidNotional)
            if (orderType != OrderType.MARKET) {
                throw OrderDraftError.NotionalRequiresDay
            }
            if (timeInForce != TimeInForce.DAY) {
                throw OrderDraftError.NotionalRequiresDay
            }
        }

        if (orderType.requiresLimitPrice && limitPrice.isEmpty()) {
            throw OrderDraftError.MissingLimitPrice
        }

        if (limitPrice.isNotEmpty()) {
            requirePositiveDecimal(limitPrice, OrderDraftError.InvalidLimitPrice)
            requireValidPriceIncrement(limitPrice, OrderDraftError.InvalidLimitPriceIncrement)
        }

        if (orderType.requiresStopPrice && stopPrice.isEmpty()) {
            throw OrderDraftError.MissingStopPrice
        }

        if (stopPrice.isNotEmpty()) {
            requirePositiveDecimal(stopPrice, OrderDraftError.InvalidStopPrice)
            requireValidPriceIncrement(stopPrice, OrderDraftError.InvalidStopPriceIncrement)
        }

        if (extendedHours && (orderType != OrderType.LIMIT || (timeInForce != TimeInForce.DAY && timeInForce != TimeInForce.GTC))) {
            throw OrderDraftError.ExtendedHoursRequiresLimitDayOrGtc
        }

        var orderClass: String? = null
        var takeProfitRequest: AlpacaTakeProfitRequest? = null
        var stopLossRequest: AlpacaStopLossRequest? = null

        if (takeProfitStopLossEnabled) {
            if (orderType != OrderType.LIMIT) throw OrderDraftError.TakeProfitStopLossRequiresLimitOrder
            if (extendedHours) throw OrderDraftError.TakeProfitStopLossIncompatibleWithExtendedHours
            if (timeInForce != TimeInForce.DAY && timeInForce != TimeInForce.GTC) {
                throw OrderDraftError.TakeProfitStopLossRequiresDayOrGtc
            }
            if (notional.isNotEmpty() || isFractionalQuantityText(quantity)) {
                throw OrderDraftError.TakeProfitStopLossRequiresWholeShares
            }

            val takeProfitText = normalizeLocaleDecimalText(takeProfitPriceText)
            val stopLossText = normalizeLocaleDecimalText(stopLossPriceText)

            if (takeProfitText.isEmpty() && stopLossText.isEmpty()) {
                throw OrderDraftError.MissingTakeProfitOrStopLoss
            }

            val limitValue = NumberParser.decimal(limitPrice)

            if (takeProfitText.isNotEmpty()) {
                requirePositiveDecimal(takeProfitText, OrderDraftError.InvalidTakeProfitPrice)
                requireValidPriceIncrement(takeProfitText, OrderDraftError.InvalidTakeProfitPriceIncrement)
                val tpValue = NumberParser.decimal(takeProfitText)
                if (limitValue != null && tpValue != null) {
                    when (side) {
                        OrderSide.BUY -> if (tpValue <= limitValue) throw OrderDraftError.TakeProfitMustBeAboveLimitPrice
                        OrderSide.SELL -> if (tpValue >= limitValue) throw OrderDraftError.TakeProfitMustBeBelowLimitPrice
                    }
                }
                takeProfitRequest = AlpacaTakeProfitRequest(limitPrice = takeProfitText)
            }

            if (stopLossText.isNotEmpty()) {
                requirePositiveDecimal(stopLossText, OrderDraftError.InvalidStopLossPrice)
                requireValidPriceIncrement(stopLossText, OrderDraftError.InvalidStopLossPriceIncrement)
                val slValue = NumberParser.decimal(stopLossText)
                if (limitValue != null && slValue != null) {
                    when (side) {
                        OrderSide.BUY -> if (slValue >= limitValue) throw OrderDraftError.StopLossMustBeBelowLimitPrice
                        OrderSide.SELL -> if (slValue <= limitValue) throw OrderDraftError.StopLossMustBeAboveLimitPrice
                    }
                }
                stopLossRequest = AlpacaStopLossRequest(stopPrice = stopLossText, limitPrice = null)
            }

            orderClass = if (takeProfitRequest != null && stopLossRequest != null) "bracket" else "oto"
        }

        return AlpacaOrderRequest(
            symbol = cleanSymbol,
            qty = NumberText.nilIfEmpty(quantity),
            notional = NumberText.nilIfEmpty(notional),
            side = side.rawValue,
            type = orderType.rawValue,
            positionIntent = positionIntent?.rawValue,
            timeInForce = timeInForce.rawValue,
            limitPrice = NumberText.nilIfEmpty(limitPrice),
            stopPrice = NumberText.nilIfEmpty(stopPrice),
            trailPrice = null,
            trailPercent = null,
            extendedHours = if (extendedHours) true else null,
            clientOrderId = clientOrderId?.let { NumberText.nilIfEmpty(it) },
            orderClass = orderClass,
            takeProfit = takeProfitRequest,
            stopLoss = stopLossRequest,
        )
    }

    companion object {
        fun normalizeLocaleDecimalText(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return ""
            val parsed = DecimalParser.parse(trimmed)
            val normalized = if (parsed != null && trimmed.contains(',') && !trimmed.contains('.')) {
                parsed.toPlainString()
            } else {
                trimmed
            }
            return NumberText.trimTrailingZeros(normalized)
        }

        fun isValidPriceIncrement(text: String): Boolean {
            val normalized = normalizeLocaleDecimalText(text)
            val value = NumberParser.decimal(normalized) ?: return false
            if (value <= BigDecimal.ZERO) return false
            val dotIndex = normalized.indexOf('.')
            val fractionLength = if (dotIndex >= 0) normalized.length - dotIndex - 1 else 0
            return if (value >= BigDecimal.ONE) fractionLength <= 2 else fractionLength <= 4
        }

        fun normalizedSizeText(text: String): String {
            val normalized = normalizeLocaleDecimalText(text)
            if (normalized.isEmpty()) return ""
            val value = NumberParser.decimal(normalized) ?: return normalized
            return if (value.compareTo(BigDecimal.ZERO) == 0) "" else normalized
        }

        private fun isFractionalQuantityText(text: String): Boolean {
            val value = NumberParser.decimal(text) ?: return false
            val absVal = value.abs()
            return absVal.stripTrailingZeros().scale() > 0
        }

        private fun requirePositiveDecimal(text: String, error: OrderDraftError) {
            val value = NumberParser.decimal(text)
            if (value == null || value <= BigDecimal.ZERO) {
                throw error
            }
        }

        private fun requireValidStockQuantity(text: String) {
            if (text.isEmpty()) throw OrderDraftError.InvalidQuantityFormat
            var index = 0
            if (text[index] == '0') {
                index++
                if (index < text.length && text[index] != '.') {
                    throw OrderDraftError.InvalidQuantityFormat
                }
            } else if (text[index] in '1'..'9') {
                index++
                while (index < text.length && text[index] in '0'..'9') {
                    index++
                }
            } else {
                throw OrderDraftError.InvalidQuantityFormat
            }

            if (index < text.length) {
                if (text[index] != '.') throw OrderDraftError.InvalidQuantityFormat
                index++
                val fracStart = index
                while (index < text.length && text[index] in '0'..'9') {
                    index++
                }
                val fracCount = index - fracStart
                if (index != text.length || fracCount < 1 || fracCount > 6) {
                    throw OrderDraftError.InvalidQuantityFormat
                }
            }
        }

        private fun requireValidPriceIncrement(text: String, error: OrderDraftError) {
            val value = NumberParser.decimal(text) ?: throw error
            val dotIndex = text.indexOf('.')
            val fractionLength = if (dotIndex >= 0) text.length - dotIndex - 1 else 0
            if (value >= BigDecimal.ONE && fractionLength > 2) throw error
            if (value < BigDecimal.ONE && fractionLength > 4) throw error
        }
    }
}

enum class OrderValidationIssueKind {
    GENERIC,
    MISSING_INPUT,
    MISSING_TAKE_PROFIT_OR_STOP_LOSS,
    INVALID_TAKE_PROFIT_STOP_LOSS,
    NOTIONAL_BELOW_MINIMUM,
    NOTIONAL_BELOW_ONE_SHARE,
    BUY_EXCEEDS_BUYING_POWER,
    SELL_EXCEEDS_POSITION,
    SHORT_EXCEEDS_BUYING_POWER,
    FRACTIONAL_SHORT_UNSUPPORTED,
    FRACTIONAL_REQUIRES_DAY,
    NOTIONAL_REQUIRES_DAY,
    ACCOUNT_TRADING_BLOCKED,
    ASSET_NOT_TRADABLE,
    ASSET_NOT_FRACTIONABLE,
}

data class OrderValidationIssue(
    val kind: OrderValidationIssueKind,
    val message: String,
)

data class OrderValidationResult(
    val issues: List<OrderValidationIssue> = emptyList(),
) {
    val canSubmit: Boolean
        get() = issues.isEmpty()
}

/**
 * Pure [BigDecimal] buying-power, protective collar, fractional, and tick-step validator
 * ported from iOS `Features/Trade/TradeStore.swift` (cash-first defaults).
 */
object OrderSizingValidator {
    val MINIMUM_NOTIONAL: BigDecimal = BigDecimal.ONE
    val MARKET_BUY_COLLAR: BigDecimal = BigDecimal("1.03")
    val MARKET_SELL_COLLAR: BigDecimal = BigDecimal("0.97")

    /**
     * Cash-first buying power floor without borrowing on margin:
     * `min(nonMarginableBuyingPower, cash, buyingPower).coerceAtLeast(0)`.
     */
    fun cashBuyingPower(account: AlpacaAccount?): BigDecimal? {
        account ?: return null
        val nonMarginable = NumberParser.decimal(account.nonMarginableBuyingPower)
        val cash = NumberParser.decimal(account.cash)
        val totalBp = NumberParser.decimal(account.buyingPower)

        val cashBounds = listOfNotNull(nonMarginable, cash)
        val minCashBound = cashBounds.minOrNull()
        return when {
            minCashBound != null && totalBp != null -> minCashBound.min(totalBp).max(BigDecimal.ZERO)
            minCashBound != null -> minCashBound.max(BigDecimal.ZERO)
            totalBp != null -> totalBp.max(BigDecimal.ZERO)
            else -> null
        }
    }

    fun accountBuyingPower(account: AlpacaAccount?, asset: AlpacaAsset?): BigDecimal? {
        account ?: return null
        if (asset?.marginable == false) {
            NumberParser.decimal(account.nonMarginableBuyingPower)?.let { return it.max(BigDecimal.ZERO) }
        }
        return NumberParser.decimal(account.buyingPower)?.max(BigDecimal.ZERO)
    }

    fun effectiveBuyingPower(
        account: AlpacaAccount?,
        asset: AlpacaAsset?,
        isMarginEnabled: Boolean,
        isClosingShort: Boolean = false,
    ): BigDecimal? = if (isMarginEnabled || isClosingShort) {
        accountBuyingPower(account, asset) ?: cashBuyingPower(account)
    } else {
        cashBuyingPower(account)
    }

    fun availableSellQuantity(position: AlpacaPosition?): BigDecimal {
        position ?: return BigDecimal.ZERO
        val qty = NumberParser.decimal(position.quantity) ?: return BigDecimal.ZERO
        if (qty <= BigDecimal.ZERO) return BigDecimal.ZERO
        val avail = NumberParser.decimal(position.quantityAvailable)
        return if (avail != null) avail.min(qty).max(BigDecimal.ZERO) else qty
    }

    /**
     * Alpaca-compliant +/-3% protective limit price rounded cleanly to valid tick increment:
     * `>= $1` -> 2 decimal places (`$0.01`), `< $1` -> 4 decimal places (`$0.0001`).
     */
    fun protectiveMarketLimitPrice(referencePrice: BigDecimal?, side: OrderSide): BigDecimal? {
        if (referencePrice == null || referencePrice <= BigDecimal.ZERO) return null
        val raw = when (side) {
            OrderSide.BUY -> referencePrice.multiply(MARKET_BUY_COLLAR)
            OrderSide.SELL -> referencePrice.multiply(MARKET_SELL_COLLAR)
        }
        val scale = if (raw >= BigDecimal.ONE) 2 else 4
        val mode = if (side == OrderSide.BUY) RoundingMode.CEILING else RoundingMode.FLOOR
        val rounded = raw.setScale(scale, mode)
        return if (rounded > BigDecimal.ZERO) rounded else null
    }

    fun calculateMaxBuyQuantity(
        buyingPower: BigDecimal?,
        executionPrice: BigDecimal?,
        fractionable: Boolean,
        isMarketRegularShares: Boolean = false,
    ): BigDecimal? {
        if (buyingPower == null || executionPrice == null || buyingPower <= BigDecimal.ZERO || executionPrice <= BigDecimal.ZERO) {
            return null
        }
        val effectiveUnitPrice = if (isMarketRegularShares) {
            executionPrice.multiply(MARKET_BUY_COLLAR)
        } else {
            executionPrice
        }
        val scale = if (fractionable) 6 else 0
        var qty = buyingPower.divide(effectiveUnitPrice, scale, RoundingMode.DOWN)
        if (qty.multiply(effectiveUnitPrice) > buyingPower) {
            qty = qty.subtract(decimalStep(scale)).max(BigDecimal.ZERO)
        }
        return qty
    }

    fun resolveSubmissionDraft(
        draft: OrderDraft,
        referencePrice: BigDecimal?,
        availableSellQty: BigDecimal = BigDecimal.ZERO,
        allowsFractionalShares: Boolean = true,
        assetSupportsExtendedHoursFractional: Boolean = true,
    ): OrderDraft {
        if (draft.orderType == OrderType.MARKET && draft.extendedHours) {
            val limitPrice = protectiveMarketLimitPrice(referencePrice, draft.side)
                ?: return draft.copy(
                    orderType = OrderType.LIMIT,
                    timeInForce = TimeInForce.DAY,
                    extendedHours = true,
                    limitPriceText = "",
                )
            var wire = draft.copy(
                orderType = OrderType.LIMIT,
                timeInForce = TimeInForce.DAY,
                extendedHours = true,
                limitPriceText = NumberText.trimTrailingZeros(limitPrice.toPlainString()),
            )
            val notional = NumberParser.decimal(OrderDraft.normalizedSizeText(draft.notionalText))
            if (notional != null && notional > BigDecimal.ZERO) {
                val scale = if (allowsFractionalShares && assetSupportsExtendedHoursFractional) 6 else 0
                val convPrice = if (draft.side == OrderSide.BUY) limitPrice else (referencePrice ?: limitPrice)
                var qty = if (convPrice > BigDecimal.ZERO) {
                    notional.divide(convPrice, scale, RoundingMode.DOWN)
                } else {
                    BigDecimal.ZERO
                }
                if (draft.side == OrderSide.BUY && qty.multiply(limitPrice) > notional) {
                    qty = qty.subtract(decimalStep(scale)).max(BigDecimal.ZERO)
                } else if (draft.side == OrderSide.SELL && availableSellQty > BigDecimal.ZERO && qty > availableSellQty) {
                    qty = availableSellQty.setScale(scale, RoundingMode.DOWN)
                }
                wire = wire.copy(
                    notionalText = "",
                    quantityText = if (qty > BigDecimal.ZERO) NumberText.trimTrailingZeros(qty.toPlainString()) else "",
                )
            }
            return wire
        }

        if (!allowsFractionalShares && draft.orderType == OrderType.MARKET) {
            val notional = NumberParser.decimal(OrderDraft.normalizedSizeText(draft.notionalText))
            if (notional != null && notional > BigDecimal.ZERO) {
                val convPrice = if (draft.side == OrderSide.BUY) {
                    protectiveMarketLimitPrice(referencePrice, OrderSide.BUY)
                } else {
                    referencePrice
                }
                if (convPrice != null && convPrice > BigDecimal.ZERO) {
                    var qty = notional.divide(convPrice, 0, RoundingMode.DOWN)
                    if (draft.side == OrderSide.BUY && qty.multiply(convPrice) > notional) {
                        qty = qty.subtract(BigDecimal.ONE).max(BigDecimal.ZERO)
                    } else if (draft.side == OrderSide.SELL && availableSellQty > BigDecimal.ZERO && qty > availableSellQty) {
                        qty = availableSellQty.setScale(0, RoundingMode.DOWN)
                    }
                    return draft.copy(
                        notionalText = "",
                        quantityText = if (qty > BigDecimal.ZERO) qty.toPlainString() else "",
                    )
                }
            }
        }

        return draft
    }

    fun stepPrice(base: BigDecimal, steps: Int): BigDecimal {
        val tick = if (base >= BigDecimal.ONE) BigDecimal("0.01") else BigDecimal("0.0001")
        val minimumPrice = BigDecimal("0.0001")
        return base.add(tick.multiply(BigDecimal(steps))).max(minimumPrice)
    }

    fun apiPriceString(value: BigDecimal): String {
        val scale = if (value >= BigDecimal.ONE) 2 else 4
        return NumberText.trimTrailingZeros(value.setScale(scale, RoundingMode.HALF_UP).toPlainString())
    }

    fun validate(
        draft: OrderDraft,
        account: AlpacaAccount?,
        asset: AlpacaAsset?,
        position: AlpacaPosition?,
        executionPrice: BigDecimal?,
        isMarginEnabled: Boolean = false,
        allowsFractionalShares: Boolean = true,
    ): OrderValidationResult {
        val issues = mutableListOf<OrderValidationIssue>()
        val wireDraft = resolveSubmissionDraft(
            draft = draft,
            referencePrice = executionPrice,
            availableSellQty = availableSellQuantity(position),
            allowsFractionalShares = allowsFractionalShares,
            assetSupportsExtendedHoursFractional = asset?.attributes?.contains("fractional_eh_enabled") ?: true,
        )

        try {
            wireDraft.requestPayload()
        } catch (err: OrderDraftError) {
            val issueKind = when (err) {
                OrderDraftError.MissingSize -> {
                    val usesWholeNotional = !allowsFractionalShares &&
                        draft.orderType == OrderType.MARKET &&
                        (NumberParser.decimal(OrderDraft.normalizedSizeText(draft.notionalText)) ?: BigDecimal.ZERO) > BigDecimal.ZERO
                    if (usesWholeNotional && executionPrice != null && executionPrice > BigDecimal.ZERO) {
                        OrderValidationIssueKind.NOTIONAL_BELOW_ONE_SHARE
                    } else {
                        OrderValidationIssueKind.MISSING_INPUT
                    }
                }
                OrderDraftError.MissingTakeProfitOrStopLoss -> OrderValidationIssueKind.MISSING_TAKE_PROFIT_OR_STOP_LOSS
                OrderDraftError.InvalidTakeProfitPrice,
                OrderDraftError.InvalidTakeProfitPriceIncrement,
                OrderDraftError.TakeProfitMustBeAboveLimitPrice,
                OrderDraftError.TakeProfitMustBeBelowLimitPrice,
                OrderDraftError.InvalidStopLossPrice,
                OrderDraftError.InvalidStopLossPriceIncrement,
                OrderDraftError.StopLossMustBeBelowLimitPrice,
                OrderDraftError.StopLossMustBeAboveLimitPrice -> OrderValidationIssueKind.INVALID_TAKE_PROFIT_STOP_LOSS
                OrderDraftError.NotionalRequiresDay -> OrderValidationIssueKind.NOTIONAL_REQUIRES_DAY
                else -> OrderValidationIssueKind.GENERIC
            }
            val message = if (issueKind == OrderValidationIssueKind.NOTIONAL_BELOW_ONE_SHARE) {
                "Amount is less than 1 whole share."
            } else {
                err.message.orEmpty()
            }
            issues += OrderValidationIssue(issueKind, message)
        }

        if (account != null &&
            (account.tradingBlocked == true || account.accountBlocked == true || account.tradeSuspendedByUser == true)
        ) {
            issues += OrderValidationIssue(
                OrderValidationIssueKind.ACCOUNT_TRADING_BLOCKED,
                "Account trading is blocked.",
            )
        }

        if (asset != null &&
            (asset.tradable == false || (!asset.status.isNullOrBlank() && !asset.status.equals("active", ignoreCase = true)))
        ) {
            issues += OrderValidationIssue(
                OrderValidationIssueKind.ASSET_NOT_TRADABLE,
                "Asset is not tradable.",
            )
        }

        val qty = NumberParser.decimal(OrderDraft.normalizedSizeText(wireDraft.quantityText))
        val notional = NumberParser.decimal(OrderDraft.normalizedSizeText(wireDraft.notionalText))

        if (qty == null && notional == null) {
            return OrderValidationResult(issues.distinct())
        }

        if (notional != null && notional < MINIMUM_NOTIONAL) {
            issues += OrderValidationIssue(OrderValidationIssueKind.NOTIONAL_BELOW_MINIMUM, "Order amount must be at least $1.00.")
        }
        if (notional != null && wireDraft.timeInForce != TimeInForce.DAY) {
            issues += OrderValidationIssue(OrderValidationIssueKind.NOTIONAL_REQUIRES_DAY, OrderDraftError.NotionalRequiresDay.message.orEmpty())
        }

        val usesFractionalQty = qty != null && qty.stripTrailingZeros().scale() > 0
        if (asset?.fractionable == false && (usesFractionalQty || notional != null)) {
            issues += OrderValidationIssue(OrderValidationIssueKind.ASSET_NOT_FRACTIONABLE, "Asset is not fractionable.")
        }
        val supportsExtendedFractional = asset?.attributes?.contains("fractional_eh_enabled") ?: true
        if (wireDraft.extendedHours && !supportsExtendedFractional && (usesFractionalQty || notional != null)) {
            issues += OrderValidationIssue(OrderValidationIssueKind.ASSET_NOT_FRACTIONABLE, "Asset is not fractionable.")
        }
        if (usesFractionalQty && wireDraft.timeInForce != TimeInForce.DAY) {
            issues += OrderValidationIssue(OrderValidationIssueKind.FRACTIONAL_REQUIRES_DAY, "Fractional orders require DAY time in force.")
        }

        val unitPrice = when (wireDraft.orderType) {
            OrderType.LIMIT -> NumberParser.decimal(OrderDraft.normalizeLocaleDecimalText(wireDraft.limitPriceText)) ?: executionPrice
            OrderType.STOP -> NumberParser.decimal(OrderDraft.normalizeLocaleDecimalText(wireDraft.stopPriceText)) ?: executionPrice
            OrderType.STOP_LIMIT -> {
                NumberParser.decimal(OrderDraft.normalizeLocaleDecimalText(wireDraft.limitPriceText))
                    ?: NumberParser.decimal(OrderDraft.normalizeLocaleDecimalText(wireDraft.stopPriceText))
                    ?: executionPrice
            }
            OrderType.MARKET -> executionPrice
        }
        val estimatedValue = notional ?: if (qty != null && unitPrice != null) qty.multiply(unitPrice) else null

        val posQty = NumberParser.decimal(position?.quantity) ?: BigDecimal.ZERO
        val availSellQty = availableSellQuantity(position)
        val isClosingShort = wireDraft.side == OrderSide.BUY && posQty < BigDecimal.ZERO &&
            qty != null && qty <= posQty.abs()

        if (wireDraft.side == OrderSide.BUY) {
            val maxBp = effectiveBuyingPower(account, asset, isMarginEnabled, isClosingShort)
            if (estimatedValue != null && maxBp != null && estimatedValue > maxBp) {
                issues += OrderValidationIssue(OrderValidationIssueKind.BUY_EXCEEDS_BUYING_POWER, "Order exceeds available buying power.")
            }
        } else {
            val requestedQty = qty ?: if (notional != null && unitPrice != null && unitPrice > BigDecimal.ZERO) {
                notional.divide(unitPrice, MathContext.DECIMAL128)
            } else {
                null
            }
            if (requestedQty != null && requestedQty > availSellQty) {
                if (posQty > BigDecimal.ZERO || !isMarginEnabled ||
                    account?.shortingEnabled != true || asset?.shortable != true
                ) {
                    issues += OrderValidationIssue(OrderValidationIssueKind.SELL_EXCEEDS_POSITION, "Sell quantity exceeds available shares.")
                } else {
                    val shortQty = requestedQty.subtract(posQty.max(BigDecimal.ZERO))
                    if (usesFractionalQty || notional != null || shortQty.stripTrailingZeros().scale() > 0) {
                        issues += OrderValidationIssue(OrderValidationIssueKind.FRACTIONAL_SHORT_UNSUPPORTED, "Short selling requires whole shares.")
                    } else {
                        val shortBp = accountBuyingPower(account, asset) ?: cashBuyingPower(account)
                        if (estimatedValue != null && shortBp != null && estimatedValue > shortBp) {
                            issues += OrderValidationIssue(OrderValidationIssueKind.SHORT_EXCEEDS_BUYING_POWER, "Short order exceeds buying power.")
                        }
                    }
                }
            }
        }

        return OrderValidationResult(issues.distinct())
    }

    private fun decimalStep(scale: Int): BigDecimal =
        if (scale <= 0) BigDecimal.ONE else BigDecimal.ONE.movePointLeft(scale)
}
