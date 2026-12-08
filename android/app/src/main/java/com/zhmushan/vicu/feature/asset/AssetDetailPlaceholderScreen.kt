package com.zhmushan.vicu.feature.asset

import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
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
import com.zhmushan.vicu.core.designsystem.VicuEmptyStateView
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuMetricRow
import com.zhmushan.vicu.core.designsystem.VicuStatusBadge
import com.zhmushan.vicu.core.designsystem.VicuStatusBarScrim
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.model.AlpacaPosition
import com.zhmushan.vicu.core.model.AppFormatting
import com.zhmushan.vicu.core.model.BigDecimalMath
import com.zhmushan.vicu.core.model.NumberText
import com.zhmushan.vicu.core.model.VicuLiveQuoteUpdate
import com.zhmushan.vicu.feature.search.FavoriteHeartButton
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Clean Phase 2B symbol transition screen linked from Search, Watchlists, Home, and Theme Details.
 */
@Composable
fun AssetDetailPlaceholderScreen(
    symbol: String,
    quote: VicuLiveQuoteUpdate?,
    position: AlpacaPosition?,
    isFavorite: Boolean,
    resources: Resources,
    onToggleFavorite: () -> Unit,
    onBack: () -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val spacing = VicuTheme.spacing
    val cleanSym = symbol.trim().uppercase()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.pageBackground),
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(
                start = spacing.pageHorizontal,
                end = spacing.pageHorizontal,
                top = spacing.pageTop,
                bottom = 28.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(spacing.group),
        ) {
            item {
                Spacer(modifier = Modifier.statusBarsPadding())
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
                        text = cleanSym,
                        style = typography.pageTitle,
                        color = colors.textPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    if (position != null) {
                        VicuStatusBadge(
                            text = resources.getString(R.string.search_badge_held),
                            tint = colors.brandText,
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    FavoriteHeartButton(
                        isFavorite = isFavorite,
                        contentDescription = resources.getString(R.string.android_asset_favorite_label),
                        onClick = onToggleFavorite,
                    )
                }
            }

            item {
                val price = quote?.effectivePrice ?: quote?.lastDone ?: position?.currentPriceDecimal
                val pct = quote?.changePercent
                val changeColor = when {
                    pct == null || pct.compareTo(BigDecimal.ZERO) == 0 -> colors.textSecondary
                    pct > BigDecimal.ZERO -> colors.positive
                    else -> colors.negative
                }
                VicuCard {
                    Text(
                        text = AppFormatting.money(price),
                        style = typography.heroValue,
                        color = colors.textPrimary,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    val ratio = pct?.divide(BigDecimalMath.ONE_HUNDRED, 6, RoundingMode.HALF_UP)
                    Text(
                        text = "${AppFormatting.signedMoney(quote?.change)} (${AppFormatting.signedPercent(ratio)})",
                        style = typography.heroDelta,
                        color = changeColor,
                    )
                }
            }

            if (position != null) {
                item {
                    VicuCard {
                        VicuMetricRow(
                            label = resources.getString(R.string.positions_section_title),
                            value = "${NumberText.trimTrailingZeros(position.quantity ?: "0")} sh",
                            isMonospaced = true,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        VicuCardDivider()
                        Spacer(modifier = Modifier.height(10.dp))
                        VicuMetricRow(
                            label = resources.getString(R.string.home_ai_overview_market_value),
                            value = AppFormatting.money(position.marketValueDecimal),
                            isMonospaced = true,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        VicuCardDivider()
                        Spacer(modifier = Modifier.height(10.dp))
                        val pl = position.unrealizedPlDecimal
                        VicuMetricRow(
                            label = resources.getString(R.string.home_ai_metric_unrealized_pl),
                            value = AppFormatting.signedMoney(pl),
                            valueColor = when {
                                pl == null || pl.compareTo(BigDecimal.ZERO) == 0 -> colors.textSecondary
                                pl > BigDecimal.ZERO -> colors.positive
                                else -> colors.negative
                            },
                            isMonospaced = true,
                        )
                    }
                }
            }

            item {
                VicuCard {
                    VicuEmptyStateView(
                        title = resources.getString(R.string.android_asset_phase2b_title),
                        message = resources.getString(R.string.android_asset_phase2b_body),
                        icon = VicuIcons.State.Candlestick,
                    )
                }
            }
        }
        VicuStatusBarScrim(modifier = Modifier.align(Alignment.TopCenter))
    }
}
