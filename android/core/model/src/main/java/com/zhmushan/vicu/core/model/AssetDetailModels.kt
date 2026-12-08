package com.zhmushan.vicu.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.math.BigDecimal
import java.math.MathContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * Chart timeframe selector matching `AssetDetailScreen` (1D / 1W / 1M / 3M / 1Y / ALL).
 */
enum class AssetChartRange(
    val title: String,
    val timeframe: String,
    val requestLimit: Int,
) {
    ONE_DAY("1D", "5Min", 10_000),
    ONE_WEEK("1W", "15Min", 900),
    ONE_MONTH("1M", "1Day", 160),
    THREE_MONTHS("3M", "1Day", 260),
    ONE_YEAR("1Y", "1Week", 260),
    ALL("ALL", "1Week", 260),
    ;

    fun startEpochSeconds(nowEpochSeconds: Long = Instant.now().epochSecond): Long {
        val nyZone = ZoneId.of("America/New_York")
        val endZdt = ZonedDateTime.ofInstant(Instant.ofEpochSecond(nowEpochSeconds), nyZone)
        val startZdt = when (this) {
            ONE_DAY -> endZdt.minusDays(1)
            ONE_WEEK -> endZdt.minusDays(7)
            ONE_MONTH -> endZdt.minusMonths(1)
            THREE_MONTHS -> endZdt.minusMonths(3)
            ONE_YEAR -> endZdt.minusYears(1)
            ALL -> endZdt.minusYears(5)
        }
        return startZdt.toEpochSecond()
    }
}

enum class AlpacaSortDirection(val rawValue: String) {
    ASC("asc"),
    DESC("desc"),
}

@Serializable
data class AlpacaNewsArticle(
    val id: String,
    val headline: String? = null,
    val summary: String? = null,
    val author: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    val url: String? = null,
    val symbols: List<String> = emptyList(),
    val source: String? = null,
) {
    val effectiveTimestampIso: String?
        get() = updatedAt?.takeIf { it.isNotBlank() } ?: createdAt?.takeIf { it.isNotBlank() }
}

data class AlpacaNewsPage(
    val articles: List<AlpacaNewsArticle>,
    val nextPageToken: String? = null,
)

data class AlpacaStockQuotesPage(
    val quotes: List<AlpacaStockQuote>,
    val nextPageToken: String? = null,
)

val MarketSessionKind.activePriority: Int
    get() = when (this) {
        MarketSessionKind.REGULAR -> 0
        MarketSessionKind.PRE_MARKET -> 1
        MarketSessionKind.AFTER_HOURS -> 2
        MarketSessionKind.OVERNIGHT -> 3
    }

val MarketSessionKind.usesLatestRegularBarsFallback: Boolean
    get() = when (this) {
        MarketSessionKind.PRE_MARKET, MarketSessionKind.AFTER_HOURS -> true
        MarketSessionKind.REGULAR, MarketSessionKind.OVERNIGHT -> false
    }

data class AssetSessionInterval(
    val session: MarketSessionKind,
    val startEpochMillis: Long,
    val endEpochMillis: Long,
    val marketDate: String,
) {
    val id: String
        get() = "$marketDate-${session.rawValue}"

    fun contains(epochMillis: Long): Boolean = epochMillis in startEpochMillis until endEpochMillis
}

data class AssetSessionProgress(
    val intervals: List<AssetSessionInterval>,
    val referenceEpochMillis: Long,
) {
    val cycleStartEpochMillis: Long?
        get() = intervals.firstOrNull()?.startEpochMillis

    val cycleEndEpochMillis: Long?
        get() = intervals.lastOrNull()?.endEpochMillis
}

/**
 * Resolves full trading-cycle intervals (including Sunday 20:00 ET overnight sessions)
 * mirroring upstream `MarketSessionSchedule` in `Services/Alpaca/Models/AlpacaMarketModels.swift`.
 */
object AssetSessionScheduleBuilder {
    private val nyZone: ZoneId = ZoneId.of("America/New_York")

    fun buildIntervals(
        days: List<AlpacaCalendarDay>,
        overnightDays: List<AlpacaCalendarDay> = emptyList(),
    ): List<AssetSessionInterval> =
        days.flatMap { intervalsForDay(it, overnightDays) }
            .filter { it.startEpochMillis < it.endEpochMillis }
            .sortedBy { it.startEpochMillis }

    fun activeInterval(
        atEpochMillis: Long,
        days: List<AlpacaCalendarDay>,
        overnightDays: List<AlpacaCalendarDay> = emptyList(),
    ): AssetSessionInterval? = activeInterval(atEpochMillis, buildIntervals(days, overnightDays))

    fun activeInterval(
        atEpochMillis: Long,
        intervals: List<AssetSessionInterval>,
    ): AssetSessionInterval? =
        intervals
            .filter { it.contains(atEpochMillis) }
            .minWithOrNull(
                compareBy<AssetSessionInterval> { it.session.activePriority }
                    .thenBy { it.startEpochMillis },
            )

    fun progressForActiveInterval(
        activeInterval: AssetSessionInterval,
        intervals: List<AssetSessionInterval>,
        atEpochMillis: Long,
    ): AssetSessionProgress {
        val cycle = intervals.filter { it.marketDate == activeInterval.marketDate }
        return AssetSessionProgress(intervals = cycle, referenceEpochMillis = atEpochMillis)
    }

    private fun intervalsForDay(
        day: AlpacaCalendarDay,
        overnightDays: List<AlpacaCalendarDay>,
    ): List<AssetSessionInterval> {
        val result = ArrayList<AssetSessionInterval>(4)
        overnightIntervalForDay(day, overnightDays)?.let { result.add(it) }

        val preStart = parseDaySessionTime(day.date, day.preStart)
        val preEnd = parseDaySessionTime(day.date, day.preEnd) ?: parseDaySessionTime(day.date, day.coreStart)
        if (preStart != null && preEnd != null) {
            result.add(AssetSessionInterval(MarketSessionKind.PRE_MARKET, preStart, preEnd, day.date))
        }

        val coreStart = parseDaySessionTime(day.date, day.coreStart)
        val coreEnd = parseDaySessionTime(day.date, day.coreEnd)
        if (coreStart != null && coreEnd != null) {
            result.add(AssetSessionInterval(MarketSessionKind.REGULAR, coreStart, coreEnd, day.date))
        }

        val postStart = parseDaySessionTime(day.date, day.postStart) ?: coreEnd
        val postEnd = parseDaySessionTime(day.date, day.postEnd)
        if (postStart != null && postEnd != null) {
            result.add(AssetSessionInterval(MarketSessionKind.AFTER_HOURS, postStart, postEnd, day.date))
        }

        return result
    }

    private fun overnightIntervalForDay(
        day: AlpacaCalendarDay,
        overnightDays: List<AlpacaCalendarDay>,
    ): AssetSessionInterval? {
        val expectedStart = overnightStartMillis(day.date) ?: return null
        val expectedEnd = parseDaySessionTime(day.date, day.preStart)
            ?: parseDaySessionTime(day.date, day.coreStart)
            ?: return null

        val lowerBound = expectedStart - 3_600_000L
        val upperBound = expectedEnd + 3_600_000L
        val actual = overnightDays
            .mapNotNull { ov ->
                val start = AlpacaDateParser.parseEpochMillis(ov.coreStart) ?: return@mapNotNull null
                val end = AlpacaDateParser.parseEpochMillis(ov.coreEnd) ?: return@mapNotNull null
                if (start < end) start to end else null
            }
            .filter { (start, end) ->
                start >= lowerBound && end <= upperBound && end <= expectedEnd + 300_000L
            }
            .maxByOrNull { it.second }

        return if (actual != null) {
            AssetSessionInterval(MarketSessionKind.OVERNIGHT, actual.first, actual.second, day.date)
        } else {
            AssetSessionInterval(MarketSessionKind.OVERNIGHT, expectedStart, expectedEnd, day.date)
        }
    }

    private fun overnightStartMillis(marketDateStr: String): Long? {
        val date = runCatching { LocalDate.parse(marketDateStr) }.getOrNull() ?: return null
        val prevDay = date.minusDays(1)
        return ZonedDateTime.of(prevDay, LocalTime.of(20, 0), nyZone).toInstant().toEpochMilli()
    }

    private fun parseDaySessionTime(marketDateStr: String, raw: String?): Long? {
        val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        AlpacaDateParser.parseEpochMillis(text)?.let { return it }
        val date = runCatching { LocalDate.parse(marketDateStr) }.getOrNull() ?: return null
        val time = runCatching {
            if (text.length == 4 && text.all { it.isDigit() }) {
                LocalTime.of(text.substring(0, 2).toInt(), text.substring(2, 4).toInt())
            } else {
                LocalTime.parse(if (text.length == 5) "$text:00" else text)
            }
        }.getOrNull() ?: return null
        return ZonedDateTime.of(date, time, nyZone).toInstant().toEpochMilli()
    }
}

data class AssetDetailSnapshot(
    val asset: AlpacaAsset,
    val stockSnapshot: AlpacaStockSnapshot? = null,
    val bars: List<AlpacaMarketBar> = emptyList(),
    val chartBaseline: BigDecimal? = null,
    val range: AssetChartRange,
    val feed: AlpacaMarketDataFeed,
    val sessionProgress: AssetSessionProgress? = null,
    val latestBar: AlpacaMarketBar? = null,
)

data class AlpacaResolvedStockSnapshot(
    val snapshot: AlpacaStockSnapshot?,
    val feed: AlpacaMarketDataFeed,
    val activeSession: MarketSessionKind?,
    val latestBar: AlpacaMarketBar?,
)

/**
 * Sanitized Level 1 Bid/Ask book model computed strictly in [BigDecimal] matching iOS `AssetLevelOneBook.swift`.
 */
data class AssetLevelOneBookModel(
    val bidPrice: BigDecimal?,
    val askPrice: BigDecimal?,
    val bidSize: BigDecimal?,
    val askSize: BigDecimal?,
    val spread: BigDecimal?,
    val spreadBps: BigDecimal?,
    val bidRatio: Float,
    val quoteTimestampIso: String?,
    val isLive: Boolean,
) {
    val hasValidQuote: Boolean
        get() = bidPrice != null || askPrice != null

    companion object {
        private val TEN_THOUSAND = BigDecimal("10000")

        fun fromQuote(quote: AlpacaStockQuote?, isLive: Boolean): AssetLevelOneBookModel {
            if (quote == null) {
                return AssetLevelOneBookModel(
                    bidPrice = null,
                    askPrice = null,
                    bidSize = null,
                    askSize = null,
                    spread = null,
                    spreadBps = null,
                    bidRatio = 0.5f,
                    quoteTimestampIso = null,
                    isLive = isLive,
                )
            }
            val cleanBid = quote.bidPrice?.takeIf { it > BigDecimal.ZERO }
            val cleanAsk = quote.askPrice?.takeIf { it > BigDecimal.ZERO }
            val cleanBidSize = if (cleanBid != null) quote.bidSize?.takeIf { it >= BigDecimal.ZERO } else null
            val cleanAskSize = if (cleanAsk != null) quote.askSize?.takeIf { it >= BigDecimal.ZERO } else null

            val spread = if (cleanBid != null && cleanAsk != null) {
                cleanAsk.subtract(cleanBid).let { if (it < BigDecimal.ZERO) BigDecimal.ZERO else it }
            } else {
                null
            }

            val spreadBps = if (spread != null && cleanBid != null && cleanAsk != null) {
                val mid = cleanBid.add(cleanAsk).divide(BigDecimal("2"), MathContext.DECIMAL128)
                if (mid > BigDecimal.ZERO) {
                    spread.divide(mid, MathContext.DECIMAL128).multiply(TEN_THOUSAND)
                } else {
                    null
                }
            } else {
                null
            }

            val bidRatio = if (cleanBidSize != null && cleanAskSize != null) {
                val total = cleanBidSize.add(cleanAskSize)
                if (total > BigDecimal.ZERO) {
                    cleanBidSize.divide(total, MathContext.DECIMAL128)
                        .toFloat()
                        .coerceIn(0.06f, 0.94f)
                } else {
                    0.5f
                }
            } else {
                0.5f
            }

            return AssetLevelOneBookModel(
                bidPrice = cleanBid,
                askPrice = cleanAsk,
                bidSize = cleanBidSize,
                askSize = cleanAskSize,
                spread = spread,
                spreadBps = spreadBps,
                bidRatio = bidRatio,
                quoteTimestampIso = quote.timestamp,
                isLive = isLive,
            )
        }
    }
}

object AlpacaDateParser {
    private val nyZone: ZoneId = ZoneId.of("America/New_York")

    fun parseEpochMillis(raw: String?): Long? {
        val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return runCatching { Instant.parse(text).toEpochMilli() }.getOrNull()
            ?: runCatching { ZonedDateTime.parse(text).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { LocalDate.parse(text).atStartOfDay(nyZone).toInstant().toEpochMilli() }.getOrNull()
    }

    fun formatIsoUtc(epochMillis: Long): String =
        DateTimeFormatter.ISO_INSTANT.withZone(ZoneOffset.UTC).format(Instant.ofEpochMilli(epochMillis))
}

/**
 * Pure-Kotlin HTML markup stripper & entity decoder matching upstream `AssetNewsHTMLDecoder`.
 */
object AssetNewsHtmlDecoder {
    private val tagRegex = Regex("<[^<>]+>")
    private val multiSpaceRegex = Regex(" {2,}")
    private val namedEntities: Map<String, Char> = mapOf(
        "amp" to '&',
        "lt" to '<',
        "gt" to '>',
        "quot" to '"',
        "apos" to '\'',
        "nbsp" to ' ',
        "ndash" to '–',
        "mdash" to '—',
        "hellip" to '…',
        "lsquo" to '‘',
        "rsquo" to '’',
        "ldquo" to '“',
        "rdquo" to '”',
    )

    fun cleanText(raw: String?): String? {
        val rawValue = raw ?: return null
        var normalized = rawValue.replace("\n", " ")
        if (normalized.contains('<')) {
            normalized = tagRegex.replace(normalized, " ")
            normalized = multiSpaceRegex.replace(normalized, " ")
        }
        normalized = normalized.trim()
        if (normalized.isEmpty()) return null
        return decode(normalized).ifEmpty { null }
    }

    fun decode(text: String): String {
        if (!text.contains('&')) return text

        val result = StringBuilder(text.length)
        var index = 0
        while (index < text.length) {
            if (text[index] == '&') {
                val semicolon = text.indexOf(';', startIndex = index + 1)
                if (semicolon != -1 && semicolon - index <= 12) {
                    val entity = text.substring(index + 1, semicolon)
                    val decoded = decodeEntity(entity)
                    if (decoded != null) {
                        result.append(decoded)
                        index = semicolon + 1
                        continue
                    }
                }
            }
            result.append(text[index])
            index++
        }
        return result.toString().trim()
    }

    private fun decodeEntity(entity: String): String? {
        if (entity.startsWith("#")) {
            val numeric = entity.substring(1)
            val codePoint = if (numeric.startsWith("x", ignoreCase = true)) {
                numeric.substring(1).toIntOrNull(16)
            } else {
                numeric.toIntOrNull(10)
            } ?: return null
            if (!Character.isValidCodePoint(codePoint) || codePoint <= 0) return null
            return String(Character.toChars(codePoint))
        }
        return namedEntities[entity]?.toString()
    }
}
