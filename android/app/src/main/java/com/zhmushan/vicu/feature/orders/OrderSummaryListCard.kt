package com.zhmushan.vicu.feature.orders

import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zhmushan.vicu.R
import com.zhmushan.vicu.core.designsystem.VicuCard
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuStatusBadge
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.model.AlpacaOrder
import com.zhmushan.vicu.core.model.AppFormatting
import com.zhmushan.vicu.core.model.NumberParser
import java.math.BigDecimal

/**
 * Borderless order summary card aligned with upstream `Features/Orders/OrderSummaryListCard.swift`.
 * Displays directional badge, type & TIF metadata, fill progress bar, `tabular-nums` pricing,
 * and a clean action menu for replaceable/cancelable orders.
 */
@Composable
fun OrderSummaryListCard(
    order: AlpacaOrder,
    resources: Resources,
    onOpenDetail: () -> Unit,
    onRequestModify: (() -> Unit)? = null,
    onRequestCancel: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    var menuExpanded by remember { mutableStateOf(false) }

    val isBuy = order.side.equals("buy", ignoreCase = true)
    val sideLabel = OrderDisplayFormatters.sideLabel(order.side, resources)
    val sideTint = if (isBuy) colors.positive else colors.negative
    val statusLabel = OrderDisplayFormatters.statusLabel(order.status, resources)
    val statusTint = OrderDisplayFormatters.statusTint(order.status, colors)
    val typeLabel = OrderDisplayFormatters.orderTypeLabel(order.type ?: order.orderType, resources)
    val tifLabel = OrderDisplayFormatters.tifLabel(order.timeInForce, resources)
    val qtyOrNotional = OrderDisplayFormatters.compactQuantityOrNotional(order, resources)
    val priceDisplay = OrderDisplayFormatters.displayPrice(order)
    val timestampDisplay = OrderDisplayFormatters.shortTimestampEt(order.submittedAt ?: order.createdAt)
    val fillProgress = order.fillProgressFraction
    val filledDecimal = NumberParser.decimal(order.filledQuantity) ?: BigDecimal.ZERO
    val totalDecimal = NumberParser.decimal(order.quantity) ?: BigDecimal.ZERO
    val showProgressBar = order.isOpenOrder && filledDecimal > BigDecimal.ZERO && totalDecimal > BigDecimal.ZERO
    val fillProgressLabel = if (showProgressBar) {
        OrderDisplayFormatters.fillProgressText(order, resources)
    } else {
        null
    }

    VicuCard(
        modifier = modifier
            .clickable(role = Role.Button, onClick = onOpenDetail)
            .semantics(mergeDescendants = true) {},
    ) {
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
                        maxLines = 1,
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(sideTint.copy(alpha = 0.14f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = sideLabel,
                            style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
                            color = sideTint,
                            maxLines = 1,
                        )
                    }
                    Text(
                        text = qtyOrNotional,
                        style = typography.rowMeta.copy(fontFeatureSettings = "tnum"),
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "$typeLabel · $tifLabel",
                        style = typography.caption,
                        color = colors.textSecondary,
                        maxLines = 1,
                    )
                    if (order.extendedHours == true) {
                        Text(
                            text = "· ${resources.getString(R.string.orders_extended_hours_tag)}",
                            style = typography.caption,
                            color = colors.brandText,
                            maxLines = 1,
                        )
                    }
                    Text(
                        text = "· $timestampDisplay",
                        style = typography.caption.copy(fontFeatureSettings = "tnum"),
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Column(horizontalAlignment = Alignment.End) {
                VicuStatusBadge(
                    text = statusLabel,
                    tint = statusTint,
                    showDot = order.isOpenOrder,
                )
                if (priceDisplay != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = priceDisplay,
                        style = typography.rowValue.copy(fontFeatureSettings = "tnum"),
                        color = colors.textPrimary,
                        maxLines = 1,
                    )
                }
            }

            if (order.hasRowActions && (onRequestModify != null || onRequestCancel != null)) {
                Spacer(modifier = Modifier.width(4.dp))
                Box {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button) { menuExpanded = true }
                            .semantics {
                                contentDescription = resources.getString(R.string.orders_action_menu)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = VicuIcons.Action.More,
                            contentDescription = null,
                            tint = colors.textSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }

                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        containerColor = colors.groupedSurface,
                    ) {
                        if (order.supportsPriceReplacement && onRequestModify != null) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = resources.getString(R.string.orders_action_replace_price),
                                        style = typography.rowTitle,
                                        color = colors.textPrimary,
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = VicuIcons.Action.Edit,
                                        contentDescription = null,
                                        tint = colors.textPrimary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onRequestModify()
                                },
                            )
                        }
                        if (order.supportsCancellation && onRequestCancel != null) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = resources.getString(R.string.orders_action_cancel),
                                        style = typography.rowTitle,
                                        color = colors.negative,
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = VicuIcons.Action.CircleX,
                                        contentDescription = null,
                                        tint = colors.negative,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onRequestCancel()
                                },
                            )
                        }
                    }
                }
            }
        }

        if (showProgressBar && fillProgressLabel != null) {
            Spacer(modifier = Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { fillProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(CircleShape),
                color = sideTint,
                trackColor = colors.chipMutedFill,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = fillProgressLabel,
                    style = typography.caption.copy(fontFeatureSettings = "tnum"),
                    color = colors.textSecondary,
                    modifier = Modifier.weight(1f),
                )
                order.filledAveragePrice?.let { avgStr ->
                    NumberParser.decimal(avgStr)?.let { avg ->
                        Text(
                            text = "@ ${AppFormatting.money(avg)}",
                            style = typography.caption.copy(fontFeatureSettings = "tnum"),
                            color = colors.textSecondary,
                        )
                    }
                }
            }
        }
    }
}
