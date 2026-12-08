package com.zhmushan.vicu.feature.orders

import com.zhmushan.vicu.core.model.AlpacaDateParser
import com.zhmushan.vicu.core.model.AlpacaOrder
import java.time.Instant
import java.time.ZoneId

enum class OrdersStatusTab {
    OPEN,
    FILLED,
    CLOSED,
    ALL,
}

enum class OrdersSideFilter {
    ALL,
    BUY,
    SELL,
}

enum class OrdersTypeFilter {
    ALL,
    MARKET,
    LIMIT,
    STOP,
    STOP_LIMIT,
    TRAILING_STOP,
}

enum class OrdersTimeRange {
    ALL,
    LAST_WEEK,
    LAST_MONTH,
    LAST_THREE_MONTHS,
    ;

    fun cutoffEpochMillis(nowMillis: Long): Long? = when (this) {
        ALL -> null
        LAST_WEEK -> Instant.ofEpochMilli(nowMillis)
            .atZone(ZoneId.of("America/New_York"))
            .minusDays(7)
            .toInstant()
            .toEpochMilli()
        LAST_MONTH -> Instant.ofEpochMilli(nowMillis)
            .atZone(ZoneId.of("America/New_York"))
            .minusMonths(1)
            .toInstant()
            .toEpochMilli()
        LAST_THREE_MONTHS -> Instant.ofEpochMilli(nowMillis)
            .atZone(ZoneId.of("America/New_York"))
            .minusMonths(3)
            .toInstant()
            .toEpochMilli()
    }
}

/**
 * Pure multi-dimensional orders filter aligned with upstream `Features/Orders/OrdersFilterState.swift`.
 */
data class OrdersFilterCriteria(
    val statusTab: OrdersStatusTab = OrdersStatusTab.ALL,
    val sideFilter: OrdersSideFilter = OrdersSideFilter.ALL,
    val typeFilter: OrdersTypeFilter = OrdersTypeFilter.ALL,
    val timeRange: OrdersTimeRange = OrdersTimeRange.ALL,
    val query: String = "",
) {
    val activeAdvancedFilterCount: Int
        get() {
            var count = 0
            if (sideFilter != OrdersSideFilter.ALL) count++
            if (typeFilter != OrdersTypeFilter.ALL) count++
            if (timeRange != OrdersTimeRange.ALL) count++
            return count
        }

    val hasAnyFilter: Boolean
        get() = statusTab != OrdersStatusTab.ALL || activeAdvancedFilterCount > 0 || query.isNotBlank()

    fun matches(order: AlpacaOrder, nowMillis: Long = System.currentTimeMillis()): Boolean {
        val normalizedStatus = order.status?.trim()?.lowercase().orEmpty()
        val matchesTab = when (statusTab) {
            OrdersStatusTab.OPEN -> order.isOpenOrder
            OrdersStatusTab.FILLED -> normalizedStatus == "filled"
            OrdersStatusTab.CLOSED -> order.isClosedOrder
            OrdersStatusTab.ALL -> true
        }
        if (!matchesTab) return false

        val normalizedSide = order.side?.trim()?.lowercase().orEmpty()
        val matchesSide = when (sideFilter) {
            OrdersSideFilter.ALL -> true
            OrdersSideFilter.BUY -> normalizedSide == "buy"
            OrdersSideFilter.SELL -> normalizedSide == "sell"
        }
        if (!matchesSide) return false

        val normalizedType = order.normalizedType
        val matchesType = when (typeFilter) {
            OrdersTypeFilter.ALL -> true
            OrdersTypeFilter.MARKET -> normalizedType == "market"
            OrdersTypeFilter.LIMIT -> normalizedType == "limit"
            OrdersTypeFilter.STOP -> normalizedType == "stop"
            OrdersTypeFilter.STOP_LIMIT -> normalizedType == "stop_limit"
            OrdersTypeFilter.TRAILING_STOP -> normalizedType == "trailing_stop"
        }
        if (!matchesType) return false

        val cutoff = timeRange.cutoffEpochMillis(nowMillis)
        if (cutoff != null) {
            val ts = AlpacaDateParser.parseEpochMillis(order.submittedAt ?: order.createdAt ?: order.updatedAt)
                ?: return false
            if (ts < cutoff) return false
        }

        val needle = query.trim().lowercase()
        if (needle.isNotEmpty()) {
            val matchesTicker = order.symbol.lowercase().contains(needle)
            val matchesOrderId = order.id.lowercase().contains(needle)
            val matchesClientOrderId = order.clientOrderId?.lowercase()?.contains(needle) == true
            if (!matchesTicker && !matchesOrderId && !matchesClientOrderId) return false
        }

        return true
    }

    fun resetAdvanced(): OrdersFilterCriteria = copy(
        sideFilter = OrdersSideFilter.ALL,
        typeFilter = OrdersTypeFilter.ALL,
        timeRange = OrdersTimeRange.ALL,
    )

    fun resetAll(): OrdersFilterCriteria = OrdersFilterCriteria()

    companion object {
        fun countByTab(orders: List<AlpacaOrder>): Map<OrdersStatusTab, Int> {
            var openCount = 0
            var filledCount = 0
            var closedCount = 0
            orders.forEach { order ->
                if (order.isOpenOrder) {
                    openCount++
                } else {
                    closedCount++
                }
                if (order.status.equals("filled", ignoreCase = true)) {
                    filledCount++
                }
            }
            return mapOf(
                OrdersStatusTab.OPEN to openCount,
                OrdersStatusTab.FILLED to filledCount,
                OrdersStatusTab.CLOSED to closedCount,
                OrdersStatusTab.ALL to orders.size,
            )
        }
    }
}
