package com.zhmushan.vicu.feature.home

import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zhmushan.vicu.AccountActivityUiState
import com.zhmushan.vicu.R
import com.zhmushan.vicu.core.designsystem.VicuBannerTone
import com.zhmushan.vicu.core.designsystem.VicuCapsuleChip
import com.zhmushan.vicu.core.designsystem.VicuCard
import com.zhmushan.vicu.core.designsystem.VicuCardDivider
import com.zhmushan.vicu.core.designsystem.VicuEmptyStateView
import com.zhmushan.vicu.core.designsystem.VicuErrorStateView
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuInlineBanner
import com.zhmushan.vicu.core.designsystem.VicuPositionListSkeleton
import com.zhmushan.vicu.core.designsystem.VicuSecondaryButton
import com.zhmushan.vicu.core.designsystem.VicuStatusBadge
import com.zhmushan.vicu.core.designsystem.VicuStatusBarScrim
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.model.AccountActivityKind
import com.zhmushan.vicu.core.model.AlpacaAccountActivity
import com.zhmushan.vicu.core.model.AppFormatting
import com.zhmushan.vicu.core.model.NumberText
import java.math.BigDecimal

@Composable
fun AccountActivityScreen(
    activityState: AccountActivityUiState,
    resources: Resources,
    onBack: () -> Unit,
    onLoadFilter: (AccountActivityKind) -> Unit,
    onLoadMore: () -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val spacing = VicuTheme.spacing

    LaunchedEffect(Unit) {
        if (activityState.items.isEmpty() && !activityState.isLoading && !activityState.isUnsupported) {
            onLoadFilter(activityState.filterKind)
        }
    }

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
                        text = resources.getString(R.string.account_activity_title),
                        style = typography.pageTitle,
                        color = colors.textPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button) { onLoadFilter(activityState.filterKind) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = VicuIcons.Action.Refresh,
                            contentDescription = resources.getString(R.string.common_refresh),
                            tint = colors.textSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            item {
                val chips = listOf(
                    AccountActivityKind.ALL to resources.getString(R.string.search_scope_all),
                    AccountActivityKind.FILL to resources.getString(R.string.account_activity_kind_trade_fill),
                    AccountActivityKind.DIV to resources.getString(R.string.account_activity_kind_dividend),
                    AccountActivityKind.TRANS to resources.getString(R.string.account_activity_kind_transfer),
                    AccountActivityKind.FEE to resources.getString(R.string.account_activity_kind_fee),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    chips.forEach { (kind, label) ->
                        VicuCapsuleChip(
                            label = label,
                            selected = activityState.filterKind == kind,
                            onClick = { onLoadFilter(kind) },
                        )
                    }
                }
            }

            when {
                activityState.isUnsupported -> {
                    item {
                        VicuInlineBanner(
                            message = resources.getString(R.string.android_home_activity_unavailable),
                            tone = VicuBannerTone.Neutral,
                            icon = VicuIcons.Settings.Info,
                        )
                    }
                }
                activityState.isLoading && activityState.items.isEmpty() -> {
                    item { VicuPositionListSkeleton(rowCount = 5) }
                }
                activityState.errorMessage != null && activityState.items.isEmpty() -> {
                    item {
                        VicuErrorStateView(
                            title = resources.getString(R.string.account_activity_error_title),
                            message = activityState.errorMessage,
                            retryLabel = resources.getString(R.string.common_retry),
                            onRetry = { onLoadFilter(activityState.filterKind) },
                        )
                    }
                }
                activityState.items.isEmpty() -> {
                    item {
                        VicuCard {
                            VicuEmptyStateView(
                                title = resources.getString(R.string.account_activity_empty_title),
                                message = resources.getString(R.string.account_activity_empty_description),
                                icon = VicuIcons.Account.Activity,
                            )
                        }
                    }
                }
                else -> {
                    item {
                        VicuCard {
                            activityState.items.forEachIndexed { idx, item ->
                                ActivityRow(item = item, resources = resources)
                                if (idx < activityState.items.lastIndex) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    VicuCardDivider()
                                    Spacer(modifier = Modifier.height(10.dp))
                                }
                            }
                        }
                    }
                    if (activityState.nextPageToken != null) {
                        item {
                            VicuSecondaryButton(
                                text = if (activityState.isLoadingMore) {
                                    resources.getString(R.string.common_loading_more)
                                } else {
                                    resources.getString(R.string.common_refresh)
                                },
                                enabled = !activityState.isLoadingMore,
                                onClick = onLoadMore,
                            )
                        }
                    }
                }
            }
        }
        VicuStatusBarScrim(modifier = Modifier.align(Alignment.TopCenter))
    }
}

@Composable
private fun ActivityRow(
    item: AlpacaAccountActivity,
    resources: Resources,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val amount = item.netAmount
    val amountColor = when {
        amount == null || amount.compareTo(BigDecimal.ZERO) == 0 -> colors.textPrimary
        amount > BigDecimal.ZERO -> colors.positive
        else -> colors.negative
    }
    val kindLabel = when (item.kind) {
        AccountActivityKind.FILL -> resources.getString(R.string.account_activity_kind_trade_fill)
        AccountActivityKind.DIV -> resources.getString(R.string.account_activity_kind_dividend)
        AccountActivityKind.TRANS -> resources.getString(R.string.account_activity_kind_transfer)
        AccountActivityKind.FEE -> resources.getString(R.string.account_activity_kind_fee)
        AccountActivityKind.OTHER, AccountActivityKind.ALL -> item.activityType
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = item.symbol ?: kindLabel,
                    style = typography.rowTitle,
                    color = colors.textPrimary,
                )
                Spacer(modifier = Modifier.width(8.dp))
                VicuStatusBadge(text = kindLabel, tint = colors.textSecondary)
            }
            Spacer(modifier = Modifier.height(2.dp))
            val qtyVal = item.qty
            val priceVal = item.price
            val subtitle = buildString {
                if (qtyVal != null && priceVal != null) {
                    append("${NumberText.trimTrailingZeros(qtyVal.toPlainString())} @ ${AppFormatting.money(priceVal)}")
                } else if (!item.description.isNullOrBlank()) {
                    append(item.description)
                }
                val ts = item.effectiveTimestampIso?.take(10)
                if (!ts.isNullOrBlank()) {
                    if (isNotEmpty()) append(" · ")
                    append(ts)
                }
            }.ifBlank { item.activityType }
            Text(
                text = subtitle,
                style = typography.rowMeta,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = AppFormatting.signedMoney(amount),
            style = typography.rowValue,
            color = amountColor,
        )
    }
}
