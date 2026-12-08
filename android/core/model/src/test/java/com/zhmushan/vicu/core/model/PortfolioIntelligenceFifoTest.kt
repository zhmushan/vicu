package com.zhmushan.vicu.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

class PortfolioIntelligenceFifoTest {

    private val nyZone: ZoneId = ZoneId.of("America/New_York")

    private fun makeAccount(
        equity: String,
        lastEquity: String? = null,
        cash: String = "0",
        buyingPower: String = "0",
        longMarketValue: String = "0",
        shortMarketValue: String = "0",
    ): AlpacaAccount = AlpacaAccount(
        id = "acc-1",
        accountNumber = "PA-1",
        status = "ACTIVE",
        currency = "USD",
        buyingPower = buyingPower,
        cash = cash,
        portfolioValue = equity,
        multiplier = "2",
        shortingEnabled = true,
        equity = equity,
        lastEquity = lastEquity ?: equity,
        longMarketValue = longMarketValue,
        shortMarketValue = shortMarketValue,
        optionsApprovedLevel = 2,
        optionsTradingLevel = 2,
    )

    private fun makePosition(
        symbol: String,
        assetClass: String = "us_equity",
        side: String = "long",
        qty: String = "100",
        avgEntryPrice: String = "100",
        currentPrice: String = "120",
        marketValue: String,
        unrealizedPl: String,
        unrealizedPlpc: String,
    ): AlpacaPosition = AlpacaPosition(
        assetId = "asset-$symbol",
        symbol = symbol,
        exchange = "NASDAQ",
        assetClass = assetClass,
        assetMarginable = true,
        quantity = qty,
        quantityAvailable = qty,
        averageEntryPrice = avgEntryPrice,
        side = side,
        marketValue = marketValue,
        costBasis = "10000",
        unrealizedPl = unrealizedPl,
        unrealizedPlpc = unrealizedPlpc,
        currentPrice = currentPrice,
    )

    private fun makeOrder(
        id: String,
        symbol: String = "AAPL",
        assetClass: String = "us_equity",
        side: String,
        positionIntent: String? = null,
        status: String = "filled",
        quantity: String? = null,
        filledQuantity: String = "0",
        filledAveragePrice: String? = null,
        limitPrice: String? = null,
        filledAt: String? = null,
    ): AlpacaOrder = AlpacaOrder(
        id = id,
        createdAt = filledAt,
        updatedAt = filledAt,
        submittedAt = filledAt,
        filledAt = filledAt,
        symbol = symbol,
        assetClass = assetClass,
        quantity = quantity ?: filledQuantity,
        filledQuantity = filledQuantity,
        filledAveragePrice = filledAveragePrice,
        orderType = if (limitPrice == null) "market" else "limit",
        side = side,
        type = if (limitPrice == null) "market" else "limit",
        positionIntent = positionIntent,
        timeInForce = "day",
        limitPrice = limitPrice,
        status = status,
        extendedHours = false,
    )

    @Test
    fun `empty portfolio returns empty grade and safe zeros`() {
        val snap = LocalPortfolioIntelligenceEngine.analyzeSync(
            account = null,
            positions = emptyList(),
            orders = emptyList(),
            history = emptyList(),
            isChineseLocale = false,
        )
        assertEquals(PortfolioHealthGrade.EMPTY, snap.health.grade)
        assertEquals(0, snap.health.score)
        assertTrue(snap.actions.isEmpty())
        assertTrue(snap.allocation.segments.isEmpty())
        assertEquals(0, snap.openOrdersCount)
    }

    @Test
    fun `leveraged concentrated portfolio triggers critical margin and concentration actions`() {
        val account = makeAccount(
            equity = "100000",
            cash = "-80000",
            buyingPower = "0",
            longMarketValue = "180000",
        )
        val positions = listOf(
            makePosition("NVDA", marketValue = "120000", unrealizedPl = "24000", unrealizedPlpc = "0.25"),
            makePosition("TSLA", marketValue = "60000", unrealizedPl = "-9000", unrealizedPlpc = "-0.13"),
        )
        val snap = LocalPortfolioIntelligenceEngine.analyzeSync(
            account = account,
            positions = positions,
        )
        assertTrue(snap.health.score < 60)
        assertTrue((snap.health.leverageRatio ?: BigDecimal.ZERO) > BigDecimal("1.7"))
        assertEquals("NVDA", snap.health.topHoldingSymbol)
        assertEquals(0.6667, snap.health.concentrationRatio.toDouble(), 0.001)
        val kinds = snap.actions.map { it.kind }
        assertTrue(PortfolioAIActionKind.MARGIN_PRESSURE in kinds)
        assertTrue(PortfolioAIActionKind.CONCENTRATION_RISK in kinds)
        assertTrue(PortfolioAIActionKind.TAKE_PROFIT in kinds)
        assertTrue(PortfolioAIActionKind.LOSS_REVIEW in kinds)
        assertEquals(PortfolioActionSeverity.CRITICAL, snap.actions.first().severity)
    }

    @Test
    fun `balanced portfolio produces high health score and allocation segments`() {
        val account = makeAccount(
            equity = "100000",
            cash = "15000",
            buyingPower = "15000",
            longMarketValue = "85000",
        )
        val positions = listOf(
            makePosition("AAPL", marketValue = "20000", unrealizedPl = "1200", unrealizedPlpc = "0.06"),
            makePosition("MSFT", marketValue = "20000", unrealizedPl = "900", unrealizedPlpc = "0.047"),
            makePosition("VOO", assetClass = "us_equity", marketValue = "25000", unrealizedPl = "1500", unrealizedPlpc = "0.063"),
            makePosition("QQQ", assetClass = "us_equity", marketValue = "20000", unrealizedPl = "800", unrealizedPlpc = "0.041"),
        )
        val now = 1_775_141_100L
        val history = listOf(
            PortfolioHistoryPoint(now - 86_400L, BigDecimal("96000"), BigDecimal("0"), BigDecimal("0")),
            PortfolioHistoryPoint(now, BigDecimal("100000"), BigDecimal("4000"), BigDecimal("0.0416")),
        )
        val snap = LocalPortfolioIntelligenceEngine.analyzeSync(
            account = account,
            positions = positions,
            history = history,
            nowEpochSeconds = now,
        )
        assertTrue(snap.health.score >= 75)
        assertTrue(snap.health.grade == PortfolioHealthGrade.STRONG || snap.health.grade == PortfolioHealthGrade.BALANCED)
        assertEquals("VOO", snap.attribution.topContributors.firstOrNull()?.symbol)
        assertTrue(snap.attribution.topDetractors.isEmpty())
        val cats = snap.allocation.segments.map { it.category }.toSet()
        assertEquals(setOf(PortfolioAllocationCategory.STOCKS, PortfolioAllocationCategory.ETFS, PortfolioAllocationCategory.CASH), cats)
        val weightSum = snap.allocation.segments.fold(BigDecimal.ZERO) { a, s -> a.add(s.weight) }
        assertEquals(1.0, weightSum.toDouble(), 0.001)
    }

    @Test
    fun `copilot routes ticker rebalance and Chinese queries`() {
        val account = makeAccount(equity = "50000", cash = "5000", buyingPower = "10000", longMarketValue = "45000")
        val positions = listOf(
            makePosition("AAPL", marketValue = "30000", unrealizedPl = "4500", unrealizedPlpc = "0.176"),
            makePosition("SPY", marketValue = "15000", unrealizedPl = "-600", unrealizedPlpc = "-0.038"),
        )
        val snapZh = LocalPortfolioIntelligenceEngine.analyzeSync(account, positions, isChineseLocale = true)

        val tickerReply = LocalPortfolioIntelligenceEngine.respond(
            query = "帮我看看 AAPL 持仓怎么样",
            account = account,
            positions = positions,
            orders = emptyList(),
            snapshot = snapZh,
            isChineseLocale = true,
        )
        assertEquals(PortfolioCopilotRole.ASSISTANT, tickerReply.role)
        assertEquals(PortfolioAIActionDestination.Position("AAPL"), tickerReply.destination)
        assertTrue(tickerReply.text.contains("AAPL"))

        val rebalanceReply = LocalPortfolioIntelligenceEngine.respond(
            query = "如何降低集中度进行再平衡？",
            account = account,
            positions = positions,
            orders = emptyList(),
            snapshot = snapZh,
            isChineseLocale = true,
        )
        assertEquals(PortfolioAIActionDestination.Trade("AAPL", OrderSide.SELL), rebalanceReply.destination)
        assertTrue(rebalanceReply.highlights.isNotEmpty())

        val marginReply = LocalPortfolioIntelligenceEngine.respond(
            query = "Analyze my margin and cash buffer",
            account = account,
            positions = positions,
            orders = emptyList(),
            snapshot = snapZh,
            isChineseLocale = false,
        )
        assertEquals(PortfolioAIActionDestination.Account, marginReply.destination)
    }

    @Test
    fun `wipeout preserves full drawdown and infinite leverage risk`() {
        val account = makeAccount(
            equity = "0",
            cash = "6000",
            buyingPower = "0",
            shortMarketValue = "-6000",
        )
        val positions = listOf(
            makePosition("NVDA", side = "short", qty = "-50", marketValue = "-6000", unrealizedPl = "-1000", unrealizedPlpc = "-0.20"),
        )
        val now = 1_775_141_100L
        val history = listOf(
            PortfolioHistoryPoint(now - 3600L, BigDecimal("1000"), BigDecimal.ZERO, BigDecimal.ZERO),
            PortfolioHistoryPoint(now, BigDecimal.ZERO, BigDecimal("-1000"), BigDecimal("-1")),
        )
        val snap = LocalPortfolioIntelligenceEngine.analyzeSync(account, positions, history = history, nowEpochSeconds = now)
        assertEquals(1.0, snap.health.maxDrawdown!!.toDouble(), 0.0001)
        assertTrue(snap.health.isInfiniteLeverage)
        assertTrue(snap.actions.any { it.kind == PortfolioAIActionKind.MARGIN_PRESSURE && it.severity == PortfolioActionSeverity.CRITICAL })
    }

    @Test
    fun `rebalance uses closing side and exact post-sale weight trim for short equity and options`() {
        val cases = listOf(
            Triple("NVDA", "us_equity", "short") to PortfolioAIActionDestination.Trade("NVDA", OrderSide.BUY),
            Triple("NVDA261218C00140000", "us_option", "long") to
                PortfolioAIActionDestination.CloseOption("NVDA261218C00140000", OrderPositionIntent.SELL_TO_CLOSE),
            Triple("NVDA261218C00140000", "us_option", "short") to
                PortfolioAIActionDestination.CloseOption("NVDA261218C00140000", OrderPositionIntent.BUY_TO_CLOSE),
        )
        for ((spec, expectedDest) in cases) {
            val (sym, assetClass, side) = spec
            val account = makeAccount(equity = "10000", cash = "0", buyingPower = "5000", longMarketValue = "10000")
            val signedMv = if (side == "short") "-6000" else "6000"
            val signedQty = if (side == "short") "-50" else "50"
            val targetPos = makePosition(
                symbol = sym,
                assetClass = assetClass,
                side = side,
                qty = signedQty,
                marketValue = signedMv,
                unrealizedPl = "1000",
                unrealizedPlpc = "0.20",
            )
            val spyPos = makePosition("SPY", marketValue = "4000", unrealizedPl = "100", unrealizedPlpc = "0.025")
            val positions = listOf(targetPos, spyPos)
            val snap = LocalPortfolioIntelligenceEngine.analyzeSync(account, positions, isChineseLocale = false)

            val rebalancePrompt = snap.suggestedPrompts.firstOrNull { it.id == "rebalance-top" }
            assertNotNull("Expected rebalance-top prompt for $sym/$side", rebalancePrompt)

            val reply = LocalPortfolioIntelligenceEngine.respond(
                query = rebalancePrompt!!.prompt,
                account = account,
                positions = positions,
                orders = emptyList(),
                snapshot = snap,
                isChineseLocale = false,
            )
            assertEquals(expectedDest, reply.destination)
            // (6000 - 0.25 * 10000) / 0.75 = 4666.67 -> $4,666.67
            assertTrue("Expected $4,666.67 trim in '${reply.text}'", reply.text.contains("$4,666.67"))

            val takeProfit = snap.actions.firstOrNull { it.kind == PortfolioAIActionKind.TAKE_PROFIT }
            assertEquals(expectedDest, takeProfit?.destination)
        }
    }

    @Test
    fun `intraday zero-based P&L shifted history reconstructs true account equity and normal equity is not shifted`() {
        val now = 1_775_141_100L
        val zeroBased = listOf(
            PortfolioHistoryPoint(now - 600, BigDecimal.ZERO, BigDecimal.ZERO, null),
            PortfolioHistoryPoint(now - 300, BigDecimal("-20"), BigDecimal("-20"), null),
            PortfolioHistoryPoint(now, BigDecimal("215.93"), BigDecimal("215.93"), null),
        )
        val accZero = makeAccount(equity = "5220.04")
        val normalized = PortfolioEquitySeriesNormalizer.normalize(zeroBased, accZero, PortfolioHistoryRange.ONE_DAY, now)
        assertEquals(3, normalized.size)
        assertEquals(5004.11, normalized[0].equity.toDouble(), 0.01)
        assertEquals(4984.11, normalized[1].equity.toDouble(), 0.01)
        assertEquals(5220.04, normalized[2].equity.toDouble(), 0.01)
        assertEquals(215.93, normalized[2].profitLoss!!.toDouble(), 0.01)
        assertEquals(215.93 / 5004.11, normalized[2].profitLossPercent!!.toDouble(), 0.0001)

        val normalAccount = makeAccount(equity = "116173.01")
        val normalHistory = listOf(
            PortfolioHistoryPoint(now - 300, BigDecimal("116179.37"), null, null),
            PortfolioHistoryPoint(now, BigDecimal("116173.01"), null, null),
        )
        val untouched = PortfolioEquitySeriesNormalizer.normalize(normalHistory, normalAccount, PortfolioHistoryRange.ONE_DAY, now)
        assertEquals(116179.37, untouched[0].equity.toDouble(), 0.01)
        assertEquals(116173.01, untouched[1].equity.toDouble(), 0.01)
    }

    @Test
    fun `same-day bar updates in place without double counting profitLoss and performance ratio resolves fallback`() {
        val bar1 = ZonedDateTime.of(2026, 11, 24, 16, 0, 0, 0, nyZone).toEpochSecond()
        val bar2 = ZonedDateTime.of(2026, 11, 25, 0, 0, 0, 0, nyZone).toEpochSecond()
        val now = ZonedDateTime.of(2026, 11, 25, 14, 0, 0, 0, nyZone).toEpochSecond()
        val account = makeAccount(equity = "106050", lastEquity = "105000")
        val history = listOf(
            PortfolioHistoryPoint(bar1, BigDecimal("105000"), BigDecimal("5000"), BigDecimal("0.05")),
            PortfolioHistoryPoint(bar2, BigDecimal("105500"), BigDecimal("5500"), BigDecimal("0.055")),
        )
        val norm = PortfolioEquitySeriesNormalizer.normalize(history, account, PortfolioHistoryRange.YEAR_TO_DATE, now)
        assertEquals(2, norm.size)
        assertEquals(106050.0, norm[1].equity.toDouble(), 0.01)
        assertEquals(5500.0, norm[1].profitLoss!!.toDouble(), 0.01)
        assertEquals(0.055, norm[1].profitLossPercent!!.toDouble(), 0.0001)

        assertEquals(0.0778, PortfolioPerformanceSeries.ratio(PortfolioHistoryPoint(now, BigDecimal("5523.15"), BigDecimal("399.54"), BigDecimal("0.0778")))!!.toDouble(), 0.0001)
        assertEquals(0.10, PortfolioPerformanceSeries.ratio(PortfolioHistoryPoint(now, BigDecimal("5500"), BigDecimal("500"), null))!!.toDouble(), 0.0001)
        assertEquals(0.0, PortfolioPerformanceSeries.ratio(PortfolioHistoryPoint(now, BigDecimal.ZERO, BigDecimal.ZERO, null))!!.toDouble(), 0.0001)
        assertNull(PortfolioPerformanceSeries.ratio(PortfolioHistoryPoint(now, BigDecimal("5500"), null, null)))
    }

    @Test
    fun `FIFO realized PL across multiple buy lots ignores live price and resolves mixed lots`() {
        val buy1 = makeOrder("buy-1", side = "buy", positionIntent = "buy_to_open", filledQuantity = "5", filledAveragePrice = "180.00", filledAt = "2026-10-01T14:30:00Z")
        val buy2 = makeOrder("buy-2", side = "buy", positionIntent = "buy_to_open", filledQuantity = "5", filledAveragePrice = "190.00", filledAt = "2026-10-02T14:30:00Z")
        val sell = makeOrder("sell-1", side = "sell", positionIntent = "sell_to_close", filledQuantity = "8", filledAveragePrice = "200.00", filledAt = "2026-10-05T15:00:00Z")
        val history = listOf(sell, buy2, buy1) // Unsorted intentionally

        val sellSnap = FifoPerformanceEngine.resolve(sell, history, currentPrice = BigDecimal("999"), currentPositionQuantity = BigDecimal("2"))
        assertTrue(sellSnap is OrderPerformanceSnapshot.Realized)
        val sellMetrics = (sellSnap as OrderPerformanceSnapshot.Realized).metrics
        assertFalse(sellMetrics.isShort)
        assertEquals(0, BigDecimal("8").compareTo(sellMetrics.matchedQuantity))
        assertEquals(0, BigDecimal("183.75").compareTo(sellMetrics.avgEntryPrice))
        assertEquals(0, BigDecimal("200").compareTo(sellMetrics.avgExitPrice))
        assertEquals(0, BigDecimal("130").compareTo(sellMetrics.pnlAmount))
        assertEquals(130.0 / 1470.0, sellMetrics.pnlPercent.toDouble(), 0.0001)

        val buy1Snap = FifoPerformanceEngine.resolve(buy1, history, currentPrice = BigDecimal("999"), currentPositionQuantity = BigDecimal("2"))
        assertTrue(buy1Snap is OrderPerformanceSnapshot.Realized)
        val buy1Metrics = (buy1Snap as OrderPerformanceSnapshot.Realized).metrics
        assertEquals(0, BigDecimal("100").compareTo(buy1Metrics.pnlAmount))
        assertEquals(100.0 / 900.0, buy1Metrics.pnlPercent.toDouble(), 0.0001)

        val buy2Snap = FifoPerformanceEngine.resolve(buy2, history, currentPrice = BigDecimal("205"), currentPositionQuantity = BigDecimal("2"))
        assertTrue(buy2Snap is OrderPerformanceSnapshot.Mixed)
        val mixed = buy2Snap as OrderPerformanceSnapshot.Mixed
        assertEquals(0, BigDecimal("3").compareTo(mixed.realized.matchedQuantity))
        assertEquals(0, BigDecimal("30").compareTo(mixed.realized.pnlAmount))
        assertEquals(0, BigDecimal("2").compareTo(mixed.unrealized!!.openQuantity))
        assertEquals(0, BigDecimal("30").compareTo(mixed.unrealized.pnlAmount))
        assertEquals(0, BigDecimal("410").compareTo(mixed.unrealized.marketValue))
    }

    @Test
    fun `FIFO handles open buy short open cover and option 100x contract multiplier`() {
        val openBuy = makeOrder("buy-open", side = "buy", positionIntent = "buy_to_open", filledQuantity = "10", filledAveragePrice = "100.00", filledAt = "2026-10-10T15:00:00Z")
        val openBuySnap = FifoPerformanceEngine.resolve(openBuy, listOf(openBuy), currentPrice = BigDecimal("112"), currentPositionQuantity = BigDecimal("10"))
        assertTrue(openBuySnap is OrderPerformanceSnapshot.Unrealized)
        val openBuyM = (openBuySnap as OrderPerformanceSnapshot.Unrealized).metrics
        assertEquals(0, BigDecimal("120").compareTo(openBuyM.pnlAmount))
        assertEquals(0.12, openBuyM.pnlPercent.toDouble(), 0.0001)
        assertEquals(0, BigDecimal("1120").compareTo(openBuyM.marketValue))

        // Short open & cover
        val shortOpen = makeOrder("short-1", side = "sell", positionIntent = "sell_to_open", filledQuantity = "10", filledAveragePrice = "100.00", filledAt = "2026-10-01T15:00:00Z")
        val shortUnrealized = FifoPerformanceEngine.resolve(shortOpen, listOf(shortOpen), currentPrice = BigDecimal("92"), currentPositionQuantity = BigDecimal("-10"))
        assertTrue((shortUnrealized as OrderPerformanceSnapshot.Unrealized).metrics.isShort)
        assertEquals(0, BigDecimal("80").compareTo(shortUnrealized.metrics.pnlAmount))

        val cover = makeOrder("cover-1", side = "buy", positionIntent = "buy_to_close", filledQuantity = "10", filledAveragePrice = "90.00", filledAt = "2026-10-02T15:00:00Z")
        val coverSnap = FifoPerformanceEngine.resolve(cover, listOf(shortOpen, cover), currentPrice = BigDecimal("150"), currentPositionQuantity = BigDecimal.ZERO)
        val coverM = (coverSnap as OrderPerformanceSnapshot.Realized).metrics
        assertTrue(coverM.isShort)
        assertEquals(0, BigDecimal("100").compareTo(coverM.pnlAmount))
        assertEquals(0.10, coverM.pnlPercent.toDouble(), 0.0001)

        // Option 100x multiplier: (5.50 - 4.00) * 2 * 100 = +$300, cost $800 (+37.5%), notional $1,100
        val optBuy = makeOrder("opt-buy", symbol = "NVDA261218C00140000", assetClass = "us_option", side = "buy", positionIntent = "buy_to_open", filledQuantity = "2", filledAveragePrice = "4.00", filledAt = "2026-10-01T15:00:00Z")
        val optSell = makeOrder("opt-sell", symbol = "NVDA261218C00140000", assetClass = "us_option", side = "sell", positionIntent = "sell_to_close", filledQuantity = "2", filledAveragePrice = "5.50", filledAt = "2026-10-03T15:00:00Z")
        val optSnap = FifoPerformanceEngine.resolve(optSell, listOf(optBuy, optSell), currentPrice = BigDecimal("2"), currentPositionQuantity = BigDecimal.ZERO)
        val optM = (optSnap as OrderPerformanceSnapshot.Realized).metrics
        assertEquals(0, BigDecimal("300").compareTo(optM.pnlAmount))
        assertEquals(0.375, optM.pnlPercent.toDouble(), 0.0001)
        assertEquals(0, BigDecimal("1100").compareTo(optM.filledNotional))

        val symSummary = FifoPerformanceEngine.summarizeSymbol("NVDA261218C00140000", listOf(optBuy, optSell), currentPrice = BigDecimal("2"), currentPositionQuantity = BigDecimal.ZERO)
        assertTrue(symSummary.isOption)
        assertEquals(0, BigDecimal("300.00").compareTo(symSummary.totalRealizedPnl))
    }

    @Test
    fun `FIFO truncated history unknown-lot seeding orphan sell zero position and open gap behave accurately`() {
        val windowBuy = makeOrder("wb", side = "buy", positionIntent = "buy_to_open", filledQuantity = "5", filledAveragePrice = "200.00", filledAt = "2026-10-01T15:00:00Z")
        val windowSell = makeOrder("ws", side = "sell", positionIntent = "sell_to_close", filledQuantity = "12", filledAveragePrice = "210.00", filledAt = "2026-10-02T15:00:00Z")
        val truncSell = FifoPerformanceEngine.resolve(
            order = windowSell,
            symbolOrders = listOf(windowBuy, windowSell),
            currentPrice = BigDecimal("220"),
            currentPositionQuantity = BigDecimal("3"),
            historyMayBeTruncated = true,
        ) as OrderPerformanceSnapshot.Realized
        assertEquals(0, BigDecimal("2").compareTo(truncSell.metrics.matchedQuantity))
        assertEquals(0, BigDecimal("20").compareTo(truncSell.metrics.pnlAmount))

        val truncBuy = FifoPerformanceEngine.resolve(
            order = windowBuy,
            symbolOrders = listOf(windowBuy, windowSell),
            currentPrice = BigDecimal("220"),
            currentPositionQuantity = BigDecimal("3"),
            historyMayBeTruncated = true,
        ) as OrderPerformanceSnapshot.Mixed
        assertEquals(0, BigDecimal("20").compareTo(truncBuy.realized.pnlAmount))
        assertEquals(0, BigDecimal("60").compareTo(truncBuy.unrealized!!.pnlAmount))

        // Without live position, truncated history cannot anchor
        assertNull(
            FifoPerformanceEngine.resolve(
                order = windowSell,
                symbolOrders = listOf(windowBuy, windowSell),
                currentPrice = BigDecimal("220"),
                currentPositionQuantity = null,
                historyMayBeTruncated = true,
            ),
        )

        // Orphan sell never fabricates P&L or corrupts later buy
        val orphanSell = makeOrder("old-s", side = "sell", positionIntent = "sell_to_close", filledQuantity = "10", filledAveragePrice = "150.00", filledAt = "2026-09-01T15:00:00Z")
        val laterBuy = makeOrder("new-b", side = "buy", positionIntent = "buy_to_open", filledQuantity = "10", filledAveragePrice = "200.00", filledAt = "2026-10-01T15:00:00Z")
        assertNull(FifoPerformanceEngine.resolve(orphanSell, listOf(orphanSell, laterBuy), BigDecimal("210"), BigDecimal("10")))
        val laterSnap = FifoPerformanceEngine.resolve(laterBuy, listOf(orphanSell, laterBuy), BigDecimal("210"), BigDecimal("10")) as OrderPerformanceSnapshot.Unrealized
        assertEquals(0, BigDecimal("100").compareTo(laterSnap.metrics.pnlAmount))

        // Old buy with zero live position does not show phantom unrealized P&L
        val oldBuy = makeOrder("stale-b", side = "buy", positionIntent = "buy_to_open", filledQuantity = "10", filledAveragePrice = "100.00", filledAt = "2025-01-10T15:00:00Z")
        assertNull(FifoPerformanceEngine.resolve(oldBuy, listOf(oldBuy), BigDecimal("150"), BigDecimal.ZERO))

        // Working limit order shows OpenPriceGap
        val workingLimit = makeOrder("open-l", side = "buy", status = "accepted", quantity = "5", filledQuantity = "0", filledAveragePrice = null, limitPrice = "100.00")
        val gapSnap = FifoPerformanceEngine.resolve(workingLimit, listOf(workingLimit), currentPrice = BigDecimal("105")) as OrderPerformanceSnapshot.OpenPriceGap
        assertTrue(gapSnap.isLimit)
        assertEquals(0.05, gapSnap.gapPercent.toDouble(), 0.0001)
    }

    @Test
    fun `OCC contract descriptor parsing DTE ITM and StockInsight keyLevels work accurately`() {
        val call = OptionContractDescriptor.parse("NVDA261218C00140000")
        assertEquals("NVDA", call.underlyingSymbol)
        assertEquals(AlpacaOptionContractType.CALL, call.type)
        assertEquals("2026-12-18", call.expiration?.id)
        assertEquals(0, BigDecimal("140").compareTo(call.strike!!))
        assertTrue(call.isInTheMoney(BigDecimal("142.50")) == true)
        assertFalse(call.isInTheMoney(BigDecimal("138.00")) == true)
        assertEquals("10D", call.dteText(Instant.parse("2026-12-08T15:00:00Z")))

        val put = OptionContractDescriptor.parse("AAPL260619P00240500")
        assertEquals("AAPL", put.underlyingSymbol)
        assertEquals(AlpacaOptionContractType.PUT, put.type)
        assertEquals(0, BigDecimal("240.5").compareTo(put.strike!!))
        assertTrue(put.isInTheMoney(BigDecimal("235.00")) == true)
        assertEquals("$240.50", put.strikeText)

        val metrics = StockInsightMetrics(
            price = BigDecimal("150.00"),
            high60d = BigDecimal("165.00"),
            high20d = BigDecimal("161.00"),
            ma50 = BigDecimal("142.10"),
            ma20 = BigDecimal("148.50"),
            low20d = BigDecimal("140.00"),
            low60d = BigDecimal("130.00"),
        )
        val ladder = metrics.keyLevels(perSide = 2)
        assertEquals(
            listOf(
                StockInsightLevelKind.HIGH_60D,
                StockInsightLevelKind.HIGH_20D,
                StockInsightLevelKind.PRICE,
                StockInsightLevelKind.MA20,
                StockInsightLevelKind.MA50,
            ),
            ladder.map { it.kind },
        )
        assertNull(ladder.first { it.kind == StockInsightLevelKind.PRICE }.distanceFraction)
    }
}
