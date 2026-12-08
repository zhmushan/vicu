package com.zhmushan.vicu.core.model

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * Exact decimal money container for Vicu financial calculations.
 * All monetary amounts, prices, quantities, and P&L math use [BigDecimal] exclusively.
 */
data class Money(
    val amount: BigDecimal,
    val currency: String = "USD",
) {
    operator fun plus(other: Money): Money {
        require(currency == other.currency) { "Currency mismatch: $currency vs ${other.currency}" }
        return Money(amount.add(other.amount), currency)
    }

    operator fun minus(other: Money): Money {
        require(currency == other.currency) { "Currency mismatch: $currency vs ${other.currency}" }
        return Money(amount.subtract(other.amount), currency)
    }

    fun times(quantity: BigDecimal): Money =
        Money(amount.multiply(quantity), currency)

    fun rounded(scale: Int = 2, roundingMode: RoundingMode = RoundingMode.HALF_UP): Money =
        Money(amount.setScale(scale, roundingMode), currency)

    fun formatUsd(includePositiveSign: Boolean = false): String {
        val scaled = amount.setScale(2, RoundingMode.HALF_UP)
        val absScaled = scaled.abs()
        val symbols = DecimalFormatSymbols(Locale.US)
        val formatter = DecimalFormat("#,##0.00", symbols)
        val formattedDigits = formatter.format(absScaled)
        val sign = when {
            scaled < BigDecimal.ZERO -> "-"
            includePositiveSign && scaled > BigDecimal.ZERO -> "+"
            else -> ""
        }
        return "$sign\$$formattedDigits"
    }

    companion object {
        val ZERO_USD = Money(BigDecimal.ZERO, "USD")

        fun usd(value: String): Money = Money(BigDecimal(value), "USD")
    }
}

/**
 * Locale-tolerant decimal parser supporting both '.' and ',' decimal separators
 * without ever passing values through Double or Float.
 */
object DecimalParser {
    private val currencyStripRegex = Regex("""[\s$]""")

    fun parse(raw: String): BigDecimal? {
        val cleaned = raw.replace(currencyStripRegex, "")
        if (cleaned.isEmpty()) return null

        val lastDot = cleaned.lastIndexOf('.')
        val lastComma = cleaned.lastIndexOf(',')

        val normalized = when {
            lastDot >= 0 && lastComma >= 0 -> {
                // Treat the rightmost separator as decimal point and strip earlier grouping separators.
                if (lastDot > lastComma) {
                    cleaned.replace(",", "")
                } else {
                    cleaned.replace(".", "").replace(',', '.')
                }
            }
            lastComma >= 0 -> {
                val commaCount = cleaned.count { it == ',' }
                if (commaCount == 1) {
                    cleaned.replace(',', '.')
                } else {
                    // Multiple commas act as thousands grouping separators.
                    cleaned.replace(",", "")
                }
            }
            else -> cleaned
        }

        return normalized.toBigDecimalOrNull()
    }
}

/**
 * Single trade execution used as input to FIFO cost-basis matching.
 */
data class FifoFill(
    val isBuy: Boolean,
    val quantity: BigDecimal,
    val price: BigDecimal,
    val multiplier: BigDecimal = BigDecimal.ONE,
)

/**
 * Exact FIFO P&L breakdown distinguishing closed Realized P&L from open-lot Unrealized P&L.
 */
data class FifoPnlSummary(
    val realizedPnl: BigDecimal,
    val unrealizedPnl: BigDecimal?,
    val openQuantity: BigDecimal,
    val averageOpenCost: BigDecimal?,
)

/**
 * First-In, First-Out (FIFO) tax-lot P&L calculator matching US equity (1x) and option (100x) rules.
 */
object FifoPnlCalculator {
    private data class OpenLot(
        val isLong: Boolean,
        var remainingQty: BigDecimal,
        val unitPrice: BigDecimal,
        val multiplier: BigDecimal,
    )

    fun calculate(fills: List<FifoFill>, markPrice: BigDecimal? = null): FifoPnlSummary {
        val lots = ArrayDeque<OpenLot>()
        var realized = BigDecimal.ZERO

        for (fill in fills) {
            require(fill.quantity >= BigDecimal.ZERO) { "Fill quantity must be non-negative" }
            require(fill.multiplier > BigDecimal.ZERO) { "Contract multiplier must be positive" }
            var remaining = fill.quantity

            while (remaining > BigDecimal.ZERO && lots.isNotEmpty() && lots.first().isLong != fill.isBuy) {
                val head = lots.first()
                val matched = remaining.min(head.remainingQty)
                val priceDiff = if (head.isLong) {
                    fill.price.subtract(head.unitPrice)
                } else {
                    head.unitPrice.subtract(fill.price)
                }
                realized = realized.add(priceDiff.multiply(matched).multiply(head.multiplier))
                head.remainingQty = head.remainingQty.subtract(matched)
                remaining = remaining.subtract(matched)
                if (head.remainingQty.compareTo(BigDecimal.ZERO) == 0) {
                    lots.removeFirst()
                }
            }

            if (remaining > BigDecimal.ZERO) {
                lots.addLast(
                    OpenLot(
                        isLong = fill.isBuy,
                        remainingQty = remaining,
                        unitPrice = fill.price,
                        multiplier = fill.multiplier,
                    ),
                )
            }
        }

        var signedOpenQty = BigDecimal.ZERO
        var totalAbsQty = BigDecimal.ZERO
        var weightedCostSum = BigDecimal.ZERO
        var unrealized: BigDecimal? = if (markPrice != null && lots.isNotEmpty()) BigDecimal.ZERO else null

        for (lot in lots) {
            val signedQty = if (lot.isLong) lot.remainingQty else lot.remainingQty.negate()
            signedOpenQty = signedOpenQty.add(signedQty)
            totalAbsQty = totalAbsQty.add(lot.remainingQty)
            weightedCostSum = weightedCostSum.add(lot.unitPrice.multiply(lot.remainingQty))

            if (markPrice != null && unrealized != null) {
                val priceDiff = if (lot.isLong) {
                    markPrice.subtract(lot.unitPrice)
                } else {
                    lot.unitPrice.subtract(markPrice)
                }
                unrealized = unrealized.add(priceDiff.multiply(lot.remainingQty).multiply(lot.multiplier))
            }
        }

        val avgCost = if (totalAbsQty > BigDecimal.ZERO) {
            weightedCostSum.divide(totalAbsQty, MathContext.DECIMAL128)
        } else {
            null
        }

        return FifoPnlSummary(
            realizedPnl = realized.setScale(2, RoundingMode.HALF_UP),
            unrealizedPnl = unrealized?.setScale(2, RoundingMode.HALF_UP),
            openQuantity = signedOpenQty,
            averageOpenCost = avgCost?.setScale(4, RoundingMode.HALF_UP),
        )
    }
}
