package com.zhmushan.vicu.feature.asset

import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import com.zhmushan.vicu.core.designsystem.VicuStatusBadge
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.model.AppFormatting
import com.zhmushan.vicu.core.model.AssetLevelOneBookModel
import java.math.RoundingMode

@Composable
fun AssetLevelOneBookCard(
    book: AssetLevelOneBookModel,
    supportsQuoteHistory: Boolean,
    resources: Resources,
    onOpenQuoteHistory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val sharesUnit = resources.getString(R.string.asset_detail_l1_shares_unit)

    VicuCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = resources.getString(R.string.android_asset_level1_title),
                    style = typography.sectionHeader,
                    color = colors.textPrimary,
                )
                VicuStatusBadge(
                    text = if (book.isLive) {
                        resources.getString(R.string.asset_detail_status_live_regular)
                    } else {
                        resources.getString(R.string.asset_detail_l1_indicative_quote)
                    },
                    tint = if (book.isLive) colors.brandText else colors.textSecondary,
                )
            }

            if (supportsQuoteHistory) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(colors.chipMutedFill)
                        .clickable(role = Role.Button, onClick = onOpenQuoteHistory)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = VicuIcons.Action.History,
                        contentDescription = resources.getString(R.string.asset_detail_quote_history_title),
                        tint = colors.textSecondary,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = resources.getString(R.string.asset_detail_quote_history_title),
                        style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.textSecondary,
                        maxLines = 1,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            // Bid column
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = resources.getString(R.string.trade_limit_bid),
                    style = typography.caption,
                    color = colors.textSecondary,
                )
                Text(
                    text = AppFormatting.money(book.bidPrice),
                    style = typography.withTabularNumbers(typography.rowValue).copy(fontWeight = FontWeight.Bold),
                    color = colors.positive,
                    maxLines = 1,
                )
                Text(
                    text = book.bidSize?.let {
                        "${AppFormatting.compactNumber(it)} $sharesUnit"
                    } ?: AppFormatting.PLACEHOLDER,
                    style = typography.withTabularNumbers(typography.caption),
                    color = colors.textSecondary,
                    maxLines = 1,
                )
            }

            // Ask column
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = resources.getString(R.string.trade_limit_ask),
                    style = typography.caption,
                    color = colors.textSecondary,
                )
                Text(
                    text = AppFormatting.money(book.askPrice),
                    style = typography.withTabularNumbers(typography.rowValue).copy(fontWeight = FontWeight.Bold),
                    color = colors.negative,
                    maxLines = 1,
                )
                Text(
                    text = book.askSize?.let {
                        "${AppFormatting.compactNumber(it)} $sharesUnit"
                    } ?: AppFormatting.PLACEHOLDER,
                    style = typography.withTabularNumbers(typography.caption),
                    color = colors.textSecondary,
                    maxLines = 1,
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Proportional bid/ask pressure bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape)
                .background(colors.chipMutedFill),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .weight(book.bidRatio.coerceIn(0.06f, 0.94f))
                    .background(colors.positive.copy(alpha = 0.85f)),
            )
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .weight((1f - book.bidRatio).coerceIn(0.06f, 0.94f))
                    .background(colors.negative.copy(alpha = 0.85f)),
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        VicuCardDivider()
        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val spreadText = book.spread?.let { AppFormatting.money(it) } ?: AppFormatting.PLACEHOLDER
            Text(
                text = resources.getString(R.string.asset_detail_l1_spread_format, spreadText),
                style = typography.withTabularNumbers(typography.caption).copy(fontWeight = FontWeight.Medium),
                color = colors.textSecondary,
            )
            val bpsText = book.spreadBps?.let {
                "${it.setScale(1, RoundingMode.HALF_UP).toPlainString()} bps"
            } ?: AppFormatting.PLACEHOLDER
            Text(
                text = bpsText,
                style = typography.withTabularNumbers(typography.caption),
                color = colors.textSecondary,
            )
        }
    }
}
