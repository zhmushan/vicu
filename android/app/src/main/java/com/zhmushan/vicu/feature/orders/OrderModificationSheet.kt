package com.zhmushan.vicu.feature.orders

import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhmushan.vicu.R
import com.zhmushan.vicu.core.designsystem.VicuActionSheet
import com.zhmushan.vicu.core.designsystem.VicuCapsuleChip
import com.zhmushan.vicu.core.designsystem.VicuCard
import com.zhmushan.vicu.core.designsystem.VicuCardDivider
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuSecondaryButton
import com.zhmushan.vicu.core.designsystem.VicuSheetActionButton
import com.zhmushan.vicu.core.designsystem.VicuSheetInfoCard
import com.zhmushan.vicu.core.designsystem.VicuSheetInfoItem
import com.zhmushan.vicu.core.designsystem.VicuSheetWarningNote
import com.zhmushan.vicu.core.designsystem.VicuStatusBadge
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.model.AlpacaOrder
import com.zhmushan.vicu.core.model.AlpacaReplaceOrderRequest
import com.zhmushan.vicu.core.model.AppFormatting
import com.zhmushan.vicu.core.model.NumberText
import com.zhmushan.vicu.feature.trade.localizeTimeInForce
import java.math.BigDecimal

/**
 * Single-sheet order modification modal aligned with upstream
 * `Features/Orders/OrderModificationSheet.swift`.
 * Allows updating Limit Price, Stop Price, Quantity, and Time in Force in one sheet.
 */
@Composable
fun OrderModificationSheet(
    order: AlpacaOrder,
    referencePrice: BigDecimal?,
    bidPrice: BigDecimal?,
    askPrice: BigDecimal?,
    isSubmitting: Boolean,
    submitErrorMessage: String?,
    resources: Resources,
    onSubmitReplace: (AlpacaReplaceOrderRequest) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val haptics = LocalHapticFeedback.current
    val focusManager = LocalFocusManager.current

    var draft by remember(order.id, order.updatedAt) {
        mutableStateOf(OrderModificationDraft.fromOrder(order))
    }

    val validationError = draft.validate()
    val pendingDiffs = draft.pendingDiffs(resources)
    val canSubmit = !isSubmitting && validationError == null

    val isBuy = order.side.equals("buy", ignoreCase = true)
    val sideTint = if (isBuy) colors.positive else colors.negative
    val sideLabel = OrderDisplayFormatters.sideLabel(order.side, resources)
    val typeLabel = OrderDisplayFormatters.orderTypeLabel(order.type ?: order.orderType, resources)

    VicuActionSheet(
        title = resources.getString(R.string.orders_replace_price_title),
        onDismissRequest = onDismiss,
        isSubmitting = isSubmitting,
    ) {
        // Order Header Card
        VicuCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = order.symbol,
                            style = typography.rowTitle.copy(fontWeight = FontWeight.Bold),
                            color = colors.textPrimary,
                        )
                        VicuStatusBadge(text = sideLabel, tint = sideTint, showDot = true)
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "$typeLabel · ${OrderDisplayFormatters.compactQuantityOrNotional(order, resources)}",
                        style = typography.rowMeta,
                        color = colors.textSecondary,
                    )
                    if (draft.filledQuantityDecimal > BigDecimal.ZERO) {
                        Text(
                            text = resources.getString(
                                R.string.orders_modify_filled_hint_format,
                                NumberText.trimTrailingZeros(draft.filledQuantityDecimal.toPlainString()),
                            ),
                            style = typography.caption.copy(fontFeatureSettings = "tnum"),
                            color = colors.warning,
                        )
                    }
                }
                if (referencePrice != null && referencePrice > BigDecimal.ZERO) {
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = resources.getString(R.string.orders_price_current),
                            style = typography.caption,
                            color = colors.textSecondary,
                        )
                        Text(
                            text = AppFormatting.money(referencePrice),
                            style = typography.rowValue.copy(fontFeatureSettings = "tnum"),
                            color = colors.textPrimary,
                        )
                    }
                }
            }
        }

        // Limit Price Field
        if (draft.supportsLimitPrice) {
            var focused by remember { mutableStateOf(false) }
            VicuCard(focusedBorderColor = if (focused) colors.brandText else null) {
                Text(
                    text = resources.getString(R.string.orders_detail_limit_price),
                    style = typography.caption,
                    color = colors.textSecondary,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "$",
                        style = typography.heroValue.copy(fontSize = 22.sp),
                        color = colors.textSecondary,
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    BasicTextField(
                        value = draft.limitPriceText,
                        onValueChange = { next: String ->
                            draft = draft.copy(limitPriceText = sanitizeDecimalInput(next))
                        },
                        enabled = !isSubmitting,
                        singleLine = true,
                        textStyle = typography.heroValue.copy(
                            fontSize = 22.sp,
                            fontFeatureSettings = "tnum",
                            color = colors.textPrimary,
                        ),
                        cursorBrush = SolidColor(colors.brandText),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Decimal,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                        modifier = Modifier
                            .weight(1f)
                            .onFocusChanged { focused = it.isFocused },
                    )
                    StepperButton(
                        icon = VicuIcons.Action.Minus,
                        contentDesc = resources.getString(R.string.trade_limit_decrease_price),
                        enabled = !isSubmitting,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            draft = draft.stepLimitPrice(-1, referencePrice)
                        },
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    StepperButton(
                        icon = VicuIcons.Action.Plus,
                        contentDesc = resources.getString(R.string.trade_limit_increase_price),
                        enabled = !isSubmitting,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            draft = draft.stepLimitPrice(1, referencePrice)
                        },
                    )
                }

                if (bidPrice != null || referencePrice != null || askPrice != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (bidPrice != null && bidPrice > BigDecimal.ZERO) {
                            VicuCapsuleChip(
                                label = "${resources.getString(R.string.trade_limit_bid)} ${AppFormatting.money(bidPrice)}",
                                selected = false,
                                onClick = { draft = draft.applyBookLimitPrice(bidPrice) },
                            )
                        }
                        if (referencePrice != null && referencePrice > BigDecimal.ZERO) {
                            VicuCapsuleChip(
                                label = "${resources.getString(R.string.trade_limit_mid)} ${AppFormatting.money(referencePrice)}",
                                selected = false,
                                onClick = { draft = draft.applyBookLimitPrice(referencePrice) },
                            )
                        }
                        if (askPrice != null && askPrice > BigDecimal.ZERO) {
                            VicuCapsuleChip(
                                label = "${resources.getString(R.string.trade_limit_ask)} ${AppFormatting.money(askPrice)}",
                                selected = false,
                                onClick = { draft = draft.applyBookLimitPrice(askPrice) },
                            )
                        }
                    }
                }
            }
        }

        // Stop Price Field
        if (draft.supportsStopPrice) {
            var focused by remember { mutableStateOf(false) }
            VicuCard(focusedBorderColor = if (focused) colors.brandText else null) {
                Text(
                    text = resources.getString(R.string.orders_detail_stop_price),
                    style = typography.caption,
                    color = colors.textSecondary,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "$",
                        style = typography.heroValue.copy(fontSize = 22.sp),
                        color = colors.textSecondary,
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    BasicTextField(
                        value = draft.stopPriceText,
                        onValueChange = { next: String ->
                            draft = draft.copy(stopPriceText = sanitizeDecimalInput(next))
                        },
                        enabled = !isSubmitting,
                        singleLine = true,
                        textStyle = typography.heroValue.copy(
                            fontSize = 22.sp,
                            fontFeatureSettings = "tnum",
                            color = colors.textPrimary,
                        ),
                        cursorBrush = SolidColor(colors.brandText),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Decimal,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                        modifier = Modifier
                            .weight(1f)
                            .onFocusChanged { focused = it.isFocused },
                    )
                    StepperButton(
                        icon = VicuIcons.Action.Minus,
                        contentDesc = resources.getString(R.string.android_trade_decrease_stop_price),
                        enabled = !isSubmitting,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            draft = draft.stepStopPrice(-1, referencePrice)
                        },
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    StepperButton(
                        icon = VicuIcons.Action.Plus,
                        contentDesc = resources.getString(R.string.android_trade_increase_stop_price),
                        enabled = !isSubmitting,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            draft = draft.stepStopPrice(1, referencePrice)
                        },
                    )
                }
            }
        }

        // Quantity & Time in Force Card
        VicuCard {
            if (draft.supportsQuantityEditing) {
                var qtyFocused by remember { mutableStateOf(false) }
                Text(
                    text = resources.getString(R.string.orders_detail_quantity),
                    style = typography.caption,
                    color = colors.textSecondary,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                        .background(colors.chipMutedFill)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    BasicTextField(
                        value = draft.quantityText,
                        onValueChange = { next ->
                            draft = draft.copy(quantityText = sanitizeDecimalInput(next))
                        },
                        enabled = !isSubmitting,
                        singleLine = true,
                        textStyle = typography.rowTitle.copy(
                            fontSize = 18.sp,
                            fontFeatureSettings = "tnum",
                            color = colors.textPrimary,
                        ),
                        cursorBrush = SolidColor(colors.brandText),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Decimal,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { qtyFocused = it.isFocused },
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                VicuCardDivider()
                Spacer(modifier = Modifier.height(12.dp))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = resources.getString(R.string.orders_detail_time_in_force),
                    style = typography.rowMeta,
                    color = colors.textSecondary,
                    modifier = Modifier.weight(1f),
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    draft.availableTimeInForces.forEach { tif ->
                        VicuCapsuleChip(
                            label = localizeTimeInForce(tif, resources),
                            selected = draft.timeInForce == tif,
                            onClick = { draft = draft.copy(timeInForce = tif) },
                        )
                    }
                }
            }
        }

        // Pending Diff Summary
        if (pendingDiffs.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = resources.getString(R.string.android_orders_modify_changes_title),
                    style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textSecondary,
                    maxLines = 1,
                )
                VicuSheetInfoCard(
                    items = pendingDiffs.map { diff ->
                        VicuSheetInfoItem(
                            title = diff.label,
                            value = "${diff.previousValue} → ${diff.updatedValue}",
                            tint = colors.brandText,
                            isMonospaced = true,
                        )
                    },
                )
            }
        }

        // Inline Validation / Error Note
        val displayError = submitErrorMessage ?: if (validationError != null && validationError != OrderModificationError.NO_CHANGES) {
            OrderModificationDraft.localizeError(validationError, order, resources)
        } else {
            null
        }
        if (!displayError.isNullOrBlank()) {
            VicuSheetWarningNote(
                message = displayError,
                icon = VicuIcons.State.Error,
                tint = colors.negative,
            )
        }

        VicuSheetActionButton(
            text = if (isSubmitting) {
                resources.getString(R.string.trade_simple_submitting)
            } else {
                resources.getString(R.string.orders_action_save_price)
            },
            enabled = canSubmit,
            isSubmitting = isSubmitting,
            tint = colors.actionPrimary,
            onClick = {
                focusManager.clearFocus()
                val req = draft.toReplaceRequest() ?: return@VicuSheetActionButton
                onSubmitReplace(req)
            },
        )

        VicuSecondaryButton(
            text = resources.getString(R.string.orders_action_cancel),
            enabled = !isSubmitting,
            onClick = onDismiss,
        )
    }
}

@Composable
private fun StepperButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDesc: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = VicuTheme.colors
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(colors.chipMutedFill)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = contentDesc },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) colors.textPrimary else colors.textSecondary.copy(alpha = 0.4f),
            modifier = Modifier.size(18.dp),
        )
    }
}

private fun sanitizeDecimalInput(raw: String): String {
    val normalized = raw.replace(',', '.')
    val sb = StringBuilder()
    var seenDot = false
    for (ch in normalized) {
        if (ch in '0'..'9') {
            sb.append(ch)
        } else if (ch == '.' && !seenDot) {
            seenDot = true
            sb.append('.')
        }
    }
    return sb.toString()
}
