package com.zhmushan.vicu.core.model

import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigDecimal

class AppFormattingTest {

    @Test
    fun `money and signedMoney format exact BigDecimal values without Double drift`() {
        assertEquals("$128,450.25", AppFormatting.money(BigDecimal("128450.25")))
        assertEquals("-$42.10", AppFormatting.money(BigDecimal("-42.1")))
        assertEquals("+$1,842.60", AppFormatting.signedMoney(BigDecimal("1842.60")))
        assertEquals("+$0.00", AppFormatting.signedMoney(BigDecimal("-0.000")))
        assertEquals("--", AppFormatting.money(null as BigDecimal?))
        assertEquals("--", AppFormatting.money("not-a-number"))
    }

    @Test
    fun `compactMoney and compactNumber scale K M B T cleanly`() {
        assertEquals("$999,999.99", AppFormatting.compactMoney(BigDecimal("999999.99")))
        assertEquals("$1.5M", AppFormatting.compactMoney(BigDecimal("1520000")))
        assertEquals("-$2.3B", AppFormatting.compactMoney(BigDecimal("-2340000000")))
        assertEquals("+$1.2M", AppFormatting.signedCompactMoney(BigDecimal("1200000")))
        assertEquals("42.5K", AppFormatting.compactNumber(BigDecimal("42500")))
    }

    @Test
    fun `percent and trimTrailingZeros handle edge cases`() {
        assertEquals("+1.46%", AppFormatting.signedPercent(BigDecimal("0.0146")))
        assertEquals("-3.25%", AppFormatting.signedPercent(BigDecimal("-0.0325")))
        assertEquals("0.00%", AppFormatting.percent(BigDecimal("-0.00001")))
        // Percentage-point helper & BigDecimalMath.fractionalChange vs percentChange contract
        assertEquals("+2.44%", AppFormatting.signedPercentFromPoints(BigDecimal("2.4443")))
        assertEquals("-2.95%", AppFormatting.signedPercentFromPoints(BigDecimal("-2.9475")))
        assertEquals(
            "+2.44%",
            AppFormatting.signedPercent(BigDecimalMath.fractionalChange(BigDecimal("142.50"), BigDecimal("139.10"))),
        )
        assertEquals(
            "-2.95%",
            AppFormatting.signedPercent(BigDecimalMath.fractionalChange(BigDecimal("135.00"), BigDecimal("139.10"))),
        )
        assertEquals("10", NumberText.trimTrailingZeros("10.000"))
        assertEquals("1.5", NumberText.trimTrailingZeros("1.50"))
        assertEquals("0", NumberText.trimTrailingZeros("-0"))
    }
}
