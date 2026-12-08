package com.zhmushan.vicu.feature.orders

import android.content.res.Resources
import com.zhmushan.vicu.R
import com.zhmushan.vicu.core.model.AlpacaOrder
import com.zhmushan.vicu.core.model.AlpacaReplaceOrderRequest
import com.zhmushan.vicu.core.model.AppFormatting
import com.zhmushan.vicu.core.model.DecimalParser
import com.zhmushan.vicu.core.model.NumberParser
import com.zhmushan.vicu.core.model.NumberText
import com.zhmushan.vicu.core.model.OrderDraft
import com.zhmushan.vicu.core.model.OrderSizingValidator
import com.zhmushan.vicu.core.model.TimeInForce
import java.math.BigDecimal
import java.math.RoundingMode

data class OrderModificationDiff(
    val label: String,
    val previousValue: String,
    val updatedValue: String,
)

enum class OrderModificationError {
    NOT_REPLACEABLE,
    NO_CHANGES,
    INVALID_LIMIT_PRICE,
    INVALID_STOP_PRICE,
    INVALID_PRICE_INCREMENT,
    INVALID_QUANTITY,
    QUANTITY_BELOW_FILLED,
    GTC_REQUIRES_WHOLE_SHARES,
}

/**
 * Pure [BigDecimal] single-sheet order modification state aligned with upstream
 * `Features/Orders/OrderModificationSheet.swift`.
 */
data class OrderModificationDraft(
    val order: AlpacaOrder,
    val limitPriceText: String,
    val stopPriceText: String,
    val quantityText: String,
    val timeInForce: TimeInForce,
) {
    val supportsLimitPrice: Boolean
        get() = order.supportsLimitPriceEditing

    val supportsStopPrice: Boolean
        get() = order.supportsStopPriceEditing

    val supportsQuantityEditing: Boolean
        get() = !order.isNotionalOrder && !order.quantity.isNullOrBlank()

    val supportsTimeInForceEditing: Boolean
        get() = true

    val filledQuantityDecimal: BigDecimal
        get() = NumberParser.decimal(order.filledQuantity)?.max(BigDecimal.ZERO) ?: BigDecimal.ZERO

    val parsedLimitPrice: BigDecimal?
        get() = normalizePriceText(limitPriceText)?.let { DecimalParser.parse(it) }

    val parsedStopPrice: BigDecimal?
        get() = normalizePriceText(stopPriceText)?.let { DecimalParser.parse(it) }

    val parsedQuantity: BigDecimal?
        get() = normalizeSizeText(quantityText)?.let { NumberParser.decimal(it) }

    private val originalLimitPrice: BigDecimal?
        get() = order.limitPrice?.let { NumberParser.decimal(it) }

    private val originalStopPrice: BigDecimal?
        get() = order.stopPrice?.let { NumberParser.decimal(it) }

    private val originalQuantity: BigDecimal?
        get() = order.quantity?.let { NumberParser.decimal(it) }

    private val originalTimeInForce: TimeInForce
        get() = parseTimeInForce(order.timeInForce)

    val availableTimeInForces: List<TimeInForce>
        get() = when (order.normalizedType) {
            "limit", "stop", "stop_limit", "trailing_stop" -> listOf(TimeInForce.DAY, TimeInForce.GTC)
            else -> listOf(TimeInForce.DAY)
        }

    fun stepLimitPrice(steps: Int, referencePrice: BigDecimal? = null): OrderModificationDraft {
        if (!supportsLimitPrice || steps == 0) return this
        val base = parsedLimitPrice?.takeIf { it > BigDecimal.ZERO }
            ?: originalLimitPrice?.takeIf { it > BigDecimal.ZERO }
            ?: referencePrice?.takeIf { it > BigDecimal.ZERO }
            ?: BigDecimal("1.00")
        val next = OrderSizingValidator.stepPrice(base, steps)
        return copy(limitPriceText = OrderSizingValidator.apiPriceString(next))
    }

    fun stepStopPrice(steps: Int, referencePrice: BigDecimal? = null): OrderModificationDraft {
        if (!supportsStopPrice || steps == 0) return this
        val base = parsedStopPrice?.takeIf { it > BigDecimal.ZERO }
            ?: originalStopPrice?.takeIf { it > BigDecimal.ZERO }
            ?: referencePrice?.takeIf { it > BigDecimal.ZERO }
            ?: BigDecimal("1.00")
        val next = OrderSizingValidator.stepPrice(base, steps)
        return copy(stopPriceText = OrderSizingValidator.apiPriceString(next))
    }

    fun applyBookLimitPrice(price: BigDecimal?): OrderModificationDraft {
        if (!supportsLimitPrice || price == null || price <= BigDecimal.ZERO) return this
        return copy(limitPriceText = OrderSizingValidator.apiPriceString(price))
    }

    fun validate(): OrderModificationError? {
        if (!order.supportsPriceReplacement) {
            return OrderModificationError.NOT_REPLACEABLE
        }

        if (supportsLimitPrice) {
            val normalizedLimit = normalizePriceText(limitPriceText) ?: return OrderModificationError.INVALID_LIMIT_PRICE
            val limit = DecimalParser.parse(normalizedLimit) ?: return OrderModificationError.INVALID_LIMIT_PRICE
            if (limit <= BigDecimal.ZERO) return OrderModificationError.INVALID_LIMIT_PRICE
            if (!OrderDraft.isValidPriceIncrement(normalizedLimit)) {
                return OrderModificationError.INVALID_PRICE_INCREMENT
            }
        }

        if (supportsStopPrice) {
            val normalizedStop = normalizePriceText(stopPriceText) ?: return OrderModificationError.INVALID_STOP_PRICE
            val stop = DecimalParser.parse(normalizedStop) ?: return OrderModificationError.INVALID_STOP_PRICE
            if (stop <= BigDecimal.ZERO) return OrderModificationError.INVALID_STOP_PRICE
            if (!OrderDraft.isValidPriceIncrement(normalizedStop)) {
                return OrderModificationError.INVALID_PRICE_INCREMENT
            }
        }

        if (supportsQuantityEditing) {
            val qty = parsedQuantity ?: return OrderModificationError.INVALID_QUANTITY
            if (qty <= BigDecimal.ZERO) return OrderModificationError.INVALID_QUANTITY
            if (qty.stripTrailingZeros().scale() > 6) {
                return OrderModificationError.INVALID_QUANTITY
            }
            if (filledQuantityDecimal > BigDecimal.ZERO && qty <= filledQuantityDecimal) {
                return OrderModificationError.QUANTITY_BELOW_FILLED
            }
            if (timeInForce != TimeInForce.DAY && qty.stripTrailingZeros().scale() > 0) {
                return OrderModificationError.GTC_REQUIRES_WHOLE_SHARES
            }
        }

        if (toReplaceRequest() == null) {
            return OrderModificationError.NO_CHANGES
        }
        return null
    }

    fun pendingDiffs(resources: Resources, currencyCode: String = "USD"): List<OrderModificationDiff> = buildList {
        if (supportsLimitPrice && isLimitChanged()) {
            add(
                OrderModificationDiff(
                    label = resources.getString(R.string.orders_detail_limit_price),
                    previousValue = originalLimitPrice?.let { AppFormatting.money(it, currencyCode) } ?: "—",
                    updatedValue = parsedLimitPrice?.let { AppFormatting.money(it, currencyCode) } ?: "—",
                ),
            )
        }
        if (supportsStopPrice && isStopChanged()) {
            add(
                OrderModificationDiff(
                    label = resources.getString(R.string.orders_detail_stop_price),
                    previousValue = originalStopPrice?.let { AppFormatting.money(it, currencyCode) } ?: "—",
                    updatedValue = parsedStopPrice?.let { AppFormatting.money(it, currencyCode) } ?: "—",
                ),
            )
        }
        if (supportsQuantityEditing && isQuantityChanged()) {
            add(
                OrderModificationDiff(
                    label = resources.getString(R.string.orders_detail_quantity),
                    previousValue = originalQuantity?.let { NumberText.trimTrailingZeros(it.toPlainString()) } ?: "—",
                    updatedValue = parsedQuantity?.let { NumberText.trimTrailingZeros(it.toPlainString()) } ?: "—",
                ),
            )
        }
        if (timeInForce != originalTimeInForce) {
            add(
                OrderModificationDiff(
                    label = resources.getString(R.string.orders_detail_time_in_force),
                    previousValue = originalTimeInForce.rawValue.uppercase(),
                    updatedValue = timeInForce.rawValue.uppercase(),
                ),
            )
        }
    }

    fun toReplaceRequest(clientOrderId: String? = null): AlpacaReplaceOrderRequest? {
        val nextLimit = if (supportsLimitPrice && isLimitChanged()) {
            parsedLimitPrice?.let { OrderSizingValidator.apiPriceString(it) }
        } else {
            null
        }
        val nextStop = if (supportsStopPrice && isStopChanged()) {
            parsedStopPrice?.let { OrderSizingValidator.apiPriceString(it) }
        } else {
            null
        }
        val nextQty = if (supportsQuantityEditing && isQuantityChanged()) {
            parsedQuantity?.let {
                val stripped = it.stripTrailingZeros()
                if (stripped.scale() <= 0) stripped.setScale(0, RoundingMode.UNNECESSARY).toPlainString()
                else stripped.toPlainString()
            }
        } else {
            null
        }
        val nextTif = if (timeInForce != originalTimeInForce) timeInForce else null

        if (nextLimit == null && nextStop == null && nextQty == null && nextTif == null) {
            return null
        }

        return AlpacaReplaceOrderRequest.modify(
            limitPrice = nextLimit,
            stopPrice = nextStop,
            quantity = nextQty,
            timeInForce = nextTif,
            clientOrderId = clientOrderId,
        )
    }

    private fun isLimitChanged(): Boolean {
        val next = parsedLimitPrice ?: return false
        val orig = originalLimitPrice ?: return true
        return next.compareTo(orig) != 0
    }

    private fun isStopChanged(): Boolean {
        val next = parsedStopPrice ?: return false
        val orig = originalStopPrice ?: return true
        return next.compareTo(orig) != 0
    }

    private fun isQuantityChanged(): Boolean {
        val next = parsedQuantity ?: return false
        val orig = originalQuantity ?: return true
        return next.compareTo(orig) != 0
    }

    companion object {
        fun fromOrder(order: AlpacaOrder): OrderModificationDraft = OrderModificationDraft(
            order = order,
            limitPriceText = order.limitPrice?.let { NumberText.trimTrailingZeros(it) }.orEmpty(),
            stopPriceText = order.stopPrice?.let { NumberText.trimTrailingZeros(it) }.orEmpty(),
            quantityText = order.quantity?.let { NumberText.trimTrailingZeros(it) }.orEmpty(),
            timeInForce = parseTimeInForce(order.timeInForce),
        )

        private fun parseTimeInForce(raw: String?): TimeInForce =
            TimeInForce.entries.firstOrNull { it.rawValue.equals(raw?.trim(), ignoreCase = true) } ?: TimeInForce.DAY

        fun localizeError(
            error: OrderModificationError,
            order: AlpacaOrder,
            resources: Resources,
        ): String = when (error) {
            OrderModificationError.NOT_REPLACEABLE -> resources.getString(R.string.orders_error_not_replaceable)
            OrderModificationError.NO_CHANGES -> resources.getString(R.string.orders_error_no_changes)
            OrderModificationError.INVALID_LIMIT_PRICE -> resources.getString(R.string.orders_error_invalid_price)
            OrderModificationError.INVALID_STOP_PRICE -> resources.getString(R.string.android_orders_modify_error_invalid_stop)
            OrderModificationError.INVALID_PRICE_INCREMENT -> resources.getString(R.string.android_orders_modify_error_increment)
            OrderModificationError.INVALID_QUANTITY -> resources.getString(R.string.orders_error_invalid_quantity)
            OrderModificationError.QUANTITY_BELOW_FILLED -> resources.getString(
                R.string.orders_error_quantity_below_filled_format,
                order.filledQuantity?.let { NumberText.trimTrailingZeros(it) } ?: "0",
            )
            OrderModificationError.GTC_REQUIRES_WHOLE_SHARES -> resources.getString(R.string.orders_error_gtc_requires_whole_shares)
        }

        private fun normalizePriceText(raw: String): String? =
            raw.trim().replace(',', '.').takeIf { it.isNotEmpty() }

        private fun normalizeSizeText(raw: String): String? =
            OrderDraft.normalizedSizeText(raw).takeIf { it.isNotEmpty() }
    }
}
