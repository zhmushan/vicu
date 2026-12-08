package com.zhmushan.vicu.feature.orders

import android.content.res.Resources
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.zhmushan.vicu.R
import com.zhmushan.vicu.core.designsystem.VicuColors
import com.zhmushan.vicu.core.model.AlpacaDateParser
import com.zhmushan.vicu.core.model.AlpacaOrder
import com.zhmushan.vicu.core.model.AppFormatting
import com.zhmushan.vicu.core.model.NumberParser
import com.zhmushan.vicu.core.model.NumberText
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Immutable
data class OrderPerformanceBreakdown(
    val realizedPnl: BigDecimal?,
    val matchedQuantity: BigDecimal?,
    val avgEntryPrice: BigDecimal?,
    val avgExitPrice: BigDecimal?,
    val returnFraction: BigDecimal?,
)

object OrderDisplayFormatters {

    private val etFormatter = DateTimeFormatter.ofPattern("MMM d, HH:mm", Locale.US)
        .withZone(ZoneId.of("America/New_York"))

    private val fullEtFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy HH:mm:ss 'ET'", Locale.US)
        .withZone(ZoneId.of("America/New_York"))

    fun sideLabel(rawSide: String?, resources: Resources): String =
        if (rawSide.equals("buy", ignoreCase = true)) {
            resources.getString(R.string.orders_detail_side_buy)
        } else {
            resources.getString(R.string.orders_detail_side_sell)
        }

    fun statusLabel(rawStatus: String?, resources: Resources): String =
        when (rawStatus?.trim()?.lowercase()) {
            "accepted" -> resources.getString(R.string.orders_detail_status_accepted)
            "accepted_for_bidding", "new", "pending_new", "calculated" -> resources.getString(R.string.orders_detail_status_accepted)
            "partially_filled" -> resources.getString(R.string.orders_detail_status_partially_filled)
            "filled" -> resources.getString(R.string.orders_detail_status_filled)
            "canceled" -> resources.getString(R.string.orders_detail_status_canceled)
            "pending_cancel" -> resources.getString(R.string.orders_detail_status_pending_cancel)
            "pending_replace" -> resources.getString(R.string.orders_detail_status_pending_replace)
            "replaced" -> resources.getString(R.string.orders_detail_status_replaced)
            "expired" -> resources.getString(R.string.orders_detail_status_expired)
            "failed", "rejected" -> resources.getString(R.string.orders_detail_status_failed)
            "held" -> resources.getString(R.string.orders_detail_status_held)
            "stopped" -> resources.getString(R.string.orders_detail_status_stopped)
            "suspended" -> resources.getString(R.string.orders_detail_status_suspended)
            else -> rawStatus?.replaceFirstChar { it.uppercaseChar() }.orEmpty().ifEmpty { "—" }
        }

    fun statusTint(rawStatus: String?, colors: VicuColors): Color =
        when (rawStatus?.trim()?.lowercase()) {
            "filled" -> colors.positive
            "canceled", "expired", "rejected", "failed" -> colors.negative
            "replaced" -> colors.textSecondary
            else -> colors.warning
        }

    fun orderTypeLabel(rawType: String?, resources: Resources): String =
        when (rawType?.trim()?.lowercase()) {
            "market" -> resources.getString(R.string.orders_detail_order_type_market)
            "limit" -> resources.getString(R.string.orders_detail_order_type_limit)
            "stop" -> resources.getString(R.string.orders_detail_order_type_stop)
            "stop_limit" -> resources.getString(R.string.orders_detail_order_type_stop_limit)
            "trailing_stop" -> resources.getString(R.string.orders_detail_order_type_trailing_stop)
            else -> rawType?.uppercase().orEmpty().ifEmpty { "—" }
        }

    fun tifLabel(rawTif: String?, resources: Resources): String =
        when (rawTif?.trim()?.lowercase()) {
            "day" -> resources.getString(R.string.orders_detail_time_in_force_day)
            "gtc" -> resources.getString(R.string.orders_detail_time_in_force_gtc)
            "opg" -> resources.getString(R.string.orders_detail_time_in_force_opg)
            "cls" -> resources.getString(R.string.orders_detail_time_in_force_cls)
            "ioc" -> resources.getString(R.string.orders_detail_time_in_force_ioc)
            "fok" -> resources.getString(R.string.orders_detail_time_in_force_fok)
            else -> rawTif?.uppercase().orEmpty().ifEmpty { "—" }
        }

    fun compactTifLabel(rawTif: String?): String =
        when (rawTif?.trim()?.lowercase()) {
            "day" -> "Day"
            "gtc" -> "GTC"
            "ioc" -> "IOC"
            "fok" -> "FOK"
            "opg" -> "OPG"
            "cls" -> "CLS"
            else -> rawTif?.trim()?.uppercase().orEmpty().ifEmpty { "—" }
        }

    fun positionIntentLabel(rawIntent: String?, resources: Resources): String? =
        when (rawIntent?.trim()?.lowercase()) {
            "buy_to_open" -> resources.getString(R.string.orders_detail_position_intent_buy_to_open)
            "buy_to_close" -> resources.getString(R.string.orders_detail_position_intent_buy_to_close)
            "sell_to_open" -> resources.getString(R.string.orders_detail_position_intent_sell_to_open)
            "sell_to_close" -> resources.getString(R.string.orders_detail_position_intent_sell_to_close)
            else -> null
        }

    fun orderClassLabel(rawClass: String?, resources: Resources): String? =
        when (rawClass?.trim()?.lowercase()) {
            "simple" -> resources.getString(R.string.orders_detail_order_class_simple)
            "bracket" -> resources.getString(R.string.orders_detail_order_class_bracket)
            "oco" -> resources.getString(R.string.orders_detail_order_class_oco)
            "oto" -> resources.getString(R.string.orders_detail_order_class_oto)
            else -> null
        }

    fun compactQuantityOrNotional(order: AlpacaOrder, resources: Resources): String {
        val qty = order.quantity?.let { NumberParser.decimal(it) }?.takeIf { it > BigDecimal.ZERO }
        if (qty != null) {
            val trimmed = NumberText.trimTrailingZeros(qty.toPlainString())
            val isOption = order.assetClass.equals("us_option", ignoreCase = true) ||
                com.zhmushan.vicu.core.model.OptionContractDescriptor.isOccSymbol(order.symbol)
            return if (isOption) {
                "$trimmed ${resources.getString(R.string.trade_option_contract_unit)}"
            } else {
                resources.getString(R.string.android_home_shares_format, trimmed)
            }
        }
        val notional = order.notional?.let { NumberParser.decimal(it) }?.takeIf { it > BigDecimal.ZERO }
        if (notional != null) {
            return AppFormatting.money(notional)
        }
        return "—"
    }

    fun fillProgressText(order: AlpacaOrder, resources: Resources): String? {
        val total = NumberParser.decimal(order.quantity)?.takeIf { it > BigDecimal.ZERO } ?: return null
        val filled = NumberParser.decimal(order.filledQuantity)?.max(BigDecimal.ZERO) ?: BigDecimal.ZERO
        return resources.getString(
            R.string.android_orders_fill_progress_format,
            NumberText.trimTrailingZeros(filled.toPlainString()),
            NumberText.trimTrailingZeros(total.toPlainString()),
        )
    }

    fun displayPrice(order: AlpacaOrder, currencyCode: String = "USD"): String? {
        val filledAvg = NumberParser.decimal(order.filledAveragePrice)?.takeIf { it > BigDecimal.ZERO }
        if (filledAvg != null) {
            return AppFormatting.money(filledAvg, currencyCode)
        }
        val limit = NumberParser.decimal(order.limitPrice)?.takeIf { it > BigDecimal.ZERO }
        if (limit != null) {
            return AppFormatting.money(limit, currencyCode)
        }
        val stop = NumberParser.decimal(order.stopPrice)?.takeIf { it > BigDecimal.ZERO }
        if (stop != null) {
            return AppFormatting.money(stop, currencyCode)
        }
        return null
    }

    fun shortTimestampEt(iso: String?): String {
        val ms = AlpacaDateParser.parseEpochMillis(iso) ?: return "—"
        return etFormatter.format(Instant.ofEpochMilli(ms))
    }

    fun fullTimestampEt(iso: String?): String? {
        val ms = AlpacaDateParser.parseEpochMillis(iso) ?: return null
        return fullEtFormatter.format(Instant.ofEpochMilli(ms))
    }
}

/**
 * Pure [BigDecimal] FIFO realized P&L calculator for an individual closed/filled order
 * based strictly on historical fills for the same symbol (never fabricates missing cost basis).
 */
object OrderPerformanceCalculator {

    private data class OpenLot(
        val isLong: Boolean,
        var remainingQty: BigDecimal,
        val unitPrice: BigDecimal,
    )

    fun evaluateOrderPnl(
        targetOrder: AlpacaOrder,
        symbolHistory: List<AlpacaOrder>,
    ): OrderPerformanceBreakdown? {
        val targetFilledQty = NumberParser.decimal(targetOrder.filledQuantity)?.takeIf { it > BigDecimal.ZERO }
            ?: return null
        val targetAvgPrice = NumberParser.decimal(targetOrder.filledAveragePrice)?.takeIf { it > BigDecimal.ZERO }
            ?: return null
        val multiplier = if (targetOrder.assetClass.equals("us_option", ignoreCase = true)) {
            BigDecimal("100")
        } else {
            BigDecimal.ONE
        }

        val sortedFills = symbolHistory
            .asSequence()
            .filter {
                it.symbol.equals(targetOrder.symbol, ignoreCase = true) &&
                    (NumberParser.decimal(it.filledQuantity) ?: BigDecimal.ZERO) > BigDecimal.ZERO &&
                    (NumberParser.decimal(it.filledAveragePrice) ?: BigDecimal.ZERO) > BigDecimal.ZERO
            }
            .sortedWith(
                compareBy<AlpacaOrder> { order ->
                    AlpacaDateParser.parseEpochMillis(order.filledAt ?: order.submittedAt ?: order.createdAt)
                        ?: Long.MAX_VALUE
                }.thenBy { it.id },
            )
            .toList()

        if (sortedFills.none { it.id == targetOrder.id }) {
            return null
        }

        val lots = ArrayDeque<OpenLot>()
        for (fillOrder in sortedFills) {
            val fillQty = NumberParser.decimal(fillOrder.filledQuantity) ?: continue
            val fillPrice = NumberParser.decimal(fillOrder.filledAveragePrice) ?: continue
            val isBuy = fillOrder.side.equals("buy", ignoreCase = true)

            if (fillOrder.id == targetOrder.id) {
                var remainingToMatch = fillQty
                var matchedQty = BigDecimal.ZERO
                var weightedEntryCost = BigDecimal.ZERO
                var realized = BigDecimal.ZERO

                while (remainingToMatch > BigDecimal.ZERO &&
                    lots.isNotEmpty() &&
                    lots.first().isLong != isBuy
                ) {
                    val head = lots.first()
                    val matched = remainingToMatch.min(head.remainingQty)
                    val diff = if (head.isLong) {
                        fillPrice.subtract(head.unitPrice)
                    } else {
                        head.unitPrice.subtract(fillPrice)
                    }
                    realized = realized.add(diff.multiply(matched).multiply(multiplier))
                    matchedQty = matchedQty.add(matched)
                    weightedEntryCost = weightedEntryCost.add(head.unitPrice.multiply(matched))
                    head.remainingQty = head.remainingQty.subtract(matched)
                    remainingToMatch = remainingToMatch.subtract(matched)
                    if (head.remainingQty.compareTo(BigDecimal.ZERO) == 0) {
                        lots.removeFirst()
                    }
                }

                if (matchedQty <= BigDecimal.ZERO) {
                    // Opening trade only: report cumulative FIFO realized context on closed side = null
                    return null
                }

                val avgEntry = weightedEntryCost.divide(matchedQty, MathContext.DECIMAL128)
                val entryNotional = weightedEntryCost.multiply(multiplier)
                val retFraction = if (entryNotional > BigDecimal.ZERO) {
                    realized.divide(entryNotional, 6, RoundingMode.HALF_UP)
                } else {
                    null
                }
                return OrderPerformanceBreakdown(
                    realizedPnl = realized.setScale(2, RoundingMode.HALF_UP),
                    matchedQuantity = matchedQty,
                    avgEntryPrice = avgEntry.setScale(4, RoundingMode.HALF_UP),
                    avgExitPrice = targetAvgPrice.setScale(4, RoundingMode.HALF_UP),
                    returnFraction = retFraction,
                )
            }

            // Apply earlier fills to FIFO lot queue
            var remaining = fillQty
            while (remaining > BigDecimal.ZERO && lots.isNotEmpty() && lots.first().isLong != isBuy) {
                val head = lots.first()
                val matched = remaining.min(head.remainingQty)
                head.remainingQty = head.remainingQty.subtract(matched)
                remaining = remaining.subtract(matched)
                if (head.remainingQty.compareTo(BigDecimal.ZERO) == 0) {
                    lots.removeFirst()
                }
            }
            if (remaining > BigDecimal.ZERO) {
                lots.addLast(
                    OpenLot(
                        isLong = isBuy,
                        remainingQty = remaining,
                        unitPrice = fillPrice,
                    ),
                )
            }
        }

        return null
    }
}
