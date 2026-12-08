package com.zhmushan.vicu.feature.options

import android.content.res.Resources
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zhmushan.vicu.R
import com.zhmushan.vicu.core.charts.OptionPayoffChartCard
import com.zhmushan.vicu.core.charts.OptionPayoffLabels
import com.zhmushan.vicu.core.designsystem.VicuActionSheet
import com.zhmushan.vicu.core.designsystem.VicuSheetActionButton
import com.zhmushan.vicu.core.designsystem.VicuSheetInfoCard
import com.zhmushan.vicu.core.designsystem.VicuSheetInfoItem
import com.zhmushan.vicu.core.designsystem.VicuSheetWarningNote
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.model.AppFormatting
import com.zhmushan.vicu.core.model.OptionFormatting
import com.zhmushan.vicu.core.model.OrderPositionIntent
import com.zhmushan.vicu.core.model.OrderSide

@Composable
fun rememberOptionPayoffLabels(underlyingSymbol: String): OptionPayoffLabels {
    val cleanSymbol = underlyingSymbol.trim().uppercase()
    val title = stringResource(R.string.trade_option_payoff_title)
    val previewBadge = stringResource(R.string.trade_option_payoff_preview_badge)
    val scrubHint = stringResource(R.string.trade_option_payoff_scrub_hint)
    val atCurrentSpot = stringResource(R.string.trade_option_payoff_at_current_spot)
    val maxProfit = stringResource(R.string.trade_option_payoff_max_profit)
    val breakeven = stringResource(R.string.trade_option_payoff_breakeven)
    val maxLoss = stringResource(R.string.trade_option_payoff_max_loss)
    val unlimited = stringResource(R.string.trade_option_payoff_unlimited)
    val resources = androidx.compose.ui.platform.LocalContext.current.resources

    return OptionPayoffLabels(
        title = title,
        previewBadge = previewBadge,
        scrubHint = scrubHint,
        atCurrentSpot = atCurrentSpot,
        atExpiryPriceText = { formattedPrice ->
            resources.getString(R.string.trade_option_payoff_at_expiry_price_format, cleanSymbol, formattedPrice)
        },
        maxProfit = maxProfit,
        breakeven = breakeven,
        maxLoss = maxLoss,
        unlimited = unlimited,
    )
}

fun optionIntentLabel(intent: OrderPositionIntent, resources: Resources): String = when (intent) {
    OrderPositionIntent.BUY_TO_OPEN -> resources.getString(R.string.trade_option_intent_buy_to_open)
    OrderPositionIntent.SELL_TO_OPEN -> resources.getString(R.string.trade_option_intent_sell_to_open)
    OrderPositionIntent.BUY_TO_CLOSE -> resources.getString(R.string.trade_option_intent_buy_to_close)
    OrderPositionIntent.SELL_TO_CLOSE -> resources.getString(R.string.trade_option_intent_sell_to_close)
}

@Composable
fun OptionTradeConfirmationSheet(
    snapshot: OptionOrderConfirmationSnapshot,
    isSubmitting: Boolean,
    submitErrorMessage: String?,
    onDismiss: () -> Unit,
    onConfirmSubmit: () -> Unit,
) {
    val colors = VicuTheme.colors
    val spacing = VicuTheme.spacing
    val resources = androidx.compose.ui.platform.LocalContext.current.resources
    val isBuy = snapshot.intent.side == OrderSide.BUY
    val ctaTint = if (isBuy) colors.positive else colors.negative
    val contractUnit = stringResource(R.string.trade_option_contract_unit)

    val title = if (isBuy) {
        stringResource(R.string.android_options_review_buy)
    } else {
        stringResource(R.string.android_options_review_sell)
    }

    VicuActionSheet(
        title = title,
        onDismissRequest = onDismiss,
        isSubmitting = isSubmitting,
        closeContentDescription = stringResource(R.string.common_close),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = spacing.pageHorizontal, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            VicuSheetInfoCard(
                items = buildList {
                    add(
                        VicuSheetInfoItem(
                            title = stringResource(R.string.trade_option_contract_symbol),
                            value = snapshot.contractSymbol,
                            isMonospaced = true,
                        ),
                    )
                    add(
                        VicuSheetInfoItem(
                            title = stringResource(R.string.android_options_intent_label),
                            value = optionIntentLabel(snapshot.intent, resources),
                            tint = ctaTint,
                        ),
                    )
                    add(
                        VicuSheetInfoItem(
                            title = stringResource(R.string.trade_option_contracts),
                            value = "${snapshot.requestedContracts} $contractUnit",
                            isMonospaced = true,
                        ),
                    )
                    add(
                        VicuSheetInfoItem(
                            title = stringResource(R.string.trade_confirm_limit_price),
                            value = OptionFormatting.optionMoney(snapshot.limitPrice, snapshot.currencyCode),
                            isMonospaced = true,
                        ),
                    )
                    add(
                        VicuSheetInfoItem(
                            title = stringResource(R.string.trade_option_multiplier),
                            value = stringResource(R.string.trade_option_multiplier_value),
                        ),
                    )
                    add(
                        VicuSheetInfoItem(
                            title = stringResource(R.string.trade_confirm_time_in_force),
                            value = stringResource(R.string.orders_detail_time_in_force_day),
                        ),
                    )
                    add(
                        VicuSheetInfoItem(
                            title = if (isBuy) {
                                stringResource(R.string.trade_simple_estimated_debit)
                            } else {
                                stringResource(R.string.trade_simple_estimated_credit)
                            },
                            value = AppFormatting.money(snapshot.estimatedNotional, snapshot.currencyCode),
                            tint = colors.textPrimary,
                            isMonospaced = true,
                        ),
                    )
                    if (snapshot.isDemoMode) {
                        add(
                            VicuSheetInfoItem(
                                title = stringResource(R.string.android_trade_confirm_account_mode),
                                value = stringResource(R.string.android_trade_account_mode_demo),
                                showStatusDot = true,
                                tint = colors.brandText,
                            ),
                        )
                    }
                },
            )

            snapshot.payoffSpec?.let { spec ->
                OptionPayoffChartCard(
                    spec = spec,
                    underlyingSymbol = snapshot.descriptor.underlyingSymbol,
                    labels = rememberOptionPayoffLabels(snapshot.descriptor.underlyingSymbol),
                )
            }

            if (!submitErrorMessage.isNullOrBlank()) {
                VicuSheetWarningNote(
                    message = submitErrorMessage,
                    tint = colors.negative,
                )
            } else {
                VicuSheetWarningNote(
                    message = stringResource(R.string.android_options_limit_day_hint),
                    tint = colors.textSecondary,
                )
            }

            VicuSheetActionButton(
                text = if (isSubmitting) {
                    stringResource(R.string.trade_simple_submitting)
                } else if (isBuy) {
                    stringResource(R.string.android_options_submit_buy)
                } else {
                    stringResource(R.string.android_options_submit_sell)
                },
                onClick = onConfirmSubmit,
                tint = ctaTint,
                isSubmitting = isSubmitting,
                modifier = Modifier.padding(bottom = 12.dp),
            )
        }
    }
}
