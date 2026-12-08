package com.zhmushan.vicu.feature.asset

import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zhmushan.vicu.R
import com.zhmushan.vicu.core.designsystem.VicuCard
import com.zhmushan.vicu.core.designsystem.VicuCardDivider
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuMetricRow
import com.zhmushan.vicu.core.designsystem.VicuSecondaryButton
import com.zhmushan.vicu.core.designsystem.VicuStatusBadge
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.model.AlpacaAccount
import com.zhmushan.vicu.core.model.AlpacaPosition
import com.zhmushan.vicu.core.model.AppFormatting
import com.zhmushan.vicu.core.model.NumberParser
import java.math.BigDecimal

/**
 * Clean Phase 2C handoff destination for Buy / Sell triggers from [AssetDetailScreen].
 */
@Composable
fun TradeTicketPlaceholderScreen(
    symbol: String,
    side: String,
    lastPrice: BigDecimal?,
    account: AlpacaAccount?,
    position: AlpacaPosition?,
    resources: Resources,
    onBack: () -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val spacing = VicuTheme.spacing
    val isBuy = !side.equals("sell", ignoreCase = true)
    val sideLabel = if (isBuy) {
        resources.getString(R.string.order_side_buy)
    } else {
        resources.getString(R.string.order_side_sell)
    }
    val sideColor = if (isBuy) colors.positive else colors.negative

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.pageBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = spacing.pageHorizontal, vertical = spacing.pageTop),
        verticalArrangement = Arrangement.spacedBy(spacing.group),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = VicuIcons.Action.ChevronLeft,
                    contentDescription = resources.getString(R.string.common_back),
                    tint = colors.textPrimary,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "$sideLabel $symbol",
                style = typography.pageTitle,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            VicuStatusBadge(text = sideLabel, tint = sideColor)
        }

        VicuCard {
            VicuMetricRow(
                label = resources.getString(R.string.android_trade_ticket_last_price),
                value = AppFormatting.money(lastPrice),
                isMonospaced = true,
            )
            VicuCardDivider()
            val cashBp = NumberParser.decimal(account?.nonMarginableBuyingPower ?: account?.buyingPower)
            VicuMetricRow(
                label = resources.getString(R.string.android_trade_ticket_buying_power),
                value = AppFormatting.money(cashBp),
                isMonospaced = true,
            )
            if (position != null) {
                VicuCardDivider()
                val qty = position.quantityDecimal?.stripTrailingZeros()?.toPlainString() ?: AppFormatting.PLACEHOLDER
                VicuMetricRow(
                    label = resources.getString(R.string.android_trade_ticket_position),
                    value = "$qty ${resources.getString(R.string.asset_detail_l1_shares_unit)} · ${AppFormatting.money(position.marketValueDecimal)}",
                    isMonospaced = true,
                )
            }
        }

        VicuCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(sideColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = VicuIcons.State.LineChart,
                        contentDescription = null,
                        tint = sideColor,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Text(
                    text = resources.getString(R.string.android_trade_ticket_phase2c_title),
                    style = typography.sectionHeader.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary,
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = resources.getString(R.string.android_trade_ticket_phase2c_body),
                style = typography.rowMeta,
                color = colors.textSecondary,
            )
        }

        VicuSecondaryButton(
            text = resources.getString(R.string.common_back),
            onClick = onBack,
        )
    }
}
