package com.zhmushan.vicu.feature.trade

import com.zhmushan.vicu.core.model.DecimalParser
import com.zhmushan.vicu.core.model.NumberText
import java.math.BigDecimal

/**
 * Custom 0ms numeric keypad key actions (never launches Android soft IME).
 */
sealed interface TradeNumberPadKey {
    data class Digit(val value: String) : TradeNumberPadKey
    data object Decimal : TradeNumberPadKey
    data object Backspace : TradeNumberPadKey
    data object Clear : TradeNumberPadKey
}

object TradeInputLimit {
    const val NOTIONAL_MAX_INTEGER_DIGITS = 8
    const val NOTIONAL_MAX_TOTAL_DIGITS = 10

    const val SHARES_MAX_INTEGER_DIGITS = 7
    const val SHARES_MAX_TOTAL_DIGITS = 10

    const val PRICE_MAX_INTEGER_DIGITS = 6
    const val PRICE_MAX_TOTAL_DIGITS = 8
}

/**
 * Zero-allocation-friendly numeric input key handler and formatter ported from
 * upstream `Features/Trade/TradeView.swift` (`TradeInputFormat`).
 */
object TradeInputFormat {
    private const val DEFAULT_MAX_INTEGER_DIGITS = 8

    fun applyKey(
        key: TradeNumberPadKey,
        current: String,
        maxIntegerDigits: Int = DEFAULT_MAX_INTEGER_DIGITS,
        maxFractionDigits: Int,
        maxTotalDigits: Int? = null,
    ): String = when (key) {
        is TradeNumberPadKey.Digit -> {
            val digit = key.value
            if (digit.length != 1 || digit[0] !in '0'..'9') {
                current
            } else if (current.isEmpty() || current == "0") {
                if (digit == "0") "0" else digit
            } else {
                val currentDigits = current.count { it in '0'..'9' }
                if (maxTotalDigits != null && currentDigits >= maxTotalDigits) {
                    current
                } else {
                    val dotIndex = current.indexOf('.')
                    if (dotIndex >= 0) {
                        val fracCount = current.length - dotIndex - 1
                        if (fracCount < maxFractionDigits) current + digit else current
                    } else {
                        if (current.length < maxIntegerDigits) current + digit else current
                    }
                }
            }
        }
        TradeNumberPadKey.Decimal -> {
            if (maxFractionDigits <= 0 || current.contains('.')) {
                current
            } else {
                val currentDigits = current.count { it in '0'..'9' }
                if (maxTotalDigits != null && currentDigits >= maxTotalDigits) {
                    current
                } else if (current.isEmpty()) {
                    "0."
                } else {
                    "$current."
                }
            }
        }
        TradeNumberPadKey.Backspace -> {
            if (current.isEmpty()) "" else current.dropLast(1)
        }
        TradeNumberPadKey.Clear -> ""
    }

    fun sanitizePrice(raw: String): String {
        val normalized = raw.replace(',', '.')
        val parsed = DecimalParser.parse(normalized)
        val maxFraction = if (parsed != null && parsed >= BigDecimal.ONE) 2 else 4
        return sanitize(
            value = normalized,
            maxIntegerDigits = TradeInputLimit.PRICE_MAX_INTEGER_DIGITS,
            maxFractionDigits = maxFraction,
        )
    }

    fun sanitize(
        value: String,
        maxIntegerDigits: Int = DEFAULT_MAX_INTEGER_DIGITS,
        maxFractionDigits: Int,
    ): String {
        val intChars = StringBuilder()
        val fracChars = StringBuilder()
        var seenDecimal = false

        for (ch in value) {
            if (ch in '0'..'9') {
                if (seenDecimal) {
                    if (fracChars.length < maxFractionDigits) {
                        fracChars.append(ch)
                    }
                } else if (intChars.length < maxIntegerDigits) {
                    intChars.append(ch)
                }
            } else if ((ch == '.' || ch == ',') && !seenDecimal) {
                if (maxFractionDigits <= 0) {
                    break
                }
                seenDecimal = true
            }
        }

        if (intChars.isEmpty() && !seenDecimal) {
            return ""
        }

        val cleanedInt = trimLeadingZeros(intChars.toString())
        return if (seenDecimal) {
            if (fracChars.isEmpty()) "$cleanedInt." else "$cleanedInt.$fracChars"
        } else {
            cleanedInt
        }
    }

    fun formattedDisplay(raw: String): String {
        if (raw.isEmpty()) return "0"
        val dotIndex = raw.indexOf('.')
        val intPart = if (dotIndex >= 0) raw.substring(0, dotIndex) else raw
        val fracPart = if (dotIndex >= 0) raw.substring(dotIndex + 1) else null
        val groupedInt = formatGroupedInteger(intPart.ifEmpty { "0" })
        return if (fracPart != null) "$groupedInt.$fracPart" else groupedInt
    }

    fun hasPositiveValue(raw: String): Boolean {
        val normalized = NumberText.trimTrailingZeros(raw.replace(',', '.'))
        val value = DecimalParser.parse(normalized) ?: return false
        return value > BigDecimal.ZERO
    }

    private fun trimLeadingZeros(digits: String): String {
        if (digits.isEmpty()) return "0"
        val firstNonZero = digits.indexOfFirst { it != '0' }
        return if (firstNonZero < 0) "0" else digits.substring(firstNonZero)
    }

    private fun formatGroupedInteger(digits: String): String {
        if (digits.length <= 3) return digits
        val out = StringBuilder(digits.length + digits.length / 3)
        var count = 0
        for (i in digits.length - 1 downTo 0) {
            out.append(digits[i])
            count++
            if (count % 3 == 0 && i > 0) {
                out.append(',')
            }
        }
        return out.reverse().toString()
    }
}
