package com.zhmushan.vicu.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

class FinancialDecimalTest {

    @Test
    fun `exact decimal addition avoids binary floating-point drift`() {
        val a = Money.usd("0.10")
        val b = Money.usd("0.20")
        val sum = a + b
        assertEquals(0, BigDecimal("0.30").compareTo(sum.amount))
        assertEquals("\$0.30", sum.formatUsd())
    }

    @Test
    fun `decimal parser accepts dot and comma separators cleanly`() {
        assertEquals(0, BigDecimal("123.45").compareTo(DecimalParser.parse("123,45")))
        assertEquals(0, BigDecimal("1234.50").compareTo(DecimalParser.parse("$1,234.50")))
        assertEquals(0, BigDecimal("0.12345678").compareTo(DecimalParser.parse("0.12345678")))
        assertNull(DecimalParser.parse(""))
        assertNull(DecimalParser.parse("abc"))
    }

    @Test
    fun `fractional share multiplication preserves exact scale`() {
        val price = Money.usd("200.50")
        val qty = BigDecimal("0.12345678")
        val notional = price.times(qty).rounded(2)
        assertEquals(0, BigDecimal("24.75").compareTo(notional.amount))
    }

    @Test
    fun `fifo equity partial close separates realized and unrealized pnl`() {
        val summary = FifoPnlCalculator.calculate(
            fills = listOf(
                FifoFill(isBuy = true, quantity = BigDecimal("10"), price = BigDecimal("100.00")),
                FifoFill(isBuy = true, quantity = BigDecimal("10"), price = BigDecimal("120.00")),
                FifoFill(isBuy = false, quantity = BigDecimal("15"), price = BigDecimal("130.00")),
            ),
            markPrice = BigDecimal("140.00"),
        )
        // Matched 10 @ 100 -> +300.00, 5 @ 120 -> +50.00 => Realized +350.00
        assertEquals(0, BigDecimal("350.00").compareTo(summary.realizedPnl))
        // Remaining 5 @ 120 vs mark 140 => Unrealized +100.00
        assertNotNull(summary.unrealizedPnl)
        assertEquals(0, BigDecimal("100.00").compareTo(summary.unrealizedPnl))
        assertEquals(0, BigDecimal("5").compareTo(summary.openQuantity))
        assertEquals(0, BigDecimal("120.0000").compareTo(summary.averageOpenCost))
    }

    @Test
    fun `fifo option fills apply 100x contract multiplier`() {
        val summary = FifoPnlCalculator.calculate(
            fills = listOf(
                FifoFill(
                    isBuy = true,
                    quantity = BigDecimal("2"),
                    price = BigDecimal("3.25"),
                    multiplier = BigDecimal("100"),
                ),
                FifoFill(
                    isBuy = false,
                    quantity = BigDecimal("2"),
                    price = BigDecimal("4.50"),
                    multiplier = BigDecimal("100"),
                ),
            ),
            markPrice = BigDecimal("5.00"),
        )
        // (4.50 - 3.25) * 2 * 100 = +250.00; closed position has null unrealized P&L
        assertEquals(0, BigDecimal("250.00").compareTo(summary.realizedPnl))
        assertNull(summary.unrealizedPnl)
        assertEquals(0, BigDecimal.ZERO.compareTo(summary.openQuantity))
        assertNull(summary.averageOpenCost)
    }
}
