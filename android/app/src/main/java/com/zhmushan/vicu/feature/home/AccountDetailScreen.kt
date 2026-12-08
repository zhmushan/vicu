package com.zhmushan.vicu.feature.home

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
import androidx.compose.foundation.layout.padding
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
import com.zhmushan.vicu.VicuAppUiState
import com.zhmushan.vicu.core.designsystem.VicuBannerTone
import com.zhmushan.vicu.core.designsystem.VicuCard
import com.zhmushan.vicu.core.designsystem.VicuCardDivider
import com.zhmushan.vicu.core.designsystem.VicuEmptyStateView
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuInlineBanner
import com.zhmushan.vicu.core.designsystem.VicuMetricRow
import com.zhmushan.vicu.core.designsystem.VicuSectionHeader
import com.zhmushan.vicu.core.designsystem.VicuStatusBarScrim
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.model.AppFormatting
import com.zhmushan.vicu.core.model.TradeEnvironment

@Composable
fun AccountDetailScreen(
    uiState: VicuAppUiState,
    resources: Resources,
    onBack: () -> Unit,
    onOpenActivity: () -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val spacing = VicuTheme.spacing
    val account = uiState.portfolio.account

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
                        text = resources.getString(R.string.account_detail_title),
                        style = typography.pageTitle,
                        color = colors.textPrimary,
                    )
                }
            }

            if (uiState.environment == TradeEnvironment.PAPER) {
                item {
                    VicuInlineBanner(
                        message = resources.getString(R.string.account_detail_paper_banner_message),
                        tone = VicuBannerTone.Neutral,
                        icon = VicuIcons.Settings.Info,
                    )
                }
            }

            if (account == null) {
                item {
                    VicuCard {
                        VicuEmptyStateView(
                            title = resources.getString(R.string.common_no_data),
                            message = resources.getString(R.string.account_detail_loading),
                            icon = VicuIcons.Account.Wallet,
                        )
                    }
                }
            } else {
                val currency = account.currency ?: "USD"
                val yes = resources.getString(R.string.account_detail_yes)
                val no = resources.getString(R.string.account_detail_no)

                item {
                    VicuSectionHeader(title = resources.getString(R.string.account_detail_overview))
                }
                item {
                    VicuCard {
                        VicuMetricRow(
                            label = resources.getString(R.string.account_detail_account_number),
                            value = account.accountNumber ?: account.id,
                            isMonospaced = true,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        VicuCardDivider()
                        Spacer(modifier = Modifier.height(10.dp))
                        VicuMetricRow(
                            label = resources.getString(R.string.account_detail_status),
                            value = account.status ?: "ACTIVE",
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        VicuCardDivider()
                        Spacer(modifier = Modifier.height(10.dp))
                        VicuMetricRow(
                            label = resources.getString(R.string.account_detail_equity),
                            value = AppFormatting.money(account.equityDecimal, currency),
                            isMonospaced = true,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        VicuCardDivider()
                        Spacer(modifier = Modifier.height(10.dp))
                        VicuMetricRow(
                            label = resources.getString(R.string.account_detail_last_equity),
                            value = AppFormatting.money(account.lastEquityDecimal, currency),
                            isMonospaced = true,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        VicuCardDivider()
                        Spacer(modifier = Modifier.height(10.dp))
                        VicuMetricRow(
                            label = resources.getString(R.string.account_cash),
                            value = AppFormatting.money(account.cashDecimal, currency),
                            isMonospaced = true,
                        )
                    }
                }

                item {
                    VicuSectionHeader(title = resources.getString(R.string.account_detail_buying_power_section))
                }
                item {
                    VicuCard {
                        VicuMetricRow(
                            label = resources.getString(R.string.account_buying_power),
                            value = AppFormatting.money(account.buyingPowerDecimal, currency),
                            isMonospaced = true,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        VicuCardDivider()
                        Spacer(modifier = Modifier.height(10.dp))
                        VicuMetricRow(
                            label = resources.getString(R.string.account_detail_non_marginable_buying_power),
                            value = AppFormatting.money(account.nonMarginableBuyingPowerDecimal, currency),
                            isMonospaced = true,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        VicuCardDivider()
                        Spacer(modifier = Modifier.height(10.dp))
                        VicuMetricRow(
                            label = resources.getString(R.string.account_long_market_value),
                            value = AppFormatting.money(account.longMarketValueDecimal, currency),
                            isMonospaced = true,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        VicuCardDivider()
                        Spacer(modifier = Modifier.height(10.dp))
                        VicuMetricRow(
                            label = resources.getString(R.string.account_short_market_value),
                            value = AppFormatting.money(account.shortMarketValueDecimal, currency),
                            isMonospaced = true,
                        )
                    }
                }

                item {
                    VicuSectionHeader(title = resources.getString(R.string.account_detail_trading))
                }
                item {
                    VicuCard {
                        VicuMetricRow(
                            label = resources.getString(R.string.account_detail_multiplier),
                            value = "${account.multiplier ?: "1"}x",
                            isMonospaced = true,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        VicuCardDivider()
                        Spacer(modifier = Modifier.height(10.dp))
                        VicuMetricRow(
                            label = resources.getString(R.string.account_detail_shorting_enabled),
                            value = if (account.shortingEnabled == true) yes else no,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        VicuCardDivider()
                        Spacer(modifier = Modifier.height(10.dp))
                        VicuMetricRow(
                            label = resources.getString(R.string.account_detail_pattern_day_trader),
                            value = if (account.patternDayTrader == true) yes else no,
                        )
                    }
                }

                item {
                    VicuCard(
                        modifier = Modifier.clickable(role = Role.Button, onClick = onOpenActivity),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = VicuIcons.Account.Activity,
                                contentDescription = null,
                                tint = colors.brandText,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = resources.getString(R.string.account_activity_title),
                                    style = typography.rowTitle,
                                    color = colors.textPrimary,
                                )
                                Text(
                                    text = resources.getString(R.string.account_activity_entry_subtitle),
                                    style = typography.rowMeta,
                                    color = colors.textSecondary,
                                )
                            }
                            Icon(
                                imageVector = VicuIcons.Action.ChevronRight,
                                contentDescription = null,
                                tint = colors.textSecondary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }
        VicuStatusBarScrim(modifier = Modifier.align(Alignment.TopCenter))
    }
}
