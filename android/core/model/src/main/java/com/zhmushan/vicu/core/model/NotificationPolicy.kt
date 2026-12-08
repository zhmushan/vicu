package com.zhmushan.vicu.core.model

import kotlinx.serialization.Serializable
import java.math.BigDecimal

enum class NotificationPriority(
    val relevanceScore: Double,
    val playsSound: Boolean,
) {
    HIGH(relevanceScore = 1.0, playsSound = true),
    NORMAL(relevanceScore = 0.7, playsSound = true),
    LOW(relevanceScore = 0.4, playsSound = false),
}

enum class AppNotificationKind {
    ACCOUNT_ACTIVITY,
    TRADE_ORDER_SUBMITTED,
    TRADE_ORDER_STATUS,
}

@Serializable
data class AppNotificationPreferences(
    val isEnabled: Boolean = true,
    val accountActivityNotificationsEnabled: Boolean = true,
    val tradeOrderSubmittedNotificationsEnabled: Boolean = true,
    val tradeOrderStatusNotificationsEnabled: Boolean = true,
) {
    fun allows(kind: AppNotificationKind): Boolean {
        if (!isEnabled) return false
        return when (kind) {
            AppNotificationKind.ACCOUNT_ACTIVITY -> accountActivityNotificationsEnabled
            AppNotificationKind.TRADE_ORDER_SUBMITTED -> tradeOrderSubmittedNotificationsEnabled
            AppNotificationKind.TRADE_ORDER_STATUS -> tradeOrderStatusNotificationsEnabled
        }
    }

    fun allowsAccountActivityEvent(event: AlpacaActivityEventRecord): Boolean =
        NotificationPolicy.shouldNotifyActivityEvent(event, this)

    companion object {
        val DEFAULT = AppNotificationPreferences()
    }
}

sealed interface AppNotificationRoute {
    data class OrderDetail(
        val orderId: String,
        val symbol: String?,
    ) : AppNotificationRoute

    companion object {
        fun resolve(categoryIdentifier: String, userInfo: Map<String, String>): AppNotificationRoute? {
            val orderId = userInfo["order_id"]?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val symbol = userInfo["symbol"]?.trim()?.takeIf { it.isNotEmpty() }
            return when (categoryIdentifier) {
                NotificationPolicy.Category.ORDER_SUBMITTED,
                NotificationPolicy.Category.ORDER_STATUS,
                -> OrderDetail(orderId = orderId, symbol = symbol)
                NotificationPolicy.Category.ACCOUNT_ACTIVITY -> {
                    val actType = userInfo["activity_type"]?.trim()?.uppercase()
                    if (actType == "TRD") OrderDetail(orderId = orderId, symbol = symbol) else null
                }
                else -> null
            }
        }
    }
}

data class AlpacaTradeEventRecord(
    val eventId: String,
    val event: String,
    val order: AlpacaOrder,
    val price: String? = null,
    val quantity: String? = null,
    val cursorId: String? = null,
) {
    val normalizedEvent: String
        get() = event.trim().lowercase()
}

data class AlpacaActivityEventRecord(
    val accountId: String,
    val eventId: String,
    val activityType: String,
    val activitySubtype: String? = null,
    val refId: String = "",
    val symbol: String? = null,
    val orderId: String? = null,
    val side: String? = null,
    val quantity: String? = null,
    val price: String? = null,
    val netAmount: String? = null,
    val currency: String? = "USD",
)

data class NotificationPayload(
    val requestIdentifier: String,
    val title: String,
    val subtitle: String,
    val body: String,
    val categoryIdentifier: String,
    val threadIdentifier: String,
    val priority: NotificationPriority,
    val userInfo: Map<String, String>,
)

/**
 * Pure notification policy & suppression rules ported 1:1 from upstream
 * `Services/Notifications/NotificationPolicy.swift`.
 */
object NotificationPolicy {
    object Category {
        const val ACCOUNT_ACTIVITY = "ALPACA_ACCOUNT_ACTIVITY"
        const val ORDER_SUBMITTED = "ALPACA_ORDER_SUBMITTED"
        const val ORDER_STATUS = "ALPACA_TRADE_ORDER_STATUS"
    }

    object Action {
        const val VIEW_ORDER = "VICU_VIEW_ORDER"
    }

    const val ACCOUNT_THREAD_IDENTIFIER = "vicu.account"

    /**
     * Intermediate exchange plumbing states already surfaced by Ongoing Lock-Screen tracking.
     */
    private val suppressedTradeEvents = setOf(
        "new",
        "pending_new",
        "accepted",
        "accepted_for_bidding",
        "calculated",
        "pending_cancel",
        "pending_replace",
    )

    fun shouldNotifyOrderSubmitted(
        order: AlpacaOrder,
        preferences: AppNotificationPreferences,
    ): Boolean = preferences.allows(AppNotificationKind.TRADE_ORDER_SUBMITTED) && order.id.isNotBlank()

    fun shouldNotifyTradeEvent(
        event: AlpacaTradeEventRecord,
        preferences: AppNotificationPreferences,
    ): Boolean {
        if (!preferences.allows(AppNotificationKind.TRADE_ORDER_STATUS)) return false
        return event.normalizedEvent !in suppressedTradeEvents
    }

    fun shouldNotifyActivityEvent(
        event: AlpacaActivityEventRecord,
        preferences: AppNotificationPreferences,
    ): Boolean {
        if (!preferences.allows(AppNotificationKind.ACCOUNT_ACTIVITY)) return false
        if (event.activityType.trim().uppercase() == "TRD" && preferences.tradeOrderStatusNotificationsEnabled) {
            return false
        }
        return true
    }

    fun priorityForTradeEvent(event: AlpacaTradeEventRecord): NotificationPriority = when (event.normalizedEvent) {
        "fill", "rejected", "order_cancel_rejected", "order_replace_rejected", "trade_bust", "trade_correct" ->
            NotificationPriority.HIGH
        "partial_fill", "canceled", "cancelled", "expired", "replaced", "done_for_day", "stopped", "suspended" ->
            NotificationPriority.NORMAL
        else -> NotificationPriority.LOW
    }

    fun priorityForActivityEvent(event: AlpacaActivityEventRecord): NotificationPriority =
        when (event.activityType.trim().uppercase()) {
            "TRD", "CSD", "CSW", "ACATC", "ACATS", "OPASN", "OPEXC" -> NotificationPriority.NORMAL
            else -> NotificationPriority.LOW
        }

    fun orderThreadIdentifier(symbol: String): String {
        val normalized = symbol.trim().uppercase()
        return if (normalized.isEmpty()) "vicu.orders" else "vicu.order.$normalized"
    }
}

/**
 * Pure 3-tier notification payload formatter ported 1:1 from upstream
 * `Services/Notifications/NotificationPresentation.swift`.
 */
object NotificationPresentation {
    fun orderSubmitted(
        order: AlpacaOrder,
        isChinese: Boolean,
    ): NotificationPayload {
        val symbol = order.symbol.trim().uppercase()
        val status = LiveActivityPresentation.orderStatusLabel(OrderActivityPhase.SUBMITTED, isChinese)
        return NotificationPayload(
            requestIdentifier = "vicu-order-submitted-${order.id}",
            title = joined(symbol, status),
            subtitle = orderSubtitle(order, isChinese),
            body = orderPriceDetail(order, isChinese),
            categoryIdentifier = NotificationPolicy.Category.ORDER_SUBMITTED,
            threadIdentifier = NotificationPolicy.orderThreadIdentifier(symbol),
            priority = NotificationPriority.NORMAL,
            userInfo = mapOf(
                "order_id" to order.id,
                "client_order_id" to (order.clientOrderId ?: ""),
                "symbol" to symbol,
                "side" to (order.side ?: ""),
                "order_type" to (order.type ?: order.orderType ?: ""),
                "status" to (order.status ?: ""),
            ),
        )
    }

    fun tradeEvent(
        event: AlpacaTradeEventRecord,
        isChinese: Boolean,
    ): NotificationPayload {
        val order = event.order
        val symbol = order.symbol.trim().uppercase()
        val status = tradeEventStatusTitle(event, isChinese)
        return NotificationPayload(
            requestIdentifier = "vicu-trade-event-${event.eventId}",
            title = joined(symbol, status),
            subtitle = orderSubtitle(order, isChinese),
            body = tradeEventBody(event, isChinese),
            categoryIdentifier = NotificationPolicy.Category.ORDER_STATUS,
            threadIdentifier = NotificationPolicy.orderThreadIdentifier(symbol),
            priority = NotificationPolicy.priorityForTradeEvent(event),
            userInfo = mapOf(
                "event_id" to (event.cursorId ?: ""),
                "event" to event.event,
                "order_id" to order.id,
                "symbol" to symbol,
                "side" to (order.side ?: ""),
                "order_type" to (order.type ?: order.orderType ?: ""),
                "status" to (order.status ?: ""),
            ),
        )
    }

    fun accountActivity(
        event: AlpacaActivityEventRecord,
        isChinese: Boolean,
    ): NotificationPayload {
        val kind = activityKindTitle(event, isChinese)
        val nonEmptySymbol = event.symbol?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
        val amount = formattedSignedAmount(event)

        val title = joined(kind, nonEmptySymbol)
        val subtitle: String
        val body: String
        if (amount != null) {
            subtitle = amount
            body = accountActivityDetail(event, isChinese)
        } else {
            subtitle = accountActivityDetail(event, isChinese)
            body = ""
        }

        val info = linkedMapOf(
            "event_id" to event.eventId,
            "ref_id" to event.refId,
            "activity_type" to event.activityType,
            "account_id" to event.accountId,
        )
        event.orderId?.trim()?.takeIf { it.isNotEmpty() }?.let { info["order_id"] = it }
        nonEmptySymbol?.let { info["symbol"] = it }

        return NotificationPayload(
            requestIdentifier = "vicu-activity-${event.eventId}",
            title = title,
            subtitle = subtitle,
            body = body,
            categoryIdentifier = NotificationPolicy.Category.ACCOUNT_ACTIVITY,
            threadIdentifier = NotificationPolicy.ACCOUNT_THREAD_IDENTIFIER,
            priority = NotificationPolicy.priorityForActivityEvent(event),
            userInfo = info,
        )
    }

    fun formattedPrice(raw: String?, currencyCode: String = "USD"): String? {
        val decimal = DecimalParser.parse(raw ?: "") ?: return null
        if (decimal <= BigDecimal.ZERO) return null
        val fractionLength = if (decimal < BigDecimal.ONE) 4 else 2
        return AppFormatting.money(decimal, currencyCode = currencyCode, fractionLength = fractionLength)
            .takeIf { it.isNotEmpty() && it != AppFormatting.PLACEHOLDER }
    }

    private fun orderSubtitle(order: AlpacaOrder, isChinese: Boolean): String {
        val side = sideLabel(order.side, isChinese)
        val size = quantityLabel(order, isChinese)
        val type = orderTypeLabel(order.type ?: order.orderType, isChinese)
        val sideAndSize = listOfNotNull(side, size).joinToString(" ").takeIf { it.isNotEmpty() }
        return joined(sideAndSize, type)
    }

    private fun orderPriceDetail(order: AlpacaOrder, isChinese: Boolean): String {
        formattedPrice(order.limitPrice)?.let {
            return if (isChinese) "限价 $it" else "Limit $it"
        }
        formattedPrice(order.stopPrice)?.let {
            return if (isChinese) "价格 $it" else "Price $it"
        }
        return ""
    }

    private fun tradeEventBody(event: AlpacaTradeEventRecord, isChinese: Boolean): String {
        val order = event.order
        val parts = mutableListOf<String>()
        if (event.normalizedEvent == "partial_fill") {
            fillRatioText(order)?.let { parts += it }
        }
        val execPrice = formattedPrice(event.price ?: order.filledAveragePrice)
        when {
            execPrice != null -> parts += if (isChinese) "均价 $execPrice" else "Avg $execPrice"
            formattedPrice(order.limitPrice) != null -> {
                val lim = formattedPrice(order.limitPrice)!!
                parts += if (isChinese) "限价 $lim" else "Limit $lim"
            }
            formattedPrice(order.stopPrice) != null -> {
                val stp = formattedPrice(order.stopPrice)!!
                parts += if (isChinese) "价格 $stp" else "Price $stp"
            }
        }
        return parts.joinToString(" · ")
    }

    private fun fillRatioText(order: AlpacaOrder): String? {
        val filled = order.filledQuantity?.let { NumberText.trimTrailingZeros(it) }?.takeIf { it.isNotEmpty() }
            ?: return null
        val total = order.quantity?.let { NumberText.trimTrailingZeros(it) }?.takeIf { it.isNotEmpty() }
            ?: return null
        return "$filled/$total"
    }

    private fun quantityLabel(order: AlpacaOrder, isChinese: Boolean): String? {
        val qty = order.quantity?.let { NumberText.trimTrailingZeros(it) }?.takeIf { it.isNotEmpty() }
        if (qty != null) {
            return if (isChinese) "$qty 股" else "$qty shares"
        }
        return formattedPrice(order.notional)
    }

    private fun sideLabel(side: String?, isChinese: Boolean): String? = when (side?.trim()?.lowercase()) {
        "buy" -> if (isChinese) "买入" else "Buy"
        "sell" -> if (isChinese) "卖出" else "Sell"
        else -> null
    }

    private fun orderTypeLabel(type: String?, isChinese: Boolean): String? = when (type?.trim()?.lowercase()) {
        "market" -> if (isChinese) "市价单" else "Market"
        "limit" -> if (isChinese) "限价单" else "Limit"
        "stop" -> if (isChinese) "止损单" else "Stop"
        "stop_limit" -> if (isChinese) "止损限价" else "Stop Limit"
        "trailing_stop" -> if (isChinese) "追踪止损" else "Trailing Stop"
        else -> null
    }

    private fun tradeEventStatusTitle(event: AlpacaTradeEventRecord, isChinese: Boolean): String =
        when (event.normalizedEvent) {
            "fill" -> LiveActivityPresentation.orderStatusLabel(OrderActivityPhase.FILLED, isChinese)
            "partial_fill" -> LiveActivityPresentation.orderStatusLabel(OrderActivityPhase.PARTIALLY_FILLED, isChinese)
            "canceled", "cancelled" -> LiveActivityPresentation.orderStatusLabel(OrderActivityPhase.CANCELED, isChinese)
            "rejected" -> LiveActivityPresentation.orderStatusLabel(OrderActivityPhase.REJECTED, isChinese)
            "expired", "done_for_day" -> LiveActivityPresentation.orderStatusLabel(OrderActivityPhase.EXPIRED, isChinese)
            "replaced" -> LiveActivityPresentation.orderStatusLabel(OrderActivityPhase.REPLACED, isChinese)
            "order_cancel_rejected" -> if (isChinese) "撤单被拒" else "Cancel rejected"
            "order_replace_rejected" -> if (isChinese) "改单被拒" else "Replace rejected"
            "trade_bust" -> if (isChinese) "成交撤销" else "Trade busted"
            "trade_correct" -> if (isChinese) "成交更正" else "Trade corrected"
            else -> event.event.trim().replace('_', ' ').replaceFirstChar { it.uppercase() }
        }

    private fun activityKindTitle(event: AlpacaActivityEventRecord, isChinese: Boolean): String =
        when (event.activityType.trim().uppercase()) {
            "TRD" -> if (isChinese) "成交" else "Trade"
            "CSD", "CSW", "ACATC", "ACATS", "FOPT", "JNLC", "JNLS" -> if (isChinese) "资金划转" else "Transfer"
            "DIV", "DIVNRA" -> if (isChinese) "股息" else "Dividend"
            "FEE" -> if (isChinese) "费用" else "Fee"
            "OPASN", "OPEXC", "OPEXP", "OPTRD", "OPCSH", "OPCA" -> if (isChinese) "期权事件" else "Option event"
            "SPLIT", "SPIN", "MA", "NC", "REORG", "VOF", "FIMAT" -> if (isChinese) "公司行动" else "Corporate action"
            else -> if (isChinese) "账户活动" else "Account activity"
        }

    private fun accountActivityDetail(event: AlpacaActivityEventRecord, isChinese: Boolean): String {
        if (event.activityType.trim().uppercase() == "TRD") {
            val side = sideLabel(event.side, isChinese)
            val qty = event.quantity?.let { NumberText.trimTrailingZeros(it) }?.takeIf { it.isNotEmpty() }
            val qtyText = qty?.let { if (isChinese) "$it 股" else "$it shares" }
            val sideQty = listOfNotNull(side, qtyText).joinToString(" ").takeIf { it.isNotEmpty() }
            val price = formattedPrice(event.price, currencyCode = event.currency ?: "USD")
                ?.let { if (isChinese) "价格 $it" else "Price $it" }
            return joined(sideQty, price)
        }
        val subtype = event.activitySubtype?.trim()?.takeIf { it.isNotEmpty() } ?: return ""
        return subtype.replace('_', ' ').replaceFirstChar { it.uppercase() }
    }

    private fun formattedSignedAmount(event: AlpacaActivityEventRecord): String? {
        val dec = DecimalParser.parse(event.netAmount ?: "") ?: return null
        val currency = event.currency ?: "USD"
        return AppFormatting.signedMoney(dec, currencyCode = currency)
            .takeIf { it.isNotEmpty() && it != AppFormatting.PLACEHOLDER }
    }

    private fun joined(vararg parts: String?): String =
        parts.mapNotNull { it?.trim()?.takeIf { s -> s.isNotEmpty() } }.joinToString(" · ")
}

/**
 * Pure-JVM stateful coordinator deciding whether incoming trade/activity events produce a
 * notification (with bounded deduplication) and what ongoing lock-screen tracker state should be
 * displayed for working vs recently-finished orders.
 */
sealed interface OngoingOrderNotificationAction {
    data class ShowOngoing(val content: OrderOngoingContent) : OngoingOrderNotificationAction
    data class ShowTerminal(val content: OrderOngoingContent) : OngoingOrderNotificationAction
    data object Clear : OngoingOrderNotificationAction
}

class NotificationDispatchEngine(
    private val maxDedupeEntries: Int = 256,
) {
    private val seenEventKeys = LinkedHashSet<String>()

    @Synchronized
    fun resetDedupeHistory() {
        seenEventKeys.clear()
    }

    fun reconcileOrders(
        orders: List<AlpacaOrder>,
        settings: LiveActivitySettings,
        isChinese: Boolean,
        nowMs: Long = System.currentTimeMillis(),
    ): OngoingOrderNotificationAction {
        if (!settings.isEnabled || !settings.orderCardEnabled) {
            return OngoingOrderNotificationAction.Clear
        }
        val representative = LiveActivityPolicy.representativeOrder(orders, nowMs)
            ?: return OngoingOrderNotificationAction.Clear
        val workingCount = LiveActivityPolicy.workingOrderCount(orders)
        val additionalWorking = if (!LiveActivityPolicy.isTerminal(representative)) {
            (workingCount - 1).coerceAtLeast(0)
        } else {
            workingCount
        }
        val content = LiveActivityPresentation.orderContent(
            order = representative,
            additionalWorkingCount = additionalWorking,
            isChinese = isChinese,
            nowMs = nowMs,
        )
        return if (content.phase.isTerminal) {
            OngoingOrderNotificationAction.ShowTerminal(content)
        } else {
            OngoingOrderNotificationAction.ShowOngoing(content)
        }
    }

    @Synchronized
    fun evaluateOrderSubmitted(
        order: AlpacaOrder,
        preferences: AppNotificationPreferences,
        isChinese: Boolean,
    ): NotificationPayload? {
        if (!NotificationPolicy.shouldNotifyOrderSubmitted(order, preferences)) return null
        val dedupeKey = "submitted:${order.id}"
        if (!recordDedupe(dedupeKey)) return null
        return NotificationPresentation.orderSubmitted(order, isChinese)
    }

    @Synchronized
    fun evaluateTradeUpdate(
        event: AlpacaTradeUpdateEvent,
        preferences: AppNotificationPreferences,
        isChinese: Boolean,
    ): NotificationPayload? {
        val record = AlpacaTradeEventRecord(
            eventId = event.executionId?.takeIf { it.isNotBlank() } ?: event.dedupeKey,
            event = event.rawEvent,
            order = event.order,
            price = event.price?.toPlainString(),
            quantity = event.qty?.toPlainString(),
            cursorId = event.executionId,
        )
        if (!NotificationPolicy.shouldNotifyTradeEvent(record, preferences)) return null
        if (!recordDedupe(event.dedupeKey)) return null
        return NotificationPresentation.tradeEvent(record, isChinese)
    }

    private fun recordDedupe(key: String): Boolean {
        if (!seenEventKeys.add(key)) return false
        while (seenEventKeys.size > maxDedupeEntries) {
            val iterator = seenEventKeys.iterator()
            if (iterator.hasNext()) {
                iterator.next()
                iterator.remove()
            } else {
                break
            }
        }
        return true
    }
}
