package com.zhmushan.vicu.core.model

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Currency
import java.util.Locale

object NumberParser {
    fun decimal(raw: String?): BigDecimal? {
        if (raw == null) return null
        val cleaned = raw.trim()
        if (cleaned.isEmpty()) return null
        return cleaned.toBigDecimalOrNull()
    }
}

object NumberText {
    fun trimTrailingZeros(text: String): String {
        val trimmed = text.trim()
        val dotIndex = trimmed.indexOf('.')
        if (dotIndex < 0) {
            return if (trimmed == "-0") "0" else trimmed
        }

        var endIndex = trimmed.length
        while (endIndex > dotIndex + 1 && trimmed[endIndex - 1] == '0') {
            endIndex--
        }
        if (endIndex == dotIndex + 1) {
            endIndex = dotIndex
        }
        val normalized = trimmed.substring(0, endIndex)
        return if (normalized == "-0" || normalized.isEmpty()) "0" else normalized
    }

    fun nilIfEmpty(text: String): String? {
        val trimmed = text.trim()
        return trimmed.ifEmpty { null }
    }
}

/**
 * Exact [BigDecimal] display formatter matching iOS `Shared/Utilities/AppFormatting.swift`.
 * Never routes monetary, percentage, or quantity values through Double or Float.
 */
object AppFormatting {
    const val PLACEHOLDER: String = "--"
    val COMPACT_MONEY_THRESHOLD: BigDecimal = BigDecimal("1000000")

    private val compactUnits: List<Pair<BigDecimal, String>> = listOf(
        BigDecimal("1000000000000") to "T",
        BigDecimal("1000000000") to "B",
        BigDecimal("1000000") to "M",
        BigDecimal("1000") to "K",
    )

    private val HUNDRED = BigDecimal("100")

    fun displayText(value: String?, placeholder: String = PLACEHOLDER): String =
        value?.trim()?.takeIf { it.isNotEmpty() } ?: placeholder

    fun money(
        value: String?,
        currencyCode: String = "USD",
        fractionLength: Int = 2,
        placeholder: String = PLACEHOLDER,
    ): String {
        val decimal = DecimalParser.parse(value ?: "") ?: return placeholder
        return money(decimal, currencyCode = currencyCode, fractionLength = fractionLength, placeholder = placeholder)
    }

    fun money(
        value: BigDecimal?,
        currencyCode: String = "USD",
        fractionLength: Int = 2,
        placeholder: String = PLACEHOLDER,
    ): String {
        value ?: return placeholder
        val scaled = value.setScale(fractionLength, RoundingMode.HALF_UP)
        val normalized = if (scaled.compareTo(BigDecimal.ZERO) == 0) BigDecimal.ZERO.setScale(fractionLength) else scaled
        val prefix = currencyPrefix(currencyCode)
        val formattedDigits = formatDigits(normalized.abs(), minFraction = fractionLength, maxFraction = fractionLength)
        return if (normalized < BigDecimal.ZERO) "-$prefix$formattedDigits" else "$prefix$formattedDigits"
    }

    fun signedMoney(
        value: String?,
        currencyCode: String = "USD",
        fractionLength: Int = 2,
        placeholder: String = PLACEHOLDER,
    ): String = signedMoney(DecimalParser.parse(value ?: ""), currencyCode, fractionLength, placeholder)

    fun signedMoney(
        value: BigDecimal?,
        currencyCode: String = "USD",
        fractionLength: Int = 2,
        placeholder: String = PLACEHOLDER,
    ): String {
        value ?: return placeholder
        val normalized = if (value.compareTo(BigDecimal.ZERO) == 0) BigDecimal.ZERO else value
        val sign = if (normalized >= BigDecimal.ZERO) "+" else ""
        return "$sign${money(normalized, currencyCode, fractionLength, placeholder)}"
    }

    fun compactMoney(
        value: String?,
        currencyCode: String = "USD",
        fractionLength: Int = 1,
        standardFractionLength: Int = 2,
        threshold: BigDecimal = COMPACT_MONEY_THRESHOLD,
        usesCompactFormatting: Boolean = true,
        placeholder: String = PLACEHOLDER,
    ): String = compactMoney(
        value = DecimalParser.parse(value ?: ""),
        currencyCode = currencyCode,
        fractionLength = fractionLength,
        standardFractionLength = standardFractionLength,
        threshold = threshold,
        usesCompactFormatting = usesCompactFormatting,
        placeholder = placeholder,
    )

    fun compactMoney(
        value: BigDecimal?,
        currencyCode: String = "USD",
        fractionLength: Int = 1,
        standardFractionLength: Int = 2,
        threshold: BigDecimal = COMPACT_MONEY_THRESHOLD,
        usesCompactFormatting: Boolean = true,
        placeholder: String = PLACEHOLDER,
    ): String {
        value ?: return placeholder
        val magnitude = value.abs()
        val unit = if (usesCompactFormatting && magnitude >= threshold) {
            compactUnits.firstOrNull { magnitude >= it.first }
        } else {
            null
        }
        if (unit == null) {
            return money(value, currencyCode, standardFractionLength, placeholder)
        }

        val sign = if (value < BigDecimal.ZERO) "-" else ""
        val scaled = magnitude.divide(unit.first, fractionLength, RoundingMode.HALF_UP)
        val formatted = formatDigits(scaled, minFraction = 0, maxFraction = fractionLength)
        return "$sign${currencyPrefix(currencyCode)}$formatted${unit.second}"
    }

    fun signedCompactMoney(
        value: String?,
        currencyCode: String = "USD",
        fractionLength: Int = 1,
        standardFractionLength: Int = 2,
        threshold: BigDecimal = COMPACT_MONEY_THRESHOLD,
        usesCompactFormatting: Boolean = true,
        placeholder: String = PLACEHOLDER,
    ): String = signedCompactMoney(
        value = DecimalParser.parse(value ?: ""),
        currencyCode = currencyCode,
        fractionLength = fractionLength,
        standardFractionLength = standardFractionLength,
        threshold = threshold,
        usesCompactFormatting = usesCompactFormatting,
        placeholder = placeholder,
    )

    fun signedCompactMoney(
        value: BigDecimal?,
        currencyCode: String = "USD",
        fractionLength: Int = 1,
        standardFractionLength: Int = 2,
        threshold: BigDecimal = COMPACT_MONEY_THRESHOLD,
        usesCompactFormatting: Boolean = true,
        placeholder: String = PLACEHOLDER,
    ): String {
        value ?: return placeholder
        val normalized = if (value.compareTo(BigDecimal.ZERO) == 0) BigDecimal.ZERO else value
        val sign = if (normalized >= BigDecimal.ZERO) "+" else ""
        val compact = compactMoney(
            value = normalized,
            currencyCode = currencyCode,
            fractionLength = fractionLength,
            standardFractionLength = standardFractionLength,
            threshold = threshold,
            usesCompactFormatting = usesCompactFormatting,
            placeholder = placeholder,
        )
        return "$sign$compact"
    }

    /**
     * Formats a fractional ratio (e.g. `0.0146` -> `"1.46%"`).
     * Collapses values that round to zero at [fractionLength] so `-0.00%` never appears.
     */
    fun percent(
        fraction: BigDecimal?,
        fractionLength: Int = 2,
        placeholder: String = PLACEHOLDER,
    ): String {
        fraction ?: return placeholder
        val pct = fraction.multiply(HUNDRED).setScale(fractionLength, RoundingMode.HALF_UP)
        val normalized = if (pct.compareTo(BigDecimal.ZERO) == 0) BigDecimal.ZERO.setScale(fractionLength) else pct
        val sign = if (normalized < BigDecimal.ZERO) "-" else ""
        val formatted = formatDigits(normalized.abs(), minFraction = fractionLength, maxFraction = fractionLength)
        return "$sign$formatted%"
    }

    fun signedPercent(
        fraction: String?,
        fractionLength: Int = 2,
        placeholder: String = PLACEHOLDER,
    ): String = signedPercent(DecimalParser.parse(fraction ?: ""), fractionLength, placeholder)

    fun signedPercent(
        fraction: BigDecimal?,
        fractionLength: Int = 2,
        placeholder: String = PLACEHOLDER,
    ): String {
        fraction ?: return placeholder
        val pct = fraction.multiply(HUNDRED).setScale(fractionLength, RoundingMode.HALF_UP)
        val normalized = if (pct.compareTo(BigDecimal.ZERO) == 0) BigDecimal.ZERO.setScale(fractionLength) else pct
        val sign = if (normalized >= BigDecimal.ZERO) "+" else ""
        return "$sign${percent(fraction, fractionLength, placeholder)}"
    }

    /**
     * Formats percentage points (e.g. `2.4443` -> `"2.44%"`) by converting to a fractional ratio first.
     */
    fun percentFromPoints(
        percentPoints: BigDecimal?,
        fractionLength: Int = 2,
        placeholder: String = PLACEHOLDER,
    ): String {
        percentPoints ?: return placeholder
        val fraction = percentPoints.divide(HUNDRED, 8, RoundingMode.HALF_UP)
        return percent(fraction, fractionLength, placeholder)
    }

    /**
     * Formats signed percentage points (e.g. `2.4443` -> `"+2.44%"`) by converting to a fractional ratio first.
     */
    fun signedPercentFromPoints(
        percentPoints: BigDecimal?,
        fractionLength: Int = 2,
        placeholder: String = PLACEHOLDER,
    ): String {
        percentPoints ?: return placeholder
        val fraction = percentPoints.divide(HUNDRED, 8, RoundingMode.HALF_UP)
        return signedPercent(fraction, fractionLength, placeholder)
    }

    fun compactNumber(
        value: BigDecimal?,
        fractionLength: Int = 1,
        placeholder: String = PLACEHOLDER,
    ): String {
        value ?: return placeholder
        val magnitude = value.abs()
        val sign = if (value < BigDecimal.ZERO) "-" else ""
        val unit = compactUnits.firstOrNull { magnitude >= it.first }
        if (unit != null) {
            val scaled = magnitude.divide(unit.first, fractionLength, RoundingMode.HALF_UP)
            val formatted = formatDigits(scaled, minFraction = 0, maxFraction = fractionLength)
            return "$sign$formatted${unit.second}"
        }
        return "$sign${formatDigits(magnitude, minFraction = 0, maxFraction = 0)}"
    }

    fun numberText(raw: String?, placeholder: String = PLACEHOLDER): String {
        raw ?: return placeholder
        val normalized = NumberText.trimTrailingZeros(raw)
        return normalized.ifEmpty { placeholder }
    }

    private fun currencyPrefix(currencyCode: String): String =
        if (currencyCode.equals("USD", ignoreCase = true)) {
            "$"
        } else {
            runCatching { Currency.getInstance(currencyCode).getSymbol(Locale.US) }.getOrDefault("$currencyCode ")
        }

    private fun formatDigits(value: BigDecimal, minFraction: Int, maxFraction: Int): String {
        val symbols = DecimalFormatSymbols(Locale.US)
        val pattern = buildString {
            append("#,##0")
            if (maxFraction > 0) {
                append('.')
                repeat(minFraction) { append('0') }
                repeat((maxFraction - minFraction).coerceAtLeast(0)) { append('#') }
            }
        }
        return DecimalFormat(pattern, symbols).format(value)
    }
}
