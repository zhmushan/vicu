package com.zhmushan.vicu.core.model

import kotlinx.serialization.Serializable
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

enum class AlpacaOptionFeed(val rawValue: String) {
    INDICATIVE("indicative"),
    OPRA("opra"),
}

enum class AlpacaOptionContractType(val rawValue: String, val title: String) {
    CALL("call", "Calls"),
    PUT("put", "Puts"),
}

@Serializable
data class AlpacaOptionContract(
    val contractId: String? = null,
    val symbol: String,
    val name: String? = null,
    val status: String? = null,
    val expirationDate: String? = null,
    val rootSymbol: String? = null,
    val underlyingSymbol: String? = null,
    val type: String? = null,
    val strikePrice: String? = null,
    val openInterest: Long? = null,
) {
    val stableId: String
        get() = contractId?.takeIf { it.isNotBlank() } ?: symbol
}

@Serializable
data class AlpacaOptionGreeks(
    @Serializable(with = NullableBigDecimalSerializer::class)
    val delta: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val gamma: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val rho: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val theta: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val vega: BigDecimal? = null,
)

@Serializable
data class AlpacaOptionQuote(
    val askExchange: String? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val askPrice: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val askSize: BigDecimal? = null,
    val bidExchange: String? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val bidPrice: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val bidSize: BigDecimal? = null,
    val timestamp: String? = null,
) {
    val spread: BigDecimal?
        get() {
            val bid = bidPrice ?: return null
            val ask = askPrice ?: return null
            val diff = ask.subtract(bid)
            return if (diff < BigDecimal.ZERO) BigDecimal.ZERO else diff
        }

    val midpoint: BigDecimal?
        get() {
            val bid = bidPrice ?: return null
            val ask = askPrice ?: return null
            return bid.add(ask).divide(TWO, MathContext.DECIMAL128)
        }

    companion object {
        private val TWO = BigDecimal("2")
    }
}

@Serializable
data class AlpacaOptionTrade(
    val tradeId: String? = null,
    val exchange: String? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val price: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val size: BigDecimal? = null,
    val timestamp: String? = null,
)

@Serializable
data class AlpacaOptionSnapshot(
    val contractSymbol: String,
    val latestTrade: AlpacaOptionTrade? = null,
    val latestQuote: AlpacaOptionQuote? = null,
    val greeks: AlpacaOptionGreeks? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val impliedVolatility: BigDecimal? = null,
    val openInterest: Long? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val volume: BigDecimal? = null,
) {
    val bidPrice: BigDecimal?
        get() = latestQuote?.bidPrice?.takeIf { it >= BigDecimal.ZERO }

    val askPrice: BigDecimal?
        get() = latestQuote?.askPrice?.takeIf { it >= BigDecimal.ZERO }

    val midPrice: BigDecimal?
        get() = latestQuote?.midpoint?.takeIf { it >= BigDecimal.ZERO }

    val lastPrice: BigDecimal?
        get() = latestTrade?.price?.takeIf { it >= BigDecimal.ZERO }

    val displayPrice: BigDecimal?
        get() = lastPrice ?: midPrice ?: bidPrice ?: askPrice

    val updatedTimestampIso: String?
        get() = latestQuote?.timestamp?.takeIf { it.isNotBlank() }
            ?: latestTrade?.timestamp?.takeIf { it.isNotBlank() }
}

@Serializable
data class AlpacaOptionChainPage(
    val snapshots: List<AlpacaOptionSnapshot> = emptyList(),
    val nextPageToken: String? = null,
)

@Serializable
data class AlpacaOptionSnapshotsPage(
    val snapshots: List<AlpacaOptionSnapshot> = emptyList(),
    val nextPageToken: String? = null,
)

@Serializable
data class AlpacaOptionBarsPage(
    val bars: List<AlpacaMarketBar> = emptyList(),
    val nextPageToken: String? = null,
)

@Serializable
data class AlpacaOptionTradesPage(
    val trades: List<AlpacaOptionTrade> = emptyList(),
    val nextPageToken: String? = null,
)

@Serializable
data class AlpacaOptionContractsPage(
    val contracts: List<AlpacaOptionContract> = emptyList(),
    val nextPageToken: String? = null,
)

@Serializable
data class OptionExpiration(
    val year: Int,
    val month: Int,
    val day: Int,
) : Comparable<OptionExpiration> {
    val id: String = String.format(Locale.US, "%04d-%02d-%02d", year, month, day)

    val shortTitle: String = "$month/$day"

    val sortKey: Int = year * 10_000 + month * 100 + day

    val menuTitle: String
        get() {
            val localDate = toLocalDate() ?: return id
            return MENU_FORMATTER.format(localDate)
        }

    val fullDateTitle: String
        get() {
            val localDate = toLocalDate() ?: return id
            return FULL_FORMATTER.format(localDate)
        }

    fun toLocalDate(): LocalDate? = runCatching { LocalDate.of(year, month, day) }.getOrNull()

    override fun compareTo(other: OptionExpiration): Int =
        sortKey.compareTo(other.sortKey).let { if (it != 0) it else id.compareTo(other.id) }

    companion object {
        private val MENU_FORMATTER: DateTimeFormatter =
            DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)
        private val FULL_FORMATTER: DateTimeFormatter =
            DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)

        fun parseIso(raw: String?): OptionExpiration? {
            val cleaned = raw?.trim()?.takeIf { it.length >= 10 } ?: return null
            val parts = cleaned.substring(0, 10).split('-')
            if (parts.size != 3) return null
            val y = parts[0].toIntOrNull() ?: return null
            val m = parts[1].toIntOrNull() ?: return null
            val d = parts[2].toIntOrNull() ?: return null
            if (m !in 1..12 || d !in 1..31) return null
            return OptionExpiration(y, m, d)
        }
    }
}

data class OptionExpirationGroup(
    val year: Int,
    val title: String,
    val expirations: List<OptionExpiration>,
)

/**
 * Pure structural OCC option contract parser matching upstream `OptionContractDescriptor`
 * (`Features/AssetDetail/AssetOptionsModels.swift`).
 */
data class OptionContractDescriptor(
    val symbol: String,
    val underlyingSymbol: String,
    val expiration: OptionExpiration?,
    val type: AlpacaOptionContractType?,
    val strike: BigDecimal?,
) {
    val expirationSortKey: Int
        get() = expiration?.sortKey ?: Int.MAX_VALUE

    val typeSortKey: Int
        get() = if (type == AlpacaOptionContractType.PUT) 1 else 0

    val typeText: String
        get() = when (type) {
            AlpacaOptionContractType.CALL -> "Call"
            AlpacaOptionContractType.PUT -> "Put"
            null -> "Option"
        }

    val expirationText: String
        get() = expiration?.fullDateTitle ?: AppFormatting.PLACEHOLDER

    val strikeText: String
        get() = OptionFormatting.optionStrike(strike)

    fun dte(now: Instant = Instant.now()): Int? {
        val expDate = expiration?.toLocalDate() ?: return null
        val todayNy = now.atZone(NY_ZONE).toLocalDate()
        return ChronoUnit.DAYS.between(todayNy, expDate).toInt()
    }

    fun dteText(now: Instant = Instant.now()): String {
        val days = dte(now) ?: return AppFormatting.PLACEHOLDER
        return if (days <= 0) "0D" else "${days}D"
    }

    fun isInTheMoney(underlyingPrice: BigDecimal?): Boolean? {
        val spot = underlyingPrice?.takeIf { it > BigDecimal.ZERO } ?: return null
        val k = strike?.takeIf { it > BigDecimal.ZERO } ?: return null
        return when (type) {
            AlpacaOptionContractType.CALL -> spot > k
            AlpacaOptionContractType.PUT -> spot < k
            null -> null
        }
    }

    fun intrinsicValue(underlyingPrice: BigDecimal?): BigDecimal? {
        val spot = underlyingPrice?.takeIf { it > BigDecimal.ZERO } ?: return null
        val k = strike?.takeIf { it > BigDecimal.ZERO } ?: return null
        return when (type) {
            AlpacaOptionContractType.CALL -> spot.subtract(k).max(BigDecimal.ZERO)
            AlpacaOptionContractType.PUT -> k.subtract(spot).max(BigDecimal.ZERO)
            null -> null
        }
    }

    companion object {
        private val NY_ZONE: ZoneId = ZoneId.of("America/New_York")
        private val STRIKE_DIVISOR = BigDecimal("1000")
        val OCC_REGEX: Regex = Regex("""^[A-Z]{1,6}[0-9]{6}[CP][0-9]{8}$""")

        fun isOccSymbol(symbol: String): Boolean {
            val normalized = symbol.trim().uppercase().replace(" ", "")
            if (normalized.length < 15) return false
            if (OCC_REGEX.matches(normalized)) return true
            val suffix = normalized.takeLast(15)
            val date = suffix.substring(0, 6)
            val cp = suffix[6]
            val strikeDigits = suffix.substring(7, 15)
            return date.all { it.isDigit() } && (cp == 'C' || cp == 'P') && strikeDigits.all { it.isDigit() }
        }

        fun parse(rawSymbol: String): OptionContractDescriptor {
            val normalized = rawSymbol.trim().uppercase()
            if (normalized.length < 15) {
                return OptionContractDescriptor(
                    symbol = normalized,
                    underlyingSymbol = normalized,
                    expiration = null,
                    type = null,
                    strike = null,
                )
            }

            val suffix = normalized.takeLast(15)
            val root = normalized.dropLast(15).ifEmpty { normalized }
            val datePart = suffix.substring(0, 6)
            val typeChar = suffix[6]
            val strikePart = suffix.substring(7, 15)

            val expiration = run {
                val yy = datePart.substring(0, 2).toIntOrNull()
                val mm = datePart.substring(2, 4).toIntOrNull()
                val dd = datePart.substring(4, 6).toIntOrNull()
                if (yy != null && mm != null && dd != null && mm in 1..12 && dd in 1..31) {
                    OptionExpiration(year = 2000 + yy, month = mm, day = dd)
                } else {
                    null
                }
            }

            val contractType = when (typeChar) {
                'C' -> AlpacaOptionContractType.CALL
                'P' -> AlpacaOptionContractType.PUT
                else -> null
            }

            val strike = strikePart.toBigDecimalOrNull()
                ?.divide(STRIKE_DIVISOR, 4, RoundingMode.HALF_UP)
                ?.stripTrailingZeros()
                ?.let { if (it.scale() < 0) it.setScale(0, RoundingMode.HALF_UP) else it }

            return OptionContractDescriptor(
                symbol = normalized,
                underlyingSymbol = root,
                expiration = expiration,
                type = contractType,
                strike = strike,
            )
        }
    }
}

object OptionFormatting {
    fun optionMoneyFractionLength(value: BigDecimal): Int =
        if (value >= BigDecimal.TEN) 2 else 3

    fun optionMoney(
        value: BigDecimal?,
        currencyCode: String = "USD",
        placeholder: String = AppFormatting.PLACEHOLDER,
    ): String {
        val clean = value?.takeIf { it >= BigDecimal.ZERO } ?: return placeholder
        return AppFormatting.money(
            value = clean,
            currencyCode = currencyCode,
            fractionLength = optionMoneyFractionLength(clean),
            placeholder = placeholder,
        )
    }

    fun optionStrike(
        value: BigDecimal?,
        currencyCode: String = "USD",
        placeholder: String = AppFormatting.PLACEHOLDER,
    ): String {
        val clean = value?.takeIf { it >= BigDecimal.ZERO } ?: return placeholder
        val stripped = clean.stripTrailingZeros()
        val scale = if (stripped.scale() <= 0) 0 else 2
        return AppFormatting.money(clean, currencyCode = currencyCode, fractionLength = scale, placeholder = placeholder)
    }

    fun greek(value: BigDecimal?, placeholder: String = AppFormatting.PLACEHOLDER): String {
        value ?: return placeholder
        val normalized = BigDecimalMath.normalizeSignedZero(value)
        val scaled = normalized.setScale(4, RoundingMode.HALF_UP)
        return NumberText.trimTrailingZeros(scaled.toPlainString())
    }

    fun impliedVol(value: BigDecimal?, placeholder: String = AppFormatting.PLACEHOLDER): String {
        val clean = value?.takeIf { it >= BigDecimal.ZERO } ?: return placeholder
        return AppFormatting.percent(clean, fractionLength = 2, placeholder = placeholder)
    }

    fun contractSize(value: BigDecimal?, placeholder: String = AppFormatting.PLACEHOLDER): String {
        val clean = value?.takeIf { it > BigDecimal.ZERO } ?: return placeholder
        return AppFormatting.compactNumber(clean, fractionLength = 1, placeholder = placeholder)
    }
}

object OptionHistoricalWindow {
    private const val DELAY_SECONDS = 15L * 60L
    private val EARLIEST_OPTION_DATA: Instant =
        LocalDate.of(2024, 2, 1).atStartOfDay().toInstant(ZoneOffset.UTC)

    fun startAndEndIso(range: AssetChartRange, now: Instant = Instant.now()): Pair<String, String> {
        val delayedEnd = now.minusSeconds(DELAY_SECONDS)
        val requestedStartSec = range.startEpochSeconds(delayedEnd.epochSecond)
        val requestedStart = Instant.ofEpochSecond(requestedStartSec)
        val clampedStart = if (requestedStart.isBefore(EARLIEST_OPTION_DATA)) EARLIEST_OPTION_DATA else requestedStart
        return AlpacaDateParser.formatIsoUtc(clampedStart.toEpochMilli()) to
            AlpacaDateParser.formatIsoUtc(delayedEnd.toEpochMilli())
    }
}
