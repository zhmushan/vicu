package com.zhmushan.vicu.feature.trade

import android.content.res.Resources
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhmushan.vicu.R
import com.zhmushan.vicu.core.designsystem.VicuActionSheet
import com.zhmushan.vicu.core.designsystem.VicuCard
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuSecondaryButton
import com.zhmushan.vicu.core.designsystem.VicuSheetActionButton
import com.zhmushan.vicu.core.designsystem.VicuSheetInfoCard
import com.zhmushan.vicu.core.designsystem.VicuSheetInfoItem
import com.zhmushan.vicu.core.designsystem.VicuSheetWarningNote
import com.zhmushan.vicu.core.designsystem.VicuStatusBadge
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.model.AppFormatting
import com.zhmushan.vicu.core.model.DecimalParser
import com.zhmushan.vicu.core.model.NumberText
import com.zhmushan.vicu.core.model.OrderSide
import com.zhmushan.vicu.core.model.OrderType
import com.zhmushan.vicu.core.model.TimeInForce
import java.math.BigDecimal

/**
 * Unified pre-trade order confirmation bottom sheet aligned with upstream
 * `Features/Trade/TradeOrderConfirmationSheet.swift`.
 */
@Composable
fun TradeOrderConfirmationSheet(
    snapshot: TradeOrderConfirmationSnapshot,
    isSubmitting: Boolean,
    submitErrorMessage: String?,
    resources: Resources,
    onConfirmSubmit: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography

    val isBuy = snapshot.order.side == OrderSide.BUY
    val sideTint = if (isBuy) colors.positive else colors.negative
    val sideLabel = if (isBuy) {
        resources.getString(R.string.orders_detail_side_buy)
    } else {
        resources.getString(R.string.orders_detail_side_sell)
    }
    val sheetTitle = resources.getString(R.string.trade_simple_review_side_format, sideLabel)

    val accountModeLabel = when {
        snapshot.isDemoMode -> resources.getString(R.string.android_trade_account_mode_demo)
        snapshot.isShortSell -> resources.getString(R.string.android_trade_account_mode_short)
        snapshot.isMarginEnabled || snapshot.usesMarginBuyingPower -> resources.getString(R.string.android_trade_account_mode_margin)
        else -> resources.getString(R.string.android_trade_account_mode_cash)
    }
    val accountModeTint = when {
        snapshot.isDemoMode -> colors.brandText
        snapshot.isShortSell || snapshot.usesMarginBuyingPower -> colors.warning
        else -> colors.textPrimary
    }

    val orderTypeLabel = localizeOrderType(snapshot.originalOrderType, resources)
    val tifLabel = localizeTimeInForce(snapshot.submissionOrder.timeInForce, resources)
    val sessionLabel = if (snapshot.submissionOrder.extendedHours) {
        resources.getString(R.string.orders_detail_session_extended)
    } else {
        resources.getString(R.string.orders_detail_session_regular)
    }

    val infoItems = buildList {
        add(
            VicuSheetInfoItem(
                title = resources.getString(R.string.android_trade_confirm_order_type),
                value = orderTypeLabel,
            ),
        )
        add(
            VicuSheetInfoItem(
                title = resources.getString(R.string.android_trade_confirm_account_mode),
                value = accountModeLabel,
                tint = accountModeTint,
                showStatusDot = snapshot.isShortSell || snapshot.usesMarginBuyingPower,
            ),
        )
        if (snapshot.protectiveLimitPrice != null) {
            add(
                VicuSheetInfoItem(
                    title = resources.getString(R.string.trade_confirm_protective_limit_price),
                    value = AppFormatting.money(snapshot.protectiveLimitPrice, snapshot.currencyCode),
                    isMonospaced = true,
                ),
            )
        } else if (snapshot.originalOrderType.requiresLimitPrice) {
            val limit = DecimalParser.parse(snapshot.order.limitPriceText)
            if (limit != null) {
                add(
                    VicuSheetInfoItem(
                        title = resources.getString(R.string.trade_confirm_limit_price),
                        value = AppFormatting.money(limit, snapshot.currencyCode),
                        isMonospaced = true,
                    ),
                )
            }
        }
        if (snapshot.originalOrderType.requiresStopPrice) {
            val stop = DecimalParser.parse(snapshot.order.stopPriceText)
            if (stop != null) {
                add(
                    VicuSheetInfoItem(
                        title = resources.getString(R.string.android_trade_confirm_stop_price),
                        value = AppFormatting.money(stop, snapshot.currencyCode),
                        isMonospaced = true,
                    ),
                )
            }
        }
        add(
            VicuSheetInfoItem(
                title = resources.getString(R.string.trade_confirm_time_in_force),
                value = tifLabel,
            ),
        )
        add(
            VicuSheetInfoItem(
                title = resources.getString(R.string.trade_confirm_session),
                value = sessionLabel,
            ),
        )

        val directQty = DecimalParser.parse(snapshot.submissionOrder.quantityText)
        val displayQty = directQty ?: snapshot.estimatedQuantity
        if (displayQty != null) {
            val qtyStr = resources.getString(
                R.string.android_home_shares_format,
                NumberText.trimTrailingZeros(displayQty.toPlainString()),
            )
            add(
                VicuSheetInfoItem(
                    title = if (directQty != null) {
                        resources.getString(R.string.orders_detail_quantity)
                    } else {
                        resources.getString(R.string.android_trade_confirm_estimated_shares)
                    },
                    value = qtyStr,
                    isMonospaced = true,
                ),
            )
        }

        val execPrice = snapshot.estimatedExecutionPrice
        if (execPrice != null) {
            add(
                VicuSheetInfoItem(
                    title = resources.getString(R.string.trade_confirm_estimated_price),
                    value = AppFormatting.money(execPrice, snapshot.currencyCode),
                    isMonospaced = true,
                ),
            )
        }

        val estTotal = snapshot.estimatedNotional
        if (estTotal != null) {
            add(
                VicuSheetInfoItem(
                    title = if (isBuy) {
                        resources.getString(R.string.trade_simple_estimated_debit)
                    } else {
                        resources.getString(R.string.trade_simple_estimated_credit)
                    },
                    value = AppFormatting.money(estTotal, snapshot.currencyCode),
                    tint = colors.textPrimary,
                    isMonospaced = true,
                ),
            )
        }

        if (snapshot.submissionOrder.takeProfitStopLossEnabled) {
            DecimalParser.parse(snapshot.submissionOrder.takeProfitPriceText)?.let { tp ->
                val pctSuffix = snapshot.takeProfitReturnFraction?.let {
                    " (${AppFormatting.signedPercent(it)})"
                }.orEmpty()
                add(
                    VicuSheetInfoItem(
                        title = resources.getString(R.string.trade_confirm_take_profit_price),
                        value = AppFormatting.money(tp, snapshot.currencyCode) + pctSuffix,
                        tint = colors.positive,
                        isMonospaced = true,
                    ),
                )
            }
            DecimalParser.parse(snapshot.submissionOrder.stopLossPriceText)?.let { sl ->
                val pctSuffix = snapshot.stopLossReturnFraction?.let {
                    " (${AppFormatting.signedPercent(it)})"
                }.orEmpty()
                add(
                    VicuSheetInfoItem(
                        title = resources.getString(R.string.trade_confirm_stop_loss_price),
                        value = AppFormatting.money(sl, snapshot.currencyCode) + pctSuffix,
                        tint = colors.negative,
                        isMonospaced = true,
                    ),
                )
            }
        }
    }

    VicuActionSheet(
        title = sheetTitle,
        onDismissRequest = onDismiss,
        isSubmitting = isSubmitting,
    ) {
        VicuCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = snapshot.order.normalizedSymbol,
                        style = typography.heroValue.copy(fontSize = 22.sp),
                        color = colors.textPrimary,
                        maxLines = 1,
                    )
                    if (snapshot.assetName.isNotBlank()) {
                        Text(
                            text = snapshot.assetName,
                            style = typography.rowMeta,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                VicuStatusBadge(text = sideLabel, tint = sideTint, showDot = true)
            }
        }

        VicuSheetInfoCard(items = infoItems)

        if (snapshot.usesMarginBuyingPower && !snapshot.isShortSell) {
            VicuSheetWarningNote(
                message = resources.getString(R.string.trade_confirm_margin_buy_warning),
                icon = VicuIcons.State.Warning,
                tint = colors.warning,
            )
        }
        if (snapshot.isShortSell) {
            VicuSheetWarningNote(
                message = resources.getString(R.string.trade_confirm_short_sell_warning),
                icon = VicuIcons.State.Warning,
                tint = colors.warning,
            )
        }
        snapshot.warnings.forEach { warning ->
            VicuSheetWarningNote(
                message = warning,
                icon = VicuIcons.State.Warning,
                tint = colors.warning,
            )
        }
        if (!submitErrorMessage.isNullOrBlank()) {
            VicuSheetWarningNote(
                message = submitErrorMessage,
                icon = VicuIcons.State.Error,
                tint = colors.negative,
            )
        }

        VicuSheetActionButton(
            text = if (isSubmitting) {
                resources.getString(R.string.trade_simple_submitting)
            } else {
                resources.getString(R.string.trade_limit_title_format, sideLabel, snapshot.order.normalizedSymbol)
            },
            onClick = onConfirmSubmit,
            tint = sideTint,
            isSubmitting = isSubmitting,
            enabled = !isSubmitting,
        )
        VicuSecondaryButton(
            text = resources.getString(R.string.orders_action_cancel),
            enabled = !isSubmitting,
            onClick = onDismiss,
        )
    }
}

private fun androidx.compose.ui.unit.TextUnit.spOrDefault(): androidx.compose.ui.unit.TextUnit = this

internal fun localizeOrderType(type: OrderType, resources: Resources): String = when (type) {
    OrderType.MARKET -> resources.getString(R.string.orders_detail_order_type_market)
    OrderType.LIMIT -> resources.getString(R.string.orders_detail_order_type_limit)
    OrderType.STOP -> resources.getString(R.string.orders_detail_order_type_stop)
    OrderType.STOP_LIMIT -> resources.getString(R.string.orders_detail_order_type_stop_limit)
}

internal fun localizeTimeInForce(tif: TimeInForce, resources: Resources): String = when (tif) {
    TimeInForce.DAY -> resources.getString(R.string.orders_detail_time_in_force_day)
    TimeInForce.GTC -> resources.getString(R.string.orders_detail_time_in_force_gtc)
    TimeInForce.OPG -> resources.getString(R.string.orders_detail_time_in_force_opg)
    TimeInForce.CLS -> resources.getString(R.string.orders_detail_time_in_force_cls)
    TimeInForce.IOC -> resources.getString(R.string.orders_detail_time_in_force_ioc)
    TimeInForce.FOK -> resources.getString(R.string.orders_detail_time_in_force_fok)
}
