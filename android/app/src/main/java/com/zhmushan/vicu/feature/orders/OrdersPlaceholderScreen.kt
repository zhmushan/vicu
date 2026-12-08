package com.zhmushan.vicu.feature.orders

import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.zhmushan.vicu.R
import com.zhmushan.vicu.core.designsystem.VicuEmptyStateView
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuSegmentedControl
import com.zhmushan.vicu.core.designsystem.VicuStatusBadge
import com.zhmushan.vicu.core.designsystem.VicuStatusBarScrim
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.designsystem.vicuFloatingBarContentPadding

private enum class OrdersFilterTab {
    OPEN,
    CLOSED,
}

@Composable
fun OrdersPlaceholderScreen(
    resources: Resources,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val spacing = VicuTheme.spacing
    var selectedFilter by rememberSaveable { mutableStateOf(OrdersFilterTab.OPEN) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.pageBackground),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = vicuFloatingBarContentPadding(),
            verticalArrangement = Arrangement.spacedBy(spacing.group),
        ) {
        item {
            Spacer(modifier = Modifier.statusBarsPadding())
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = resources.getString(R.string.orders_title),
                    style = typography.pageTitle,
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                VicuStatusBadge(
                    text = "Phase 2",
                    tint = colors.brandText,
                )
            }
        }

        item {
            VicuSegmentedControl(
                items = OrdersFilterTab.entries,
                selected = selectedFilter,
                labelProvider = { tab ->
                    when (tab) {
                        OrdersFilterTab.OPEN -> resources.getString(R.string.android_orders_filter_open)
                        OrdersFilterTab.CLOSED -> resources.getString(R.string.android_orders_filter_closed)
                    }
                },
                onSelect = { selectedFilter = it },
            )
        }

        item {
            VicuEmptyStateView(
                title = resources.getString(R.string.android_orders_phase2_title),
                    message = resources.getString(R.string.android_orders_phase2_body),
                    icon = VicuIcons.Tab.Orders,
                )
            }
        }
        VicuStatusBarScrim(modifier = Modifier.align(Alignment.TopCenter))
    }
}
