package com.zhmushan.vicu.core.model

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class AssetPositionShareScope(val rawValue: String) {
    INTRADAY("intraday"),
    POSITION("position"),
    ;

    fun performance(position: AlpacaPosition): AssetPositionSharePerformance = when (this) {
        INTRADAY -> AssetPositionSharePerformance.intraday(position)
        POSITION -> AssetPositionSharePerformance.unrealized(position)
    }

    companion object {
        private val AMOUNT_THRESHOLD = BigDecimal("0.0001")
        private val PERCENT_THRESHOLD = BigDecimal("0.000001")

        fun defaultScope(position: AlpacaPosition): AssetPositionShareScope {
            val intraday = AssetPositionSharePerformance.intraday(position)
            val hasIntradayMovement =
                (intraday.amount?.abs() ?: BigDecimal.ZERO) > AMOUNT_THRESHOLD ||
                    (intraday.percent?.abs() ?: BigDecimal.ZERO) > PERCENT_THRESHOLD
            if (hasIntradayMovement) return INTRADAY

            val posPerf = AssetPositionSharePerformance.unrealized(position)
            val hasPosValue = posPerf.amount != null || posPerf.percent != null
            return if (hasPosValue) POSITION else INTRADAY
        }
    }
}

data class AssetPositionSharePerformance(
    val amount: BigDecimal?,
    val percent: BigDecimal?,
) {
    val isPositive: Boolean
        get() = (amount ?: percent ?: BigDecimal.ZERO) >= BigDecimal.ZERO

    companion object {
        fun intraday(position: AlpacaPosition): AssetPositionSharePerformance {
            val amount = NumberParser.decimal(position.unrealizedIntradayPl)
                ?: calculatedIntradayAmount(position)
            val percent = NumberParser.decimal(position.unrealizedIntradayPlpc)
                ?: calculatedIntradayPercent(position)
            return AssetPositionSharePerformance(amount = amount, percent = percent)
        }

        fun unrealized(position: AlpacaPosition): AssetPositionSharePerformance {
            val amount = position.unrealizedPlDecimal ?: calculatedUnrealizedAmount(position)
            val percent = position.unrealizedPlpcDecimal ?: calculatedUnrealizedPercent(position)
            return AssetPositionSharePerformance(amount = amount, percent = percent)
        }

        private fun calculatedUnrealizedAmount(position: AlpacaPosition): BigDecimal? {
            val marketValue = position.marketValueDecimal ?: return null
            val costBasis = NumberParser.decimal(position.costBasis) ?: return null
            return marketValue.subtract(costBasis)
        }

        private fun calculatedUnrealizedPercent(position: AlpacaPosition): BigDecimal? {
            val costBasis = NumberParser.decimal(position.costBasis) ?: return null
            if (costBasis.compareTo(BigDecimal.ZERO) == 0) return null
            val amount = calculatedUnrealizedAmount(position) ?: return null
            return amount.divide(costBasis, MathContext.DECIMAL128)
        }

        private fun calculatedIntradayAmount(position: AlpacaPosition): BigDecimal? {
            if (position.assetCategory == PositionAssetCategory.OPTION) return null
            val currentPrice = position.currentPriceDecimal ?: return null
            val lastDayPrice = NumberParser.decimal(position.lastDayPrice) ?: return null
            val qty = position.quantityDecimal ?: return null
            val dir = positionDirection(position)
            return currentPrice.subtract(lastDayPrice).multiply(qty.abs()).multiply(dir)
        }

        private fun calculatedIntradayPercent(position: AlpacaPosition): BigDecimal? {
            val dir = positionDirection(position)
            NumberParser.decimal(position.changeToday)?.let { changeToday ->
                return changeToday.multiply(dir)
            }
            if (position.assetCategory == PositionAssetCategory.OPTION) return null
            val currentPrice = position.currentPriceDecimal ?: return null
            val lastDayPrice = NumberParser.decimal(position.lastDayPrice) ?: return null
            if (lastDayPrice.compareTo(BigDecimal.ZERO) == 0) return null
            return currentPrice.subtract(lastDayPrice)
                .divide(lastDayPrice, MathContext.DECIMAL128)
                .multiply(dir)
        }

        private fun positionDirection(position: AlpacaPosition): BigDecimal {
            if (position.side.equals("short", ignoreCase = true)) return BigDecimal("-1")
            val qty = position.quantityDecimal
            if (qty != null && qty < BigDecimal.ZERO) return BigDecimal("-1")
            return BigDecimal.ONE
        }
    }
}

enum class ThemeShareMoveDirection {
    POSITIVE,
    NEUTRAL,
    NEGATIVE,
}

enum class ThemeShareSession {
    PRE_MARKET,
    REGULAR,
    CLOSED,
    AFTER_HOURS,
    OVERNIGHT,
    ;

    companion object {
        private val nyZone: ZoneId = ZoneId.of("America/New_York")

        fun resolve(
            priceAsOfEpochMs: Long?,
            capturedAtEpochMs: Long,
            intervals: List<AssetSessionInterval> = emptyList(),
        ): ThemeShareSession? {
            if (priceAsOfEpochMs == null) return null

            val kind: MarketSessionKind
            var regularEndMs: Long? = null
            val active = AssetSessionScheduleBuilder.activeInterval(priceAsOfEpochMs, intervals)
            if (active != null) {
                kind = active.session
                regularEndMs = if (active.session == MarketSessionKind.REGULAR) active.endEpochMillis else null
            } else {
                val zdt = ZonedDateTime.ofInstant(Instant.ofEpochMilli(priceAsOfEpochMs), nyZone)
                val dow = zdt.dayOfWeek.value
                if (dow !in 1..5) return null
                val mins = zdt.hour * 60 + zdt.minute
                when {
                    mins in 240 until 570 -> kind = MarketSessionKind.PRE_MARKET
                    mins in 570 until 960 -> {
                        kind = MarketSessionKind.REGULAR
                        regularEndMs = zdt.withHour(16).withMinute(0).withSecond(0).withNano(0)
                            .toInstant().toEpochMilli()
                    }
                    mins in 960 until 1200 -> kind = MarketSessionKind.AFTER_HOURS
                    else -> kind = MarketSessionKind.OVERNIGHT
                }
            }

            return when (kind) {
                MarketSessionKind.PRE_MARKET -> PRE_MARKET
                MarketSessionKind.REGULAR -> {
                    if (regularEndMs != null && capturedAtEpochMs >= regularEndMs) CLOSED else REGULAR
                }
                MarketSessionKind.AFTER_HOURS -> AFTER_HOURS
                MarketSessionKind.OVERNIGHT -> OVERNIGHT
            }
        }
    }
}

data class ThemeShareTile(
    val label: String,
    /** Session change in percent points (e.g. `2.40` for +2.40%); `null` for overflow `+N` cell. */
    val changePercent: BigDecimal?,
) {
    val id: String get() = label
}

data class ThemeShareBrief(
    val headline: String,
    val analysis: String?,
    val slot: ThemeBriefSlot?,
)

data class ThemeSharePayloadModel(
    val theme: InvestmentTheme,
    val quote: ThemeQuoteSummary?,
    val heat: ThemeHeat?,
    val brief: ThemeShareBrief?,
    val tiles: List<ThemeShareTile>,
    val session: ThemeShareSession?,
    val sessionDateText: String,
    val capturedAtEpochMs: Long,
) {
    companion object {
        const val MAX_TILE_COUNT = 24
        const val COMPACT_MAX_TILE_COUNT = 18
        val MINIMUM_WEIGHT_SHARE: BigDecimal = BigDecimal("0.25")
        private val NY_ZONE: ZoneId = ZoneId.of("America/New_York")
        private val STRICT_ISO_DATE = Regex("""^\d{4}-\d{2}-\d{2}$""")
        private val ZH_DATE_FMT = DateTimeFormatter.ofPattern("yyyy年M月d日", Locale.SIMPLIFIED_CHINESE)
        private val EN_DATE_FMT = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)

        fun create(
            theme: InvestmentTheme,
            quote: ThemeQuoteSummary?,
            members: List<ThemeMember>,
            cloudBrief: CloudThemeBrief?,
            isChinese: Boolean,
            sessionIntervals: List<AssetSessionInterval> = emptyList(),
            capturedAtEpochMs: Long = System.currentTimeMillis(),
        ): ThemeSharePayloadModel {
            val priceAsOfMs = AlpacaDateParser.parseEpochMillis(quote?.asOfIso)
            val resolvedSession = ThemeShareSession.resolve(
                priceAsOfEpochMs = priceAsOfMs,
                capturedAtEpochMs = capturedAtEpochMs,
                intervals = sessionIntervals,
            )
            val resolvedBrief = brief(
                cloudBrief = cloudBrief,
                quoteSessionDateIso = quote?.sessionDateIso ?: theme.heat?.sessionDateIso,
                isChinese = isChinese,
            )
            val tileLimit = if (resolvedBrief == null) MAX_TILE_COUNT else COMPACT_MAX_TILE_COUNT
            return ThemeSharePayloadModel(
                theme = theme,
                quote = quote,
                heat = theme.heat,
                brief = resolvedBrief,
                tiles = tiles(members, limit = tileLimit),
                session = resolvedSession,
                sessionDateText = sessionDateText(
                    iso = quote?.sessionDateIso ?: theme.heat?.sessionDateIso,
                    isChinese = isChinese,
                    nowEpochMs = capturedAtEpochMs,
                ),
                capturedAtEpochMs = capturedAtEpochMs,
            )
        }

        fun normalizedPercent(changePercent: BigDecimal): BigDecimal {
            val rounded = changePercent.setScale(2, RoundingMode.HALF_UP)
            return if (rounded.compareTo(BigDecimal.ZERO) == 0) BigDecimal.ZERO else rounded
        }

        fun direction(changePercent: BigDecimal?): ThemeShareMoveDirection {
            changePercent ?: return ThemeShareMoveDirection.NEUTRAL
            val norm = normalizedPercent(changePercent)
            return when {
                norm > BigDecimal.ZERO -> ThemeShareMoveDirection.POSITIVE
                norm < BigDecimal.ZERO -> ThemeShareMoveDirection.NEGATIVE
                else -> ThemeShareMoveDirection.NEUTRAL
            }
        }

        fun formattedPercent(changePercent: BigDecimal?): String {
            changePercent ?: return AppFormatting.PLACEHOLDER
            val norm = normalizedPercent(changePercent)
            if (norm.compareTo(BigDecimal.ZERO) == 0) {
                return AppFormatting.percent(BigDecimal.ZERO)
            }
            val fraction = norm.divide(BigDecimalMath.ONE_HUNDRED, 8, RoundingMode.HALF_UP)
            return AppFormatting.signedPercent(fraction)
        }

        fun brief(
            cloudBrief: CloudThemeBrief?,
            quoteSessionDateIso: String?,
            isChinese: Boolean,
        ): ThemeShareBrief? {
            cloudBrief ?: return null
            val briefDate = cloudBrief.sessionDateIso?.trim().orEmpty()
            val quoteDate = quoteSessionDateIso?.trim().orEmpty()
            if (briefDate.isEmpty() || briefDate != quoteDate) return null

            val snap = cloudBrief.toBriefSnapshot(isChinese)
            if (snap.headline.isBlank()) return null
            return ThemeShareBrief(
                headline = snap.headline,
                analysis = snap.analysis,
                slot = snap.slot,
            )
        }

        fun tiles(members: List<ThemeMember>, limit: Int): List<ThemeShareTile> {
            val quoted = members
                .mapNotNull { member ->
                    val pct = member.quote?.changePercent ?: return@mapNotNull null
                    ThemeShareTile(label = member.symbol, changePercent = pct)
                }
                .sortedWith(
                    compareByDescending<ThemeShareTile> { it.changePercent!!.abs() }
                        .thenBy { it.label },
                )

            val cap = maxOf(limit, 2)
            if (quoted.size <= cap) return quoted
            val visible = quoted.take(cap - 1)
            val remaining = quoted.size - visible.size
            return visible + ThemeShareTile(label = "+$remaining", changePercent = null)
        }

        fun smallestMove(tiles: List<ThemeShareTile>): BigDecimal =
            tiles.mapNotNull { it.changePercent?.abs() }.minOrNull() ?: BigDecimal.ZERO

        fun largestMove(tiles: List<ThemeShareTile>): BigDecimal =
            tiles.mapNotNull { it.changePercent?.abs() }.maxOrNull() ?: BigDecimal.ZERO

        fun weights(tiles: List<ThemeShareTile>): List<Double> {
            val largest = largestMove(tiles)
            if (largest <= BigDecimal.ZERO) {
                return tiles.map { 1.0 }
            }
            val floor = largest.multiply(MINIMUM_WEIGHT_SHARE)
            return tiles.map { tile ->
                val move = tile.changePercent?.abs() ?: BigDecimal.ZERO
                move.max(floor).toDouble()
            }
        }

        fun sessionDateText(
            iso: String?,
            isChinese: Boolean,
            nowEpochMs: Long = System.currentTimeMillis(),
        ): String {
            val fmt = if (isChinese) ZH_DATE_FMT else EN_DATE_FMT
            val trimmed = iso?.trim().orEmpty()
            if (STRICT_ISO_DATE.matches(trimmed)) {
                val parsed = runCatching { LocalDate.parse(trimmed, DateTimeFormatter.ISO_LOCAL_DATE) }.getOrNull()
                if (parsed != null) {
                    return parsed.format(fmt)
                }
            }
            val nyDate = Instant.ofEpochMilli(nowEpochMs).atZone(NY_ZONE).toLocalDate()
            return nyDate.format(fmt)
        }
    }
}

data class PositionsShareAllocationSlice(
    val id: String,
    val title: String,
    val value: BigDecimal,
    val percentText: String,
    val colorIndex: Int,
)

object PositionsShareCalculator {
    fun totalUnrealizedPl(positions: List<AlpacaPosition>): BigDecimal? {
        val values = positions.mapNotNull { it.unrealizedPlDecimal }
        if (values.isEmpty()) return null
        return values.fold(BigDecimal.ZERO) { acc, v -> acc.add(v) }
    }

    fun totalUnrealizedPlPercent(positions: List<AlpacaPosition>): BigDecimal? {
        val totalPl = totalUnrealizedPl(positions) ?: return null
        val costValues = positions.mapNotNull { NumberParser.decimal(it.costBasis)?.abs() }
        if (costValues.isEmpty()) return null
        val totalCost = costValues.fold(BigDecimal.ZERO) { acc, v -> acc.add(v) }
        if (totalCost.compareTo(BigDecimal.ZERO) == 0) return null
        return totalPl.divide(totalCost, MathContext.DECIMAL128)
    }

    fun visibleRows(positions: List<AlpacaPosition>, limit: Int): List<AlpacaPosition> =
        positions.sortedWith(
            compareByDescending<AlpacaPosition> { (it.quantityDecimal ?: BigDecimal.ZERO).abs() }
                .thenBy { it.symbol.trim().uppercase() },
        ).take(limit)

    fun allocationSlices(
        positions: List<AlpacaPosition>,
        limit: Int = 6,
        otherLabel: String = "Others",
    ): List<PositionsShareAllocationSlice> {
        val valued = positions.mapNotNull { pos ->
            val absMv = pos.marketValueDecimal?.abs()?.takeIf { it > BigDecimal.ZERO } ?: return@mapNotNull null
            pos.symbol.trim().uppercase() to absMv
        }.sortedWith(
            compareByDescending<Pair<String, BigDecimal>> { it.second }
                .thenBy { it.first },
        )

        val entries = if (valued.isEmpty()) {
            visibleRows(positions, positions.size).map { pos ->
                pos.symbol.trim().uppercase() to BigDecimal.ONE
            }
        } else {
            valued
        }

        if (entries.isEmpty()) return emptyList()
        val total = entries.fold(BigDecimal.ZERO) { acc, e -> acc.add(e.second) }
        val maxSlices = maxOf(limit, 1)
        val visibleCount = if (entries.size > maxSlices) maxSlices - 1 else entries.size
        val visible = entries.take(visibleCount)
        val hiddenValue = entries.drop(visibleCount).fold(BigDecimal.ZERO) { acc, e -> acc.add(e.second) }

        val slices = visible.mapIndexed { idx, (sym, value) ->
            val pct = if (total > BigDecimal.ZERO) {
                AppFormatting.percent(value.divide(total, 6, RoundingMode.HALF_UP), fractionLength = 0)
            } else {
                AppFormatting.PLACEHOLDER
            }
            PositionsShareAllocationSlice(
                id = sym,
                title = sym,
                value = value,
                percentText = pct,
                colorIndex = idx,
            )
        }

        if (hiddenValue <= BigDecimal.ZERO) return slices
        val otherPct = if (total > BigDecimal.ZERO) {
            AppFormatting.percent(hiddenValue.divide(total, 6, RoundingMode.HALF_UP), fractionLength = 0)
        } else {
            AppFormatting.PLACEHOLDER
        }
        return slices + PositionsShareAllocationSlice(
            id = "others",
            title = otherLabel,
            value = hiddenValue,
            percentText = otherPct,
            colorIndex = slices.size,
        )
    }
}

/**
 * Paired session slot and generation timestamp resolved from a single source
 * matching upstream `Features/Markets/Components/MarketDynamicsCard.swift`.
 */
data class MarketDynamicsMeta(
    val slot: ThemeBriefSlot?,
    val generatedAtIso: String?,
) {
    companion object {
        fun resolve(
            pulse: CloudMarketPulse?,
            temperature: CloudMarketTemperature?,
        ): MarketDynamicsMeta {
            val pulseTs = pulse?.effectiveGeneratedAtIso
            if (pulse != null && !pulseTs.isNullOrBlank()) {
                return MarketDynamicsMeta(slot = pulse.slot, generatedAtIso = pulseTs)
            }
            val tempTs = temperature?.generatedAtIso?.takeIf { it.isNotBlank() }
                ?: temperature?.asOfIso?.takeIf { it.isNotBlank() }
            if (temperature != null && !tempTs.isNullOrBlank()) {
                return MarketDynamicsMeta(slot = temperature.slot, generatedAtIso = tempTs)
            }
            return MarketDynamicsMeta(
                slot = pulse?.slot ?: temperature?.slot,
                generatedAtIso = null,
            )
        }
    }
}
