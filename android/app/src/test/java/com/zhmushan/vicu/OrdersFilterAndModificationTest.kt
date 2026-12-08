package com.zhmushan.vicu

import android.content.res.Resources
import com.zhmushan.vicu.core.model.AlpacaDateParser
import com.zhmushan.vicu.core.model.AlpacaOrder
import com.zhmushan.vicu.core.model.AlpacaReplaceOrderRequest
import com.zhmushan.vicu.core.model.AlpacaTradeUpdateType
import com.zhmushan.vicu.core.model.AssetChartRange
import com.zhmushan.vicu.core.model.FifoPerformanceEngine
import com.zhmushan.vicu.core.model.OrderDraft
import com.zhmushan.vicu.core.model.OrderPerformanceSnapshot
import com.zhmushan.vicu.core.model.OrderPositionIntent
import com.zhmushan.vicu.core.model.OrderSide
import com.zhmushan.vicu.core.model.OrderType
import com.zhmushan.vicu.core.model.TimeInForce
import com.zhmushan.vicu.feature.asset.assetChartAxisPattern
import com.zhmushan.vicu.feature.asset.assetChartScrubPattern
import com.zhmushan.vicu.feature.orders.OrderDisplayFormatters
import com.zhmushan.vicu.feature.orders.OrderModificationDraft
import com.zhmushan.vicu.feature.orders.OrderModificationError
import com.zhmushan.vicu.feature.orders.OrderPerformanceCalculator
import com.zhmushan.vicu.feature.orders.OrdersFilterCriteria
import com.zhmushan.vicu.feature.orders.OrdersSideFilter
import com.zhmushan.vicu.feature.orders.OrdersStatusTab
import com.zhmushan.vicu.feature.orders.OrdersTimeRange
import com.zhmushan.vicu.feature.orders.OrdersTypeFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant

class OrdersFilterAndModificationTest {

    private val anchorNow = Instant.parse("2026-12-08T14:00:00Z")

    private fun sampleOrders(): List<AlpacaOrder> =
        DemoPortfolioFixture.buildRecentOrders(anchorNow)

    @Test
    fun `OrdersFilterCriteria accurately filters status side type time range and search query`() {
        val orders = sampleOrders()
        val nowMs = anchorNow.toEpochMilli()

        val counts = OrdersFilterCriteria.countByTab(orders)
        assertEquals(3, counts[OrdersStatusTab.OPEN])
        assertEquals(3, counts[OrdersStatusTab.FILLED])
        assertEquals(4, counts[OrdersStatusTab.CLOSED])
        assertEquals(7, counts[OrdersStatusTab.ALL])

        val openSellStopLimit = OrdersFilterCriteria(
            statusTab = OrdersStatusTab.OPEN,
            sideFilter = OrdersSideFilter.SELL,
            typeFilter = OrdersTypeFilter.STOP_LIMIT,
        )
        assertEquals(listOf("demo-order-3"), orders.filter { openSellStopLimit.matches(it, nowMs) }.map { it.id })
        assertEquals(2, openSellStopLimit.activeAdvancedFilterCount)

        val lastWeekAll = OrdersFilterCriteria(timeRange = OrdersTimeRange.LAST_WEEK)
        val recentIds = orders.filter { lastWeekAll.matches(it, nowMs) }.map { it.id }
        assertTrue(recentIds.contains("demo-order-1"))
        // demo-order-7 is 18 days old -> excluded from LAST_WEEK but included in LAST_MONTH
        assertFalse(recentIds.contains("demo-order-7"))
        val lastMonthAll = OrdersFilterCriteria(timeRange = OrdersTimeRange.LAST_MONTH)
        assertTrue(orders.filter { lastMonthAll.matches(it, nowMs) }.any { it.id == "demo-order-7" })

        val searchClientId = OrdersFilterCriteria(query = "tsla-003")
        assertEquals(listOf("demo-order-3"), orders.filter { searchClientId.matches(it, nowMs) }.map { it.id })
    }

    @Test
    fun `OrderModificationDraft validates precision filled quantity floor GTC whole shares and emits diffs`() {
        val partialLimitOrder = AlpacaOrder(
            id = "ord-partial",
            symbol = "MSFT",
            side = "buy",
            type = "limit",
            timeInForce = "gtc",
            quantity = "12",
            filledQuantity = "5",
            limitPrice = "439.50",
            status = "partially_filled",
        )

        var draft = OrderModificationDraft.fromOrder(partialLimitOrder)
        assertEquals(OrderModificationError.NO_CHANGES, draft.validate())
        assertTrue(draft.supportsLimitPrice)
        assertFalse(draft.supportsStopPrice)

        // Sub-cent price precision above $1 fails increment check
        draft = draft.copy(limitPriceText = "439.123")
        assertEquals(OrderModificationError.INVALID_PRICE_INCREMENT, draft.validate())

        // Reducing quantity <= already filled quantity fails
        draft = draft.copy(limitPriceText = "439.50", quantityText = "5")
        assertEquals(OrderModificationError.QUANTITY_BELOW_FILLED, draft.validate())

        // Fractional qty with GTC fails
        draft = draft.copy(quantityText = "8.5")
        assertEquals(OrderModificationError.GTC_REQUIRES_WHOLE_SHARES, draft.validate())

        // Valid modification via stepper & quantity increase
        draft = OrderModificationDraft.fromOrder(partialLimitOrder)
            .stepLimitPrice(-5)
            .copy(quantityText = "15")
        assertNull(draft.validate())
        val req = draft.toReplaceRequest(clientOrderId = "cid-rep-1")
        assertNotNull(req)
        assertEquals("439.45", req?.limitPrice)
        assertEquals("15", req?.qty)
        assertNull(req?.timeInForce) // unchanged TIF omitted
        assertEquals("cid-rep-1", req?.clientOrderId)
    }

    @Test
    fun `DemoTradingEngine simulates market fill limit open replace chain and cancellation events`() {
        val account = DemoPortfolioFixture.account
        val positions = DemoPortfolioFixture.positions
        val orders = sampleOrders()
        val activities = DemoPortfolioFixture.accountActivities

        // 1. Market Buy AAPL 2 shares @ 240 -> fills immediately, updates portfolio cash & emits FILL
        val marketResult = DemoTradingEngine.submitOrder(
            originalOrderType = OrderType.MARKET,
            wireDraft = OrderDraft(symbol = "AAPL", side = OrderSide.BUY, quantityText = "2"),
            clientOrderId = "demo-cid-mkt",
            referencePrice = BigDecimal("240.00"),
            account = account,
            positions = positions,
            orders = orders,
            activities = activities,
            now = anchorNow,
        )
        assertEquals("filled", marketResult.order.status)
        assertEquals("240", marketResult.order.filledAveragePrice)
        assertEquals(AlpacaTradeUpdateType.FILL, marketResult.events.single().eventType)
        val aaplPos = marketResult.positions.first { it.symbol == "AAPL" }
        assertEquals(BigDecimal("107.5"), BigDecimal(aaplPos.quantity!!))
        assertTrue(BigDecimal(marketResult.account.cash!!) < BigDecimal(account.cash!!))

        // 2. Limit order -> accepted open + NEW event
        val limitResult = DemoTradingEngine.submitOrder(
            originalOrderType = OrderType.LIMIT,
            wireDraft = OrderDraft(
                symbol = "NVDA",
                side = OrderSide.BUY,
                orderType = OrderType.LIMIT,
                quantityText = "4",
                limitPriceText = "135.00",
            ),
            clientOrderId = "demo-cid-lmt",
            referencePrice = BigDecimal("142.50"),
            account = marketResult.account,
            positions = marketResult.positions,
            orders = marketResult.orders,
            activities = marketResult.activities,
            now = anchorNow.plusSeconds(10),
        )
        assertEquals("accepted", limitResult.order.status)
        assertEquals(AlpacaTradeUpdateType.NEW, limitResult.events.single().eventType)

        // 3. Replace limit price -> old marked replaced, new accepted, emits REPLACED + NEW
        val replaceResult = DemoTradingEngine.replaceOrder(
            order = limitResult.order,
            request = AlpacaReplaceOrderRequest.modify(limitPrice = "136.25", timeInForce = TimeInForce.GTC),
            account = limitResult.account,
            positions = limitResult.positions,
            orders = limitResult.orders,
            activities = limitResult.activities,
            now = anchorNow.plusSeconds(20),
        )
        assertEquals("accepted", replaceResult.order.status)
        assertEquals("136.25", replaceResult.order.limitPrice)
        assertEquals(limitResult.order.id, replaceResult.order.replaces)
        val oldSuperseded = replaceResult.orders.first { it.id == limitResult.order.id }
        assertEquals("replaced", oldSuperseded.status)
        assertEquals(replaceResult.order.id, oldSuperseded.replacedBy)
        assertEquals(
            listOf(AlpacaTradeUpdateType.REPLACED, AlpacaTradeUpdateType.NEW),
            replaceResult.events.map { it.eventType },
        )

        // 4. Cancel replacement -> marked canceled + emits CANCELED
        val cancelResult = DemoTradingEngine.cancelOrder(
            order = replaceResult.order,
            account = replaceResult.account,
            positions = replaceResult.positions,
            orders = replaceResult.orders,
            activities = replaceResult.activities,
            now = anchorNow.plusSeconds(30),
        )
        assertEquals("canceled", cancelResult.order.status)
        assertEquals(AlpacaTradeUpdateType.CANCELED, cancelResult.events.single().eventType)
    }

    @Test
    fun `OrderPerformanceCalculator computes exact FIFO realized P&L for closing trades and null for opening trades`() {
        val t1 = AlpacaDateParser.formatIsoUtc(anchorNow.minusSeconds(300).toEpochMilli())
        val t2 = AlpacaDateParser.formatIsoUtc(anchorNow.minusSeconds(200).toEpochMilli())
        val t3 = AlpacaDateParser.formatIsoUtc(anchorNow.minusSeconds(100).toEpochMilli())

        val buy1 = AlpacaOrder(
            id = "b1",
            symbol = "NVDA",
            side = "buy",
            filledQuantity = "10",
            filledAveragePrice = "100.00",
            filledAt = t1,
            status = "filled",
        )
        val buy2 = AlpacaOrder(
            id = "b2",
            symbol = "NVDA",
            side = "buy",
            filledQuantity = "10",
            filledAveragePrice = "120.00",
            filledAt = t2,
            status = "filled",
        )
        val sellClose = AlpacaOrder(
            id = "s1",
            symbol = "NVDA",
            side = "sell",
            filledQuantity = "15",
            filledAveragePrice = "150.00",
            filledAt = t3,
            status = "filled",
        )
        val history = listOf(buy1, buy2, sellClose)

        // Opening fill returns null realized breakdown
        assertNull(OrderPerformanceCalculator.evaluateOrderPnl(buy1, history))

        // Selling 15 consumes 10 @ 100 (+500) + 5 @ 120 (+150) = +650.00 realized
        val perf = OrderPerformanceCalculator.evaluateOrderPnl(sellClose, history)!!
        assertEquals(BigDecimal("650.00"), perf.realizedPnl)
        assertEquals(BigDecimal("15"), perf.matchedQuantity)
        // Entry avg = (10*100 + 5*120) / 15 = 1600 / 15 = 106.6667
        assertEquals(BigDecimal("106.6667"), perf.avgEntryPrice)
        assertEquals(BigDecimal("150.0000"), perf.avgExitPrice)
    }

    @Test
    fun `asset chart DateTimeFormatter patterns are valid across all chart ranges`() {
        val sampleInstant = Instant.parse("2026-12-08T15:30:00Z")
        for (range in AssetChartRange.entries) {
            val axisFmt = java.time.format.DateTimeFormatter
                .ofPattern(assetChartAxisPattern(range), java.util.Locale.US)
                .withZone(java.time.ZoneId.of("America/New_York"))
            val scrubFmt = java.time.format.DateTimeFormatter
                .ofPattern(assetChartScrubPattern(range), java.util.Locale.US)
                .withZone(java.time.ZoneId.of("America/New_York"))
            assertTrue(axisFmt.format(sampleInstant).isNotBlank())
            assertTrue(scrubFmt.format(sampleInstant).isNotBlank())
        }
        assertTrue(assetChartScrubPattern(AssetChartRange.ONE_DAY).contains("'ET'"))
    }

    @Test
    fun `OrderDisplayFormatters compactTifLabel maps standard abbreviations cleanly`() {
        assertEquals("GTC", OrderDisplayFormatters.compactTifLabel("gtc"))
        assertEquals("GTC", OrderDisplayFormatters.compactTifLabel(" GTC "))
        assertEquals("Day", OrderDisplayFormatters.compactTifLabel("day"))
        assertEquals("IOC", OrderDisplayFormatters.compactTifLabel("ioc"))
        assertEquals("FOK", OrderDisplayFormatters.compactTifLabel("fok"))
        assertEquals("OPG", OrderDisplayFormatters.compactTifLabel("opg"))
        assertEquals("CLS", OrderDisplayFormatters.compactTifLabel("cls"))
        assertEquals("—", OrderDisplayFormatters.compactTifLabel(null))
        assertEquals("—", OrderDisplayFormatters.compactTifLabel("   "))
    }

    @Test
    fun `DemoTradingEngine and FifoPerformanceEngine apply 100x multiplier to option fills`() {
        val occ = "NVDA260515C00150000"
        val openDraft = OrderDraft(
            symbol = occ,
            side = OrderSide.BUY,
            orderType = OrderType.LIMIT,
            timeInForce = TimeInForce.DAY,
            quantityText = "3",
            limitPriceText = "4.00",
            positionIntent = OrderPositionIntent.BUY_TO_OPEN,
        )
        val openRes = DemoTradingEngine.submitOrder(
            originalOrderType = OrderType.LIMIT,
            wireDraft = openDraft,
            clientOrderId = "opt-open-1",
            referencePrice = BigDecimal("4.00"),
            account = DemoPortfolioFixture.account,
            positions = DemoPortfolioFixture.positions,
            orders = DemoPortfolioFixture.recentOrders,
            activities = DemoPortfolioFixture.accountActivities,
            now = anchorNow,
        )
        assertEquals("filled", openRes.order.status)
        assertEquals("us_option", openRes.order.assetClass)
        // 3 * $4.00 * 100 = $1,200 deducted from $25,000.00 -> $23,800.00
        assertEquals("23800.00", openRes.account.optionsBuyingPower)
        val optPos = openRes.positions.first { it.symbol == occ }
        assertEquals("1200.00", optPos.marketValue)

        // Close 2 contracts at $5.50 -> Realized P&L = 2 * ($5.50 - $4.00) * 100 = +$300.00
        val closeDraft = OrderDraft(
            symbol = occ,
            side = OrderSide.SELL,
            orderType = OrderType.LIMIT,
            timeInForce = TimeInForce.DAY,
            quantityText = "2",
            limitPriceText = "5.50",
            positionIntent = OrderPositionIntent.SELL_TO_CLOSE,
        )
        val closeRes = DemoTradingEngine.submitOrder(
            originalOrderType = OrderType.LIMIT,
            wireDraft = closeDraft,
            clientOrderId = "opt-close-1",
            referencePrice = BigDecimal("5.50"),
            account = openRes.account,
            positions = openRes.positions,
            orders = openRes.orders,
            activities = openRes.activities,
            now = anchorNow.plusSeconds(30),
        )
        assertEquals("filled", closeRes.order.status)
        val fifo = FifoPerformanceEngine.resolve(
            order = closeRes.order,
            symbolOrders = closeRes.orders.filter { it.symbol == occ },
            currentPrice = BigDecimal("5.50"),
            currentPositionQuantity = BigDecimal("1"),
        ) as OrderPerformanceSnapshot.Realized
        assertEquals(0, BigDecimal("300").compareTo(fifo.metrics.pnlAmount))
    }
}
