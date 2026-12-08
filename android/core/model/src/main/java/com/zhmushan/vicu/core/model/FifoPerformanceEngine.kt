package com.zhmushan.vicu.core.model

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/**
 * Pure [BigDecimal] FIFO tax-lot matching engine ported 1:1 from upstream iOS
 * `OrderPerformanceSnapshot` (`Features/Orders/OrderDetailView.swift:814-1294`).
 *
 * - Supports multi-lot buys, partial sells, short-open/buy-to-cover, explicit `positionIntent`,
 *   truncated-history unknown-lot seeding, 60-second fresh-fill grace period, and forced `100x`
 *   multiplier for option contracts.
 * - Never fabricates missing cost basis against spot price.
 */
sealed interface OrderPerformanceSnapshot {
    data class RealizedMetrics(
        val isShort: Boolean,
        val matchedQuantity: BigDecimal,
        val orderFilledQuantity: BigDecimal,
        val pnlAmount: BigDecimal,
        val pnlPercent: BigDecimal,
        val avgEntryPrice: BigDecimal,
        val avgExitPrice: BigDecimal,
        val filledNotional: BigDecimal,
    )

    data class UnrealizedMetrics(
        val isShort: Boolean,
        val openQuantity: BigDecimal,
        val pnlAmount: BigDecimal,
        val pnlPercent: BigDecimal,
        val entryPrice: BigDecimal,
        val currentPrice: BigDecimal,
        val marketValue: BigDecimal,
    )

    data class Realized(val metrics: RealizedMetrics) : OrderPerformanceSnapshot
    data class Unrealized(val metrics: UnrealizedMetrics) : OrderPerformanceSnapshot
    data class Mixed(
        val realized: RealizedMetrics,
        val unrealized: UnrealizedMetrics?,
    ) : OrderPerformanceSnapshot

    data class OpenPriceGap(
        val isLimit: Boolean,
        val targetPrice: BigDecimal,
        val currentPrice: BigDecimal,
        val gapPercent: BigDecimal,
    ) : OrderPerformanceSnapshot
}

data class SymbolFifoSummary(
    val symbol: String,
    val isOption: Boolean,
    val totalRealizedPnl: BigDecimal,
    val closedMatchedQuantity: BigDecimal,
    val realizedReturnFraction: BigDecimal?,
    val openQuantity: BigDecimal,
    val unrealizedPnl: BigDecimal?,
) {
    val hasRealizedHistory: Boolean
        get() = closedMatchedQuantity > BigDecimal.ZERO
}

object FifoPerformanceEngine {
    val QUANTITY_DUST_THRESHOLD: BigDecimal = BigDecimal("0.0000001")
    private val OPTION_MULTIPLIER: BigDecimal = BigDecimal("100")
    private const val FRESH_FILL_WINDOW_MILLIS: Long = 60_000L

    private enum class FillSide { BUY, SELL }

    private data class FilledLedgerEntry(
        val order: AlpacaOrder,
        val side: FillSide,
        val intent: String?,
        val filledQty: BigDecimal,
        val fillPrice: BigDecimal,
        val executionEpochMs: Long,
        val createdEpochMs: Long,
    )

    private data class TaxLot(
        val orderId: String,
        var remainingQty: BigDecimal,
        val price: BigDecimal,
        val isKnown: Boolean = true,
    )

    private class OrderLotAccumulator {
        var closedLongQty: BigDecimal = BigDecimal.ZERO
        var closedLongEntryCost: BigDecimal = BigDecimal.ZERO
        var closedLongRealizedPl: BigDecimal = BigDecimal.ZERO

        var closedShortQty: BigDecimal = BigDecimal.ZERO
        var closedShortEntryCost: BigDecimal = BigDecimal.ZERO
        var closedShortRealizedPl: BigDecimal = BigDecimal.ZERO

        var openedLongClosedQty: BigDecimal = BigDecimal.ZERO
        var openedLongExitWeightedPriceSum: BigDecimal = BigDecimal.ZERO
        var openedLongRealizedPl: BigDecimal = BigDecimal.ZERO

        var openedShortClosedQty: BigDecimal = BigDecimal.ZERO
        var openedShortExitWeightedPriceSum: BigDecimal = BigDecimal.ZERO
        var openedShortRealizedPl: BigDecimal = BigDecimal.ZERO
    }

    fun isOptionOrder(order: AlpacaOrder): Boolean =
        order.assetClass.equals("us_option", ignoreCase = true) ||
            OptionContractDescriptor.isOccSymbol(order.symbol) ||
            order.symbol.trim().length > 10

    fun multiplierFor(symbol: String, assetClass: String? = null): BigDecimal {
        val isOpt = assetClass.equals("us_option", ignoreCase = true) ||
            OptionContractDescriptor.isOccSymbol(symbol) ||
            symbol.trim().length > 10
        return if (isOpt) OPTION_MULTIPLIER else BigDecimal.ONE
    }

    fun resolve(
        order: AlpacaOrder,
        symbolOrders: List<AlpacaOrder> = emptyList(),
        currentPrice: BigDecimal?,
        currentPositionQuantity: BigDecimal? = null,
        historyMayBeTruncated: Boolean = false,
        nowEpochMillis: Long = System.currentTimeMillis(),
    ): OrderPerformanceSnapshot? {
        val multiplier = multiplierFor(order.symbol, order.assetClass)

        val filledQty = NumberParser.decimal(order.filledQuantity)
        val fillPrice = NumberParser.decimal(order.filledAveragePrice)
        if (filledQty != null && filledQty > QUANTITY_DUST_THRESHOLD && fillPrice != null && fillPrice > BigDecimal.ZERO) {
            return resolveFilledPerformance(
                targetOrder = order,
                targetFilledQty = filledQty,
                targetFillPrice = fillPrice,
                multiplier = multiplier,
                symbolOrders = symbolOrders,
                currentPrice = currentPrice,
                currentPositionQuantity = currentPositionQuantity,
                historyMayBeTruncated = historyMayBeTruncated,
                nowEpochMillis = nowEpochMillis,
            )
        }

        if (order.isOpenOrder && currentPrice != null && currentPrice > BigDecimal.ZERO) {
            val limitPrice = NumberParser.decimal(order.limitPrice)?.takeIf { it > BigDecimal.ZERO }
            if (limitPrice != null) {
                val gap = BigDecimalMath.fractionalChange(currentPrice, limitPrice) ?: BigDecimal.ZERO
                return OrderPerformanceSnapshot.OpenPriceGap(
                    isLimit = true,
                    targetPrice = limitPrice,
                    currentPrice = currentPrice,
                    gapPercent = gap,
                )
            }
            val stopPrice = NumberParser.decimal(order.stopPrice)?.takeIf { it > BigDecimal.ZERO }
            if (stopPrice != null) {
                val gap = BigDecimalMath.fractionalChange(currentPrice, stopPrice) ?: BigDecimal.ZERO
                return OrderPerformanceSnapshot.OpenPriceGap(
                    isLimit = false,
                    targetPrice = stopPrice,
                    currentPrice = currentPrice,
                    gapPercent = gap,
                )
            }
        }

        return null
    }

    fun summarizeSymbol(
        symbol: String,
        orders: List<AlpacaOrder>,
        currentPrice: BigDecimal? = null,
        currentPositionQuantity: BigDecimal? = null,
    ): SymbolFifoSummary {
        val normalized = symbol.trim().uppercase()
        val matching = orders.filter { it.symbol.trim().uppercase() == normalized }
        val isOpt = matching.any { isOptionOrder(it) } || OptionContractDescriptor.isOccSymbol(normalized)
        val multiplier = if (isOpt) OPTION_MULTIPLIER else BigDecimal.ONE

        val chronological = buildChronologicalEntries(normalized, matching)
        val ledger = runLedger(
            entries = chronological,
            multiplier = multiplier,
            currentPositionQuantity = currentPositionQuantity,
            historyMayBeTruncated = false,
        ) ?: return SymbolFifoSummary(
            symbol = normalized,
            isOption = isOpt,
            totalRealizedPnl = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP),
            closedMatchedQuantity = BigDecimal.ZERO,
            realizedReturnFraction = null,
            openQuantity = BigDecimal.ZERO,
            unrealizedPnl = null,
        )

        var realizedSum = BigDecimal.ZERO
        var closedQty = BigDecimal.ZERO
        var closedCost = BigDecimal.ZERO
        for (acc in ledger.accumulators.values) {
            if (acc.closedLongQty > QUANTITY_DUST_THRESHOLD) {
                realizedSum = realizedSum.add(acc.closedLongRealizedPl)
                closedQty = closedQty.add(acc.closedLongQty)
                closedCost = closedCost.add(acc.closedLongEntryCost)
            }
            if (acc.closedShortQty > QUANTITY_DUST_THRESHOLD) {
                realizedSum = realizedSum.add(acc.closedShortRealizedPl)
                closedQty = closedQty.add(acc.closedShortQty)
                closedCost = closedCost.add(acc.closedShortEntryCost)
            }
        }

        val longOpen = ledger.longLots.filter { it.isKnown }.fold(BigDecimal.ZERO) { a, l -> a.add(l.remainingQty) }
        val shortOpen = ledger.shortLots.filter { it.isKnown }.fold(BigDecimal.ZERO) { a, l -> a.add(l.remainingQty) }
        val signedOpen = longOpen.subtract(shortOpen)

        var unrealized: BigDecimal? = null
        if (currentPrice != null && currentPrice > BigDecimal.ZERO &&
            (longOpen > QUANTITY_DUST_THRESHOLD || shortOpen > QUANTITY_DUST_THRESHOLD)
        ) {
            var sum = BigDecimal.ZERO
            for (lot in ledger.longLots) {
                if (!lot.isKnown) continue
                sum = sum.add(currentPrice.subtract(lot.price).multiply(lot.remainingQty).multiply(multiplier))
            }
            for (lot in ledger.shortLots) {
                if (!lot.isKnown) continue
                sum = sum.add(lot.price.subtract(currentPrice).multiply(lot.remainingQty).multiply(multiplier))
            }
            unrealized = sum.setScale(2, RoundingMode.HALF_UP)
        }

        val retFrac = if (closedCost > BigDecimal.ZERO) {
            BigDecimalMath.safeDivide(realizedSum, closedCost, scale = 6)
        } else {
            null
        }

        return SymbolFifoSummary(
            symbol = normalized,
            isOption = isOpt,
            totalRealizedPnl = realizedSum.setScale(2, RoundingMode.HALF_UP),
            closedMatchedQuantity = closedQty,
            realizedReturnFraction = retFrac,
            openQuantity = signedOpen,
            unrealizedPnl = unrealized,
        )
    }

    private fun resolveFilledPerformance(
        targetOrder: AlpacaOrder,
        targetFilledQty: BigDecimal,
        targetFillPrice: BigDecimal,
        multiplier: BigDecimal,
        symbolOrders: List<AlpacaOrder>,
        currentPrice: BigDecimal?,
        currentPositionQuantity: BigDecimal?,
        historyMayBeTruncated: Boolean,
        nowEpochMillis: Long,
    ): OrderPerformanceSnapshot? {
        val normalizedSymbol = targetOrder.symbol.trim().uppercase()
        val deduplicated = LinkedHashMap<String, AlpacaOrder>(symbolOrders.size + 1)
        for (item in symbolOrders) {
            if (item.symbol.trim().uppercase() == normalizedSymbol) {
                deduplicated[item.id] = item
            }
        }
        deduplicated[targetOrder.id] = targetOrder

        val entries = buildChronologicalEntries(normalizedSymbol, deduplicated.values)
        val ledger = runLedger(
            entries = entries,
            multiplier = multiplier,
            currentPositionQuantity = currentPositionQuantity,
            historyMayBeTruncated = historyMayBeTruncated,
        ) ?: return null

        val stats = ledger.accumulators[targetOrder.id] ?: OrderLotAccumulator()
        val filledNotional = targetFilledQty.multiply(targetFillPrice).multiply(multiplier)

        val realized: OrderPerformanceSnapshot.RealizedMetrics? = when {
            stats.closedLongQty > QUANTITY_DUST_THRESHOLD -> {
                val matched = stats.closedLongQty
                val avgEntry = stats.closedLongEntryCost.divide(matched.multiply(multiplier), MathContext.DECIMAL128)
                val pct = if (stats.closedLongEntryCost > BigDecimal.ZERO) {
                    BigDecimalMath.safeDivide(stats.closedLongRealizedPl, stats.closedLongEntryCost, scale = 6)
                        ?: BigDecimal.ZERO
                } else {
                    BigDecimal.ZERO
                }
                OrderPerformanceSnapshot.RealizedMetrics(
                    isShort = false,
                    matchedQuantity = matched,
                    orderFilledQuantity = targetFilledQty,
                    pnlAmount = stats.closedLongRealizedPl,
                    pnlPercent = pct,
                    avgEntryPrice = avgEntry,
                    avgExitPrice = targetFillPrice,
                    filledNotional = filledNotional,
                )
            }
            stats.closedShortQty > QUANTITY_DUST_THRESHOLD -> {
                val matched = stats.closedShortQty
                val avgEntry = stats.closedShortEntryCost.divide(matched.multiply(multiplier), MathContext.DECIMAL128)
                val pct = if (stats.closedShortEntryCost > BigDecimal.ZERO) {
                    BigDecimalMath.safeDivide(stats.closedShortRealizedPl, stats.closedShortEntryCost, scale = 6)
                        ?: BigDecimal.ZERO
                } else {
                    BigDecimal.ZERO
                }
                OrderPerformanceSnapshot.RealizedMetrics(
                    isShort = true,
                    matchedQuantity = matched,
                    orderFilledQuantity = targetFilledQty,
                    pnlAmount = stats.closedShortRealizedPl,
                    pnlPercent = pct,
                    avgEntryPrice = avgEntry,
                    avgExitPrice = targetFillPrice,
                    filledNotional = filledNotional,
                )
            }
            stats.openedLongClosedQty > QUANTITY_DUST_THRESHOLD -> {
                val matched = stats.openedLongClosedQty
                val avgExit = stats.openedLongExitWeightedPriceSum.divide(matched, MathContext.DECIMAL128)
                val costBasis = targetFillPrice.multiply(matched).multiply(multiplier)
                val pct = if (costBasis > BigDecimal.ZERO) {
                    BigDecimalMath.safeDivide(stats.openedLongRealizedPl, costBasis, scale = 6) ?: BigDecimal.ZERO
                } else {
                    BigDecimal.ZERO
                }
                OrderPerformanceSnapshot.RealizedMetrics(
                    isShort = false,
                    matchedQuantity = matched,
                    orderFilledQuantity = targetFilledQty,
                    pnlAmount = stats.openedLongRealizedPl,
                    pnlPercent = pct,
                    avgEntryPrice = targetFillPrice,
                    avgExitPrice = avgExit,
                    filledNotional = filledNotional,
                )
            }
            stats.openedShortClosedQty > QUANTITY_DUST_THRESHOLD -> {
                val matched = stats.openedShortClosedQty
                val avgExit = stats.openedShortExitWeightedPriceSum.divide(matched, MathContext.DECIMAL128)
                val costBasis = targetFillPrice.multiply(matched).multiply(multiplier)
                val pct = if (costBasis > BigDecimal.ZERO) {
                    BigDecimalMath.safeDivide(stats.openedShortRealizedPl, costBasis, scale = 6) ?: BigDecimal.ZERO
                } else {
                    BigDecimal.ZERO
                }
                OrderPerformanceSnapshot.RealizedMetrics(
                    isShort = true,
                    matchedQuantity = matched,
                    orderFilledQuantity = targetFilledQty,
                    pnlAmount = stats.openedShortRealizedPl,
                    pnlPercent = pct,
                    avgEntryPrice = targetFillPrice,
                    avgExitPrice = avgExit,
                    filledNotional = filledNotional,
                )
            }
            else -> null
        }

        val rawOpenLongQty = ledger.longLots
            .asSequence()
            .filter { it.orderId == targetOrder.id }
            .fold(BigDecimal.ZERO) { acc, lot -> acc.add(lot.remainingQty) }
        val rawOpenShortQty = ledger.shortLots
            .asSequence()
            .filter { it.orderId == targetOrder.id }
            .fold(BigDecimal.ZERO) { acc, lot -> acc.add(lot.remainingQty) }

        val targetFilledEpochMs = AlpacaDateParser.parseEpochMillis(targetOrder.filledAt)
            ?: AlpacaDateParser.parseEpochMillis(targetOrder.updatedAt)
        val isFreshFill = targetFilledEpochMs != null &&
            kotlin.math.abs(nowEpochMillis - targetFilledEpochMs) <= FRESH_FILL_WINDOW_MILLIS

        val effectiveOpen: Pair<Boolean, BigDecimal>? = run {
            if (rawOpenLongQty > QUANTITY_DUST_THRESHOLD) {
                if (currentPositionQuantity != null) {
                    if (currentPositionQuantity <= QUANTITY_DUST_THRESHOLD) {
                        return@run if (isFreshFill) false to rawOpenLongQty else null
                    }
                    val clamped = rawOpenLongQty.min(currentPositionQuantity)
                    return@run if (clamped > QUANTITY_DUST_THRESHOLD) false to clamped else null
                }
                return@run false to rawOpenLongQty
            }

            if (rawOpenShortQty > QUANTITY_DUST_THRESHOLD) {
                val isExplicitShortOpen = targetOrder.positionIntent.equals("sell_to_open", ignoreCase = true)
                if (currentPositionQuantity != null) {
                    if (currentPositionQuantity >= QUANTITY_DUST_THRESHOLD.negate()) {
                        return@run if (isFreshFill && isExplicitShortOpen) true to rawOpenShortQty else null
                    }
                    val clamped = rawOpenShortQty.min(currentPositionQuantity.negate())
                    return@run if (clamped > QUANTITY_DUST_THRESHOLD) true to clamped else null
                }
                return@run if (isExplicitShortOpen) true to rawOpenShortQty else null
            }

            null
        }

        val unrealized: OrderPerformanceSnapshot.UnrealizedMetrics? = run {
            val (isShort, openQty) = effectiveOpen ?: return@run null
            val live = currentPrice?.takeIf { it > BigDecimal.ZERO } ?: return@run null
            val priceDelta = if (isShort) {
                targetFillPrice.subtract(live)
            } else {
                live.subtract(targetFillPrice)
            }
            val pnlAmount = priceDelta.multiply(openQty).multiply(multiplier)
            val costBasis = targetFillPrice.multiply(openQty).multiply(multiplier)
            val pnlPercent = if (costBasis > BigDecimal.ZERO) {
                BigDecimalMath.safeDivide(pnlAmount, costBasis, scale = 6) ?: BigDecimal.ZERO
            } else {
                BigDecimal.ZERO
            }
            val marketValue = live.multiply(openQty).multiply(multiplier)
            OrderPerformanceSnapshot.UnrealizedMetrics(
                isShort = isShort,
                openQuantity = openQty,
                pnlAmount = pnlAmount,
                pnlPercent = pnlPercent,
                entryPrice = targetFillPrice,
                currentPrice = live,
                marketValue = marketValue,
            )
        }

        if (realized != null) {
            if (effectiveOpen != null) {
                return OrderPerformanceSnapshot.Mixed(realized = realized, unrealized = unrealized)
            }
            return OrderPerformanceSnapshot.Realized(realized)
        }
        if (unrealized != null) {
            return OrderPerformanceSnapshot.Unrealized(unrealized)
        }
        return null
    }

    private fun buildChronologicalEntries(
        normalizedSymbol: String,
        orders: Collection<AlpacaOrder>,
    ): List<FilledLedgerEntry> =
        orders.asSequence()
            .filter { it.symbol.trim().uppercase() == normalizedSymbol }
            .mapNotNull { item ->
                val qty = NumberParser.decimal(item.filledQuantity) ?: return@mapNotNull null
                if (qty <= QUANTITY_DUST_THRESHOLD) return@mapNotNull null
                val price = NumberParser.decimal(item.filledAveragePrice) ?: return@mapNotNull null
                if (price <= BigDecimal.ZERO) return@mapNotNull null
                val side = when (item.side?.trim()?.lowercase()) {
                    "buy" -> FillSide.BUY
                    "sell" -> FillSide.SELL
                    else -> return@mapNotNull null
                }
                val createdMs = AlpacaDateParser.parseEpochMillis(item.createdAt) ?: Long.MIN_VALUE
                val execMs = AlpacaDateParser.parseEpochMillis(item.filledAt)
                    ?: AlpacaDateParser.parseEpochMillis(item.updatedAt)
                    ?: AlpacaDateParser.parseEpochMillis(item.submittedAt)
                    ?: createdMs
                FilledLedgerEntry(
                    order = item,
                    side = side,
                    intent = item.positionIntent?.trim()?.lowercase(),
                    filledQty = qty,
                    fillPrice = price,
                    executionEpochMs = execMs,
                    createdEpochMs = createdMs,
                )
            }
            .sortedWith(
                compareBy<FilledLedgerEntry> { it.executionEpochMs }
                    .thenBy { it.createdEpochMs }
                    .thenBy { it.order.id },
            )
            .toList()

    private data class LedgerState(
        val longLots: MutableList<TaxLot>,
        val shortLots: MutableList<TaxLot>,
        val accumulators: MutableMap<String, OrderLotAccumulator>,
    )

    private fun runLedger(
        entries: List<FilledLedgerEntry>,
        multiplier: BigDecimal,
        currentPositionQuantity: BigDecimal?,
        historyMayBeTruncated: Boolean,
    ): LedgerState? {
        val hasExplicitShortCoverHistory = entries.any { it.intent == "buy_to_close" }
        val holdsCurrentShort = (currentPositionQuantity ?: BigDecimal.ZERO) < QUANTITY_DUST_THRESHOLD.negate()

        val longLots = mutableListOf<TaxLot>()
        val shortLots = mutableListOf<TaxLot>()
        val accumulators = mutableMapOf<String, OrderLotAccumulator>()

        if (historyMayBeTruncated) {
            val posQty = currentPositionQuantity ?: return null
            val netWindowQty = entries.fold(BigDecimal.ZERO) { total, entry ->
                if (entry.side == FillSide.BUY) total.add(entry.filledQty) else total.subtract(entry.filledQty)
            }
            val priorQty = posQty.subtract(netWindowQty)
            if (priorQty > QUANTITY_DUST_THRESHOLD) {
                longLots.add(TaxLot(orderId = "", remainingQty = priorQty, price = BigDecimal.ZERO, isKnown = false))
            } else if (priorQty < QUANTITY_DUST_THRESHOLD.negate()) {
                shortLots.add(TaxLot(orderId = "", remainingQty = priorQty.negate(), price = BigDecimal.ZERO, isKnown = false))
            }
        }

        for (entry in entries) {
            var remaining = entry.filledQty
            when (entry.side) {
                FillSide.BUY -> {
                    if (entry.intent != "buy_to_open") {
                        while (remaining > QUANTITY_DUST_THRESHOLD && shortLots.isNotEmpty()) {
                            val head = shortLots[0]
                            val matched = remaining.min(head.remainingQty)
                            if (!head.isKnown) {
                                remaining = remaining.subtract(matched)
                                head.remainingQty = head.remainingQty.subtract(matched)
                                if (head.remainingQty <= QUANTITY_DUST_THRESHOLD) {
                                    shortLots.removeAt(0)
                                }
                                continue
                            }
                            val entryPrice = head.price
                            val entryCost = entryPrice.multiply(matched).multiply(multiplier)
                            val realizedPl = entryPrice.subtract(entry.fillPrice).multiply(matched).multiply(multiplier)

                            val closeAcc = accumulators.getOrPut(entry.order.id) { OrderLotAccumulator() }
                            closeAcc.closedShortQty = closeAcc.closedShortQty.add(matched)
                            closeAcc.closedShortEntryCost = closeAcc.closedShortEntryCost.add(entryCost)
                            closeAcc.closedShortRealizedPl = closeAcc.closedShortRealizedPl.add(realizedPl)

                            val openAcc = accumulators.getOrPut(head.orderId) { OrderLotAccumulator() }
                            openAcc.openedShortClosedQty = openAcc.openedShortClosedQty.add(matched)
                            openAcc.openedShortExitWeightedPriceSum =
                                openAcc.openedShortExitWeightedPriceSum.add(entry.fillPrice.multiply(matched))
                            openAcc.openedShortRealizedPl = openAcc.openedShortRealizedPl.add(realizedPl)

                            remaining = remaining.subtract(matched)
                            head.remainingQty = head.remainingQty.subtract(matched)
                            if (head.remainingQty <= QUANTITY_DUST_THRESHOLD) {
                                shortLots.removeAt(0)
                            }
                        }
                    }

                    if (remaining > QUANTITY_DUST_THRESHOLD && entry.intent != "buy_to_close") {
                        longLots.add(TaxLot(orderId = entry.order.id, remainingQty = remaining, price = entry.fillPrice))
                    }
                }
                FillSide.SELL -> {
                    if (entry.intent != "sell_to_open") {
                        while (remaining > QUANTITY_DUST_THRESHOLD && longLots.isNotEmpty()) {
                            val head = longLots[0]
                            val matched = remaining.min(head.remainingQty)
                            if (!head.isKnown) {
                                remaining = remaining.subtract(matched)
                                head.remainingQty = head.remainingQty.subtract(matched)
                                if (head.remainingQty <= QUANTITY_DUST_THRESHOLD) {
                                    longLots.removeAt(0)
                                }
                                continue
                            }
                            val entryPrice = head.price
                            val entryCost = entryPrice.multiply(matched).multiply(multiplier)
                            val realizedPl = entry.fillPrice.subtract(entryPrice).multiply(matched).multiply(multiplier)

                            val closeAcc = accumulators.getOrPut(entry.order.id) { OrderLotAccumulator() }
                            closeAcc.closedLongQty = closeAcc.closedLongQty.add(matched)
                            closeAcc.closedLongEntryCost = closeAcc.closedLongEntryCost.add(entryCost)
                            closeAcc.closedLongRealizedPl = closeAcc.closedLongRealizedPl.add(realizedPl)

                            val openAcc = accumulators.getOrPut(head.orderId) { OrderLotAccumulator() }
                            openAcc.openedLongClosedQty = openAcc.openedLongClosedQty.add(matched)
                            openAcc.openedLongExitWeightedPriceSum =
                                openAcc.openedLongExitWeightedPriceSum.add(entry.fillPrice.multiply(matched))
                            openAcc.openedLongRealizedPl = openAcc.openedLongRealizedPl.add(realizedPl)

                            remaining = remaining.subtract(matched)
                            head.remainingQty = head.remainingQty.subtract(matched)
                            if (head.remainingQty <= QUANTITY_DUST_THRESHOLD) {
                                longLots.removeAt(0)
                            }
                        }
                    }

                    val canOpenShort = entry.intent == "sell_to_open" ||
                        (entry.intent != "sell_to_close" && (holdsCurrentShort || hasExplicitShortCoverHistory))
                    if (remaining > QUANTITY_DUST_THRESHOLD && canOpenShort) {
                        shortLots.add(TaxLot(orderId = entry.order.id, remainingQty = remaining, price = entry.fillPrice))
                    }
                }
            }
        }

        return LedgerState(longLots, shortLots, accumulators)
    }
}
