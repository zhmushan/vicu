package com.zhmushan.vicu.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class NotificationPolicyAndPresentationTest {

    private val sampleOrder = AlpacaOrder(
        id = "ord-42",
        clientOrderId = "cid-42",
        symbol = "MSFT",
        quantity = "12",
        orderType = "limit",
        type = "limit",
        side = "buy",
        limitPrice = "420.50",
        status = "new",
    )

    @Test
    fun `preferences master and per-category filtering enforce policy`() {
        val allOff = AppNotificationPreferences(isEnabled = false)
        assertFalse(NotificationPolicy.shouldNotifyOrderSubmitted(sampleOrder, allOff))

        val suppressedEvent = AlpacaTradeEventRecord(eventId = "e1", event = "accepted", order = sampleOrder)
        assertFalse(NotificationPolicy.shouldNotifyTradeEvent(suppressedEvent, AppNotificationPreferences.DEFAULT))

        val fillEvent = AlpacaTradeEventRecord(
            eventId = "e2",
            event = "fill",
            order = sampleOrder.copy(status = "filled", filledAveragePrice = "420.10"),
            price = "420.10",
            quantity = "12",
        )
        assertTrue(NotificationPolicy.shouldNotifyTradeEvent(fillEvent, AppNotificationPreferences.DEFAULT))
        assertEquals(NotificationPriority.HIGH, NotificationPolicy.priorityForTradeEvent(fillEvent))

        val trdActivity = AlpacaActivityEventRecord(
            accountId = "acct-1",
            eventId = "a1",
            activityType = "TRD",
            orderId = "ord-42",
        )
        assertFalse(NotificationPolicy.shouldNotifyActivityEvent(trdActivity, AppNotificationPreferences.DEFAULT))
        val statusDisabled = AppNotificationPreferences(tradeOrderStatusNotificationsEnabled = false)
        assertTrue(NotificationPolicy.shouldNotifyActivityEvent(trdActivity, statusDisabled))
    }

    @Test
    fun `sub-penny and sub-dollar prices retain 4 decimal places matching iOS`() {
        assertEquals("$0.4250", NotificationPresentation.formattedPrice("0.425"))
        assertEquals("$128.50", NotificationPresentation.formattedPrice("128.5"))
        assertNull(NotificationPresentation.formattedPrice("0"))
    }

    @Test
    fun `dispatch engine deduplicates events and switches ongoing to terminal`() {
        val engine = NotificationDispatchEngine()
        val prefs = AppNotificationPreferences.DEFAULT
        val settings = LiveActivitySettings.DEFAULT

        val firstSub = engine.evaluateOrderSubmitted(sampleOrder, prefs, isChinese = false)
        val duplicateSub = engine.evaluateOrderSubmitted(sampleOrder, prefs, isChinese = false)
        assertNotNull(firstSub)
        assertNull(duplicateSub)

        val fillStreamEvent = AlpacaTradeUpdateEvent(
            eventType = AlpacaTradeUpdateType.FILL,
            rawEvent = "fill",
            order = sampleOrder.copy(
                status = "filled",
                filledQuantity = "12",
                filledAveragePrice = "420.10",
                updatedAt = "2026-12-08T15:00:00Z",
            ),
            timestamp = "2026-12-08T15:00:00Z",
            executionId = "exec-1",
            price = BigDecimal("420.10"),
            qty = BigDecimal("12"),
        )
        assertNotNull(engine.evaluateTradeUpdate(fillStreamEvent, prefs, isChinese = true))
        assertNull(engine.evaluateTradeUpdate(fillStreamEvent, prefs, isChinese = true))

        val nowMs = AlpacaDateParser.parseEpochMillis("2026-12-08T15:01:00Z")!!
        val workingAction = engine.reconcileOrders(listOf(sampleOrder), settings, isChinese = false, nowMs = nowMs)
        assertTrue(workingAction is OngoingOrderNotificationAction.ShowOngoing)

        val terminalAction = engine.reconcileOrders(
            orders = listOf(fillStreamEvent.order),
            settings = settings,
            isChinese = false,
            nowMs = nowMs,
        )
        assertTrue(terminalAction is OngoingOrderNotificationAction.ShowTerminal)

        val clearedWhenDisabled = engine.reconcileOrders(
            orders = listOf(sampleOrder),
            settings = LiveActivitySettings(isEnabled = false),
            isChinese = false,
            nowMs = nowMs,
        )
        assertEquals(OngoingOrderNotificationAction.Clear, clearedWhenDisabled)
    }

    @Test
    fun `notification route resolution matches trade and order categories`() {
        val orderRoute = AppNotificationRoute.resolve(
            NotificationPolicy.Category.ORDER_STATUS,
            mapOf("order_id" to "ord-1", "symbol" to "TSLA"),
        ) as? AppNotificationRoute.OrderDetail
        assertNotNull(orderRoute)
        assertEquals("ord-1", orderRoute!!.orderId)
        assertEquals("TSLA", orderRoute.symbol)

        assertNull(
            AppNotificationRoute.resolve(
                NotificationPolicy.Category.ACCOUNT_ACTIVITY,
                mapOf("order_id" to "ord-1", "activity_type" to "DIV"),
            ),
        )
    }
}
