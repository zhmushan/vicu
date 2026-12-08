package com.zhmushan.vicu.feature.orders

import android.content.res.Resources
import androidx.compose.runtime.Composable
import com.zhmushan.vicu.R
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuSecondaryButton
import com.zhmushan.vicu.core.designsystem.VicuSheetActionButton
import com.zhmushan.vicu.core.designsystem.VicuSheetInfoCard
import com.zhmushan.vicu.core.designsystem.VicuSheetInfoItem
import com.zhmushan.vicu.core.designsystem.VicuSheetWarningNote
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.designsystem.VicuActionSheet
import com.zhmushan.vicu.core.model.AlpacaOrder
import com.zhmushan.vicu.core.model.AppFormatting
import com.zhmushan.vicu.core.model.NumberParser

/**
 * Explicit destructive confirmation sheet for canceling an open order.
 */
@Composable
fun OrderCancellationSheet(
    order: AlpacaOrder,
    isSubmitting: Boolean,
    errorMessage: String?,
    resources: Resources,
    onConfirmCancel: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = VicuTheme.colors
    val isBuy = order.side.equals("buy", ignoreCase = true)
    val sideTint = if (isBuy) colors.positive else colors.negative

    val items = buildList {
        add(
            VicuSheetInfoItem(
                title = resources.getString(R.string.orders_detail_side),
                value = "${OrderDisplayFormatters.sideLabel(order.side, resources)} ${order.symbol}",
                tint = sideTint,
            ),
        )
        add(
            VicuSheetInfoItem(
                title = resources.getString(R.string.orders_detail_order_type),
                value = OrderDisplayFormatters.orderTypeLabel(order.type ?: order.orderType, resources),
            ),
        )
        add(
            VicuSheetInfoItem(
                title = resources.getString(R.string.orders_detail_quantity),
                value = OrderDisplayFormatters.compactQuantityOrNotional(order, resources),
                isMonospaced = true,
            ),
        )
        order.limitPrice?.let { NumberParser.decimal(it) }?.let { lp ->
            add(
                VicuSheetInfoItem(
                    title = resources.getString(R.string.orders_detail_limit_price),
                    value = AppFormatting.money(lp),
                    isMonospaced = true,
                ),
            )
        }
        order.stopPrice?.let { NumberParser.decimal(it) }?.let { sp ->
            add(
                VicuSheetInfoItem(
                    title = resources.getString(R.string.orders_detail_stop_price),
                    value = AppFormatting.money(sp),
                    isMonospaced = true,
                ),
            )
        }
        add(
            VicuSheetInfoItem(
                title = resources.getString(R.string.orders_detail_status),
                value = OrderDisplayFormatters.statusLabel(order.status, resources),
                tint = OrderDisplayFormatters.statusTint(order.status, colors),
                showStatusDot = true,
            ),
        )
    }

    VicuActionSheet(
        title = resources.getString(R.string.orders_cancel_sheet_title),
        onDismissRequest = onDismiss,
        isSubmitting = isSubmitting,
    ) {
        VicuSheetInfoCard(items = items)

        if (!errorMessage.isNullOrBlank()) {
            VicuSheetWarningNote(
                message = errorMessage,
                icon = VicuIcons.State.Error,
                tint = colors.negative,
            )
        }

        VicuSheetActionButton(
            text = if (isSubmitting) {
                resources.getString(R.string.orders_cancel_sheet_hold_submitting)
            } else {
                resources.getString(R.string.orders_action_cancel)
            },
            tint = colors.negative,
            isSubmitting = isSubmitting,
            enabled = !isSubmitting,
            onClick = onConfirmCancel,
        )

        VicuSecondaryButton(
            text = resources.getString(R.string.trade_option_done),
            enabled = !isSubmitting,
            onClick = onDismiss,
        )
    }
}
