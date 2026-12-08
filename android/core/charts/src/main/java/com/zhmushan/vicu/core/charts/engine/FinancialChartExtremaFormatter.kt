package com.zhmushan.vicu.core.charts.engine

import com.zhmushan.vicu.core.model.AppFormatting
import java.math.BigDecimal
import kotlin.math.abs

object FinancialChartExtremaFormatter {
    fun formatExtremaPrice(value: Double): String {
        if (!value.isFinite()) return AppFormatting.PLACEHOLDER
        val absValue = abs(value)
        val fractionLength = when {
            absValue > 0.0 && absValue < 0.1 -> 4
            absValue > 0.0 && absValue < 1.0 -> 3
            else -> 2
        }
        return AppFormatting.money(BigDecimal.valueOf(value), fractionLength = fractionLength)
    }

    fun formatQuantity(value: Double): String {
        if (!value.isFinite()) return AppFormatting.PLACEHOLDER
        val bd = BigDecimal.valueOf(value).stripTrailingZeros()
        return bd.toPlainString()
    }
}
