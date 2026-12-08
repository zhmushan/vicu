package com.zhmushan.vicu.feature.home

import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zhmushan.vicu.R
import com.zhmushan.vicu.VicuAppUiState
import com.zhmushan.vicu.core.designsystem.VicuBannerTone
import com.zhmushan.vicu.core.designsystem.VicuBrandMark
import com.zhmushan.vicu.core.designsystem.VicuCapsuleChip
import com.zhmushan.vicu.core.designsystem.VicuCard
import com.zhmushan.vicu.core.designsystem.VicuCardDivider
import com.zhmushan.vicu.core.designsystem.VicuEmptyStateView
import com.zhmushan.vicu.core.designsystem.VicuErrorStateView
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuInlineBanner
import com.zhmushan.vicu.core.designsystem.VicuPortfolioSkeletonCard
import com.zhmushan.vicu.core.designsystem.VicuPositionListSkeleton
import com.zhmushan.vicu.core.designsystem.VicuPrimaryButton
import com.zhmushan.vicu.core.designsystem.VicuSecondaryButton
import com.zhmushan.vicu.core.designsystem.VicuSectionHeader
import com.zhmushan.vicu.core.designsystem.VicuStatusBadge
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.designsystem.vicuFloatingBarContentPadding
import com.zhmushan.vicu.core.model.AlpacaAccount
import com.zhmushan.vicu.core.model.AlpacaPosition
import com.zhmushan.vicu.core.model.AppFormatting
import com.zhmushan.vicu.core.model.NumberText
import com.zhmushan.vicu.core.model.PositionAssetCategory
import com.zhmushan.vicu.core.model.TradeEnvironment
import java.math.BigDecimal
import java.math.MathContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PortfolioHomeScreen(
    uiState: VicuAppUiState,
    resources: Resources,
    onRefresh: () -> Unit,
    onOpenLogin: () -> Unit,
    onEnterDemo: () -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val spacing = VicuTheme.spacing
    var selectedCategory by remember { mutableStateOf<PositionAssetCategory?>(null) }

    PullToRefreshBox(
        isRefreshing = uiState.portfolio.isRefreshing,
        onRefresh = onRefresh,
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
                HomeHeaderBar(
                    title = resources.getString(R.string.home_ai_cockpit_title),
                    environment = uiState.environment,
                    isDemoMode = uiState.isDemoMode,
                    isConnected = uiState.activeAccountContext != null,
                    resources = resources,
                    onRefresh = onRefresh,
                )
            }

            if (!uiState.isConnectedOrDemo) {
                item {
                    VicuCard {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            VicuBrandMark(modifier = Modifier.size(56.dp))
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = resources.getString(R.string.android_home_disconnected_title),
                                style = typography.sectionHeader.copy(fontWeight = FontWeight.Bold),
                                color = colors.textPrimary,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = resources.getString(R.string.android_home_disconnected_message),
                                style = typography.rowMeta,
                                color = colors.textSecondary,
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            VicuPrimaryButton(
                                text = resources.getString(R.string.android_home_connect_cta),
                                leadingIcon = VicuIcons.Action.LogIn,
                                onClick = onOpenLogin,
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            VicuSecondaryButton(
                                text = resources.getString(R.string.android_demo_preview_action),
                                leadingIcon = VicuIcons.State.TrendingUp,
                                onClick = onEnterDemo,
                            )
                        }
                    }
                }
                return@LazyColumn
            }

            if (uiState.isDemoMode && uiState.activeAccountContext == null) {
                item {
                    VicuInlineBanner(
                        message = resources.getString(R.string.android_demo_banner),
                        tone = VicuBannerTone.Info,
                        actionLabel = resources.getString(R.string.android_demo_connect_button),
                        onAction = onOpenLogin,
                    )
                }
            } else if (uiState.portfolio.isFromCache) {
                val timestampText = uiState.portfolio.cachedAtEpochMs?.let(::formatTime) ?: "--"
                item {
                    VicuInlineBanner(
                        message = resources.getString(R.string.android_cache_offline_banner, timestampText),
                        tone = if (uiState.portfolio.errorMessage != null) VicuBannerTone.Warning else VicuBannerTone.Neutral,
                        icon = VicuIcons.Account.Offline,
                        actionLabel = resources.getString(R.string.common_retry),
                        onAction = onRefresh,
                    )
                }
            }

            val account = uiState.portfolio.account
            val positions = uiState.portfolio.positions

            if (uiState.portfolio.isLoadingInitial && account == null) {
                item { VicuPortfolioSkeletonCard() }
                item { VicuPositionListSkeleton(rowCount = 4) }
                return@LazyColumn
            }

            if (account == null && uiState.portfolio.errorMessage != null) {
                item {
                    VicuErrorStateView(
                        title = resources.getString(R.string.android_home_error_title),
                        message = uiState.portfolio.errorMessage,
                        retryLabel = resources.getString(R.string.common_retry),
                        onRetry = onRefresh,
                    )
                }
                return@LazyColumn
            }

            if (account != null) {
                item {
                    HeroEquityCard(
                        account = account,
                        resources = resources,
                    )
                }

                item {
                    AccountMetricsGridCard(
                        account = account,
                        positions = positions,
                        resources = resources,
                    )
                }
            }

            item {
                VicuSectionHeader(
                    title = resources.getString(R.string.positions_section_title),
                    trailing = {
                        if (positions.isNotEmpty()) {
                            Text(
                                text = positions.size.toString(),
                                style = typography.withTabularNumbers(typography.rowMeta),
                                color = colors.textSecondary,
                            )
                        }
                    },
                )
            }

            if (positions.isEmpty()) {
                item {
                    VicuEmptyStateView(
                        title = resources.getString(R.string.positions_empty_title),
                        message = resources.getString(R.string.positions_empty_description),
                        icon = VicuIcons.Account.Briefcase,
                    )
                }
            } else {
                val categories = positions.map { it.assetCategory }.distinct()
                if (categories.size > 1) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            VicuCapsuleChip(
                                label = resources.getString(R.string.android_home_positions_all),
                                selected = selectedCategory == null,
                                onClick = { selectedCategory = null },
                            )
                            categories.forEach { category ->
                                VicuCapsuleChip(
                                    label = categoryTitle(category, resources),
                                    selected = selectedCategory == category,
                                    onClick = { selectedCategory = category },
                                )
                            }
                        }
                    }
                }

                val visiblePositions = if (selectedCategory == null) {
                    positions
                } else {
                    positions.filter { it.assetCategory == selectedCategory }
                }
                val totalInvested = positions.fold(BigDecimal.ZERO) { acc, item ->
                    acc.add((item.marketValueDecimal ?: BigDecimal.ZERO).abs())
                }

                item {
                    VicuCard {
                        visiblePositions.forEachIndexed { index, position ->
                            val weight = if (totalInvested > BigDecimal.ZERO) {
                                position.marketValueDecimal?.abs()?.divide(totalInvested, MathContext.DECIMAL128)
                            } else {
                                null
                            }
                            PositionRowItem(
                                position = position,
                                weightFraction = weight,
                                resources = resources,
                            )
                            if (index < visiblePositions.lastIndex) {
                                VicuCardDivider()
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeHeaderBar(
    title: String,
    environment: TradeEnvironment,
    isDemoMode: Boolean,
    isConnected: Boolean,
    resources: Resources,
    onRefresh: () -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = typography.pageTitle,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (isDemoMode && !isConnected) {
            VicuStatusBadge(
                text = resources.getString(R.string.android_demo_badge),
                tint = colors.brandText,
                showDot = true,
            )
        } else if (isConnected) {
            val envLabel = when (environment) {
                TradeEnvironment.PAPER -> resources.getString(R.string.environment_paper)
                TradeEnvironment.LIVE -> resources.getString(R.string.environment_live)
            }
            val badgeTint = if (environment == TradeEnvironment.PAPER) colors.warning else colors.positive
            VicuStatusBadge(text = envLabel, tint = badgeTint, showDot = true)
        }
        Spacer(modifier = Modifier.width(6.dp))
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onRefresh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = VicuIcons.Action.Refresh,
                contentDescription = resources.getString(R.string.common_refresh),
                tint = colors.textSecondary,
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

@Composable
private fun HeroEquityCard(
    account: AlpacaAccount,
    resources: Resources,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val currency = account.currency ?: "USD"
    val dayChange = account.dayChangeDecimal
    val dayPct = account.dayChangePercentDecimal
    val deltaColor = when {
        dayChange == null -> colors.textSecondary
        dayChange >= BigDecimal.ZERO -> colors.positive
        else -> colors.negative
    }
    val deltaText = if (dayChange != null && dayPct != null) {
        "${AppFormatting.signedMoney(dayChange, currency)} (${AppFormatting.signedPercent(dayPct)})"
    } else {
        AppFormatting.PLACEHOLDER
    }

    VicuCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = resources.getString(R.string.account_section_title),
                style = typography.sectionHeader,
                color = colors.textSecondary,
                modifier = Modifier.weight(1f),
            )
            account.accountNumber?.takeIf { it.isNotBlank() }?.let { acctNum ->
                Text(
                    text = acctNum,
                    style = typography.withTabularNumbers(typography.caption),
                    color = colors.textSecondary,
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = AppFormatting.money(account.equityDecimal, currencyCode = currency),
            style = typography.heroValue,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = deltaText,
                style = typography.heroDelta,
                color = deltaColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = resources.getString(R.string.android_home_day_change_label),
                style = typography.caption,
                color = colors.textSecondary,
            )
        }
    }
}

@Composable
private fun AccountMetricsGridCard(
    account: AlpacaAccount,
    positions: List<AlpacaPosition>,
    resources: Resources,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val currency = account.currency ?: "USD"

    val totalUnrealizedPl = if (positions.isEmpty()) {
        null
    } else {
        positions.fold(BigDecimal.ZERO) { acc, item ->
            acc.add(item.unrealizedPlDecimal ?: BigDecimal.ZERO)
        }
    }
    val unrealizedColor = when {
        totalUnrealizedPl == null -> colors.textSecondary
        totalUnrealizedPl >= BigDecimal.ZERO -> colors.positive
        else -> colors.negative
    }
    val cashVal = account.cashDecimal
    val cashColor = if (cashVal != null && cashVal < BigDecimal.ZERO) colors.negative else colors.textPrimary

    VicuCard {
        Row(modifier = Modifier.fillMaxWidth()) {
            MetricCell(
                label = resources.getString(R.string.account_buying_power),
                value = AppFormatting.compactMoney(account.buyingPowerDecimal, currencyCode = currency),
                valueColor = colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(12.dp))
            MetricCell(
                label = resources.getString(R.string.account_cash),
                value = AppFormatting.compactMoney(cashVal, currencyCode = currency),
                valueColor = cashColor,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        VicuCardDivider()
        Spacer(modifier = Modifier.height(12.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            MetricCell(
                label = resources.getString(R.string.account_long_market_value),
                value = AppFormatting.compactMoney(account.longMarketValueDecimal, currencyCode = currency),
                valueColor = colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(12.dp))
            MetricCell(
                label = resources.getString(R.string.home_ai_metric_unrealized_pl),
                value = AppFormatting.signedCompactMoney(totalUnrealizedPl, currencyCode = currency),
                valueColor = unrealizedColor,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun MetricCell(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            style = typography.caption,
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = typography.rowValue,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PositionRowItem(
    position: AlpacaPosition,
    weightFraction: BigDecimal?,
    resources: Resources,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val pl = position.unrealizedPlDecimal
    val plColor = when {
        pl == null -> colors.textSecondary
        pl >= BigDecimal.ZERO -> colors.positive
        else -> colors.negative
    }
    val qtyText = position.quantity?.let { NumberText.trimTrailingZeros(it) } ?: AppFormatting.PLACEHOLDER
    val sharesText = resources.getString(R.string.android_home_shares_format, qtyText)
    val subtitle = if (weightFraction != null && weightFraction > BigDecimal.ZERO) {
        "$sharesText · ${AppFormatting.percent(weightFraction, fractionLength = 1)}"
    } else {
        sharesText
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Monochrome ticker badge (never apply Liquid Glass inside scrolling lists).
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(colors.chipMutedFill),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = position.symbol.take(4),
                style = typography.caption.copy(fontWeight = FontWeight.Bold),
                color = colors.textPrimary,
                maxLines = 1,
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = position.symbol,
                style = typography.rowValue,
                color = colors.textPrimary,
                maxLines = 1,
            )
            Text(
                text = subtitle,
                style = typography.withTabularNumbers(typography.caption),
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = AppFormatting.compactMoney(position.marketValueDecimal),
                style = typography.rowValue,
                color = colors.textPrimary,
                maxLines = 1,
            )
            Text(
                text = AppFormatting.signedCompactMoney(pl),
                style = typography.withTabularNumbers(typography.caption),
                color = plColor,
                maxLines = 1,
            )
        }
    }
}

private fun categoryTitle(category: PositionAssetCategory, resources: Resources): String =
    when (category) {
        PositionAssetCategory.STOCK -> resources.getString(R.string.position_category_stock_title)
        PositionAssetCategory.ETF -> resources.getString(R.string.position_category_etf_title)
        PositionAssetCategory.OPTION -> resources.getString(R.string.position_category_option_title)
        PositionAssetCategory.CRYPTO -> resources.getString(R.string.position_category_crypto_title)
    }

private fun formatTime(epochMs: Long): String =
    SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(epochMs))
