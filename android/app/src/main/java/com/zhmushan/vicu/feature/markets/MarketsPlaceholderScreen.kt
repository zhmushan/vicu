package com.zhmushan.vicu.feature.markets

import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.zhmushan.vicu.R
import com.zhmushan.vicu.core.designsystem.VicuCard
import com.zhmushan.vicu.core.designsystem.VicuCardDivider
import com.zhmushan.vicu.core.designsystem.VicuEmptyStateView
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuMetricRow
import com.zhmushan.vicu.core.designsystem.VicuSectionHeader
import com.zhmushan.vicu.core.designsystem.VicuStatusBadge
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.designsystem.vicuFloatingBarContentPadding

@Composable
fun MarketsPlaceholderScreen(
    resources: Resources,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val spacing = VicuTheme.spacing

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.pageBackground),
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
                    text = resources.getString(R.string.markets_title),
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
            VicuCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = resources.getString(R.string.android_markets_session_label),
                            style = typography.sectionHeader,
                            color = colors.textPrimary,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = resources.getString(R.string.android_markets_session_hint),
                            style = typography.rowMeta,
                            color = colors.textSecondary,
                        )
                    }
                    VicuStatusBadge(
                        text = resources.getString(R.string.markets_extended_session),
                        tint = colors.positive,
                        showDot = true,
                    )
                }
            }
        }

        item {
            VicuSectionHeader(title = resources.getString(R.string.markets_index_proxy_source))
        }

        item {
            VicuCard {
                VicuMetricRow(label = "S&P 500", value = "SPY", isMonospaced = true)
                VicuCardDivider()
                VicuMetricRow(label = "Nasdaq 100", value = "QQQ", isMonospaced = true)
                VicuCardDivider()
                VicuMetricRow(label = "Dow Jones", value = "DIA", isMonospaced = true)
            }
        }

        item {
            VicuEmptyStateView(
                title = resources.getString(R.string.android_markets_phase2_title),
                message = resources.getString(R.string.android_markets_phase2_body),
                icon = VicuIcons.State.Candlestick,
            )
        }
    }
}
