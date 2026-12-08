package com.zhmushan.vicu.core.model

import kotlinx.serialization.Serializable
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class OrderActivityPhase(val isTerminal: Boolean) {
    SUBMITTED(isTerminal = false),
    WORKING(isTerminal = false),
    PARTIALLY_FILLED(isTerminal = false),
    CANCEL_REQUESTED(isTerminal = false),
    FILLED(isTerminal = true),
    CANCELED(isTerminal = true),
    EXPIRED(isTerminal = true),
    REPLACED(isTerminal = true),
    REJECTED(isTerminal = true),
}

enum class OrderActivitySide {
    BUY,
    SELL,
    ;

    companion object {
        fun fromRaw(raw: String?): OrderActivitySide =
            if (raw?.trim().equals("sell", ignoreCase = true)) SELL else BUY
    }
}

@Serializable
data class LiveActivitySettings(
    val isEnabled: Boolean = true,
    val orderCardEnabled: Boolean = true,
    val sessionCardEnabled: Boolean = true,
) {
    companion object {
        val DEFAULT = LiveActivitySettings()
    }
}

data class OrderOngoingContent(
    val orderId: String,
    val symbol: String,
    val side: OrderActivitySide,
    val sideLabel: String,
    val orderTypeLabel: String,
    val phase: OrderActivityPhase,
    val statusTitle: String,
    val detailLine: String,
    val fillProgress: BigDecimal,
    val fillRatioText: String,
    val asOfText: String,
    val cancelActionTitle: String?,
    val additionalOrdersText: String?,
    val allowsCancellation: Boolean,
) {
    val progressPercentInt: Int
        get() = fillProgress
            .multiply(BigDecimalMath.ONE_HUNDRED)
            .setScale(0, RoundingMode.HALF_UP)
            .toInt()
            .coerceIn(0, 100)
}

data class SessionActivitySegment(
    val id: String,
    val title: String,
    val weightSeconds: Long,
    val isActive: Boolean,
)

data class SessionOngoingContent(
    val marketName: String,
    val phaseTitle: String,
    val session: MarketSessionKind,
    val countdownLabel: String,
    val sessionStartEpochMs: Long,
    val transitionAtEpochMs: Long,
    val cycleStartEpochMs: Long,
    val cycleEndEpochMs: Long,
    val segments: List<SessionActivitySegment>,
    val summaryText: String?,
    val summaryIsNegative: Boolean,
    val trailingText: String?,
)

/**
 * Pure policy & timing rules for Android Ongoing Lock-Screen Order Notifications,
 * ported 1:1 from upstream `Services/LiveActivities/LiveActivityPolicy.swift`.
 */
object LiveActivityPolicy {
    const val TERMINAL_LINGER_MS: Long = 15L * 60L * 1000L
    const val WORKING_STALE_INTERVAL_MS: Long = 5L * 60L * 1000L
    const val SESSION_LINGER_MS: Long = 5L * 60L * 1000L

    fun phase(status: String?): OrderActivityPhase = when (normalized(status)) {
        "new", "pending_new", "calculated", null -> OrderActivityPhase.SUBMITTED
        "accepted", "accepted_for_bidding", "held", "stopped", "suspended", "pending_replace" ->
            OrderActivityPhase.WORKING
        "partially_filled" -> OrderActivityPhase.PARTIALLY_FILLED
        "pending_cancel" -> OrderActivityPhase.CANCEL_REQUESTED
        "filled" -> OrderActivityPhase.FILLED
        "canceled", "cancelled" -> OrderActivityPhase.CANCELED
        "expired", "done_for_day" -> OrderActivityPhase.EXPIRED
        "replaced" -> OrderActivityPhase.REPLACED
        "rejected", "failed" -> OrderActivityPhase.REJECTED
        else -> OrderActivityPhase.WORKING
    }

    fun isTerminal(order: AlpacaOrder): Boolean = phase(order.status).isTerminal

    fun lastActivityEpochMs(order: AlpacaOrder, fallbackNowMs: Long = System.currentTimeMillis()): Long {
        val candidates = listOf(
            order.updatedAt,
            order.filledAt,
            order.canceledAt,
            order.failedAt,
            order.expiredAt,
            order.replacedAt,
            order.submittedAt,
            order.createdAt,
        ).mapNotNull { AlpacaDateParser.parseEpochMillis(it) }
        return candidates.maxOrNull() ?: fallbackNowMs
    }

    fun staleAtEpochMs(phase: OrderActivityPhase, nowMs: Long = System.currentTimeMillis()): Long =
        nowMs + if (phase.isTerminal) TERMINAL_LINGER_MS else WORKING_STALE_INTERVAL_MS

    fun dismissalAtEpochMs(phase: OrderActivityPhase, nowMs: Long = System.currentTimeMillis()): Long? =
        if (phase.isTerminal) nowMs + TERMINAL_LINGER_MS else null

    fun representativeOrder(orders: List<AlpacaOrder>, nowMs: Long = System.currentTimeMillis()): AlpacaOrder? {
        val working = orders.filter { !isTerminal(it) }
        if (working.isNotEmpty()) {
            return working.maxByOrNull { lastActivityEpochMs(it, nowMs) }
        }
        val cutoff = nowMs - TERMINAL_LINGER_MS
        return orders
            .filter { isTerminal(it) && lastActivityEpochMs(it, nowMs) >= cutoff }
            .maxByOrNull { lastActivityEpochMs(it, nowMs) }
    }

    fun workingOrderCount(orders: List<AlpacaOrder>): Int =
        orders.count { !isTerminal(it) }

    fun fillProgress(order: AlpacaOrder): BigDecimal {
        val total = totalUnits(order) ?: return BigDecimal.ZERO
        if (total <= BigDecimal.ZERO) return BigDecimal.ZERO
        val filled = filledUnits(order) ?: return BigDecimal.ZERO
        if (filled <= BigDecimal.ZERO) return BigDecimal.ZERO
        val ratio = BigDecimalMath.ratio(filled, total) ?: return BigDecimal.ZERO
        return ratio.coerceIn(BigDecimal.ZERO, BigDecimal.ONE)
    }

    fun filledUnits(order: AlpacaOrder): BigDecimal? = NumberParser.decimal(order.filledQuantity)

    fun totalUnits(order: AlpacaOrder): BigDecimal? = NumberParser.decimal(order.quantity)

    private fun normalized(status: String?): String? =
        status?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
}

/**
 * Bilingual formatter for Android Ongoing Lock-Screen notifications,
 * ported 1:1 from upstream `Services/LiveActivities/LiveActivityPresentation.swift`.
 */
object LiveActivityPresentation {
    fun orderContent(
        order: AlpacaOrder,
        additionalWorkingCount: Int,
        isChinese: Boolean,
        nowMs: Long = System.currentTimeMillis(),
    ): OrderOngoingContent {
        val phase = LiveActivityPolicy.phase(order.status)
        val canCancel = order.supportsCancellation
        val side = OrderActivitySide.fromRaw(order.side)
        val activityMs = LiveActivityPolicy.lastActivityEpochMs(order, nowMs)

        return OrderOngoingContent(
            orderId = order.id,
            symbol = order.symbol.trim().uppercase(),
            side = side,
            sideLabel = sideLabel(order.side, isChinese),
            orderTypeLabel = orderTypeLabel(order.type ?: order.orderType, isChinese),
            phase = phase,
            statusTitle = orderStatusLabel(phase, isChinese),
            detailLine = detailLine(order, isChinese),
            fillProgress = LiveActivityPolicy.fillProgress(order),
            fillRatioText = fillRatioText(order),
            asOfText = asOfText(activityMs, isChinese),
            cancelActionTitle = if (canCancel) (if (isChinese) "撤单" else "Cancel") else null,
            additionalOrdersText = if (additionalWorkingCount > 0) {
                if (isChinese) "+$additionalWorkingCount 笔进行中" else "+$additionalWorkingCount working"
            } else {
                null
            },
            allowsCancellation = canCancel,
        )
    }

    fun sessionContent(
        activeInterval: AssetSessionInterval,
        progress: AssetSessionProgress,
        account: AlpacaAccount?,
        workingOrders: Int,
        marketName: String,
        isChinese: Boolean,
    ): SessionOngoingContent {
        val segments = progress.intervals.map { interval ->
            val durationSec = ((interval.endEpochMillis - interval.startEpochMillis) / 1000L).coerceAtLeast(1L)
            SessionActivitySegment(
                id = interval.id,
                title = sessionPhaseShort(interval.session, isChinese),
                weightSeconds = durationSec,
                isActive = interval.id == activeInterval.id,
            )
        }
        val summary = sessionSummary(account)
        val trailingText = when {
            workingOrders > 0 -> if (isChinese) "$workingOrders 笔委托" else "$workingOrders working"
            else -> if (isChinese) "无进行中委托" else "None working"
        }

        return SessionOngoingContent(
            marketName = marketName,
            phaseTitle = sessionPhaseLabel(activeInterval.session, isChinese),
            session = activeInterval.session,
            countdownLabel = countdownLabel(activeInterval.session, isChinese),
            sessionStartEpochMs = activeInterval.startEpochMillis,
            transitionAtEpochMs = activeInterval.endEpochMillis,
            cycleStartEpochMs = progress.cycleStartEpochMillis ?: activeInterval.startEpochMillis,
            cycleEndEpochMs = progress.cycleEndEpochMillis ?: activeInterval.endEpochMillis,
            segments = segments,
            summaryText = summary?.first,
            summaryIsNegative = summary?.second ?: false,
            trailingText = trailingText,
        )
    }

    fun orderStatusLabel(phase: OrderActivityPhase, isChinese: Boolean): String = when (phase) {
        OrderActivityPhase.SUBMITTED -> if (isChinese) "已提交" else "Submitted"
        OrderActivityPhase.WORKING -> if (isChinese) "委托中" else "Working"
        OrderActivityPhase.PARTIALLY_FILLED -> if (isChinese) "部分成交" else "Partially filled"
        OrderActivityPhase.CANCEL_REQUESTED -> if (isChinese) "撤单中" else "Canceling"
        OrderActivityPhase.FILLED -> if (isChinese) "已成交" else "Filled"
        OrderActivityPhase.CANCELED -> if (isChinese) "已撤单" else "Canceled"
        OrderActivityPhase.EXPIRED -> if (isChinese) "已过期" else "Expired"
        OrderActivityPhase.REPLACED -> if (isChinese) "已改单" else "Replaced"
        OrderActivityPhase.REJECTED -> if (isChinese) "已拒绝" else "Rejected"
    }

    fun sideLabel(side: String?, isChinese: Boolean): String = when (side?.trim()?.lowercase()) {
        "buy" -> if (isChinese) "买入" else "Buy"
        "sell" -> if (isChinese) "卖出" else "Sell"
        else -> side?.trim()?.uppercase()?.ifEmpty { AppFormatting.PLACEHOLDER } ?: AppFormatting.PLACEHOLDER
    }

    fun orderTypeLabel(rawType: String?, isChinese: Boolean): String = when (rawType?.trim()?.lowercase()) {
        "market" -> if (isChinese) "市价单" else "Market"
        "limit" -> if (isChinese) "限价单" else "Limit"
        "stop" -> if (isChinese) "止损单" else "Stop"
        "stop_limit" -> if (isChinese) "止损限价" else "Stop Limit"
        "trailing_stop" -> if (isChinese) "追踪止损" else "Trailing Stop"
        else -> rawType?.trim()?.uppercase()?.ifEmpty { AppFormatting.PLACEHOLDER } ?: AppFormatting.PLACEHOLDER
    }

    fun asOfText(epochMs: Long, isChinese: Boolean): String {
        val time = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
            .withZone(ZoneId.systemDefault())
            .format(Instant.ofEpochMilli(epochMs))
        return if (isChinese) "更新于 $time" else "as of $time"
    }

    private fun detailLine(order: AlpacaOrder, isChinese: Boolean): String {
        val filledQty = NumberParser.decimal(order.filledQuantity) ?: BigDecimal.ZERO
        if (filledQty > BigDecimal.ZERO) {
            NotificationPresentation.formattedPrice(order.filledAveragePrice)?.let { avg ->
                return if (isChinese) "均价 $avg" else "Avg $avg"
            }
        }
        NotificationPresentation.formattedPrice(order.limitPrice)?.let { lim ->
            return if (isChinese) "限价 $lim" else "Limit $lim"
        }
        NotificationPresentation.formattedPrice(order.stopPrice)?.let { stp ->
            return if (isChinese) "价格 $stp" else "Price $stp"
        }
        NotificationPresentation.formattedPrice(order.notional)?.let { amt ->
            return if (isChinese) "金额 $amt" else "Amount $amt"
        }
        return ""
    }

    private fun fillRatioText(order: AlpacaOrder): String {
        val filled = compactQty(order.filledQuantity, placeholder = "0")
        if (!order.quantity.isNullOrBlank()) {
            return "$filled/${compactQty(order.quantity, placeholder = AppFormatting.PLACEHOLDER)}"
        }
        if (!order.notional.isNullOrBlank()) {
            return AppFormatting.money(order.notional)
        }
        return filled
    }

    private fun compactQty(raw: String?, placeholder: String): String {
        val dec = NumberParser.decimal(raw) ?: return AppFormatting.numberText(raw, placeholder)
        val stripped = dec.stripTrailingZeros()
        return if (stripped.scale() <= 0) {
            stripped.toPlainString()
        } else {
            stripped.setScale(minOf(4, stripped.scale()), RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
        }
    }

    private fun sessionPhaseShort(session: MarketSessionKind, isChinese: Boolean): String = when (session) {
        MarketSessionKind.OVERNIGHT -> if (isChinese) "夜盘" else "OVN"
        MarketSessionKind.PRE_MARKET -> if (isChinese) "盘前" else "PRE"
        MarketSessionKind.REGULAR -> if (isChinese) "盘中" else "REG"
        MarketSessionKind.AFTER_HOURS -> if (isChinese) "盘后" else "AFTER"
    }

    private fun sessionPhaseLabel(session: MarketSessionKind, isChinese: Boolean): String = when (session) {
        MarketSessionKind.OVERNIGHT -> if (isChinese) "夜盘" else "Overnight"
        MarketSessionKind.PRE_MARKET -> if (isChinese) "盘前" else "Pre-market"
        MarketSessionKind.REGULAR -> if (isChinese) "盘中" else "Regular"
        MarketSessionKind.AFTER_HOURS -> if (isChinese) "盘后" else "After hours"
    }

    private fun countdownLabel(session: MarketSessionKind, isChinese: Boolean): String = when (session) {
        MarketSessionKind.REGULAR, MarketSessionKind.AFTER_HOURS -> if (isChinese) "距收盘" else "closes"
        MarketSessionKind.PRE_MARKET, MarketSessionKind.OVERNIGHT -> if (isChinese) "距开盘" else "opens"
    }

    private fun sessionSummary(account: AlpacaAccount?): Pair<String, Boolean>? {
        val equity = account?.equityDecimal ?: return null
        val lastEquity = account.lastEquityDecimal ?: return null
        if (lastEquity <= BigDecimal.ZERO) return null
        val delta = equity.subtract(lastEquity)
        val pct = BigDecimalMath.fractionalChange(equity, lastEquity) ?: return null
        val text = "${AppFormatting.signedMoney(delta)} (${AppFormatting.signedPercent(pct)})"
        return text to (delta < BigDecimal.ZERO)
    }
}
