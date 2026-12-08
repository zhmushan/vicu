package com.zhmushan.vicu.core.model

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID
import kotlin.math.roundToInt

enum class PortfolioIntelligenceEngineMode(val rawValue: String) {
    LOCAL_QUANT("localQuant"),
    ON_DEVICE_FOUNDATION("onDeviceFoundation"),
    CLOUD_LLM("cloudLLM"),
}

enum class PortfolioHealthGrade(val rawValue: String) {
    STRONG("strong"),
    BALANCED("balanced"),
    CAUTION("caution"),
    AT_RISK("atRisk"),
    EMPTY("empty"),
}

enum class PortfolioActionSeverity(val level: Int) {
    CRITICAL(3),
    ATTENTION(2),
    OPPORTUNITY(1),
    INSIGHT(0),
}

enum class PortfolioAIActionKind(val rawValue: String) {
    MARGIN_PRESSURE("marginPressure"),
    CONCENTRATION_RISK("concentrationRisk"),
    TAKE_PROFIT("takeProfit"),
    LOSS_REVIEW("lossReview"),
    OPEN_ORDERS_REVIEW("openOrdersReview"),
    CASH_DEPLOYMENT("cashDeployment"),
    BALANCED_CHECKUP("balancedCheckup"),
    EMPTY_PORTFOLIO("emptyPortfolio"),
}

sealed interface PortfolioAIActionDestination {
    data class Position(val symbol: String) : PortfolioAIActionDestination
    data class Trade(val symbol: String, val side: OrderSide) : PortfolioAIActionDestination
    data class CloseOption(val symbol: String, val intent: OrderPositionIntent) : PortfolioAIActionDestination
    data class Asset(val symbol: String) : PortfolioAIActionDestination
    data object Account : PortfolioAIActionDestination
    data object Orders : PortfolioAIActionDestination
    data object Positions : PortfolioAIActionDestination
    data class Copilot(val prompt: String) : PortfolioAIActionDestination
}

data class PortfolioHealthAssessment(
    val score: Int,
    val grade: PortfolioHealthGrade,
    val diversificationScore: Int,
    val liquidityScore: Int,
    val momentumScore: Int,
    val concentrationRatio: BigDecimal,
    val topHoldingSymbol: String?,
    val cashRatio: BigDecimal,
    val leverageRatio: BigDecimal?,
    val isInfiniteLeverage: Boolean,
    val maxDrawdown: BigDecimal?,
    val winRate: BigDecimal?,
) {
    fun formattedLeverage(placeholder: String = "∞"): String = when {
        isInfiniteLeverage || leverageRatio == null -> placeholder
        else -> "${leverageRatio.setScale(2, RoundingMode.HALF_UP).toPlainString()}x"
    }
}

enum class PortfolioTagTone {
    NEUTRAL,
    POSITIVE,
    NEGATIVE,
    WARNING,
    BRAND,
}

data class PortfolioBriefingTag(
    val id: String,
    val label: String,
    val tone: PortfolioTagTone,
)

data class PortfolioAIBriefing(
    val headline: String,
    val summary: String,
    val tags: List<PortfolioBriefingTag>,
)

data class PortfolioAIActionCard(
    val id: String,
    val kind: PortfolioAIActionKind,
    val severity: PortfolioActionSeverity,
    val badge: String,
    val title: String,
    val detail: String,
    val metricLabel: String,
    val ctaTitle: String,
    val destination: PortfolioAIActionDestination,
)

data class PortfolioAttributionItem(
    val symbol: String,
    val marketValue: BigDecimal,
    val weight: BigDecimal,
    val unrealizedPl: BigDecimal,
    val unrealizedPlPercent: BigDecimal?,
) {
    val id: String get() = symbol
}

data class PortfolioAttributionSummary(
    val topContributors: List<PortfolioAttributionItem>,
    val topDetractors: List<PortfolioAttributionItem>,
    val totalUnrealizedPl: BigDecimal,
)

data class PortfolioCopilotPrompt(
    val id: String,
    val title: String,
    val prompt: String,
    val iconKey: String,
)

data class PortfolioCopilotMetric(
    val id: String,
    val label: String,
    val value: String,
    val tone: PortfolioTagTone,
)

enum class PortfolioCopilotRole {
    USER,
    ASSISTANT,
}

data class PortfolioCopilotMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: PortfolioCopilotRole,
    val text: String,
    val highlights: List<PortfolioCopilotMetric> = emptyList(),
    val ctaTitle: String? = null,
    val destination: PortfolioAIActionDestination? = null,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
)

data class PortfolioIntelligenceSnapshot(
    val generatedAtEpochMs: Long,
    val engineMode: PortfolioIntelligenceEngineMode,
    val health: PortfolioHealthAssessment,
    val briefing: PortfolioAIBriefing,
    val actions: List<PortfolioAIActionCard>,
    val allocation: PortfolioAllocationBreakdown,
    val attribution: PortfolioAttributionSummary,
    val suggestedPrompts: List<PortfolioCopilotPrompt>,
    val positionWeightsBySymbol: Map<String, BigDecimal>,
    val openOrdersCount: Int,
)

/**
 * Pure [BigDecimal] portfolio intelligence, scoring, rebalance trim math,
 * equity series normalization, and Copilot Q&A engine aligned with upstream iOS
 * `Services/Intelligence/PortfolioIntelligenceService.swift` & `PortfolioState.swift`.
 */
object LocalPortfolioIntelligenceEngine {
    private val OPEN_ORDER_STATUSES = setOf(
        "new",
        "accepted",
        "pending_new",
        "accepted_for_bidding",
        "partially_filled",
        "pending_replace",
        "pending_cancel",
        "held",
        "calculated",
    )

    private val QUARTER = BigDecimal("0.25")
    private val THREE_QUARTERS = BigDecimal("0.75")
    private val BD_ZERO_POINT_THREE_FIVE = BigDecimal("0.35")
    private val BD_ZERO_POINT_THREE_ZERO = BigDecimal("0.30")
    private val BD_POINT_ZERO_FIVE = BigDecimal("0.05")
    private val BD_POINT_ZERO_ONE = BigDecimal("0.01")
    private val BD_ONE_POINT_ZERO_FIVE = BigDecimal("1.05")
    private val BD_ONE_POINT_ONE_FIVE = BigDecimal("1.15")
    private val BD_ONE_POINT_THREE_ZERO = BigDecimal("1.30")
    private val BD_ONE_POINT_THREE_FIVE = BigDecimal("1.35")
    private val BD_ONE_POINT_FOUR = BigDecimal("1.4")
    private val BD_ONE_POINT_SEVEN_FIVE = BigDecimal("1.75")
    private val BD_ONE_POINT_EIGHT_ZERO = BigDecimal("1.80")

    private val TOKEN_SPLIT_REGEX = Regex("""[^A-Z0-9.-]+""")

    private data class ParsedPosition(
        val position: AlpacaPosition,
        val symbol: String,
        val category: PositionAssetCategory,
        val marketValue: BigDecimal,
        val absMarketValue: BigDecimal,
        val unrealizedPl: BigDecimal,
        val unrealizedPlPercent: BigDecimal?,
        val quantity: BigDecimal,
    )

    fun trimDestination(position: AlpacaPosition): PortfolioAIActionDestination {
        val qty = position.quantityDecimal ?: BigDecimal.ZERO
        val isShort = position.side.equals("short", ignoreCase = true) || qty < BigDecimal.ZERO
        return when (position.assetCategory) {
            PositionAssetCategory.OPTION -> PortfolioAIActionDestination.CloseOption(
                symbol = position.symbol,
                intent = if (isShort) OrderPositionIntent.BUY_TO_CLOSE else OrderPositionIntent.SELL_TO_CLOSE,
            )
            PositionAssetCategory.STOCK, PositionAssetCategory.ETF -> PortfolioAIActionDestination.Trade(
                symbol = position.symbol,
                side = if (isShort) OrderSide.BUY else OrderSide.SELL,
            )
            PositionAssetCategory.CRYPTO -> PortfolioAIActionDestination.Position(symbol = position.symbol)
        }
    }

    /**
     * Computes exact dollar amount to trim to bring an overweight holding down to 25% of gross holdings:
     * `trim = max(0, (holding - 0.25 * gross) / 0.75)`.
     */
    fun computeRebalanceTrimAmount(holdingAbsValue: BigDecimal, totalPositionsGross: BigDecimal): BigDecimal {
        if (holdingAbsValue <= BigDecimal.ZERO || totalPositionsGross <= BigDecimal.ZERO) return BigDecimal.ZERO
        val numerator = holdingAbsValue.subtract(totalPositionsGross.multiply(QUARTER))
        if (numerator <= BigDecimal.ZERO) return BigDecimal.ZERO
        return numerator.divide(THREE_QUARTERS, 2, RoundingMode.HALF_UP).max(BigDecimal.ZERO)
    }

    fun analyzeSync(
        account: AlpacaAccount?,
        positions: List<AlpacaPosition>,
        orders: List<AlpacaOrder> = emptyList(),
        history: List<PortfolioHistoryPoint> = emptyList(),
        historyRange: PortfolioHistoryRange = PortfolioHistoryRange.ONE_DAY,
        isChineseLocale: Boolean = false,
        nowEpochSeconds: Long = System.currentTimeMillis() / 1000L,
    ): PortfolioIntelligenceSnapshot {
        val currency = account?.currency?.takeIf { it.isNotBlank() } ?: "USD"
        val cash = account?.cashDecimal ?: BigDecimal.ZERO
        val buyingPower = account?.buyingPowerDecimal ?: BigDecimal.ZERO

        val parsed = positions.map { pos ->
            val mv = pos.marketValueDecimal ?: BigDecimal.ZERO
            ParsedPosition(
                position = pos,
                symbol = pos.symbol.trim().uppercase(),
                category = pos.assetCategory,
                marketValue = mv,
                absMarketValue = mv.abs(),
                unrealizedPl = pos.unrealizedPlDecimal ?: BigDecimal.ZERO,
                unrealizedPlPercent = pos.unrealizedPlpcDecimal,
                quantity = pos.quantityDecimal ?: BigDecimal.ZERO,
            )
        }

        val totalPositionsGross = parsed.fold(BigDecimal.ZERO) { acc, item -> acc.add(item.absMarketValue) }
        val longMv = account?.longMarketValueDecimal
            ?: parsed.fold(BigDecimal.ZERO) { acc, item ->
                if (item.marketValue > BigDecimal.ZERO) acc.add(item.marketValue) else acc
            }
        val shortMv = (account?.shortMarketValueDecimal
            ?: parsed.fold(BigDecimal.ZERO) { acc, item ->
                if (item.marketValue < BigDecimal.ZERO) acc.add(item.marketValue) else acc
            }).abs()

        val normalizedHistory = PortfolioEquitySeriesNormalizer.normalize(
            history = history,
            account = account,
            range = historyRange,
            nowEpochSeconds = nowEpochSeconds,
        )
        val liveEquity = NumberParser.decimal(account?.portfolioValue) ?: NumberParser.decimal(account?.equity)
        val netEquity = liveEquity
            ?: normalizedHistory.lastOrNull()?.equity
            ?: longMv.subtract(shortMv).add(cash)

        val weightsBySymbol = linkedMapOf<String, BigDecimal>()
        if (totalPositionsGross > BigDecimal.ZERO) {
            for (item in parsed) {
                weightsBySymbol[item.symbol] = BigDecimalMath.safeDivide(
                    item.absMarketValue,
                    totalPositionsGross,
                    scale = 8,
                ) ?: BigDecimal.ZERO
            }
        } else {
            for (item in parsed) {
                weightsBySymbol[item.symbol] = BigDecimal.ZERO
            }
        }

        val topHolding = parsed.maxByOrNull { it.absMarketValue }
        val topConcentration = if (topHolding != null && totalPositionsGross > BigDecimal.ZERO) {
            BigDecimalMath.safeDivide(topHolding.absMarketValue, totalPositionsGross, scale = 8) ?: BigDecimal.ZERO
        } else {
            BigDecimal.ZERO
        }

        val isInfiniteLeverage = netEquity <= BigDecimal.ZERO && totalPositionsGross > BigDecimal.ZERO
        val leverageRatio: BigDecimal? = when {
            netEquity > BigDecimal.ZERO -> BigDecimalMath.safeDivide(totalPositionsGross, netEquity, scale = 6) ?: BigDecimal.ZERO
            totalPositionsGross > BigDecimal.ZERO -> null
            else -> BigDecimal.ZERO
        }

        val cashRatio = if (netEquity > BigDecimal.ZERO) {
            BigDecimalMath.safeDivide(cash, netEquity, scale = 6) ?: BigDecimal.ZERO
        } else {
            BigDecimal.ZERO
        }

        val maxDrawdown = computeMaxDrawdown(normalizedHistory)
        val rangeReturn = normalizedHistory.lastOrNull()?.profitLossPercent
        val winRate = if (parsed.isEmpty()) {
            null
        } else {
            val winners = parsed.count { it.unrealizedPl > BigDecimal.ZERO }
            BigDecimalMath.safeDivide(BigDecimal.valueOf(winners.toLong()), BigDecimal.valueOf(parsed.size.toLong()), scale = 6)
        }

        val openOrders = orders.filter { it.status?.trim()?.lowercase() in OPEN_ORDER_STATUSES }
        val hasAnyData = account != null || parsed.isNotEmpty() || normalizedHistory.isNotEmpty()

        val health = computeHealth(
            hasAnyData = hasAnyData,
            parsed = parsed,
            weightsBySymbol = weightsBySymbol,
            topConcentration = topConcentration,
            topSymbol = topHolding?.symbol,
            cash = cash,
            buyingPower = buyingPower,
            netEquity = netEquity,
            cashRatio = cashRatio,
            leverageRatio = leverageRatio,
            isInfiniteLeverage = isInfiniteLeverage,
            maxDrawdown = maxDrawdown,
            rangeReturn = rangeReturn,
            winRate = winRate,
        )

        val allocation = PortfolioAllocationCalculator.compute(account, positions)
        val attribution = computeAttribution(parsed, weightsBySymbol)
        val actions = buildActionCards(
            hasAnyData = hasAnyData,
            parsed = parsed,
            weightsBySymbol = weightsBySymbol,
            topHolding = topHolding,
            topConcentration = topConcentration,
            totalPositionsGross = totalPositionsGross,
            cash = cash,
            cashRatio = cashRatio,
            buyingPower = buyingPower,
            netEquity = netEquity,
            leverageRatio = leverageRatio,
            isInfiniteLeverage = isInfiniteLeverage,
            openOrdersCount = openOrders.size,
            currency = currency,
            isZh = isChineseLocale,
        )
        val briefing = buildBriefing(
            hasAnyData = hasAnyData,
            health = health,
            attribution = attribution,
            netEquity = netEquity,
            openOrdersCount = openOrders.size,
            currency = currency,
            isZh = isChineseLocale,
        )
        val suggestedPrompts = buildSuggestedPrompts(
            topConcentration = topConcentration,
            leverageRatio = leverageRatio,
            isInfiniteLeverage = isInfiniteLeverage,
            cashRatio = cashRatio,
            openOrdersCount = openOrders.size,
            isZh = isChineseLocale,
        )

        return PortfolioIntelligenceSnapshot(
            generatedAtEpochMs = nowEpochSeconds * 1000L,
            engineMode = PortfolioIntelligenceEngineMode.LOCAL_QUANT,
            health = health,
            briefing = briefing,
            actions = actions,
            allocation = allocation,
            attribution = attribution,
            suggestedPrompts = suggestedPrompts,
            positionWeightsBySymbol = weightsBySymbol,
            openOrdersCount = openOrders.size,
        )
    }

    fun respond(
        query: String,
        account: AlpacaAccount?,
        positions: List<AlpacaPosition>,
        orders: List<AlpacaOrder>,
        snapshot: PortfolioIntelligenceSnapshot,
        isChineseLocale: Boolean = false,
    ): PortfolioCopilotMessage {
        val trimmed = query.trim()
        val lowered = trimmed.lowercase()
        val currency = snapshot.allocation.currencyCode
        val netEquity = account?.equityDecimal ?: snapshot.allocation.netEquity
        val cash = account?.cashDecimal ?: snapshot.allocation.cashBalance
        val bp = account?.buyingPowerDecimal ?: BigDecimal.ZERO
        val health = snapshot.health
        val attribution = snapshot.attribution
        val mentioned = findMentionedPosition(trimmed, positions)

        // 1. Rebalance / concentration query
        val rebalanceKeywords = listOf(
            "rebalance", "concentrat", "trim", "diversif", "weight",
            "权重", "集中", "再平衡", "调仓", "减仓", "分散",
        )
        if (rebalanceKeywords.any { lowered.contains(it) }) {
            val targetPos = mentioned ?: health.topHoldingSymbol?.let { top ->
                positions.firstOrNull { it.symbol.equals(top, ignoreCase = true) }
            }
            if (targetPos != null) {
                val sym = targetPos.symbol.uppercase()
                val weight = snapshot.positionWeightsBySymbol[sym] ?: BigDecimal.ZERO
                val mvAbs = (targetPos.marketValueDecimal ?: BigDecimal.ZERO).abs()
                val totalGross = if (weight > BigDecimal.ZERO) {
                    mvAbs.divide(weight, 4, RoundingMode.HALF_UP)
                } else {
                    BigDecimal.ZERO
                }
                val trim = computeRebalanceTrimAmount(mvAbs, totalGross)
                val dest = if (weight > QUARTER) trimDestination(targetPos) else PortfolioAIActionDestination.Position(sym)
                val cta = if (weight > QUARTER) {
                    if (isChineseLocale) "减持 $sym" else "Trim $sym"
                } else {
                    if (isChineseLocale) "查看 $sym" else "Inspect $sym"
                }
                val text = if (trim > BigDecimal.ZERO) {
                    if (isChineseLocale) {
                        "$sym 当前占持仓总敞口 ${AppFormatting.percent(weight, 1)}（市值 ${AppFormatting.compactMoney(mvAbs, currency)}）。若将单一标的控制在 25% 以内，建议减仓约 ${AppFormatting.compactMoney(trim, currency)}，分散评分当前为 ${health.diversificationScore}/100。"
                    } else {
                        "$sym currently accounts for ${AppFormatting.percent(weight, 1)} of holdings (${AppFormatting.compactMoney(mvAbs, currency)}). Trimming roughly ${AppFormatting.compactMoney(trim, currency)} brings it toward the 25% single-position cap (Diversification: ${health.diversificationScore}/100)."
                    }
                } else {
                    if (isChineseLocale) {
                        "$sym 当前占比 ${AppFormatting.percent(weight, 1)}，处于 25% 单票集中度安全上限之内。"
                    } else {
                        "$sym represents ${AppFormatting.percent(weight, 1)} of holdings, already within the 25% concentration guardrail."
                    }
                }
                return PortfolioCopilotMessage(
                    role = PortfolioCopilotRole.ASSISTANT,
                    text = text,
                    highlights = listOf(
                        PortfolioCopilotMetric("weight", sym, AppFormatting.percent(weight, 1), PortfolioTagTone.WARNING),
                        PortfolioCopilotMetric(
                            "div",
                            if (isChineseLocale) "分散度" else "Diversification",
                            "${health.diversificationScore}/100",
                            scoreTone(health.diversificationScore),
                        ),
                    ),
                    ctaTitle = cta,
                    destination = dest,
                )
            }
        }

        // 2. Specific ticker mentioned in portfolio
        if (mentioned != null) {
            val sym = mentioned.symbol.uppercase()
            val weight = snapshot.positionWeightsBySymbol[sym] ?: BigDecimal.ZERO
            val mv = mentioned.marketValueDecimal ?: BigDecimal.ZERO
            val pl = mentioned.unrealizedPlDecimal ?: BigDecimal.ZERO
            val plPct = mentioned.unrealizedPlpcDecimal ?: BigDecimal.ZERO
            val text = if (isChineseLocale) {
                "$sym 当前占持仓 ${AppFormatting.percent(weight, 1)}（市值 ${AppFormatting.compactMoney(mv, currency)}），未实现盈亏 ${AppFormatting.signedMoney(pl, currency)} (${AppFormatting.signedPercent(plPct)})。点击下方查看持仓详情。"
            } else {
                "$sym currently accounts for ${AppFormatting.percent(weight, 1)} of your holdings (${AppFormatting.compactMoney(mv, currency)} market value) with ${AppFormatting.signedMoney(pl, currency)} (${AppFormatting.signedPercent(plPct)}) unrealized P/L."
            }
            return PortfolioCopilotMessage(
                role = PortfolioCopilotRole.ASSISTANT,
                text = text,
                highlights = listOf(
                    PortfolioCopilotMetric("wt", if (isChineseLocale) "占比" else "Weight", AppFormatting.percent(weight, 1), PortfolioTagTone.NEUTRAL),
                    PortfolioCopilotMetric(
                        "pl",
                        if (isChineseLocale) "未实现盈亏" else "Unrealized P/L",
                        AppFormatting.signedMoney(pl, currency),
                        if (pl >= BigDecimal.ZERO) PortfolioTagTone.POSITIVE else PortfolioTagTone.NEGATIVE,
                    ),
                ),
                ctaTitle = if (isChineseLocale) "查看 $sym 持仓" else "Inspect $sym",
                destination = PortfolioAIActionDestination.Position(sym),
            )
        }

        // 3. Liquidity / Margin / Risk
        val liquidityKeywords = listOf(
            "margin", "cash", "buying power", "leverage", "liquid", "risk", "drawdown",
            "保证金", "现金", "购买力", "杠杆", "流动", "风险", "回撤",
        )
        if (liquidityKeywords.any { lowered.contains(it) }) {
            val levText = health.formattedLeverage()
            val text = if (isChineseLocale) {
                "当前可用购买力 ${AppFormatting.compactMoney(bp, currency)}，现金余额 ${AppFormatting.compactMoney(cash, currency)}，总杠杆率 $levText（流动性评分 ${health.liquidityScore}/100）。建议将杠杆维持在 1.0x 附近并保留正现金缓冲。"
            } else {
                "Buying power is ${AppFormatting.compactMoney(bp, currency)}, cash is ${AppFormatting.compactMoney(cash, currency)}, and gross leverage is $levText (Liquidity score: ${health.liquidityScore}/100). Keeping leverage near 1.0x with positive cash helps avoid margin squeeze."
            }
            return PortfolioCopilotMessage(
                role = PortfolioCopilotRole.ASSISTANT,
                text = text,
                highlights = listOf(
                    PortfolioCopilotMetric("bp", if (isChineseLocale) "购买力" else "Buying Power", AppFormatting.compactMoney(bp, currency), PortfolioTagTone.BRAND),
                    PortfolioCopilotMetric(
                        "lev",
                        if (isChineseLocale) "杠杆" else "Leverage",
                        levText,
                        if (health.isInfiniteLeverage || (health.leverageRatio ?: BigDecimal.ZERO) > BD_ONE_POINT_THREE_FIVE) {
                            PortfolioTagTone.WARNING
                        } else {
                            PortfolioTagTone.NEUTRAL
                        },
                    ),
                ),
                ctaTitle = if (isChineseLocale) "查看账户详情" else "Account Details",
                destination = PortfolioAIActionDestination.Account,
            )
        }

        // 4. Performance / Attribution
        val perfKeywords = listOf(
            "winner", "loser", "profit", "loss", "pnl", "p/l", "mover", "contrib", "drag", "perform",
            "盈亏", "盈利", "亏损", "贡献", "拖累", "表现", "领涨",
        )
        if (perfKeywords.any { lowered.contains(it) }) {
            val leader = attribution.topContributors.firstOrNull()
            val laggard = attribution.topDetractors.firstOrNull()
            val leaderText = leader?.let { "${it.symbol} (${AppFormatting.signedMoney(it.unrealizedPl, currency)})" } ?: "—"
            val laggardText = laggard?.let { "${it.symbol} (${AppFormatting.signedMoney(it.unrealizedPl, currency)})" } ?: "—"
            val text = if (isChineseLocale) {
                "当前持仓合计未实现盈亏 ${AppFormatting.signedMoney(attribution.totalUnrealizedPl, currency)}。第一大盈利贡献：$leaderText；最大拖累：$laggardText。"
            } else {
                "Total unrealized P/L across open holdings is ${AppFormatting.signedMoney(attribution.totalUnrealizedPl, currency)}. Top contributor: $leaderText. Largest drag: $laggardText."
            }
            val destSymbol = laggard?.symbol ?: leader?.symbol
            val metrics = buildList {
                if (leader != null) {
                    add(PortfolioCopilotMetric("top", leader.symbol, AppFormatting.signedMoney(leader.unrealizedPl, currency), PortfolioTagTone.POSITIVE))
                }
                if (laggard != null) {
                    add(PortfolioCopilotMetric("lag", laggard.symbol, AppFormatting.signedMoney(laggard.unrealizedPl, currency), PortfolioTagTone.NEGATIVE))
                }
            }
            return PortfolioCopilotMessage(
                role = PortfolioCopilotRole.ASSISTANT,
                text = text,
                highlights = metrics,
                ctaTitle = destSymbol?.let { if (isChineseLocale) "查看 $it" else "Inspect $it" }
                    ?: if (isChineseLocale) "查看持仓" else "View Positions",
                destination = destSymbol?.let { PortfolioAIActionDestination.Position(it) }
                    ?: PortfolioAIActionDestination.Positions,
            )
        }

        // 5. Orders
        val orderKeywords = listOf("order", "pending", "open", "fill", "订单", "委托", "挂单")
        if (orderKeywords.any { lowered.contains(it) }) {
            val text = if (isChineseLocale) {
                "最近加载的 ${orders.size} 笔订单中，共有 ${snapshot.openOrdersCount} 笔仍处于挂单/待成交状态，建议核对限价与止损触发位置。"
            } else {
                "Of the ${orders.size} most recent orders loaded, ${snapshot.openOrdersCount} are open. Review their limit prices against your target weights."
            }
            return PortfolioCopilotMessage(
                role = PortfolioCopilotRole.ASSISTANT,
                text = text,
                highlights = listOf(
                    PortfolioCopilotMetric(
                        "orders",
                        if (isChineseLocale) "活跃挂单" else "Open Orders",
                        snapshot.openOrdersCount.toString(),
                        if (snapshot.openOrdersCount > 0) PortfolioTagTone.BRAND else PortfolioTagTone.NEUTRAL,
                    ),
                ),
                ctaTitle = if (isChineseLocale) "查看订单" else "Open Orders",
                destination = PortfolioAIActionDestination.Orders,
            )
        }

        // 6. Health Score / Diagnosis
        val healthKeywords = listOf("health", "score", "grade", "diagnos", "why", "健康", "评分", "分数", "诊断", "为什么")
        if (healthKeywords.any { lowered.contains(it) }) {
            val text = if (isChineseLocale) {
                "您的组合综合健康评分为 ${health.score}/100——由分散度（${health.diversificationScore}）、流动性（${health.liquidityScore}）与动量（${health.momentumScore}）构成。优先优化最低单项即可最快提升风险收益比。"
            } else {
                "Your composite Health Score is ${health.score}/100 — built from Diversification (${health.diversificationScore}), Liquidity (${health.liquidityScore}), and Momentum (${health.momentumScore}). Improving the lowest sub-score yields the fastest risk-adjusted gain."
            }
            val firstAction = snapshot.actions.firstOrNull()
            return PortfolioCopilotMessage(
                role = PortfolioCopilotRole.ASSISTANT,
                text = text,
                highlights = listOf(
                    PortfolioCopilotMetric("div", if (isChineseLocale) "分散" else "Diversify", "${health.diversificationScore}", scoreTone(health.diversificationScore)),
                    PortfolioCopilotMetric("liq", if (isChineseLocale) "流动" else "Liquidity", "${health.liquidityScore}", scoreTone(health.liquidityScore)),
                    PortfolioCopilotMetric("mom", if (isChineseLocale) "动量" else "Momentum", "${health.momentumScore}", scoreTone(health.momentumScore)),
                ),
                ctaTitle = firstAction?.ctaTitle,
                destination = firstAction?.destination,
            )
        }

        // 7. Fallback overview
        val firstAction = snapshot.actions.firstOrNull()
        val overviewText = if (isChineseLocale) {
            "当前账户净资产 ${AppFormatting.money(netEquity, currency)}，组合健康度 ${health.score}/100。${snapshot.briefing.headline} —— ${snapshot.briefing.summary}"
        } else {
            "Net equity is ${AppFormatting.money(netEquity, currency)} with a Health Score of ${health.score}/100. ${snapshot.briefing.headline} — ${snapshot.briefing.summary}"
        }
        return PortfolioCopilotMessage(
            role = PortfolioCopilotRole.ASSISTANT,
            text = overviewText,
            highlights = listOf(
                PortfolioCopilotMetric("score", if (isChineseLocale) "健康分" else "Health Score", "${health.score}/100", scoreTone(health.score)),
                PortfolioCopilotMetric("eq", if (isChineseLocale) "净资产" else "Net Equity", AppFormatting.compactMoney(netEquity, currency), PortfolioTagTone.NEUTRAL),
            ),
            ctaTitle = firstAction?.ctaTitle,
            destination = firstAction?.destination,
        )
    }

    private fun findMentionedPosition(query: String, positions: List<AlpacaPosition>): AlpacaPosition? {
        val tokens = query.uppercase()
            .split(TOKEN_SPLIT_REGEX)
            .map { it.trim('.', '-') }
            .filter { it.isNotEmpty() }
            .toSet()
        if (tokens.isEmpty()) return null
        return positions.firstOrNull { it.symbol.trim().uppercase() in tokens }
    }

    private fun scoreTone(score: Int): PortfolioTagTone = when {
        score >= 80 -> PortfolioTagTone.POSITIVE
        score >= 60 -> PortfolioTagTone.BRAND
        score >= 40 -> PortfolioTagTone.WARNING
        else -> PortfolioTagTone.NEGATIVE
    }

    private fun clampScore(raw: Double): Int =
        raw.roundToInt().coerceIn(12, 99)

    private fun computeMaxDrawdown(history: List<PortfolioHistoryPoint>): BigDecimal? {
        if (history.size < 2) return null
        var peak = history.first().equity
        var maxDd = BigDecimal.ZERO
        for (pt in history) {
            val eq = pt.equity
            if (eq > peak) {
                peak = eq
            } else if (peak > BigDecimal.ZERO) {
                val dd = BigDecimalMath.safeDivide(peak.subtract(eq), peak, scale = 6) ?: BigDecimal.ZERO
                if (dd > maxDd) maxDd = dd
            }
        }
        return if (maxDd > BigDecimal.ZERO) maxDd else BigDecimal.ZERO
    }

    private fun computeHealth(
        hasAnyData: Boolean,
        parsed: List<ParsedPosition>,
        weightsBySymbol: Map<String, BigDecimal>,
        topConcentration: BigDecimal,
        topSymbol: String?,
        cash: BigDecimal,
        buyingPower: BigDecimal,
        netEquity: BigDecimal,
        cashRatio: BigDecimal,
        leverageRatio: BigDecimal?,
        isInfiniteLeverage: Boolean,
        maxDrawdown: BigDecimal?,
        rangeReturn: BigDecimal?,
        winRate: BigDecimal?,
    ): PortfolioHealthAssessment {
        if (!hasAnyData) {
            return PortfolioHealthAssessment(
                score = 0,
                grade = PortfolioHealthGrade.EMPTY,
                diversificationScore = 0,
                liquidityScore = 0,
                momentumScore = 0,
                concentrationRatio = BigDecimal.ZERO,
                topHoldingSymbol = null,
                cashRatio = BigDecimal.ZERO,
                leverageRatio = BigDecimal.ZERO,
                isInfiniteLeverage = false,
                maxDrawdown = null,
                winRate = null,
            )
        }

        // 1. Diversification (35%)
        val divScore = if (parsed.isEmpty()) {
            if (cash > BigDecimal.ZERO) 60 else 50
        } else {
            val hhi = weightsBySymbol.values.fold(BigDecimal.ZERO) { acc, w -> acc.add(w.multiply(w)) }.toDouble()
            val uniqueCategories = parsed.map { it.category }.toSet().size
            var s = when {
                parsed.size == 1 -> 28.0
                parsed.size == 2 -> minOf(58.0, (1.0 - hhi) * 95.0)
                else -> (1.0 - hhi) * 105.0 + uniqueCategories * 4.5
            }
            if (topConcentration > BigDecimal("0.45")) {
                s -= 14.0
            } else if (topConcentration > BigDecimal("0.30")) {
                s -= 6.0
            }
            clampScore(s)
        }

        // 2. Liquidity & Leverage (35%)
        var liq = 86.0
        val levValue = leverageRatio
        if (isInfiniteLeverage || (levValue != null && levValue > BD_ONE_POINT_EIGHT_ZERO)) {
            liq -= 36.0
        } else if (levValue != null && levValue > BD_ONE_POINT_THREE_FIVE) {
            liq -= 22.0
        } else if (levValue != null && levValue > BD_ONE_POINT_ZERO_FIVE) {
            liq -= 10.0
        }
        if (cash < BigDecimal.ZERO) {
            liq -= 12.0
        }
        if (buyingPower <= BigDecimal.ZERO && netEquity > BigDecimal.ZERO) {
            liq -= 16.0
        }
        if (cashRatio > BigDecimal("0.65") && parsed.isNotEmpty()) {
            liq -= 8.0
        } else if (
            cashRatio >= BigDecimal("0.08") &&
            cashRatio <= BigDecimal("0.35") &&
            !isInfiniteLeverage &&
            (levValue ?: BigDecimal.ZERO) <= BD_ONE_POINT_ZERO_FIVE
        ) {
            liq += 8.0
        }
        val liqScore = clampScore(liq)

        // 3. Momentum & Performance (30%)
        var mom = 68.0
        if (rangeReturn != null) {
            when {
                rangeReturn >= BD_POINT_ZERO_FIVE -> mom += 18.0
                rangeReturn >= BD_POINT_ZERO_ONE -> mom += 10.0
                rangeReturn <= BD_POINT_ZERO_FIVE.negate() -> mom -= 20.0
                rangeReturn <= BD_POINT_ZERO_ONE.negate() -> mom -= 10.0
            }
        }
        if (maxDrawdown != null) {
            when {
                maxDrawdown >= BigDecimal("0.10") -> mom -= 14.0
                maxDrawdown >= BD_POINT_ZERO_FIVE -> mom -= 7.0
            }
        }
        if (winRate != null && parsed.size >= 2) {
            when {
                winRate >= BigDecimal("0.65") -> mom += 9.0
                winRate <= BD_ZERO_POINT_THREE_FIVE -> mom -= 9.0
            }
        }
        val momScore = clampScore(mom)

        val weighted = divScore * 0.35 + liqScore * 0.35 + momScore * 0.30
        val total = clampScore(weighted)
        val grade = when {
            total >= 80 -> PortfolioHealthGrade.STRONG
            total >= 60 -> PortfolioHealthGrade.BALANCED
            total >= 40 -> PortfolioHealthGrade.CAUTION
            else -> PortfolioHealthGrade.AT_RISK
        }

        return PortfolioHealthAssessment(
            score = total,
            grade = grade,
            diversificationScore = divScore,
            liquidityScore = liqScore,
            momentumScore = momScore,
            concentrationRatio = topConcentration,
            topHoldingSymbol = topSymbol,
            cashRatio = cashRatio,
            leverageRatio = leverageRatio,
            isInfiniteLeverage = isInfiniteLeverage,
            maxDrawdown = maxDrawdown,
            winRate = winRate,
        )
    }

    private fun computeAttribution(
        parsed: List<ParsedPosition>,
        weightsBySymbol: Map<String, BigDecimal>,
    ): PortfolioAttributionSummary {
        val items = parsed.map { p ->
            PortfolioAttributionItem(
                symbol = p.symbol,
                marketValue = p.marketValue,
                weight = weightsBySymbol[p.symbol] ?: BigDecimal.ZERO,
                unrealizedPl = p.unrealizedPl,
                unrealizedPlPercent = p.unrealizedPlPercent,
            )
        }
        val contributors = items.filter { it.unrealizedPl > BigDecimal.ZERO }
            .sortedByDescending { it.unrealizedPl }
            .take(3)
        val detractors = items.filter { it.unrealizedPl < BigDecimal.ZERO }
            .sortedBy { it.unrealizedPl }
            .take(3)
        val totalPl = items.fold(BigDecimal.ZERO) { acc, item -> acc.add(item.unrealizedPl) }
        return PortfolioAttributionSummary(
            topContributors = contributors,
            topDetractors = detractors,
            totalUnrealizedPl = totalPl,
        )
    }

    private fun buildActionCards(
        hasAnyData: Boolean,
        parsed: List<ParsedPosition>,
        weightsBySymbol: Map<String, BigDecimal>,
        topHolding: ParsedPosition?,
        topConcentration: BigDecimal,
        totalPositionsGross: BigDecimal,
        cash: BigDecimal,
        cashRatio: BigDecimal,
        buyingPower: BigDecimal,
        netEquity: BigDecimal,
        leverageRatio: BigDecimal?,
        isInfiniteLeverage: Boolean,
        openOrdersCount: Int,
        currency: String,
        isZh: Boolean,
    ): List<PortfolioAIActionCard> {
        if (!hasAnyData) return emptyList()
        if (parsed.isEmpty()) {
            return listOf(
                PortfolioAIActionCard(
                    id = "empty-portfolio",
                    kind = PortfolioAIActionKind.EMPTY_PORTFOLIO,
                    severity = PortfolioActionSeverity.OPPORTUNITY,
                    badge = if (isZh) "起步配置" else "Starter",
                    title = if (isZh) "搭建核心配置" else "Build core allocation",
                    detail = if (isZh) "当前暂无持仓，可向 AI 咨询资金分配与分批建仓思路。" else "No open positions yet — ask AI Copilot how to deploy idle cash.",
                    metricLabel = AppFormatting.compactMoney(cash, currency),
                    ctaTitle = if (isZh) "咨询 AI 副驾" else "Ask Copilot",
                    destination = PortfolioAIActionDestination.Copilot(
                        if (isZh) "我的现金应该如何分批建仓？" else "How should I deploy my cash into a core allocation?",
                    ),
                ),
            )
        }

        val cards = mutableListOf<PortfolioAIActionCard>()
        val bpThreshold = netEquity.multiply(BD_POINT_ZERO_FIVE).max(BigDecimal("100"))
        if (isInfiniteLeverage || (leverageRatio != null && leverageRatio > BD_ONE_POINT_THREE_ZERO) ||
            (cash < BigDecimal.ZERO && buyingPower <= bpThreshold)
        ) {
            val critical = isInfiniteLeverage ||
                (leverageRatio != null && leverageRatio > BD_ONE_POINT_SEVEN_FIVE) ||
                buyingPower <= BigDecimal.ZERO
            val levText = if (isInfiniteLeverage || leverageRatio == null) "∞" else {
                "${leverageRatio.setScale(2, RoundingMode.HALF_UP).toPlainString()}x"
            }
            cards += PortfolioAIActionCard(
                id = "margin-pressure",
                kind = PortfolioAIActionKind.MARGIN_PRESSURE,
                severity = if (critical) PortfolioActionSeverity.CRITICAL else PortfolioActionSeverity.ATTENTION,
                badge = if (isZh) "杠杆警戒" else "Margin",
                title = if (isZh) "保证金与杠杆压力偏高" else "Elevated margin & leverage",
                detail = if (isZh) "总敞口杠杆为 $levText，可用购买力 ${AppFormatting.compactMoney(buyingPower, currency)}。" else "Gross leverage sits at $levText with ${AppFormatting.compactMoney(buyingPower, currency)} buying power.",
                metricLabel = levText,
                ctaTitle = if (isZh) "查看账户" else "View Account",
                destination = PortfolioAIActionDestination.Account,
            )
        }

        if (topHolding != null && ((topConcentration >= BigDecimal("0.30") && parsed.size >= 2) || parsed.size == 1)) {
            val trim = computeRebalanceTrimAmount(topHolding.absMarketValue, totalPositionsGross)
            val critical = topConcentration >= BigDecimal("0.45")
            val detail = when {
                topConcentration >= BigDecimal.ONE -> if (isZh) {
                    "${topHolding.symbol} 为当前唯一持仓，建议逐步补充分散资产。"
                } else {
                    "${topHolding.symbol} is your sole holding — consider diversifying over time."
                }
                trim > BigDecimal.ZERO -> if (isZh) {
                    "占总持仓 ${AppFormatting.percent(topConcentration, 1)}，减持约 ${AppFormatting.compactMoney(trim, currency)} 可回归 25% 上限。"
                } else {
                    "At ${AppFormatting.percent(topConcentration, 1)} of holdings — trimming ${AppFormatting.compactMoney(trim, currency)} targets the 25% cap."
                }
                else -> if (isZh) "占总持仓 ${AppFormatting.percent(topConcentration, 1)}。" else "Accounts for ${AppFormatting.percent(topConcentration, 1)} of holdings."
            }
            cards += PortfolioAIActionCard(
                id = "concentration-${topHolding.symbol}",
                kind = PortfolioAIActionKind.CONCENTRATION_RISK,
                severity = if (critical) PortfolioActionSeverity.CRITICAL else PortfolioActionSeverity.ATTENTION,
                badge = if (isZh) "集中度" else "Concentration",
                title = if (isZh) "${topHolding.symbol} 单票占比偏高" else "${topHolding.symbol} concentration",
                detail = detail,
                metricLabel = AppFormatting.percent(topConcentration, 1),
                ctaTitle = if (isZh) "检查持仓" else "Review",
                destination = PortfolioAIActionDestination.Position(topHolding.symbol),
            )
        }

        val topWinner = parsed
            .filter { (it.unrealizedPlPercent ?: BigDecimal.ZERO) >= BigDecimal("0.15") && it.unrealizedPl > BigDecimal.ZERO }
            .maxByOrNull { it.unrealizedPlPercent ?: BigDecimal.ZERO }
        if (topWinner != null) {
            cards += PortfolioAIActionCard(
                id = "take-profit-${topWinner.symbol}",
                kind = PortfolioAIActionKind.TAKE_PROFIT,
                severity = PortfolioActionSeverity.OPPORTUNITY,
                badge = if (isZh) "止盈机会" else "Take Profit",
                title = if (isZh) "${topWinner.symbol} 浮盈显著" else "${topWinner.symbol} strong gain",
                detail = if (isZh) {
                    "未实现盈利 ${AppFormatting.signedMoney(topWinner.unrealizedPl, currency)} (${AppFormatting.signedPercent(topWinner.unrealizedPlPercent)})，可考虑分批落袋。"
                } else {
                    "Up ${AppFormatting.signedMoney(topWinner.unrealizedPl, currency)} (${AppFormatting.signedPercent(topWinner.unrealizedPlPercent)}) — consider locking in partial gains."
                },
                metricLabel = AppFormatting.signedPercent(topWinner.unrealizedPlPercent, 1),
                ctaTitle = if (isZh) "减仓/平仓" else "Trim",
                destination = trimDestination(topWinner.position),
            )
        }

        val topLoser = parsed
            .filter { (it.unrealizedPlPercent ?: BigDecimal.ZERO) <= BigDecimal("-0.08") && it.unrealizedPl < BigDecimal.ZERO }
            .minByOrNull { it.unrealizedPlPercent ?: BigDecimal.ZERO }
        if (topLoser != null) {
            cards += PortfolioAIActionCard(
                id = "loss-review-${topLoser.symbol}",
                kind = PortfolioAIActionKind.LOSS_REVIEW,
                severity = PortfolioActionSeverity.ATTENTION,
                badge = if (isZh) "回撤复盘" else "Drawdown",
                title = if (isZh) "复核 ${topLoser.symbol} 持仓逻辑" else "Review ${topLoser.symbol} thesis",
                detail = if (isZh) {
                    "当前浮亏 ${AppFormatting.signedMoney(topLoser.unrealizedPl, currency)} (${AppFormatting.signedPercent(topLoser.unrealizedPlPercent)})，建议评估止损或成本线。"
                } else {
                    "Down ${AppFormatting.signedMoney(topLoser.unrealizedPl, currency)} (${AppFormatting.signedPercent(topLoser.unrealizedPlPercent)}) — inspect cost basis and risk."
                },
                metricLabel = AppFormatting.signedPercent(topLoser.unrealizedPlPercent, 1),
                ctaTitle = if (isZh) "查看持仓" else "Inspect",
                destination = PortfolioAIActionDestination.Position(topLoser.symbol),
            )
        }

        if (openOrdersCount > 0) {
            cards += PortfolioAIActionCard(
                id = "open-orders",
                kind = PortfolioAIActionKind.OPEN_ORDERS_REVIEW,
                severity = PortfolioActionSeverity.INSIGHT,
                badge = if (isZh) "挂单提醒" else "Orders",
                title = if (isZh) "$openOrdersCount 笔活跃挂单待成交" else "$openOrdersCount active open orders",
                detail = if (isZh) "检查限价与止损触发价是否符合当前市场波动。" else "Check working limit and stop orders against current market prices.",
                metricLabel = openOrdersCount.toString(),
                ctaTitle = if (isZh) "管理订单" else "Review Orders",
                destination = PortfolioAIActionDestination.Orders,
            )
        }

        if (cashRatio >= BD_ZERO_POINT_THREE_FIVE && cash >= BigDecimal("500")) {
            cards += PortfolioAIActionCard(
                id = "cash-deployment",
                kind = PortfolioAIActionKind.CASH_DEPLOYMENT,
                severity = PortfolioActionSeverity.OPPORTUNITY,
                badge = if (isZh) "闲置现金" else "Cash",
                title = if (isZh) "现金占比达 ${AppFormatting.percent(cashRatio, 0)}" else "${AppFormatting.percent(cashRatio, 0)} cash buffer",
                detail = if (isZh) "当前现金 ${AppFormatting.compactMoney(cash, currency)}，可咨询 AI 制定分批买入计划。" else "${AppFormatting.compactMoney(cash, currency)} in cash — ask AI Copilot for phased deployment ideas.",
                metricLabel = AppFormatting.compactMoney(cash, currency),
                ctaTitle = if (isZh) "咨询 AI" else "Plan",
                destination = PortfolioAIActionDestination.Copilot(
                    if (isZh) "如何合理配置闲置现金？" else "How should I deploy my excess cash?",
                ),
            )
        }

        if (cards.isEmpty()) {
            cards += PortfolioAIActionCard(
                id = "balanced-checkup",
                kind = PortfolioAIActionKind.BALANCED_CHECKUP,
                severity = PortfolioActionSeverity.INSIGHT,
                badge = if (isZh) "洞察" else "Insight",
                title = if (isZh) "组合结构均衡稳健" else "Balanced portfolio structure",
                detail = if (isZh) "集中度、杠杆与流动性均处于健康区间，可随时向 AI 询问优化建议。" else "Concentration, leverage, and liquidity sit within healthy guardrails.",
                metricLabel = "${weightsBySymbol.size}",
                ctaTitle = if (isZh) "向 AI 提问" else "Discuss with AI",
                destination = PortfolioAIActionDestination.Copilot(
                    if (isZh) "帮我诊断当前组合的健康评分与优化空间。" else "Diagnose my portfolio health score and areas to optimize.",
                ),
            )
        }

        return cards.sortedByDescending { it.severity.level }.take(4)
    }

    private fun buildBriefing(
        hasAnyData: Boolean,
        health: PortfolioHealthAssessment,
        attribution: PortfolioAttributionSummary,
        netEquity: BigDecimal,
        openOrdersCount: Int,
        currency: String,
        isZh: Boolean,
    ): PortfolioAIBriefing {
        if (!hasAnyData) {
            return PortfolioAIBriefing(
                headline = if (isZh) "连接或入金后即可开启 AI 组合洞察" else "Connect or fund your portfolio to activate AI insights",
                summary = if (isZh) "加载净值与持仓后将自动生成健康度评分、集中度预警与盈亏归因。" else "Live health scoring, concentration guardrails, and attribution appear automatically once data loads.",
                tags = emptyList(),
            )
        }

        val headline = when (health.grade) {
            PortfolioHealthGrade.STRONG -> if (isZh) "组合结构健康，风险缓冲充足" else "Portfolio structure is healthy and well cushioned"
            PortfolioHealthGrade.BALANCED -> if (isZh) "组合运行平稳，可局部微调优化" else "Portfolio is steady with targeted tuning opportunities"
            PortfolioHealthGrade.CAUTION -> if (isZh) "组合存在集中度或流动性压力" else "Portfolio has concentration or liquidity pressure"
            PortfolioHealthGrade.AT_RISK -> if (isZh) "建议防御性再平衡以降低组合风险" else "Defensive rebalance recommended to reduce risk"
            PortfolioHealthGrade.EMPTY -> if (isZh) "连接或入金后即可开启 AI 组合洞察" else "Connect or fund your portfolio to activate AI insights"
        }

        val parts = mutableListOf<String>()
        parts += if (isZh) "当前净资产 ${AppFormatting.compactMoney(netEquity, currency)}。" else "Net equity stands at ${AppFormatting.compactMoney(netEquity, currency)}."
        health.topHoldingSymbol?.takeIf { health.concentrationRatio > BigDecimal.ZERO }?.let { sym ->
            parts += if (isZh) {
                "$sym 为第一重仓（占比 ${AppFormatting.percent(health.concentrationRatio, 1)}）。"
            } else {
                "$sym leads exposure at ${AppFormatting.percent(health.concentrationRatio, 1)}."
            }
        }
        attribution.topContributors.firstOrNull()?.let { leader ->
            parts += if (isZh) {
                "${leader.symbol} 为第一盈利贡献（${AppFormatting.signedMoney(leader.unrealizedPl, currency)}）。"
            } else {
                "${leader.symbol} is the top P/L driver at ${AppFormatting.signedMoney(leader.unrealizedPl, currency)}."
            }
        }
        attribution.topDetractors.firstOrNull()?.let { laggard ->
            parts += if (isZh) {
                "${laggard.symbol} 为最大拖累（${AppFormatting.signedMoney(laggard.unrealizedPl, currency)}）。"
            } else {
                "${laggard.symbol} is the largest drag at ${AppFormatting.signedMoney(laggard.unrealizedPl, currency)}."
            }
        }
        if (health.isInfiniteLeverage || (health.leverageRatio ?: BigDecimal.ZERO) > BD_ONE_POINT_ONE_FIVE) {
            val levStr = health.formattedLeverage()
            parts += if (isZh) "杠杆率 $levStr，请密切留意保证金安全垫。" else "Leverage stands at $levStr — monitor margin cushion closely."
        }

        val tags = mutableListOf<PortfolioBriefingTag>()
        health.topHoldingSymbol?.takeIf { health.concentrationRatio > BigDecimal.ZERO }?.let { sym ->
            tags += PortfolioBriefingTag(
                id = "top-weight",
                label = "$sym ${AppFormatting.percent(health.concentrationRatio, 1)}",
                tone = if (health.concentrationRatio >= BD_ZERO_POINT_THREE_FIVE) PortfolioTagTone.WARNING else PortfolioTagTone.NEUTRAL,
            )
        }
        val lev = health.leverageRatio
        if (health.isInfiniteLeverage || (lev != null && lev > BD_ONE_POINT_ZERO_FIVE)) {
            tags += PortfolioBriefingTag(
                id = "leverage",
                label = if (isZh) "杠杆 ${health.formattedLeverage()}" else "Lev ${health.formattedLeverage()}",
                tone = if (health.isInfiniteLeverage || (lev != null && lev > BD_ONE_POINT_FOUR)) {
                    PortfolioTagTone.NEGATIVE
                } else {
                    PortfolioTagTone.WARNING
                },
            )
        } else if (health.cashRatio >= BigDecimal.ZERO) {
            tags += PortfolioBriefingTag(
                id = "cash",
                label = if (isZh) "现金 ${AppFormatting.percent(health.cashRatio, 0)}" else "Cash ${AppFormatting.percent(health.cashRatio, 0)}",
                tone = PortfolioTagTone.NEUTRAL,
            )
        }
        health.winRate?.let { wr ->
            tags += PortfolioBriefingTag(
                id = "win-rate",
                label = if (isZh) "胜率 ${AppFormatting.percent(wr, 0)}" else "Win ${AppFormatting.percent(wr, 0)}",
                tone = when {
                    wr >= BigDecimal("0.55") -> PortfolioTagTone.POSITIVE
                    wr <= BD_ZERO_POINT_THREE_FIVE -> PortfolioTagTone.NEGATIVE
                    else -> PortfolioTagTone.NEUTRAL
                },
            )
        }
        if (openOrdersCount > 0) {
            tags += PortfolioBriefingTag(
                id = "open-orders",
                label = if (isZh) "$openOrdersCount 挂单" else "$openOrdersCount Open",
                tone = PortfolioTagTone.BRAND,
            )
        }

        return PortfolioAIBriefing(
            headline = headline,
            summary = parts.joinToString(" "),
            tags = tags,
        )
    }

    private fun buildSuggestedPrompts(
        topConcentration: BigDecimal,
        leverageRatio: BigDecimal?,
        isInfiniteLeverage: Boolean,
        cashRatio: BigDecimal,
        openOrdersCount: Int,
        isZh: Boolean,
    ): List<PortfolioCopilotPrompt> {
        val prompts = mutableListOf<PortfolioCopilotPrompt>()
        prompts += PortfolioCopilotPrompt(
            id = "health-diagnosis",
            title = if (isZh) "诊断健康评分与短板" else "Diagnose my health score",
            prompt = if (isZh) "帮我诊断当前组合的健康评分，哪个单项最需要优化？" else "Why is my health score at this level and what improves it fastest?",
            iconKey = "health",
        )
        if (topConcentration >= QUARTER) {
            prompts += PortfolioCopilotPrompt(
                id = "rebalance-top",
                title = if (isZh) "降低重仓集中度再平衡" else "Rebalance top concentration",
                prompt = if (isZh) "如何降低集中度进行再平衡？" else "How should I rebalance my concentrated top position?",
                iconKey = "rebalance",
            )
        }
        if (isInfiniteLeverage || (leverageRatio != null && leverageRatio > BD_ONE_POINT_ONE_FIVE)) {
            prompts += PortfolioCopilotPrompt(
                id = "margin-check",
                title = if (isZh) "检查保证金与杠杆风险" else "Check margin & leverage risk",
                prompt = if (isZh) "分析我的保证金、现金与杠杆风险缓冲。" else "Analyze my margin, cash buffer, and leverage risk.",
                iconKey = "margin",
            )
        } else if (cashRatio >= QUARTER) {
            prompts += PortfolioCopilotPrompt(
                id = "cash-plan",
                title = if (isZh) "制定现金配置计划" else "Plan idle cash deployment",
                prompt = if (isZh) "我有较多闲置现金，该如何分批建仓？" else "Analyze my cash balance and suggest how to deploy it.",
                iconKey = "cash",
            )
        }
        prompts += PortfolioCopilotPrompt(
            id = "attribution",
            title = if (isZh) "分析盈亏贡献与拖累" else "Analyze winners & drags",
            prompt = if (isZh) "哪些持仓贡献了主要盈利，哪些在拖累收益？" else "Which positions are the biggest winners and drags on my P/L?",
            iconKey = "attribution",
        )
        if (openOrdersCount > 0) {
            prompts += PortfolioCopilotPrompt(
                id = "orders",
                title = if (isZh) "复核当前活跃挂单" else "Review active open orders",
                prompt = if (isZh) "帮我检查当前挂单的委托情况。" else "Summarize my open pending orders and what to watch.",
                iconKey = "orders",
            )
        }
        return prompts.take(4)
    }
}

object PortfolioPerformanceSeries {
    private val IMPLIED_BASE_FLOOR = BigDecimal("0.01")
    private val ZERO_EPSILON = BigDecimal("0.000000001")

    fun ratio(point: PortfolioHistoryPoint): BigDecimal? {
        val pl = point.profitLoss
        val pct = point.profitLossPercent
        val roundedAway = pct != null && pct.compareTo(BigDecimal.ZERO) == 0 &&
            pl != null && pl.compareTo(BigDecimal.ZERO) != 0
        if (pct != null && !roundedAway) {
            return pct
        }
        if (pl != null) {
            val impliedBase = point.equity.subtract(pl)
            if (impliedBase > IMPLIED_BASE_FLOOR) {
                return BigDecimalMath.safeDivide(pl, impliedBase, scale = 8)
            }
            if (pl.abs() <= ZERO_EPSILON) {
                return BigDecimal.ZERO
            }
        }
        return null
    }
}

/**
 * Pure [BigDecimal] port of `PortfolioEquitySeriesNormalizer` (`Models/Portfolio/PortfolioState.swift:151-364`).
 */
object PortfolioEquitySeriesNormalizer {
    private val NY_ZONE: ZoneId = ZoneId.of("America/New_York")
    private val ONE = BigDecimal.ONE
    private val POINT_ZERO_ONE = BigDecimal("0.01")
    private val POINT_ZERO_FIVE = BigDecimal("0.05")
    private val POINT_ONE_FIVE = BigDecimal("0.15")
    private val ZERO_POINT_001 = BigDecimal("0.001")
    private const val SECONDS_PER_DAY = 86_400L

    fun inferredIntradayBaselineOffset(
        history: List<PortfolioHistoryPoint>,
        liveEquity: BigDecimal?,
    ): BigDecimal {
        if (liveEquity == null || liveEquity <= BigDecimal.ZERO || history.isEmpty()) return BigDecimal.ZERO
        val first = history.first()
        val last = history.last()
        val hasVariation = history.any { it.equity.subtract(first.equity).abs() > ZERO_POINT_001 }
        if (!hasVariation) return BigDecimal.ZERO

        val gap = liveEquity.subtract(last.equity)
        val gapThreshold = ONE.max(liveEquity.multiply(POINT_ONE_FIVE))
        if (gap <= gapThreshold) return BigDecimal.ZERO

        val firstPl = first.profitLoss
        val firstOk = if (firstPl != null) {
            first.equity.subtract(firstPl).abs() <= ONE.max(firstPl.abs().multiply(POINT_ZERO_FIVE))
        } else {
            first.equity <= POINT_ZERO_ONE
        }
        if (!firstOk) return BigDecimal.ZERO

        val lastPl = last.profitLoss
        val lastOk = if (lastPl != null) {
            last.equity.subtract(lastPl).abs() <= ONE.max(lastPl.abs().multiply(POINT_ZERO_FIVE))
        } else {
            last.equity.abs() <= POINT_ZERO_ONE
        }
        if (!lastOk) return BigDecimal.ZERO

        return gap
    }

    fun normalize(
        history: List<PortfolioHistoryPoint>,
        account: AlpacaAccount?,
        range: PortfolioHistoryRange,
        nowEpochSeconds: Long = Instant.now().epochSecond,
    ): List<PortfolioHistoryPoint> {
        if (history.isEmpty()) return emptyList()
        val sorted = history.sortedBy { it.timestampEpochSeconds }
        val liveEquity = account?.let { NumberParser.decimal(it.portfolioValue) ?: NumberParser.decimal(it.equity) }
        val lastEquity = account?.lastEquityDecimal

        if (range == PortfolioHistoryRange.ONE_DAY) {
            val offset = inferredIntradayBaselineOffset(sorted, liveEquity)
            if (offset.compareTo(BigDecimal.ZERO) == 0) return sorted
            val adjusted = sorted.map { pt ->
                pt.copy(equity = pt.equity.add(offset))
            }.toMutableList()
            val firstEq = adjusted.first().equity
            if (firstEq > BigDecimal.ZERO) {
                for (i in adjusted.indices) {
                    val p = adjusted[i]
                    if (p.profitLossPercent == null && p.profitLoss != null) {
                        adjusted[i] = p.copy(
                            profitLossPercent = BigDecimalMath.safeDivide(p.profitLoss, firstEq, scale = 8),
                        )
                    }
                }
            }
            return adjusted
        }

        val live = liveEquity ?: return sorted
        val mutable = sorted.toMutableList()
        val lastIdx = mutable.lastIndex
        val lastPoint = mutable[lastIdx]
        val hasMaterialDiff = lastPoint.equity.subtract(live).abs() > POINT_ZERO_ONE

        val isSameNyDay = isSameNyDay(lastPoint.timestampEpochSeconds, nowEpochSeconds)
        if (lastPoint.timestampEpochSeconds >= nowEpochSeconds || (range != PortfolioHistoryRange.ONE_WEEK && isSameNyDay)) {
            mutable[lastIdx] = lastPoint.copy(
                timestampEpochSeconds = maxOf(lastPoint.timestampEpochSeconds, nowEpochSeconds),
                equity = live,
            )
            if (mutable.size >= 2 && hasMaterialDiff && lastEquity != null && lastEquity > BigDecimal.ZERO) {
                val prevIdx = mutable.size - 2
                val prev = mutable[prevIdx]
                if (prev.equity <= POINT_ZERO_ONE && isYesterdayNyDay(prev.timestampEpochSeconds, nowEpochSeconds)) {
                    mutable[prevIdx] = prev.copy(equity = lastEquity)
                }
            }
            return mutable
        }

        val ageSeconds = nowEpochSeconds - lastPoint.timestampEpochSeconds
        if (ageSeconds > 6L * 3600L || hasMaterialDiff) {
            val settledYesterday = lastEquity?.takeIf { it > BigDecimal.ZERO }
            if (mutable.size >= 2 &&
                lastPoint.equity <= POINT_ZERO_ONE &&
                settledYesterday != null &&
                isYesterdayNyDay(lastPoint.timestampEpochSeconds, nowEpochSeconds)
            ) {
                mutable[lastIdx] = lastPoint.copy(equity = settledYesterday)
                mutable.add(
                    PortfolioHistoryPoint(
                        timestampEpochSeconds = nowEpochSeconds,
                        equity = live,
                        profitLoss = BigDecimal.ZERO,
                        profitLossPercent = null,
                    ),
                )
                return mutable
            }

            val stepSec = if (range == PortfolioHistoryRange.ONE_WEEK) SECONDS_PER_DAY else 7L * SECONDS_PER_DAY
            val carryCutoff = nowEpochSeconds - if (settledYesterday != null) 2L * SECONDS_PER_DAY else SECONDS_PER_DAY
            var cursor = lastPoint.timestampEpochSeconds + stepSec
            if (carryCutoff - lastPoint.timestampEpochSeconds > 12L * 3600L) {
                while (cursor <= carryCutoff) {
                    mutable.add(
                        PortfolioHistoryPoint(
                            timestampEpochSeconds = cursor,
                            equity = lastPoint.equity,
                            profitLoss = BigDecimal.ZERO,
                            profitLossPercent = null,
                        ),
                    )
                    cursor += stepSec
                }
            }

            if (settledYesterday != null) {
                val yestEpoch = nowEpochSeconds - SECONDS_PER_DAY
                if (yestEpoch > mutable.last().timestampEpochSeconds) {
                    mutable.add(
                        PortfolioHistoryPoint(
                            timestampEpochSeconds = yestEpoch,
                            equity = settledYesterday,
                            profitLoss = BigDecimal.ZERO,
                            profitLossPercent = null,
                        ),
                    )
                }
            }

            if (nowEpochSeconds > mutable.last().timestampEpochSeconds) {
                mutable.add(
                    PortfolioHistoryPoint(
                        timestampEpochSeconds = nowEpochSeconds,
                        equity = live,
                        profitLoss = BigDecimal.ZERO,
                        profitLossPercent = null,
                    ),
                )
            }
        }
        return mutable
    }

    private fun isSameNyDay(epochA: Long, epochB: Long): Boolean {
        val da = ZonedDateTime.ofInstant(Instant.ofEpochSecond(epochA), NY_ZONE).toLocalDate()
        val db = ZonedDateTime.ofInstant(Instant.ofEpochSecond(epochB), NY_ZONE).toLocalDate()
        return da == db
    }

    private fun isYesterdayNyDay(epochCandidate: Long, nowEpoch: Long): Boolean {
        val dCandidate = ZonedDateTime.ofInstant(Instant.ofEpochSecond(epochCandidate), NY_ZONE).toLocalDate()
        val dYesterday = ZonedDateTime.ofInstant(Instant.ofEpochSecond(nowEpoch), NY_ZONE).toLocalDate().minusDays(1)
        return dCandidate == dYesterday
    }
}
