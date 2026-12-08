package com.zhmushan.vicu.core.model

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/**
 * Shared exact [BigDecimal] math & JSON parsing helpers with zero Double/Float usage.
 */
object BigDecimalMath {
    val ONE_HUNDRED: BigDecimal = BigDecimal(100)
    val ONE_THOUSAND: BigDecimal = BigDecimal(1000)
    val TEN_THOUSAND: BigDecimal = BigDecimal(10000)

    fun normalizeSignedZero(value: BigDecimal): BigDecimal =
        if (value.compareTo(BigDecimal.ZERO) == 0) BigDecimal.ZERO else value

    /**
     * Parses a JSON string or numeric literal into a finite [BigDecimal],
     * returning `null` for null, blank, NaN, Infinity, or malformed tokens.
     */
    fun parseFinite(raw: String?): BigDecimal? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val lowered = trimmed.lowercase()
        if (lowered == "nan" || lowered == "inf" || lowered == "+inf" || lowered == "-inf" ||
            lowered == "infinity" || lowered == "+infinity" || lowered == "-infinity"
        ) {
            return null
        }
        return try {
            normalizeSignedZero(BigDecimal(trimmed))
        } catch (_: NumberFormatException) {
            null
        }
    }

    fun safeDivide(
        numerator: BigDecimal,
        denominator: BigDecimal,
        scale: Int = 8,
        roundingMode: RoundingMode = RoundingMode.HALF_UP,
    ): BigDecimal? {
        if (denominator.compareTo(BigDecimal.ZERO) == 0) return null
        return normalizeSignedZero(numerator.divide(denominator, scale, roundingMode))
    }

    fun ratio(numerator: BigDecimal, denominator: BigDecimal): BigDecimal? =
        safeDivide(numerator, denominator, scale = 8, roundingMode = RoundingMode.HALF_UP)

    /**
     * Returns the signed fractional change `(current - baseline) / baseline` (e.g. `0.02444285` for `+2.44%`),
     * matching the fractional-ratio input expected by [AppFormatting.percent] and [AppFormatting.signedPercent].
     */
    fun fractionalChange(current: BigDecimal, baseline: BigDecimal): BigDecimal? {
        if (baseline.compareTo(BigDecimal.ZERO) == 0) return null
        val diff = current.subtract(baseline)
        return safeDivide(diff, baseline, scale = 8, roundingMode = RoundingMode.HALF_UP)
    }

    /**
     * Returns the change in percentage points `(current - previousClose) / previousClose * 100`
     * (e.g. `2.44428500` for `+2.44%`), matching API models like `changePercent`.
     */
    fun percentChange(current: BigDecimal, previousClose: BigDecimal): BigDecimal? =
        fractionalChange(current, previousClose)?.multiply(ONE_HUNDRED)

    /**
     * Formats numeric market-temperature component figures without ever emitting "-0.0".
     */
    fun formatSignedFigure(
        value: BigDecimal?,
        decimals: Int = 1,
        suffix: String = "",
        includePlus: Boolean = true,
        placeholder: String = AppFormatting.PLACEHOLDER,
    ): String {
        if (value == null) return placeholder
        val rounded = value.setScale(decimals, RoundingMode.HALF_UP)
        val zero = rounded.compareTo(BigDecimal.ZERO) == 0
        val displayNumber = if (zero) BigDecimal.ZERO.setScale(decimals) else rounded.abs()
        val sign = when {
            zero -> ""
            rounded < BigDecimal.ZERO -> "-"
            includePlus -> "+"
            else -> ""
        }
        return "$sign${displayNumber.toPlainString()}$suffix"
    }
}

/**
 * Serializes and deserializes [BigDecimal] from either JSON string or unquoted JSON number literals.
 */
object BigDecimalSerializer : KSerializer<BigDecimal> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("BigDecimal", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: BigDecimal) {
        encoder.encodeString(BigDecimalMath.normalizeSignedZero(value).toPlainString())
    }

    override fun deserialize(decoder: Decoder): BigDecimal {
        if (decoder is JsonDecoder) {
            val element = decoder.decodeJsonElement()
            if (element is JsonNull) return BigDecimal.ZERO
            if (element is JsonPrimitive) {
                return BigDecimalMath.parseFinite(element.content) ?: BigDecimal.ZERO
            }
            return BigDecimal.ZERO
        }
        return BigDecimalMath.parseFinite(decoder.decodeString()) ?: BigDecimal.ZERO
    }
}

/**
 * Serializes and deserializes nullable [BigDecimal], treating null, blank, NaN, and Infinity as null.
 */
object NullableBigDecimalSerializer : KSerializer<BigDecimal?> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("NullableBigDecimal", PrimitiveKind.STRING)

    @OptIn(ExperimentalSerializationApi::class)
    override fun serialize(encoder: Encoder, value: BigDecimal?) {
        if (value == null) {
            encoder.encodeNull()
        } else {
            encoder.encodeString(BigDecimalMath.normalizeSignedZero(value).toPlainString())
        }
    }

    override fun deserialize(decoder: Decoder): BigDecimal? {
        if (decoder is JsonDecoder) {
            val element = decoder.decodeJsonElement()
            if (element is JsonNull) return null
            if (element is JsonPrimitive) {
                return BigDecimalMath.parseFinite(element.content)
            }
            return null
        }
        return BigDecimalMath.parseFinite(decoder.decodeString())
    }
}
