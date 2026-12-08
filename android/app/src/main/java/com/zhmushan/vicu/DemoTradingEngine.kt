package com.zhmushan.vicu

import com.zhmushan.vicu.core.model.AlpacaAccount
import com.zhmushan.vicu.core.model.AlpacaAccountActivity
import com.zhmushan.vicu.core.model.AlpacaDateParser
import com.zhmushan.vicu.core.model.AlpacaOrder
import com.zhmushan.vicu.core.model.AlpacaPosition
import com.zhmushan.vicu.core.model.AlpacaReplaceOrderRequest
import com.zhmushan.vicu.core.model.AlpacaTradeUpdateEvent
import com.zhmushan.vicu.core.model.AlpacaTradeUpdateType
import com.zhmushan.vicu.core.model.BigDecimalMath
import com.zhmushan.vicu.core.model.NumberParser
import com.zhmushan.vicu.core.model.NumberText
import com.zhmushan.vicu.core.model.OptionContractDescriptor
import com.zhmushan.vicu.core.model.OrderDraft
import com.zhmushan.vicu.core.model.OrderSizingValidator
import com.zhmushan.vicu.core.model.OrderType
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.Instant
import java.util.UUID

data class DemoTradeMutationResult(
    val order: AlpacaOrder,
    val account: AlpacaAccount,
    val positions: List<AlpacaPosition>,
    val orders: List<AlpacaOrder>,
    val activities: List<AlpacaAccountActivity>,
    val events: List<AlpacaTradeUpdateEvent>,
)

/**
 * Pure [BigDecimal] Demo trading simulator backing instant Demo order submission,
 * single-sheet order modification (replace), and order cancellation with live activity stream updates.
 */
object DemoTradingEngine {

    fun submitOrder(
        originalOrderType: OrderType,
        wireDraft: OrderDraft,
        clientOrderId: String?,
        referencePrice: BigDecimal?,
        account: AlpacaAccount,
        positions: List<AlpacaPosition>,
        orders: List<AlpacaOrder>,
        activities: List<AlpacaAccountActivity>,
        now: Instant = Instant.now(),
    ): DemoTradeMutationResult {
        val payload = wireDraft.requestPayload(clientOrderId)
        val nowIso = AlpacaDateParser.formatIsoUtc(now.toEpochMilli())
        val orderId = "demo-ord-${UUID.randomUUID().toString().take(8)}"
        val symbol = payload.symbol
        val isOption = OptionContractDescriptor.isOccSymbol(symbol)
        val assetClass = if (isOption) "us_option" else "us_equity"
        val contractMultiplier = if (isOption) OPTION_CONTRACT_MULTIPLIER else BigDecimal.ONE
        val isBuy = payload.side.equals("buy", ignoreCase = true)
        val limitDecimal = NumberParser.decimal(payload.limitPrice)
        val isMarketableOptionLimit = isOption &&
            originalOrderType == OrderType.LIMIT &&
            limitDecimal != null &&
            referencePrice != null &&
            referencePrice > BigDecimal.ZERO &&
            ((isBuy && limitDecimal >= referencePrice) || (!isBuy && limitDecimal <= referencePrice))
        val isMarketFill = originalOrderType == OrderType.MARKET || isMarketableOptionLimit

        if (!isMarketFill) {
            val childLegs = buildBracketLegsIfAny(
                parentOrderId = orderId,
                symbol = symbol,
                side = payload.side,
                qty = payload.qty,
                tif = payload.timeInForce,
                takeProfitLimit = payload.takeProfit?.limitPrice,
                stopLossStop = payload.stopLoss?.stopPrice,
                nowIso = nowIso,
            )
            val newOrder = AlpacaOrder(
                id = orderId,
                clientOrderId = payload.clientOrderId,
                createdAt = nowIso,
                updatedAt = nowIso,
                submittedAt = nowIso,
                assetId = "demo-${symbol.lowercase()}",
                symbol = symbol,
                assetClass = assetClass,
                quantity = payload.qty,
                filledQuantity = "0",
                notional = payload.notional,
                orderClass = payload.orderClass,
                orderType = payload.type,
                side = payload.side,
                type = payload.type,
                positionIntent = payload.positionIntent,
                timeInForce = payload.timeInForce,
                limitPrice = payload.limitPrice,
                stopPrice = payload.stopPrice,
                status = "accepted",
                extendedHours = payload.extendedHours ?: false,
                legs = childLegs,
                source = "vicu_android_demo",
            )
            val updatedOrders = listOf(newOrder) + orders
            val event = AlpacaTradeUpdateEvent(
                eventType = AlpacaTradeUpdateType.NEW,
                rawEvent = AlpacaTradeUpdateType.NEW.rawValue,
                order = newOrder,
                timestamp = nowIso,
            )
            return DemoTradeMutationResult(
                order = newOrder,
                account = account,
                positions = positions,
                orders = updatedOrders,
                activities = activities,
                events = listOf(event),
            )
        }

        val resolvedFillPrice = when {
            isMarketableOptionLimit -> limitDecimal ?: referencePrice ?: BigDecimal.ONE
            else -> referencePrice?.takeIf { it > BigDecimal.ZERO }
                ?: limitDecimal
                ?: BigDecimal("100.00")
        }.setScale(4, RoundingMode.HALF_UP)

        val resolvedQty = when {
            !payload.qty.isNullOrBlank() -> NumberParser.decimal(payload.qty) ?: BigDecimal.ONE
            !payload.notional.isNullOrBlank() -> {
                val notional = NumberParser.decimal(payload.notional) ?: BigDecimal.ZERO
                notional.divide(resolvedFillPrice.multiply(contractMultiplier), 6, RoundingMode.DOWN)
                    .max(BigDecimal("0.000001"))
            }
            else -> BigDecimal.ONE
        }

        val qtyText = NumberText.trimTrailingZeros(resolvedQty.toPlainString())
        val priceText = OrderSizingValidator.apiPriceString(resolvedFillPrice)
        val tradeNotional = resolvedQty.multiply(resolvedFillPrice).multiply(contractMultiplier)
            .setScale(2, RoundingMode.HALF_UP)

        val filledOrder = AlpacaOrder(
            id = orderId,
            clientOrderId = payload.clientOrderId,
            createdAt = nowIso,
            updatedAt = nowIso,
            submittedAt = nowIso,
            filledAt = nowIso,
            assetId = "demo-${symbol.lowercase()}",
            symbol = symbol,
            assetClass = assetClass,
            quantity = payload.qty ?: qtyText,
            filledQuantity = qtyText,
            filledAveragePrice = priceText,
            notional = payload.notional,
            orderClass = payload.orderClass,
            orderType = originalOrderType.rawValue,
            side = payload.side,
            type = originalOrderType.rawValue,
            positionIntent = payload.positionIntent,
            timeInForce = payload.timeInForce,
            limitPrice = if (payload.type == "limit") payload.limitPrice else null,
            status = "filled",
            extendedHours = payload.extendedHours ?: false,
            source = "vicu_android_demo",
        )

        val updatedPositions = applyFillToPositions(
            positions = positions,
            symbol = symbol,
            isOption = isOption,
            isBuy = isBuy,
            fillQty = resolvedQty,
            fillPrice = resolvedFillPrice,
        )
        val newPositionQty = updatedPositions
            .firstOrNull { it.symbol.equals(symbol, ignoreCase = true) }
            ?.quantityDecimal
            ?: BigDecimal.ZERO

        val updatedAccount = applyFillToAccount(
            account = account,
            updatedPositions = updatedPositions,
            isBuy = isBuy,
            isOption = isOption,
            tradeValue = tradeNotional,
        )

        val fillActivity = AlpacaAccountActivity(
            id = "demo-act-${UUID.randomUUID().toString().take(8)}",
            activityType = "FILL",
            transactionTime = nowIso,
            symbol = symbol,
            qty = resolvedQty,
            price = resolvedFillPrice,
            side = payload.side,
            netAmount = if (isBuy) tradeNotional.negate() else tradeNotional,
            orderId = filledOrder.id,
        )

        val fillEvent = AlpacaTradeUpdateEvent(
            eventType = AlpacaTradeUpdateType.FILL,
            rawEvent = AlpacaTradeUpdateType.FILL.rawValue,
            order = filledOrder,
            timestamp = nowIso,
            executionId = "demo-exec-${UUID.randomUUID().toString().take(8)}",
            price = resolvedFillPrice,
            qty = resolvedQty,
            positionQty = newPositionQty,
        )

        return DemoTradeMutationResult(
            order = filledOrder,
            account = updatedAccount,
            positions = updatedPositions,
            orders = listOf(filledOrder) + orders,
            activities = listOf(fillActivity) + activities,
            events = listOf(fillEvent),
        )
    }

    fun replaceOrder(
        order: AlpacaOrder,
        request: AlpacaReplaceOrderRequest,
        account: AlpacaAccount,
        positions: List<AlpacaPosition>,
        orders: List<AlpacaOrder>,
        activities: List<AlpacaAccountActivity>,
        now: Instant = Instant.now(),
    ): DemoTradeMutationResult {
        val nowIso = AlpacaDateParser.formatIsoUtc(now.toEpochMilli())
        val replacementId = "demo-ord-${UUID.randomUUID().toString().take(8)}"

        val supersededOld = order.copy(
            status = "replaced",
            updatedAt = nowIso,
            replacedAt = nowIso,
            replacedBy = replacementId,
        )

        val replacement = order.copy(
            id = replacementId,
            clientOrderId = request.clientOrderId ?: "vicu-rep-${UUID.randomUUID().toString().take(8)}",
            createdAt = nowIso,
            updatedAt = nowIso,
            submittedAt = nowIso,
            replacedAt = null,
            replacedBy = null,
            replaces = order.id,
            quantity = request.qty ?: order.quantity,
            timeInForce = request.timeInForce ?: order.timeInForce,
            limitPrice = request.limitPrice ?: order.limitPrice,
            stopPrice = request.stopPrice ?: order.stopPrice,
            trailPrice = if (request.trail != null && !order.trailPrice.isNullOrBlank()) request.trail else order.trailPrice,
            trailPercent = if (request.trail != null && order.trailPrice.isNullOrBlank()) request.trail else order.trailPercent,
            status = "accepted",
        )

        val updatedOrders = listOf(replacement) + orders.map { existing ->
            if (existing.id == order.id) supersededOld else existing
        }

        val events = listOf(
            AlpacaTradeUpdateEvent(
                eventType = AlpacaTradeUpdateType.REPLACED,
                rawEvent = AlpacaTradeUpdateType.REPLACED.rawValue,
                order = supersededOld,
                timestamp = nowIso,
            ),
            AlpacaTradeUpdateEvent(
                eventType = AlpacaTradeUpdateType.NEW,
                rawEvent = AlpacaTradeUpdateType.NEW.rawValue,
                order = replacement,
                timestamp = nowIso,
            ),
        )

        return DemoTradeMutationResult(
            order = replacement,
            account = account,
            positions = positions,
            orders = updatedOrders,
            activities = activities,
            events = events,
        )
    }

    fun cancelOrder(
        order: AlpacaOrder,
        account: AlpacaAccount,
        positions: List<AlpacaPosition>,
        orders: List<AlpacaOrder>,
        activities: List<AlpacaAccountActivity>,
        now: Instant = Instant.now(),
    ): DemoTradeMutationResult {
        val nowIso = AlpacaDateParser.formatIsoUtc(now.toEpochMilli())
        val canceledOrder = order.copy(
            status = "canceled",
            updatedAt = nowIso,
            canceledAt = nowIso,
        )
        val updatedOrders = orders.map { existing ->
            if (existing.id == order.id) canceledOrder else existing
        }
        val event = AlpacaTradeUpdateEvent(
            eventType = AlpacaTradeUpdateType.CANCELED,
            rawEvent = AlpacaTradeUpdateType.CANCELED.rawValue,
            order = canceledOrder,
            timestamp = nowIso,
        )
        return DemoTradeMutationResult(
            order = canceledOrder,
            account = account,
            positions = positions,
            orders = updatedOrders,
            activities = activities,
            events = listOf(event),
        )
    }

    private fun buildBracketLegsIfAny(
        parentOrderId: String,
        symbol: String,
        side: String,
        qty: String?,
        tif: String,
        takeProfitLimit: String?,
        stopLossStop: String?,
        nowIso: String,
    ): List<AlpacaOrder>? {
        val exitSide = if (side.equals("buy", ignoreCase = true)) "sell" else "buy"
        val legs = mutableListOf<AlpacaOrder>()
        if (!takeProfitLimit.isNullOrBlank()) {
            legs += AlpacaOrder(
                id = "$parentOrderId-tp",
                createdAt = nowIso,
                submittedAt = nowIso,
                symbol = symbol,
                assetClass = "us_equity",
                quantity = qty,
                filledQuantity = "0",
                orderType = "limit",
                type = "limit",
                side = exitSide,
                timeInForce = tif,
                limitPrice = takeProfitLimit,
                status = "held",
            )
        }
        if (!stopLossStop.isNullOrBlank()) {
            legs += AlpacaOrder(
                id = "$parentOrderId-sl",
                createdAt = nowIso,
                submittedAt = nowIso,
                symbol = symbol,
                assetClass = "us_equity",
                quantity = qty,
                filledQuantity = "0",
                orderType = "stop",
                type = "stop",
                side = exitSide,
                timeInForce = tif,
                stopPrice = stopLossStop,
                status = "held",
            )
        }
        return legs.ifEmpty { null }
    }

    private fun applyFillToPositions(
        positions: List<AlpacaPosition>,
        symbol: String,
        isOption: Boolean,
        isBuy: Boolean,
        fillQty: BigDecimal,
        fillPrice: BigDecimal,
    ): List<AlpacaPosition> {
        val contractMultiplier = if (isOption) OPTION_CONTRACT_MULTIPLIER else BigDecimal.ONE
        val assetClass = if (isOption) "us_option" else "us_equity"
        val existingIdx = positions.indexOfFirst { it.symbol.equals(symbol, ignoreCase = true) }
        val existing = positions.getOrNull(existingIdx)
        val deltaSigned = if (isBuy) fillQty else fillQty.negate()
        val oldSignedQty = existing?.let { pos ->
            val raw = pos.quantityDecimal ?: BigDecimal.ZERO
            if (pos.side.equals("short", ignoreCase = true) && raw > BigDecimal.ZERO) raw.negate() else raw
        } ?: BigDecimal.ZERO

        val newSignedQty = oldSignedQty.add(deltaSigned)
        if (newSignedQty.compareTo(BigDecimal.ZERO) == 0) {
            return if (existingIdx >= 0) positions.filterIndexed { i, _ -> i != existingIdx } else positions
        }

        val isLong = newSignedQty > BigDecimal.ZERO
        val absNewQty = newSignedQty.abs()
        val oldAbsQty = oldSignedQty.abs()
        val oldAvg = existing?.averageEntryPriceDecimal ?: fillPrice

        val newAvgPrice: BigDecimal = when {
            existing == null || oldSignedQty.compareTo(BigDecimal.ZERO) == 0 -> fillPrice
            (oldSignedQty > BigDecimal.ZERO) == isBuy -> {
                val oldCost = existing.costBasis?.let { NumberParser.decimal(it) }?.abs()
                    ?: oldAbsQty.multiply(oldAvg).multiply(contractMultiplier)
                val addCost = fillQty.multiply(fillPrice).multiply(contractMultiplier)
                oldCost.add(addCost).divide(absNewQty.multiply(contractMultiplier), 4, RoundingMode.HALF_UP)
            }
            absNewQty <= oldAbsQty && (oldSignedQty > BigDecimal.ZERO) == isLong -> oldAvg
            else -> fillPrice
        }

        val signedMarketValue = newSignedQty.multiply(fillPrice).multiply(contractMultiplier)
            .setScale(2, RoundingMode.HALF_UP)
        val costBasis = newSignedQty.multiply(newAvgPrice).multiply(contractMultiplier)
            .setScale(2, RoundingMode.HALF_UP)
        val unrealizedPl = signedMarketValue.subtract(costBasis).setScale(2, RoundingMode.HALF_UP)
        val unrealizedPlpc = if (costBasis.abs() > BigDecimal.ZERO) {
            BigDecimalMath.safeDivide(unrealizedPl, costBasis.abs(), scale = 4) ?: BigDecimal.ZERO
        } else {
            BigDecimal.ZERO
        }

        val qtyStr = NumberText.trimTrailingZeros(absNewQty.toPlainString())
        val updatedPos = (existing ?: AlpacaPosition(
            assetId = "demo-${symbol.lowercase()}",
            symbol = symbol,
            exchange = if (isOption) "CBOE" else "NASDAQ",
            assetClass = assetClass,
            assetMarginable = !isOption,
        )).copy(
            quantity = if (isLong) qtyStr else "-$qtyStr",
            quantityAvailable = qtyStr,
            averageEntryPrice = OrderSizingValidator.apiPriceString(newAvgPrice),
            side = if (isLong) "long" else "short",
            currentPrice = OrderSizingValidator.apiPriceString(fillPrice),
            marketValue = signedMarketValue.toPlainString(),
            costBasis = costBasis.toPlainString(),
            unrealizedPl = unrealizedPl.toPlainString(),
            unrealizedPlpc = unrealizedPlpc.toPlainString(),
        )

        return if (existingIdx >= 0) {
            positions.mapIndexed { idx, p -> if (idx == existingIdx) updatedPos else p }
        } else {
            listOf(updatedPos) + positions
        }
    }

    private fun applyFillToAccount(
        account: AlpacaAccount,
        updatedPositions: List<AlpacaPosition>,
        isBuy: Boolean,
        isOption: Boolean,
        tradeValue: BigDecimal,
    ): AlpacaAccount {
        val oldCash = account.cashDecimal ?: BigDecimal.ZERO
        val newCash = (if (isBuy) oldCash.subtract(tradeValue) else oldCash.add(tradeValue))
            .setScale(2, RoundingMode.HALF_UP)

        var longMv = BigDecimal.ZERO
        var shortMv = BigDecimal.ZERO
        for (pos in updatedPositions) {
            val mv = pos.marketValueDecimal ?: BigDecimal.ZERO
            if (mv >= BigDecimal.ZERO) {
                longMv = longMv.add(mv)
            } else {
                shortMv = shortMv.add(mv.abs())
            }
        }
        val newEquity = newCash.add(longMv).subtract(shortMv).setScale(2, RoundingMode.HALF_UP)
        val oldNonMarginBp = account.nonMarginableBuyingPowerDecimal ?: oldCash
        val newNonMarginBp = (if (isBuy) oldNonMarginBp.subtract(tradeValue) else oldNonMarginBp.add(tradeValue))
            .max(BigDecimal.ZERO)
            .setScale(2, RoundingMode.HALF_UP)
        val multiplier = account.multiplierDecimal ?: BigDecimal("2")
        val newBuyingPower = newNonMarginBp.multiply(multiplier).setScale(2, RoundingMode.HALF_UP)
        val newOptionsBp = if (isOption) {
            val oldOptBp = NumberParser.decimal(account.optionsBuyingPower) ?: newNonMarginBp
            (if (isBuy) oldOptBp.subtract(tradeValue) else oldOptBp.add(tradeValue))
                .max(BigDecimal.ZERO)
                .setScale(2, RoundingMode.HALF_UP)
                .toPlainString()
        } else {
            account.optionsBuyingPower
        }

        return account.copy(
            cash = newCash.toPlainString(),
            nonMarginableBuyingPower = newNonMarginBp.toPlainString(),
            buyingPower = newBuyingPower.toPlainString(),
            optionsBuyingPower = newOptionsBp,
            longMarketValue = longMv.setScale(2, RoundingMode.HALF_UP).toPlainString(),
            shortMarketValue = shortMv.setScale(2, RoundingMode.HALF_UP).toPlainString(),
            equity = newEquity.toPlainString(),
            portfolioValue = newEquity.toPlainString(),
        )
    }

    private val OPTION_CONTRACT_MULTIPLIER = BigDecimal("100")
}
