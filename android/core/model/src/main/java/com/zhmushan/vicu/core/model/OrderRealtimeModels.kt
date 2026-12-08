package com.zhmushan.vicu.core.model

import java.math.BigDecimal

/**
 * Alpaca Trading WebSocket `trade_updates` event classifications.
 */
enum class AlpacaTradeUpdateType(val rawValue: String) {
    NEW("new"),
    FILL("fill"),
    PARTIAL_FILL("partial_fill"),
    CANCELED("canceled"),
    EXPIRED("expired"),
    DONE_FOR_DAY("done_for_day"),
    REPLACED("replaced"),
    REJECTED("rejected"),
    PENDING_NEW("pending_new"),
    STOPPED("stopped"),
    PENDING_CANCEL("pending_cancel"),
    PENDING_REPLACE("pending_replace"),
    CALCULATED("calculated"),
    SUSPENDED("suspended"),
    ORDER_REPLACE_REJECTED("order_replace_rejected"),
    ORDER_CANCEL_REJECTED("order_cancel_rejected"),
    UNKNOWN("unknown"),
    ;

    val shouldRefreshPortfolio: Boolean
        get() = when (this) {
            FILL, PARTIAL_FILL, CANCELED, EXPIRED, REPLACED, REJECTED -> true
            else -> false
        }

    companion object {
        fun fromRaw(raw: String?): AlpacaTradeUpdateType {
            val clean = raw?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.rawValue == clean } ?: UNKNOWN
        }
    }
}

/**
 * Parsed real-time `trade_updates` event emitted by `AlpacaActivityStreamClient`
 * or simulated locally in Demo mode.
 */
data class AlpacaTradeUpdateEvent(
    val eventType: AlpacaTradeUpdateType,
    val rawEvent: String,
    val order: AlpacaOrder,
    val timestamp: String? = null,
    val executionId: String? = null,
    val price: BigDecimal? = null,
    val qty: BigDecimal? = null,
    val positionQty: BigDecimal? = null,
) {
    val dedupeKey: String
        get() {
            val exec = executionId?.trim()?.takeIf { it.isNotEmpty() }
            if (exec != null) {
                return "$rawEvent:${order.id}:$exec"
            }
            return "${rawEvent.lowercase()}:${order.id}:${timestamp.orEmpty()}:${order.status.orEmpty()}"
        }
}
