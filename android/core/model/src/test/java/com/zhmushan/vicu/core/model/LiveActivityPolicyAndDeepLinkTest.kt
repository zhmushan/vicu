package com.zhmushan.vicu.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class LiveActivityPolicyAndDeepLinkTest {

    private fun makeOrder(
        id: String,
        symbol: String = "AAPL",
        status: String = "new",
        side: String = "buy",
        type: String = "limit",
        qty: String = "10",
        filledQty: String = "0",
        limitPrice: String? = "210.00",
        filledAvgPrice: String? = null,
        updatedAt: String = "2026-12-08T14:30:00Z",
    ) = AlpacaOrder(
        id = id,
        symbol = symbol,
        quantity = qty,
        filledQuantity = filledQty,
        filledAveragePrice = filledAvgPrice,
        orderType = type,
        type = type,
        side = side,
        limitPrice = limitPrice,
        status = status,
        updatedAt = updatedAt,
    )

    @Test
    fun `phase classification distinguishes working and terminal states`() {
        assertEquals(OrderActivityPhase.SUBMITTED, LiveActivityPolicy.phase("new"))
        assertEquals(OrderActivityPhase.SUBMITTED, LiveActivityPolicy.phase("pending_new"))
        assertEquals(OrderActivityPhase.WORKING, LiveActivityPolicy.phase("accepted"))
        assertEquals(OrderActivityPhase.PARTIALLY_FILLED, LiveActivityPolicy.phase("partially_filled"))
        assertEquals(OrderActivityPhase.CANCEL_REQUESTED, LiveActivityPolicy.phase("pending_cancel"))

        assertTrue(LiveActivityPolicy.phase("filled").isTerminal)
        assertTrue(LiveActivityPolicy.phase("canceled").isTerminal)
        assertTrue(LiveActivityPolicy.phase("cancelled").isTerminal)
        assertTrue(LiveActivityPolicy.phase("expired").isTerminal)
        assertTrue(LiveActivityPolicy.phase("replaced").isTerminal)
        assertTrue(LiveActivityPolicy.phase("rejected").isTerminal)
        assertFalse(LiveActivityPolicy.phase("accepted").isTerminal)
    }

    @Test
    fun `representative order prefers working order then recent terminal within linger window`() {
        val nowMs = AlpacaDateParser.parseEpochMillis("2026-12-08T15:00:00Z")!!
        val oldFilled = makeOrder(
            id = "old-fill",
            status = "filled",
            updatedAt = "2026-12-08T14:00:00Z",
        )
        val recentFilled = makeOrder(
            id = "recent-fill",
            status = "filled",
            updatedAt = "2026-12-08T14:55:00Z",
        )
        val working = makeOrder(
            id = "working-1",
            status = "partially_filled",
            filledQty = "4",
            updatedAt = "2026-12-08T14:50:00Z",
        )

        assertEquals("working-1", LiveActivityPolicy.representativeOrder(listOf(oldFilled, recentFilled, working), nowMs)?.id)
        assertEquals("recent-fill", LiveActivityPolicy.representativeOrder(listOf(oldFilled, recentFilled), nowMs)?.id)
        assertNull(LiveActivityPolicy.representativeOrder(listOf(oldFilled), nowMs))
    }

    @Test
    fun `fill progress clamps cleanly to zero through one`() {
        val partial = makeOrder(id = "p", qty = "10", filledQty = "4")
        assertEquals(BigDecimal("0.400000"), LiveActivityPolicy.fillProgress(partial).setScale(6))

        val overflow = makeOrder(id = "over", qty = "5", filledQty = "8")
        assertEquals(BigDecimal.ONE, LiveActivityPolicy.fillProgress(overflow))

        val zeroTotal = makeOrder(id = "zero", qty = "0", filledQty = "1")
        assertEquals(BigDecimal.ZERO, LiveActivityPolicy.fillProgress(zeroTotal))
    }

    @Test
    fun `live activity presentation formats bilingual order and session content`() {
        val partial = makeOrder(
            id = "ord-99",
            symbol = "nvda",
            status = "partially_filled",
            side = "buy",
            type = "limit",
            qty = "20",
            filledQty = "5",
            filledAvgPrice = "136.50",
        )
        val en = LiveActivityPresentation.orderContent(partial, additionalWorkingCount = 2, isChinese = false)
        assertEquals("NVDA", en.symbol)
        assertEquals("Buy", en.sideLabel)
        assertEquals("Limit", en.orderTypeLabel)
        assertEquals("Partially filled", en.statusTitle)
        assertEquals("5/20", en.fillRatioText)
        assertEquals("Avg $136.50", en.detailLine)
        assertEquals("Cancel", en.cancelActionTitle)
        assertEquals("+2 working", en.additionalOrdersText)
        assertTrue(en.allowsCancellation)

        val zh = LiveActivityPresentation.orderContent(partial, additionalWorkingCount = 2, isChinese = true)
        assertEquals("买入", zh.sideLabel)
        assertEquals("限价单", zh.orderTypeLabel)
        assertEquals("部分成交", zh.statusTitle)
        assertEquals("均价 $136.50", zh.detailLine)
        assertEquals("撤单", zh.cancelActionTitle)
        assertEquals("+2 笔进行中", zh.additionalOrdersText)
    }

    @Test
    fun `deep link encodes and parses order detail and cancel arming safely`() {
        val viewUri = VicuDeepLink.orderUri(orderId = "abc-123", symbol = "AAPL")
        assertEquals("vicu://order/abc-123?symbol=AAPL", viewUri)
        val parsedView = VicuDeepLink.parse(viewUri) as? VicuDeepLinkDestination.OrderDetail
        assertNotNull(parsedView)
        assertEquals("abc-123", parsedView!!.orderId)
        assertEquals("AAPL", parsedView.symbol)
        assertFalse(parsedView.armsCancellation)

        val cancelUri = VicuDeepLink.orderUri(orderId = "abc-123", symbol = "TSLA", armsCancellation = true)
        val parsedCancel = VicuDeepLink.parse(cancelUri) as? VicuDeepLinkDestination.OrderDetail
        assertNotNull(parsedCancel)
        assertEquals("abc-123", parsedCancel!!.orderId)
        assertEquals("TSLA", parsedCancel.symbol)
        assertTrue(parsedCancel.armsCancellation)

        assertNull(VicuDeepLink.orderUri(orderId = "   "))
        assertNull(VicuDeepLink.parse("https://vicu.trading/order/123"))
        assertNull(VicuDeepLink.parse("vicu://oauth/callback?code=xyz&state=s1"))
    }
}
