package com.zhmushan.vicu.core.model

import kotlinx.serialization.Serializable
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.format.DateTimeParseException

@Serializable
data class ThemeHeat(
    val rank: Int,
    @Serializable(with = BigDecimalSerializer::class)
    val score: BigDecimal,
    val sessionDateIso: String? = null,
    @Serializable(with = BigDecimalSerializer::class)
    val change5dPercent: BigDecimal = BigDecimal.ZERO,
    @Serializable(with = BigDecimalSerializer::class)
    val change20dPercent: BigDecimal = BigDecimal.ZERO,
)

@Serializable
data class ThemeQuoteSummary(
    @Serializable(with = BigDecimalSerializer::class)
    val changePercent: BigDecimal,
    val advancers: Int,
    val decliners: Int,
    val flat: Int = 0,
    val total: Int,
    val quotedCount: Int = 0,
    val session: MarketSessionKind? = null,
    val asOfIso: String? = null,
    val sessionDateIso: String? = null,
) {
    val breadthRatio: BigDecimal?
        get() = if (total > 0) {
            BigDecimalMath.safeDivide(
                BigDecimal.valueOf(advancers.toLong()),
                BigDecimal.valueOf(total.toLong()),
                scale = 4,
            )
        } else {
            null
        }
}

@Serializable
data class InvestmentTheme(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val icon: String = "",
    val memberCount: Int = 0,
    val sampleTickers: List<String> = emptyList(),
    val quote: ThemeQuoteSummary? = null,
    val heat: ThemeHeat? = null,
) {
    fun heldMembers(heldSymbols: Set<String>): List<String> {
        if (heldSymbols.isEmpty() || sampleTickers.isEmpty()) return emptyList()
        return sampleTickers.filter { it.uppercase() in heldSymbols }
    }
}

@Serializable
data class ThemeMemberQuote(
    val symbol: String,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val lastPrice: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val prevClose: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val change: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val changePercent: BigDecimal? = null,
    val session: MarketSessionKind? = null,
    val asOfIso: String? = null,
    val isFallbackSession: Boolean = false,
)

@Serializable
data class ThemeMember(
    val symbol: String,
    val name: String = "",
    val sector: String = "",
    val exchange: String = "",
    val role: String = "",
    val quote: ThemeMemberQuote? = null,
)

@Serializable
data class InvestmentThemeDetail(
    val theme: InvestmentTheme,
    val thesis: String = "",
    val catalysts: List<String> = emptyList(),
    val methodology: String = "",
    val members: List<ThemeMember> = emptyList(),
)

/**
 * Versioned container preventing stale cache or delayed REST snapshots from overwriting newer
 * WebSocket updates (`quotesVersion` monotonicity).
 */
@Serializable
data class VersionedThemeQuote(
    val version: Long,
    val quote: ThemeQuoteSummary? = null,
)

@Serializable
data class ThemeDetailRecord(
    val version: Long,
    val detail: InvestmentThemeDetail,
)

@Serializable
data class ThemeQuotesFrame(
    val version: Long,
    val session: MarketSessionKind? = null,
    val quotesBySlug: Map<String, ThemeQuoteSummary?>,
)

@Serializable
data class ThemeDetailFrame(
    val slug: String,
    val version: Long,
    val summary: ThemeQuoteSummary? = null,
    val membersBySymbol: Map<String, ThemeMemberQuote>,
)

enum class InvestmentThemeSort {
    HOT,
    GAINERS,
    LOSERS,
    BREADTH,
    FEATURED,
    ;

    val available: Boolean get() = true
}

enum class ThemeMemberSort {
    CHANGE_DESC,
    CHANGE_ASC,
    SYMBOL_ASC,
}

object InvestmentThemeList {
    fun sort(
        themes: List<InvestmentTheme>,
        sortOrder: InvestmentThemeSort,
        quotesBySlug: Map<String, VersionedThemeQuote> = emptyMap(),
    ): List<InvestmentTheme> {
        fun effectiveQuote(theme: InvestmentTheme): ThemeQuoteSummary? =
            if (quotesBySlug.containsKey(theme.id)) {
                quotesBySlug[theme.id]?.quote
            } else {
                theme.quote
            }

        return when (sortOrder) {
            InvestmentThemeSort.FEATURED -> themes
            InvestmentThemeSort.HOT -> themes.sortedWith(
                Comparator { a, b ->
                    val ha = a.heat
                    val hb = b.heat
                    when {
                        ha != null && hb != null -> {
                            val rankCmp = ha.rank.compareTo(hb.rank)
                            if (rankCmp != 0) return@Comparator rankCmp
                            val scoreCmp = hb.score.compareTo(ha.score)
                            if (scoreCmp != 0) return@Comparator scoreCmp
                        }
                        ha != null && hb == null -> return@Comparator -1
                        ha == null && hb != null -> return@Comparator 1
                    }
                    val qa = effectiveQuote(a)
                    val qb = effectiveQuote(b)
                    val chA = qa?.changePercent
                    val chB = qb?.changePercent
                    when {
                        chA != null && chB != null -> {
                            val cmp = chB.compareTo(chA)
                            if (cmp != 0) return@Comparator cmp
                        }
                        chA != null && chB == null -> return@Comparator -1
                        chA == null && chB != null -> return@Comparator 1
                    }
                    a.title.compareTo(b.title, ignoreCase = true)
                },
            )
            InvestmentThemeSort.GAINERS -> themes.sortedWith(
                Comparator { a, b ->
                    val ca = effectiveQuote(a)?.changePercent
                    val cb = effectiveQuote(b)?.changePercent
                    when {
                        ca != null && cb != null -> {
                            val cmp = cb.compareTo(ca)
                            if (cmp != 0) return@Comparator cmp
                        }
                        ca != null && cb == null -> return@Comparator -1
                        ca == null && cb != null -> return@Comparator 1
                    }
                    val ra = a.heat?.rank ?: Int.MAX_VALUE
                    val rb = b.heat?.rank ?: Int.MAX_VALUE
                    val rankCmp = ra.compareTo(rb)
                    if (rankCmp != 0) rankCmp else a.title.compareTo(b.title, ignoreCase = true)
                },
            )
            InvestmentThemeSort.LOSERS -> themes.sortedWith(
                Comparator { a, b ->
                    val ca = effectiveQuote(a)?.changePercent
                    val cb = effectiveQuote(b)?.changePercent
                    when {
                        ca != null && cb != null -> {
                            val cmp = ca.compareTo(cb)
                            if (cmp != 0) return@Comparator cmp
                        }
                        ca != null && cb == null -> return@Comparator -1
                        ca == null && cb != null -> return@Comparator 1
                    }
                    val ra = a.heat?.rank ?: Int.MAX_VALUE
                    val rb = b.heat?.rank ?: Int.MAX_VALUE
                    val rankCmp = ra.compareTo(rb)
                    if (rankCmp != 0) rankCmp else a.title.compareTo(b.title, ignoreCase = true)
                },
            )
            InvestmentThemeSort.BREADTH -> themes.sortedWith(
                Comparator { a, b ->
                    val ba = effectiveQuote(a)?.breadthRatio
                    val bb = effectiveQuote(b)?.breadthRatio
                    when {
                        ba != null && bb != null -> {
                            val cmp = bb.compareTo(ba)
                            if (cmp != 0) return@Comparator cmp
                        }
                        ba != null && bb == null -> return@Comparator -1
                        ba == null && bb != null -> return@Comparator 1
                    }
                    a.title.compareTo(b.title, ignoreCase = true)
                },
            )
        }
    }

    /**
     * Merges a disk-cached theme catalog (`version = 0L`) without ever overwriting in-memory entries
     * that already hold a quote (or an explicit WS clear at `version > 0L`).
     */
    fun applyCachedQuotesIfAbsent(
        themes: List<InvestmentTheme>,
        existing: Map<String, VersionedThemeQuote>,
    ): Map<String, VersionedThemeQuote> {
        if (themes.isEmpty()) return existing
        val mutable = existing.toMutableMap()
        for (theme in themes) {
            if (!mutable.containsKey(theme.id)) {
                mutable[theme.id] = VersionedThemeQuote(version = 0L, quote = theme.quote)
            }
        }
        return mutable
    }

    fun applyQuotesFrame(
        frame: ThemeQuotesFrame,
        existing: Map<String, VersionedThemeQuote>,
    ): Map<String, VersionedThemeQuote> {
        if (frame.quotesBySlug.isEmpty()) return existing
        val mutable = existing.toMutableMap()
        for ((slug, incomingQuote) in frame.quotesBySlug) {
            val held = mutable[slug]
            if (held == null || frame.version >= held.version) {
                // Keep explicit nulls on newer frames to honor cleared quotes and never resurrect old quotes.
                mutable[slug] = VersionedThemeQuote(version = frame.version, quote = incomingQuote)
            }
        }
        return mutable
    }

    fun mergeDetailFromRest(
        slug: String,
        incoming: InvestmentThemeDetail,
        restQuotesVersion: Long,
        existingDetails: Map<String, ThemeDetailRecord>,
        existingQuotes: Map<String, VersionedThemeQuote>,
    ): Pair<Map<String, ThemeDetailRecord>, Map<String, VersionedThemeQuote>> {
        val currentRecord = existingDetails[slug]
        val heldSummary = existingQuotes[slug]
        val preserveNewerSummary = heldSummary != null && heldSummary.version > restQuotesVersion
        val mergedSummary = if (preserveNewerSummary) heldSummary.quote else incoming.theme.quote

        val mergedDetail = if (currentRecord == null || restQuotesVersion >= currentRecord.version) {
            if (preserveNewerSummary) {
                incoming.copy(theme = incoming.theme.copy(quote = mergedSummary))
            } else {
                incoming
            }
        } else {
            // Preserve newer WebSocket member quotes (including explicit nulls) while refreshing static metadata and heat.
            val newerMembersBySymbol = currentRecord.detail.members.associateBy { it.symbol.uppercase() }
            val mergedMembers = incoming.members.map { member ->
                val newer = newerMembersBySymbol[member.symbol.uppercase()]
                if (newer != null) member.copy(quote = newer.quote) else member
            }
            incoming.copy(
                theme = incoming.theme.copy(quote = mergedSummary),
                members = mergedMembers,
            )
        }

        val effectiveVersion = maxOf(restQuotesVersion, currentRecord?.version ?: 0L)
        val updatedDetails = existingDetails.toMutableMap().apply {
            put(slug, ThemeDetailRecord(version = effectiveVersion, detail = mergedDetail))
        }

        val updatedQuotes = if (heldSummary == null || restQuotesVersion >= heldSummary.version) {
            existingQuotes.toMutableMap().apply {
                put(slug, VersionedThemeQuote(version = restQuotesVersion, quote = incoming.theme.quote))
            }
        } else {
            existingQuotes
        }

        return updatedDetails to updatedQuotes
    }

    fun applyDetailFrame(
        frame: ThemeDetailFrame,
        existingDetails: Map<String, ThemeDetailRecord>,
        existingQuotes: Map<String, VersionedThemeQuote>,
    ): Pair<Map<String, ThemeDetailRecord>, Map<String, VersionedThemeQuote>> {
        val heldQuote = existingQuotes[frame.slug]
        val updatedQuotes = if (heldQuote == null || frame.version >= heldQuote.version) {
            existingQuotes.toMutableMap().apply {
                put(frame.slug, VersionedThemeQuote(version = frame.version, quote = frame.summary))
            }
        } else {
            existingQuotes
        }

        val currentRecord = existingDetails[frame.slug] ?: return existingDetails to updatedQuotes
        if (frame.version < currentRecord.version) {
            return existingDetails to updatedQuotes
        }

        val updatedMembers = currentRecord.detail.members.map { member ->
            val liveQuote = frame.membersBySymbol[member.symbol.uppercase()]
            if (liveQuote != null) member.copy(quote = liveQuote) else member
        }
        val updatedDetail = currentRecord.detail.copy(
            theme = currentRecord.detail.theme.copy(quote = frame.summary),
            members = updatedMembers,
        )
        val updatedDetails = existingDetails.toMutableMap().apply {
            put(frame.slug, ThemeDetailRecord(version = frame.version, detail = updatedDetail))
        }
        return updatedDetails to updatedQuotes
    }
}

enum class MarketTemperatureLevel(val rawValue: String) {
    FREEZING("freezing"),
    COLD("cold"),
    MILD("mild"),
    WARM("warm"),
    HOT("hot"),
    ;

    companion object {
        fun fromScore(score: BigDecimal): MarketTemperatureLevel {
            val s = score.setScale(0, RoundingMode.HALF_UP).toInt().coerceIn(0, 100)
            return when {
                s < 20 -> FREEZING
                s < 40 -> COLD
                s < 60 -> MILD
                s < 80 -> WARM
                else -> HOT
            }
        }
    }
}

enum class MarketTemperatureKind(val rawValue: String) {
    FEAR("fear"),
    TREND("trend"),
    BREADTH("breadth"),
    FLOW("flow"),
    OPTIONS("options"),
    HAVEN("haven"),
    ;

    companion object {
        fun parse(raw: String): MarketTemperatureKind = when (raw.trim().lowercase()) {
            "fear", "volatility", "vix" -> FEAR
            "trend", "momentum" -> TREND
            "breadth", "advancers" -> BREADTH
            "flow", "flows", "volume" -> FLOW
            "options", "put_call", "skew" -> OPTIONS
            "haven", "safe_haven", "gold" -> HAVEN
            else -> TREND
        }
    }
}

@Serializable
data class MarketTemperatureComponent(
    val kind: MarketTemperatureKind,
    val label: String,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val rawValue: BigDecimal? = null,
    @Serializable(with = BigDecimalSerializer::class)
    val score: BigDecimal,
    val isRealizedVolatilityFallback: Boolean = false,
    val detail: String? = null,
)

@Serializable
data class MarketTemperaturePoint(
    val dateIso: String,
    @Serializable(with = BigDecimalSerializer::class)
    val score: BigDecimal,
) {
    val parsedDate: LocalDate?
        get() = try {
            LocalDate.parse(dateIso.trim())
        } catch (_: DateTimeParseException) {
            null
        }
}

@Serializable
data class CloudMarketTemperature(
    @Serializable(with = BigDecimalSerializer::class)
    val score: BigDecimal,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val previousScore: BigDecimal? = null,
    val level: MarketTemperatureLevel = MarketTemperatureLevel.fromScore(score),
    val asOfIso: String = "",
    val stale: Boolean = false,
    val components: List<MarketTemperatureComponent> = emptyList(),
    val history: List<MarketTemperaturePoint> = emptyList(),
    val summary: String = "",
    val generatedAtIso: String? = null,
    val slot: ThemeBriefSlot? = null,
) {
    val validHistory: List<MarketTemperaturePoint>
        get() = history.mapNotNull { pt ->
            if (pt.parsedDate != null) pt else null
        }.sortedBy { it.dateIso }

    val deltaScore: BigDecimal?
        get() = previousScore?.let { BigDecimalMath.normalizeSignedZero(score.subtract(it)) }
}

@Serializable
enum class ThemeBriefMode(val rawValue: String) {
    MOVE("move"),
    SUMMARY("summary"),
    ;

    companion object {
        private val MOVE_THEME_THRESHOLD = BigDecimal("1.5")
        private val MOVE_MEMBER_THRESHOLD = BigDecimal("4.0")

        fun resolve(
            themeChangePercent: BigDecimal?,
            memberChangePercents: List<BigDecimal>,
        ): ThemeBriefMode {
            if (themeChangePercent != null && themeChangePercent.abs() >= MOVE_THEME_THRESHOLD) {
                return MOVE
            }
            if (memberChangePercents.any { it.abs() >= MOVE_MEMBER_THRESHOLD }) {
                return MOVE
            }
            return SUMMARY
        }
    }
}

@Serializable
enum class ThemeBriefSlot(val rawValue: String) {
    PRE_MARKET("preMarket"),
    INTRADAY("intraday"),
    POST_MARKET("postMarket"),
    ;

    companion object {
        fun parse(raw: String?): ThemeBriefSlot? = when (raw?.trim()) {
            "THEME_BRIEF_SLOT_PRE_MARKET", "preMarket", "pre_market" -> PRE_MARKET
            "THEME_BRIEF_SLOT_INTRADAY", "intraday" -> INTRADAY
            "THEME_BRIEF_SLOT_POST_MARKET", "postMarket", "post_market" -> POST_MARKET
            else -> null
        }
    }
}

@Serializable
data class ThemeBriefSource(
    val headline: String,
    val source: String = "",
    val url: String? = null,
    val symbols: List<String> = emptyList(),
    val publishedAtIso: String? = null,
)

@Serializable
data class ThemeBriefSnapshot(
    val mode: ThemeBriefMode = ThemeBriefMode.SUMMARY,
    val headline: String = "",
    val analysis: String? = null,
    val watch: String? = null,
    val sources: List<ThemeBriefSource> = emptyList(),
    @Serializable(with = NullableBigDecimalSerializer::class)
    val changePercent: BigDecimal? = null,
    val generatedAtIso: String? = null,
    val slot: ThemeBriefSlot? = null,
    val points: List<String> = emptyList(),
    val nextUpdateAtIso: String? = null,
)

@Serializable
enum class MarketPulsePointTag(val rawValue: String) {
    INDEX("index"),
    FLOW("flow"),
    THEMES("themes"),
    NEWS("news"),
    EVENT("event"),
    ;

    companion object {
        fun parse(raw: String?): MarketPulsePointTag? = when (raw?.trim()) {
            "MARKET_PULSE_POINT_TAG_INDEX", "index" -> INDEX
            "MARKET_PULSE_POINT_TAG_FLOW", "flow" -> FLOW
            "MARKET_PULSE_POINT_TAG_THEMES", "themes" -> THEMES
            "MARKET_PULSE_POINT_TAG_NEWS", "news" -> NEWS
            "MARKET_PULSE_POINT_TAG_EVENT", "event" -> EVENT
            else -> null
        }
    }
}

@Serializable
data class MarketPulsePoint(
    val tag: MarketPulsePointTag,
    val textEn: String = "",
    val textZh: String = "",
) {
    fun localizedText(isZh: Boolean): String? = MarketPulseText.pick(zh = textZh, en = textEn, isZh = isZh)
}

@Serializable
data class MarketPulseIndex(
    val symbol: String,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val changePercent: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val vsMa20Percent: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val netInflow: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val largeNetInflow: BigDecimal? = null,
)

@Serializable
data class MarketPulseThemeFlow(
    val slug: String,
    @Serializable(with = BigDecimalSerializer::class)
    val netInflow: BigDecimal,
)

@Serializable
data class MarketPulseThemeNote(
    val slug: String,
    @Serializable(with = BigDecimalSerializer::class)
    val changePercent: BigDecimal,
    val reasonEn: String = "",
    val reasonZh: String = "",
) {
    fun localizedReason(isZh: Boolean): String? = MarketPulseText.pick(zh = reasonZh, en = reasonEn, isZh = isZh)
}

@Serializable
data class MarketPulseNews(
    val source: ThemeBriefSource,
    val whyEn: String = "",
    val whyZh: String = "",
) {
    fun localizedWhy(isZh: Boolean): String? = MarketPulseText.pick(zh = whyZh, en = whyEn, isZh = isZh)
}

object MarketPulseText {
    fun pick(zh: String?, en: String?, isZh: Boolean): String? {
        val cleanZh = zh?.trim()?.takeIf { it.isNotEmpty() }
        val cleanEn = en?.trim()?.takeIf { it.isNotEmpty() }
        return if (isZh) {
            cleanZh ?: cleanEn
        } else {
            cleanEn
        }
    }
}

@Serializable
data class CloudMarketPulse(
    val headline: String = "",
    val summary: String = "",
    val sessionLabel: String = "",
    val asOfIso: String = "",
    val keyTakeaways: List<String> = emptyList(),
    val providerName: String? = null,
    val stale: Boolean = false,
    // Upstream Phase 3A detailed Market Pulse wire fields
    val sessionDateIso: String? = null,
    val risingThemes: Int = 0,
    val totalThemes: Int = 0,
    val summaryEn: String = "",
    val summaryZh: String = "",
    val leadingSlug: String? = null,
    val laggingSlug: String? = null,
    val suggestedPromptsEn: List<String> = emptyList(),
    val suggestedPromptsZh: List<String> = emptyList(),
    val generatedAtIso: String? = null,
    val slot: ThemeBriefSlot? = null,
    val points: List<MarketPulsePoint> = emptyList(),
    val indices: List<MarketPulseIndex> = emptyList(),
    val inflows: List<MarketPulseThemeFlow> = emptyList(),
    val outflows: List<MarketPulseThemeFlow> = emptyList(),
    val leaders: List<MarketPulseThemeNote> = emptyList(),
    val laggards: List<MarketPulseThemeNote> = emptyList(),
    val news: List<MarketPulseNews> = emptyList(),
    val watchEn: List<String> = emptyList(),
    val watchZh: List<String> = emptyList(),
) {
    val hasDetail: Boolean
        get() = points.isNotEmpty() || indices.isNotEmpty() || news.isNotEmpty()

    val effectiveGeneratedAtIso: String?
        get() = generatedAtIso?.takeIf { it.isNotBlank() } ?: asOfIso.takeIf { it.isNotBlank() }

    fun localizedSummary(isZh: Boolean): String {
        val picked = if (isZh && summaryZh.isNotBlank()) {
            summaryZh.trim()
        } else {
            summaryEn.trim()
        }
        return picked.ifBlank { summary.ifBlank { headline } }
    }

    fun localizedSuggestedPrompts(isZh: Boolean): List<String> {
        val zh = suggestedPromptsZh.filter { it.isNotBlank() }
        val en = suggestedPromptsEn.filter { it.isNotBlank() }
        return if (isZh && zh.isNotEmpty()) zh else en
    }

    fun localizedWatch(isZh: Boolean): List<String> {
        val zh = watchZh.filter { it.isNotBlank() }
        val en = watchEn.filter { it.isNotBlank() }
        return if (isZh) zh.ifEmpty { en } else en
    }
}

@Serializable
data class CloudThemeBrief(
    val slug: String,
    val headline: String = "",
    val summary: String = "",
    val catalysts: List<String> = emptyList(),
    val risks: List<String> = emptyList(),
    val asOfIso: String = "",
    val stale: Boolean = false,
    // Upstream Phase 3A detailed Theme Brief fields
    val sessionDateIso: String? = null,
    val driverEn: String = "",
    val driverZh: String = "",
    val breadthEn: String = "",
    val breadthZh: String = "",
    val riskEn: String = "",
    val riskZh: String = "",
    val generatedAtIso: String? = null,
    val mode: ThemeBriefMode = ThemeBriefMode.SUMMARY,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val changePercent: BigDecimal? = null,
    val sources: List<ThemeBriefSource> = emptyList(),
    val slot: ThemeBriefSlot? = null,
    val nextUpdateAtIso: String? = null,
    val pointsEn: List<String> = emptyList(),
    val pointsZh: List<String> = emptyList(),
) {
    fun isFromOtherSession(quoteSessionDateIso: String?): Boolean {
        val briefDate = sessionDateIso?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        val quoteDate = quoteSessionDateIso?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        return briefDate != quoteDate
    }

    fun toBriefSnapshot(isZh: Boolean): ThemeBriefSnapshot {
        fun pick(zh: String, en: String): String =
            if (isZh && zh.isNotBlank()) zh.trim() else en.trim()

        val resolvedHeadline = pick(driverZh, driverEn).ifBlank { headline }
        val resolvedAnalysis = pick(breadthZh, breadthEn).ifBlank { summary }.takeIf { it.isNotBlank() }
        val resolvedWatch = pick(riskZh, riskEn).ifBlank { risks.joinToString("\n") }.takeIf { it.isNotBlank() }
        val zhPts = pointsZh.filter { it.isNotBlank() }
        val enPts = pointsEn.filter { it.isNotBlank() }
        val resolvedPoints = if (isZh && zhPts.isNotEmpty()) zhPts else enPts.ifEmpty { catalysts }

        return ThemeBriefSnapshot(
            mode = mode,
            headline = resolvedHeadline,
            analysis = resolvedAnalysis,
            watch = resolvedWatch,
            sources = sources,
            changePercent = changePercent,
            generatedAtIso = generatedAtIso ?: asOfIso.takeIf { it.isNotBlank() },
            slot = slot,
            points = resolvedPoints,
            nextUpdateAtIso = nextUpdateAtIso,
        )
    }
}

object ThemeBriefRefreshPolicy {
    const val PENDING_INTERVAL_MS: Long = 8_000L
    const val SCHEDULE_SLACK_SECONDS: Long = 45L
    const val MAX_IDLE_SECONDS: Long = 900L
    const val UNSCHEDULED_IDLE_SECONDS: Long = 300L

    fun pendingAttemptLimit(hasBrief: Boolean): Int = if (hasBrief) 6 else 8
}

data class PortfolioThemeExposure(
    val theme: InvestmentTheme,
    val matchedPositions: List<AlpacaPosition>,
    val totalMarketValue: BigDecimal,
    val weightedPl: BigDecimal,
)

object PortfolioThemeExposureCalculator {
    fun calculate(
        themes: List<InvestmentTheme>,
        positions: List<AlpacaPosition>,
    ): List<PortfolioThemeExposure> {
        if (themes.isEmpty() || positions.isEmpty()) return emptyList()
        val posBySymbol = positions.associateBy { it.symbol.uppercase() }
        return themes.mapNotNull { theme ->
            val matched = theme.sampleTickers.mapNotNull { posBySymbol[it.uppercase()] }
            if (matched.isEmpty()) return@mapNotNull null
            val totalMv = matched.fold(BigDecimal.ZERO) { acc, pos ->
                acc.add(pos.marketValueDecimal ?: BigDecimal.ZERO)
            }
            val totalPl = matched.fold(BigDecimal.ZERO) { acc, pos ->
                acc.add(pos.unrealizedPlDecimal ?: BigDecimal.ZERO)
            }
            PortfolioThemeExposure(
                theme = theme,
                matchedPositions = matched,
                totalMarketValue = totalMv,
                weightedPl = totalPl,
            )
        }.sortedByDescending { it.totalMarketValue.abs() }
    }
}
