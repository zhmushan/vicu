package com.zhmushan.vicu.feature.intelligence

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zhmushan.vicu.R
import com.zhmushan.vicu.core.designsystem.VicuCard
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuStatusBadge
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.model.AppFormatting
import com.zhmushan.vicu.core.model.StockInsightFetch
import com.zhmushan.vicu.core.model.StockInsightLevelKind

@Composable
fun AssetInsightPanel(
    symbol: String,
    fetch: StockInsightFetch,
    isChineseLocale: Boolean,
    resources: Resources,
    onOpenDetail: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val ready = fetch as? StockInsightFetch.Ready
    val snapshot = ready?.insight?.snapshot(isChineseLocale)

    VicuCard(
        modifier = modifier.then(
            if (snapshot != null) Modifier.clickable(role = Role.Button, onClick = onOpenDetail) else Modifier,
        ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(colors.chipMutedFill),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = VicuIcons.State.Sparkles,
                    contentDescription = null,
                    tint = colors.brandText,
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                text = "$symbol ${resources.getString(R.string.markets_insight_title)}",
                style = typography.sectionHeader,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            when (fetch) {
                is StockInsightFetch.Pending -> {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = colors.brand,
                        strokeWidth = 2.dp,
                    )
                }
                is StockInsightFetch.Ready -> {
                    if (fetch.refreshing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            color = colors.brand,
                            strokeWidth = 1.8.dp,
                        )
                    } else {
                        slotLabel(fetch.insight.slot, resources)?.let { slot ->
                            VicuStatusBadge(text = slot, tint = colors.brandText)
                        }
                    }
                    Icon(
                        imageVector = VicuIcons.Action.ChevronRight,
                        contentDescription = resources.getString(R.string.markets_insight_open_hint),
                        tint = colors.textSecondary,
                        modifier = Modifier.size(16.dp),
                    )
                }
                StockInsightFetch.Unavailable -> Unit
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        when (fetch) {
            StockInsightFetch.Pending -> {
                Text(
                    text = resources.getString(R.string.markets_insight_pending),
                    style = typography.rowMeta,
                    color = colors.textSecondary,
                )
            }
            StockInsightFetch.Unavailable -> {
                Text(
                    text = resources.getString(R.string.markets_insight_unavailable),
                    style = typography.rowMeta,
                    color = colors.textSecondary,
                )
            }
            is StockInsightFetch.Ready -> {
                val item = snapshot ?: return@VicuCard
                Text(
                    text = item.headline,
                    style = typography.rowValue,
                    color = colors.textPrimary,
                )
                item.drivers?.takeIf { it.isNotBlank() }?.let { drivers ->
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = drivers,
                        style = typography.rowMeta,
                        color = colors.textSecondary,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                val levels = item.metrics.keyLevels(perSide = 1)
                if (levels.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        levels.forEach { lvl ->
                            val isSpot = lvl.kind == StockInsightLevelKind.PRICE
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSpot) colors.brand.copy(alpha = 0.12f) else colors.chipMutedFill)
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = stockLevelLabel(lvl.kind, resources),
                                    style = typography.caption,
                                    color = if (isSpot) colors.brandText else colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = AppFormatting.money(lvl.value),
                                    style = typography.withTabularNumbers(typography.caption.copy(fontWeight = FontWeight.Bold)),
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun stockLevelLabel(kind: StockInsightLevelKind, resources: Resources): String = when (kind) {
    StockInsightLevelKind.HIGH_60D -> resources.getString(R.string.markets_insight_level_high_60)
    StockInsightLevelKind.HIGH_20D -> resources.getString(R.string.markets_insight_level_high_20)
    StockInsightLevelKind.MA50 -> resources.getString(R.string.markets_insight_level_ma50)
    StockInsightLevelKind.MA20 -> resources.getString(R.string.markets_insight_level_ma20)
    StockInsightLevelKind.PRICE -> resources.getString(R.string.markets_insight_level_price)
    StockInsightLevelKind.LOW_20D -> resources.getString(R.string.markets_insight_level_low_20)
    StockInsightLevelKind.LOW_60D -> resources.getString(R.string.markets_insight_level_low_60)
}
