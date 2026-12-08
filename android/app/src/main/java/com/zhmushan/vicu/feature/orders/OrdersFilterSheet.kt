package com.zhmushan.vicu.feature.orders

import android.content.res.Resources
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.zhmushan.vicu.R
import com.zhmushan.vicu.core.designsystem.VicuActionSheet
import com.zhmushan.vicu.core.designsystem.VicuCapsuleChip
import com.zhmushan.vicu.core.designsystem.VicuCard
import com.zhmushan.vicu.core.designsystem.VicuPrimaryButton
import com.zhmushan.vicu.core.designsystem.VicuSecondaryButton
import com.zhmushan.vicu.core.designsystem.VicuTheme

/**
 * Multi-dimensional order filtering sheet aligned with upstream `Features/Orders/OrdersFilterSheet.swift`.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OrdersFilterSheet(
    currentCriteria: OrdersFilterCriteria,
    resources: Resources,
    onApply: (OrdersFilterCriteria) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    var working by remember(currentCriteria) { mutableStateOf(currentCriteria) }

    VicuActionSheet(
        title = resources.getString(R.string.orders_filter_title),
        onDismissRequest = onDismiss,
    ) {
        // Status Group
        VicuCard {
            Text(
                text = resources.getString(R.string.orders_filter_status),
                style = typography.rowTitle,
                color = colors.textPrimary,
            )
            Spacer(modifier = Modifier.height(10.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OrdersStatusTab.entries.forEach { tab ->
                    val label = when (tab) {
                        OrdersStatusTab.OPEN -> resources.getString(R.string.android_orders_filter_open)
                        OrdersStatusTab.FILLED -> resources.getString(R.string.orders_filter_filled)
                        OrdersStatusTab.CLOSED -> resources.getString(R.string.android_orders_filter_closed)
                        OrdersStatusTab.ALL -> resources.getString(R.string.orders_filter_all)
                    }
                    VicuCapsuleChip(
                        label = label,
                        selected = working.statusTab == tab,
                        onClick = { working = working.copy(statusTab = tab) },
                    )
                }
            }
        }

        // Side Filter Group
        VicuCard {
            Text(
                text = resources.getString(R.string.orders_filter_side),
                style = typography.rowTitle,
                color = colors.textPrimary,
            )
            Spacer(modifier = Modifier.height(10.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OrdersSideFilter.entries.forEach { side ->
                    val label = when (side) {
                        OrdersSideFilter.ALL -> resources.getString(R.string.orders_filter_side_all)
                        OrdersSideFilter.BUY -> resources.getString(R.string.orders_filter_side_buy)
                        OrdersSideFilter.SELL -> resources.getString(R.string.orders_filter_side_sell)
                    }
                    VicuCapsuleChip(
                        label = label,
                        selected = working.sideFilter == side,
                        onClick = { working = working.copy(sideFilter = side) },
                    )
                }
            }
        }

        // Order Type Group
        VicuCard {
            Text(
                text = resources.getString(R.string.android_orders_filter_type),
                style = typography.rowTitle,
                color = colors.textPrimary,
            )
            Spacer(modifier = Modifier.height(10.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OrdersTypeFilter.entries.forEach { typeFilter ->
                    val label = when (typeFilter) {
                        OrdersTypeFilter.ALL -> resources.getString(R.string.android_orders_filter_type_all)
                        OrdersTypeFilter.MARKET -> resources.getString(R.string.android_orders_filter_type_market)
                        OrdersTypeFilter.LIMIT -> resources.getString(R.string.android_orders_filter_type_limit)
                        OrdersTypeFilter.STOP -> resources.getString(R.string.android_orders_filter_type_stop)
                        OrdersTypeFilter.STOP_LIMIT -> resources.getString(R.string.android_orders_filter_type_stop_limit)
                        OrdersTypeFilter.TRAILING_STOP -> resources.getString(R.string.android_orders_filter_type_trailing_stop)
                    }
                    VicuCapsuleChip(
                        label = label,
                        selected = working.typeFilter == typeFilter,
                        onClick = { working = working.copy(typeFilter = typeFilter) },
                    )
                }
            }
        }

        // Time Range Group
        VicuCard {
            Text(
                text = resources.getString(R.string.orders_filter_time),
                style = typography.rowTitle,
                color = colors.textPrimary,
            )
            Spacer(modifier = Modifier.height(10.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OrdersTimeRange.entries.forEach { range ->
                    val label = when (range) {
                        OrdersTimeRange.ALL -> resources.getString(R.string.orders_filter_time_all)
                        OrdersTimeRange.LAST_WEEK -> resources.getString(R.string.orders_filter_time_last_week)
                        OrdersTimeRange.LAST_MONTH -> resources.getString(R.string.orders_filter_time_last_month)
                        OrdersTimeRange.LAST_THREE_MONTHS -> resources.getString(R.string.orders_filter_time_last_three_months)
                    }
                    VicuCapsuleChip(
                        label = label,
                        selected = working.timeRange == range,
                        onClick = { working = working.copy(timeRange = range) },
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            VicuPrimaryButton(
                text = resources.getString(R.string.orders_filter_apply),
                onClick = {
                    onApply(working)
                    onDismiss()
                },
            )
            VicuSecondaryButton(
                text = resources.getString(R.string.orders_filter_reset),
                onClick = {
                    val reset = OrdersFilterCriteria(query = working.query)
                    onApply(reset)
                    onDismiss()
                },
            )
        }
    }
}
