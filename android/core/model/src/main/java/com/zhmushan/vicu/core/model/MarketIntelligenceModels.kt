package com.zhmushan.vicu.core.model

import kotlinx.serialization.Serializable
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.util.UUID

enum class StockInsightLevelKind {
    HIGH_60D,
    HIGH_20D,
    MA50,
    MA20,
    PRICE,
    LOW_20D,
    LOW_60D,
}

data class StockInsightLevel(
    val kind: StockInsightLevelKind,
    val value: BigDecimal,
    /** Signed fractional ratio relative to current price (e.g. `0.05` for `+5%`), or `null` for [StockInsightLevelKind.PRICE]. */
    val distanceFraction: BigDecimal?,
)

@Serializable
data class StockInsightMetrics(
    @Serializable(with = NullableBigDecimalSerializer::class)
    val price: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val changePercent: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val ma20: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val ma50: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val high20d: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val low20d: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val high60d: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val low60d: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val change5dPercent: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val change10dPercent: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val change30dPercent: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val changeHalfYearPercent: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val changeYtdPercent: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val upDownVolumeRatio: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val marketCap: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val peTtm: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val pb: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val dividendYieldPercent: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val turnoverRatePercent: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val volumeRatio: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val netInflow: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val largeNetInflow: BigDecimal? = null,
) {
    /**
     * Exact upstream key-level ladder around [price] (`Models/Markets/StockInsight.swift`):
     * up to [perSide] nearest levels strictly above [price] (highest first), followed by `.PRICE`,
     * followed by up to [perSide] nearest levels `<= price` (descending).
     */
    fun keyLevels(perSide: Int = 2): List<StockInsightLevel> {
        val currentPrice = price?.takeIf { it > BigDecimal.ZERO } ?: return emptyList()

        val candidates = mutableListOf<Pair<StockInsightLevelKind, BigDecimal>>()
        high60d?.takeIf { it > BigDecimal.ZERO }?.let { candidates += StockInsightLevelKind.HIGH_60D to it }
        high20d?.takeIf { it > BigDecimal.ZERO }?.let { h20 ->
            if (high60d == null || h20.compareTo(high60d) != 0) {
                candidates += StockInsightLevelKind.HIGH_20D to h20
            }
        }
        ma50?.takeIf { it > BigDecimal.ZERO }?.let { candidates += StockInsightLevelKind.MA50 to it }
        ma20?.takeIf { it > BigDecimal.ZERO }?.let { candidates += StockInsightLevelKind.MA20 to it }
        low20d?.takeIf { it > BigDecimal.ZERO }?.let { l20 ->
            if (low60d == null || l20.compareTo(low60d) != 0) {
                candidates += StockInsightLevelKind.LOW_20D to l20
            }
        }
        low60d?.takeIf { it > BigDecimal.ZERO }?.let { candidates += StockInsightLevelKind.LOW_60D to it }

        val above = candidates
            .filter { it.second > currentPrice }
            .sortedBy { it.second }
            .take(perSide)
            .reversed()

        val below = candidates
            .filter { it.second <= currentPrice }
            .sortedByDescending { it.second }
            .take(perSide)

        val result = ArrayList<StockInsightLevel>(above.size + 1 + below.size)
        for ((kind, value) in above) {
            result += StockInsightLevel(
                kind = kind,
                value = value,
                distanceFraction = BigDecimalMath.fractionalChange(value, currentPrice),
            )
        }
        result += StockInsightLevel(
            kind = StockInsightLevelKind.PRICE,
            value = currentPrice,
            distanceFraction = null,
        )
        for ((kind, value) in below) {
            result += StockInsightLevel(
                kind = kind,
                value = value,
                distanceFraction = BigDecimalMath.fractionalChange(value, currentPrice),
            )
        }
        return result
    }
}

@Serializable
data class CloudStockInsight(
    val symbol: String,
    val sessionDateIso: String? = null,
    val slot: ThemeBriefSlot? = null,
    val headlineEn: String = "",
    val headlineZh: String = "",
    val driversEn: String = "",
    val driversZh: String = "",
    val valuationEn: String = "",
    val valuationZh: String = "",
    val levelsEn: String = "",
    val levelsZh: String = "",
    val metrics: StockInsightMetrics = StockInsightMetrics(),
    val sources: List<ThemeBriefSource> = emptyList(),
    val generatedAtIso: String? = null,
) {
    fun snapshot(isZh: Boolean): StockInsightSnapshot {
        val headline = MarketPulseText.pick(headlineZh, headlineEn, isZh)
            ?: headlineZh.trim().ifEmpty { headlineEn.trim() }
        return StockInsightSnapshot(
            symbol = symbol,
            headline = headline,
            drivers = MarketPulseText.pick(driversZh, driversEn, isZh),
            valuation = MarketPulseText.pick(valuationZh, valuationEn, isZh),
            levels = MarketPulseText.pick(levelsZh, levelsEn, isZh),
            metrics = metrics,
            sources = sources,
            slot = slot,
            generatedAtIso = generatedAtIso,
        )
    }
}

data class StockInsightSnapshot(
    val symbol: String,
    val headline: String,
    val drivers: String? = null,
    val valuation: String? = null,
    val levels: String? = null,
    val metrics: StockInsightMetrics = StockInsightMetrics(),
    val sources: List<ThemeBriefSource> = emptyList(),
    val slot: ThemeBriefSlot? = null,
    val generatedAtIso: String? = null,
)

sealed interface StockInsightFetch {
    data class Ready(
        val insight: CloudStockInsight,
        val refreshing: Boolean = false,
    ) : StockInsightFetch

    data object Pending : StockInsightFetch
    data object Unavailable : StockInsightFetch

    val insightOrNull: CloudStockInsight?
        get() = (this as? Ready)?.insight
}

object StockInsightRefreshPolicy {
    const val POLL_INTERVAL_MS: Long = 4_000L
    const val POLL_LIMIT: Int = 12
    const val FRESH_TTL_MS: Long = 30_000L
    const val CACHE_LIMIT: Int = 50

    fun shouldPoll(fetch: StockInsightFetch, attempts: Int): Boolean {
        if (attempts >= POLL_LIMIT) return false
        return when (fetch) {
            StockInsightFetch.Pending -> true
            is StockInsightFetch.Ready -> fetch.refreshing
            StockInsightFetch.Unavailable -> false
        }
    }
}

data class MarketPulseMover(
    val slug: String,
    val title: String,
    val changeFraction: BigDecimal,
    val isPositive: Boolean,
)

data class MarketPulseSnapshot(
    val generatedAtEpochMs: Long,
    val engineMode: MarketIntelligenceEngineMode,
    val breadthSummary: String,
    val summaryText: String,
    val leadingTheme: MarketPulseMover?,
    val laggingTheme: MarketPulseMover?,
    val suggestedPrompts: List<String>,
)

enum class MarketIntelligenceEngineMode {
    LOCAL_QUANT,
    CLOUD_AI,
}

sealed interface MarketCopilotActionDestination {
    data class Theme(val slug: String) : MarketCopilotActionDestination
    data class Asset(val symbol: String) : MarketCopilotActionDestination
}

data class MarketCopilotAction(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val destination: MarketCopilotActionDestination,
)

enum class MarketCopilotRole {
    USER,
    ASSISTANT,
}

data class MarketCopilotMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: MarketCopilotRole,
    val text: String,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    val actions: List<MarketCopilotAction> = emptyList(),
)

data class MarketPortfolioThemeExposure(
    val theme: InvestmentTheme,
    val matchedSymbols: List<String>,
    val portfolioWeightFraction: BigDecimal,
)

/**
 * Deterministic client-side Market Intelligence & Copilot engine aligned with upstream
 * `Services/Intelligence/MarketIntelligenceService.swift`.
 */
object LocalMarketIntelligenceEngine {
    private val PORTFOLIO_KEYWORDS = listOf("持仓", "仓位", "portfolio", "exposure", "holding")

    fun buildPulse(
        themes: List<InvestmentTheme>,
        quotesBySlug: Map<String, VersionedThemeQuote>,
        indexQuotes: List<MarketIndexQuote>,
        cloudPulse: CloudMarketPulse? = null,
        isChineseLocale: Boolean = false,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): MarketPulseSnapshot {
        fun effectiveQuote(theme: InvestmentTheme): ThemeQuoteSummary? =
            if (quotesBySlug.containsKey(theme.id)) quotesBySlug[theme.id]?.quote else theme.quote

        val quotedThemes = themes.mapNotNull { t ->
            val q = effectiveQuote(t) ?: return@mapNotNull null
            t to q
        }
        val upCount = quotedThemes.count { it.second.changePercent > BigDecimal.ZERO }
        val totalQuoted = quotedThemes.size

        val sortedByChange = quotedThemes.sortedByDescending { it.second.changePercent }
        val leaderPair = sortedByChange.firstOrNull()
        val laggardPair = sortedByChange.lastOrNull()?.takeIf { it.first.id != leaderPair?.first?.id }

        val leader = leaderPair?.let { (t, q) ->
            val frac = BigDecimalMath.safeDivide(q.changePercent, BigDecimalMath.ONE_HUNDRED, scale = 6) ?: BigDecimal.ZERO
            MarketPulseMover(t.id, t.title, frac, q.changePercent >= BigDecimal.ZERO)
        }
        val laggard = laggardPair?.let { (t, q) ->
            val frac = BigDecimalMath.safeDivide(q.changePercent, BigDecimalMath.ONE_HUNDRED, scale = 6) ?: BigDecimal.ZERO
            MarketPulseMover(t.id, t.title, frac, q.changePercent >= BigDecimal.ZERO)
        }

        val breadthSummary = when {
            cloudPulse != null && cloudPulse.totalThemes > 0 -> {
                if (isChineseLocale) {
                    "${cloudPulse.risingThemes}/${cloudPulse.totalThemes} 个主题上涨"
                } else {
                    "${cloudPulse.risingThemes} of ${cloudPulse.totalThemes} themes are up"
                }
            }
            totalQuoted > 0 -> {
                if (isChineseLocale) "$upCount/$totalQuoted 个主题上涨" else "$upCount of $totalQuoted themes are up"
            }
            else -> if (isChineseLocale) "实时行情脉搏" else "Live market pulse"
        }

        val cloudSummary = cloudPulse?.localizedSummary(isChineseLocale)?.takeIf { it.isNotBlank() }
        val fallbackSummary = buildString {
            val spy = indexQuotes.firstOrNull()
            if (spy?.changePercent != null) {
                val frac = BigDecimalMath.safeDivide(spy.changePercent, BigDecimalMath.ONE_HUNDRED, scale = 6)
                append("${spy.symbol} ${AppFormatting.signedPercent(frac)}. ")
            }
            if (leader != null && laggard != null) {
                if (isChineseLocale) {
                    append("${leader.title} 领涨 (${AppFormatting.signedPercent(leader.changeFraction)})，${laggard.title} 领跌 (${AppFormatting.signedPercent(laggard.changeFraction)})。")
                } else {
                    append("${leader.title} leads (${AppFormatting.signedPercent(leader.changeFraction)}) while ${laggard.title} lags (${AppFormatting.signedPercent(laggard.changeFraction)}).")
                }
            } else {
                append(breadthSummary)
            }
        }

        val cloudPrompts = cloudPulse?.localizedSuggestedPrompts(isChineseLocale).orEmpty()
        val defaultPrompts = if (isChineseLocale) {
            listOfNotNull(
                "今天哪些主题在领涨，轮动主线是什么？",
                leader?.let { "为什么「${it.title}」今天表现最强？" },
                "我的当前持仓覆盖了哪些热门主题？",
            )
        } else {
            listOfNotNull(
                "What's driving today's sector & theme rotation?",
                leader?.let { "Why is ${it.title} leading today?" },
                "Which active themes overlap with my current portfolio?",
            )
        }

        return MarketPulseSnapshot(
            generatedAtEpochMs = nowEpochMs,
            engineMode = if (cloudSummary != null) MarketIntelligenceEngineMode.CLOUD_AI else MarketIntelligenceEngineMode.LOCAL_QUANT,
            breadthSummary = breadthSummary,
            summaryText = cloudSummary ?: fallbackSummary,
            leadingTheme = leader,
            laggingTheme = laggard,
            suggestedPrompts = if (cloudPrompts.isNotEmpty()) cloudPrompts else defaultPrompts,
        )
    }

    fun buildThemeBrief(
        detail: InvestmentThemeDetail,
        isChineseLocale: Boolean = false,
    ): ThemeBriefSnapshot {
        val members = detail.members
        val memberChanges = members.mapNotNull { it.quote?.changePercent }
        val mode = ThemeBriefMode.resolve(detail.theme.quote?.changePercent, memberChanges)
        val sortedMembers = members.filter { it.quote?.changePercent != null }
            .sortedByDescending { it.quote!!.changePercent }
        val top = sortedMembers.firstOrNull()
        val bottom = sortedMembers.lastOrNull()?.takeIf { it.symbol != top?.symbol }

        val headline = when {
            sortedMembers.isEmpty() -> if (isChineseLocale) "等待时段实时报价。" else "Waiting for session quotes."
            sortedMembers.all { (it.quote?.changePercent ?: BigDecimal.ZERO) > BigDecimal.ZERO } ->
                if (isChineseLocale) "成分股全线走强，${top!!.symbol} 领涨。" else "Every member is up, led by ${top!!.symbol}."
            sortedMembers.all { (it.quote?.changePercent ?: BigDecimal.ZERO) < BigDecimal.ZERO } ->
                if (isChineseLocale) "成分股整体回落，${bottom?.symbol ?: top!!.symbol} 走弱。" else "Every member is down; ${bottom?.symbol ?: top!!.symbol} is the weakest."
            top != null && bottom != null ->
                if (isChineseLocale) "板块内部出现分化：${top.symbol} 领涨，${bottom.symbol} 回调。" else "Members are split: ${top.symbol} leads, ${bottom.symbol} trails."
            top != null ->
                if (isChineseLocale) "整体波动温和，${top.symbol} 表现居前。" else "A quiet session; ${top.symbol} is the best performer."
            else -> detail.theme.title
        }

        val analysis = detail.thesis.takeIf { it.isNotBlank() }
            ?: detail.theme.subtitle.takeIf { it.isNotBlank() }

        return ThemeBriefSnapshot(
            mode = mode,
            headline = headline,
            analysis = analysis,
            watch = detail.catalysts.firstOrNull(),
            changePercent = detail.theme.quote?.changePercent,
        )
    }

    fun matchedTheme(
        query: String,
        themes: List<InvestmentTheme>,
        focusedTheme: InvestmentThemeDetail? = null,
    ): InvestmentTheme? {
        if (focusedTheme != null) return focusedTheme.theme
        val q = query.trim().lowercase()
        if (q.isEmpty()) return null
        return themes.firstOrNull { theme ->
            q.contains(theme.title.lowercase()) || q.contains(theme.id.lowercase())
        }
    }

    fun computePortfolioExposures(
        positions: List<AlpacaPosition>,
        themes: List<InvestmentTheme>,
        detailsBySlug: Map<String, ThemeDetailRecord> = emptyMap(),
    ): List<MarketPortfolioThemeExposure> {
        val equityPositions = positions.filter { it.assetCategory != PositionAssetCategory.OPTION }
        if (equityPositions.isEmpty() || themes.isEmpty()) return emptyList()

        val grossTotal = equityPositions.fold(BigDecimal.ZERO) { acc, pos ->
            acc.add((pos.marketValueDecimal ?: BigDecimal.ZERO).abs())
        }
        val mvBySymbol = equityPositions.associate { pos ->
            pos.symbol.trim().uppercase() to (pos.marketValueDecimal ?: BigDecimal.ZERO).abs()
        }
        val heldSymbols = mvBySymbol.keys

        return themes.mapNotNull { theme ->
            val memberSymbols = detailsBySlug[theme.id]?.detail?.members?.map { it.symbol.uppercase() }
                ?.takeIf { it.isNotEmpty() }
                ?: theme.sampleTickers.map { it.uppercase() }
            val matched = memberSymbols.filter { it in heldSymbols }.distinct()
            if (matched.isEmpty()) return@mapNotNull null
            val matchedMv = matched.fold(BigDecimal.ZERO) { acc, sym -> acc.add(mvBySymbol[sym] ?: BigDecimal.ZERO) }
            val weight = if (grossTotal > BigDecimal.ZERO) {
                BigDecimalMath.safeDivide(matchedMv, grossTotal, scale = 6) ?: BigDecimal.ZERO
            } else {
                BigDecimal.ZERO
            }
            MarketPortfolioThemeExposure(
                theme = theme,
                matchedSymbols = matched,
                portfolioWeightFraction = weight,
            )
        }.sortedByDescending { it.portfolioWeightFraction }
    }

    fun respond(
        query: String,
        themes: List<InvestmentTheme>,
        quotesBySlug: Map<String, VersionedThemeQuote>,
        indexQuotes: List<MarketIndexQuote>,
        positions: List<AlpacaPosition>,
        detailsBySlug: Map<String, ThemeDetailRecord>,
        themeBriefsBySlug: Map<String, CloudThemeBrief>,
        focusedTheme: InvestmentThemeDetail? = null,
        isChineseLocale: Boolean = false,
    ): MarketCopilotMessage {
        val lowered = query.trim().lowercase()

        // 1. Portfolio exposure intent
        if (PORTFOLIO_KEYWORDS.any { lowered.contains(it) }) {
            val exposures = computePortfolioExposures(positions, themes, detailsBySlug)
            if (exposures.isEmpty()) {
                val actions = themes.take(2).map {
                    MarketCopilotAction(
                        title = it.title,
                        destination = MarketCopilotActionDestination.Theme(it.id),
                    )
                }
                val text = if (isChineseLocale) {
                    "当前持仓（不含期权合约）暂未直接命中已追踪的主题成分股，你可以点击下方主题探索热门方向。"
                } else {
                    "Your current equity/ETF holdings do not overlap with any tracked theme constituents yet. Explore leading themes below."
                }
                return MarketCopilotMessage(
                    role = MarketCopilotRole.ASSISTANT,
                    text = text,
                    actions = actions,
                )
            }
            val top3 = exposures.take(3)
            val lines = top3.joinToString("\n") { exp ->
                val q = quotesBySlug[exp.theme.id]?.quote ?: exp.theme.quote
                val pctStr = AppFormatting.signedPercentFromPoints(q?.changePercent)
                val wtStr = AppFormatting.percent(exp.portfolioWeightFraction, 1)
                val syms = exp.matchedSymbols.take(3).joinToString(", ")
                if (isChineseLocale) {
                    "• ${exp.theme.title}：占组合 $wtStr · 今日 $pctStr（持仓：$syms）"
                } else {
                    "• ${exp.theme.title}: $wtStr of portfolio · $pctStr today ($syms)"
                }
            }
            val header = if (isChineseLocale) {
                "你的持仓主要映射至以下主题："
            } else {
                "Your holdings overlap with these tracked themes:"
            }
            return MarketCopilotMessage(
                role = MarketCopilotRole.ASSISTANT,
                text = "$header\n$lines",
                actions = top3.map { exp ->
                    MarketCopilotAction(
                        title = exp.theme.title,
                        destination = MarketCopilotActionDestination.Theme(exp.theme.id),
                    )
                },
            )
        }

        // 2. Theme-focused question grounded in CloudThemeBrief (same session check)
        val matched = matchedTheme(query, themes, focusedTheme)
        if (matched != null) {
            val quote = quotesBySlug[matched.id]?.quote ?: matched.quote
            val pctStr = AppFormatting.signedPercentFromPoints(quote?.changePercent)
            val breadth = if (quote != null) {
                if (isChineseLocale) "${quote.advancers} 涨 / ${quote.decliners} 跌" else "${quote.advancers} up / ${quote.decliners} down"
            } else {
                if (isChineseLocale) "${matched.memberCount} 只成分股" else "${matched.memberCount} constituents"
            }

            val brief = themeBriefsBySlug[matched.id]
            val sameSession = brief == null || !brief.isFromOtherSession(quote?.asOfIso)
            val snapshot = brief?.takeIf { sameSession }?.toBriefSnapshot(isChineseLocale)

            val parts = mutableListOf<String>()
            parts += "${matched.title}：$pctStr（$breadth）"
            if (snapshot != null && snapshot.analysis != null) {
                if (snapshot.headline.isNotBlank()) parts += snapshot.headline
                parts += snapshot.analysis
                snapshot.watch?.let {
                    parts += if (isChineseLocale) "关注点：$it" else "Watch: $it"
                }
                snapshot.sources.firstOrNull()?.headline?.let { src ->
                    parts += if (isChineseLocale) "信源：$src" else "Source: $src"
                }
            } else {
                parts += if (isChineseLocale) {
                    "当前暂无本交易日的新闻归因简报，以下基于实时成分股报价与主题逻辑："
                } else {
                    "No same-session AI news brief is cached yet; summary reflects live constituent breadth:"
                }
            }

            if (focusedTheme != null && focusedTheme.theme.id == matched.id) {
                val sorted = focusedTheme.members.filter { it.quote?.changePercent != null }
                    .sortedByDescending { it.quote!!.changePercent }
                val best = sorted.firstOrNull()
                val worst = sorted.lastOrNull()?.takeIf { it.symbol != best?.symbol }
                if (best != null) {
                    val bPct = AppFormatting.signedPercentFromPoints(best.quote?.changePercent)
                    val wPart = worst?.let {
                        val wPct = AppFormatting.signedPercentFromPoints(it.quote?.changePercent)
                        if (isChineseLocale) "，${it.symbol} 走弱 ($wPct)" else ", ${it.symbol} trails ($wPct)"
                    }.orEmpty()
                    parts += if (isChineseLocale) {
                        "成分股表现：${best.symbol} 领涨 ($bPct)$wPart。"
                    } else {
                        "Members: ${best.symbol} leads ($bPct)$wPart."
                    }
                }
            }
            if (matched.subtitle.isNotBlank()) {
                parts += matched.subtitle
            }

            val actions = buildList {
                if (focusedTheme?.theme?.id != matched.id) {
                    add(MarketCopilotAction(title = matched.title, destination = MarketCopilotActionDestination.Theme(matched.id)))
                }
                focusedTheme?.members?.firstOrNull()?.let { m ->
                    add(MarketCopilotAction(title = m.symbol, destination = MarketCopilotActionDestination.Asset(m.symbol)))
                }
            }

            return MarketCopilotMessage(
                role = MarketCopilotRole.ASSISTANT,
                text = parts.joinToString("\n\n"),
                actions = actions,
            )
        }

        // 3. General market rotation overview
        val quoted = themes.mapNotNull { t ->
            val q = quotesBySlug[t.id]?.quote ?: t.quote ?: return@mapNotNull null
            t to q
        }.sortedByDescending { it.second.changePercent }
        val leaders = quoted.take(2)
        val laggards = quoted.takeLast(2).filter { l -> leaders.none { it.first.id == l.first.id } }

        val idxLine = indexQuotes.take(3).joinToString(" · ") { idx ->
            "${idx.symbol} ${AppFormatting.signedPercentFromPoints(idx.changePercent)}"
        }
        val leadLine = leaders.joinToString("、") { (t, q) ->
            "${t.title} (${AppFormatting.signedPercentFromPoints(q.changePercent)})"
        }
        val lagLine = laggards.joinToString("、") { (t, q) ->
            "${t.title} (${AppFormatting.signedPercentFromPoints(q.changePercent)})"
        }

        val summary = buildString {
            if (idxLine.isNotBlank()) {
                append(if (isChineseLocale) "指数参考：$idxLine\n" else "Indices: $idxLine\n")
            }
            if (leadLine.isNotBlank()) {
                append(if (isChineseLocale) "领涨主题：$leadLine\n" else "Leading themes: $leadLine\n")
            }
            if (lagLine.isNotBlank()) {
                append(if (isChineseLocale) "走弱主题：$lagLine" else "Lagging themes: $lagLine")
            }
        }.trim().ifEmpty {
            if (isChineseLocale) "暂无最新主题轮动报价。" else "Market rotation quotes are currently unavailable."
        }

        val actions = buildList {
            leaders.firstOrNull()?.first?.let {
                add(MarketCopilotAction(title = it.title, destination = MarketCopilotActionDestination.Theme(it.id)))
            }
            laggards.lastOrNull()?.first?.let {
                add(MarketCopilotAction(title = it.title, destination = MarketCopilotActionDestination.Theme(it.id)))
            }
        }

        return MarketCopilotMessage(
            role = MarketCopilotRole.ASSISTANT,
            text = summary,
            actions = actions,
        )
    }
}
