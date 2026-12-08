package com.zhmushan.vicu.feature.asset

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
import com.zhmushan.vicu.core.designsystem.VicuErrorStateView
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuPositionListSkeleton
import com.zhmushan.vicu.core.designsystem.VicuSecondaryButton
import com.zhmushan.vicu.core.designsystem.VicuStatusBadge
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.model.AlpacaDateParser
import com.zhmushan.vicu.core.model.AlpacaStockQuote
import com.zhmushan.vicu.core.model.AppFormatting
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val QUOTE_TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.US)
    .withZone(ZoneId.of("America/New_York"))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssetQuoteHistorySheet(
    symbol: String,
    quotes: List<AlpacaStockQuote>,
    isLoading: Boolean,
    errorMessage: String?,
    hasMore: Boolean,
    resources: Resources,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.pageBackground,
        contentColor = colors.textPrimary,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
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
                        text = "$symbol · ${resources.getString(R.string.asset_detail_quote_history_title)}",
                        style = typography.sectionHeader.copy(fontWeight = FontWeight.Bold),
                        color = colors.textPrimary,
                    )
                    if (quotes.isNotEmpty()) {
                        VicuStatusBadge(
                            text = resources.getString(R.string.asset_detail_quote_history_quotes_count_format, quotes.size),
                            tint = colors.textSecondary,
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(colors.chipMutedFill)
                        .clickable(role = Role.Button, onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = VicuIcons.Action.Close,
                        contentDescription = resources.getString(R.string.common_close),
                        tint = colors.textSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            when {
                isLoading && quotes.isEmpty() -> VicuPositionListSkeleton(rowCount = 5)
                errorMessage != null && quotes.isEmpty() -> {
                    VicuErrorStateView(
                        title = resources.getString(R.string.orders_detail_error_title),
                        message = errorMessage,
                        retryLabel = resources.getString(R.string.common_retry),
                        onRetry = onRetry,
                    )
                }
                quotes.isEmpty() -> {
                    VicuEmptyStateView(
                        title = resources.getString(R.string.asset_detail_quote_history_no_history),
                        message = resources.getString(R.string.asset_detail_quote_history_range),
                        icon = VicuIcons.Action.History,
                    )
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 500.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        item {
                            VicuCard {
                                quotes.forEachIndexed { idx, quote ->
                                    QuoteHistoryRow(quote = quote)
                                    if (idx < quotes.lastIndex) {
                                        VicuCardDivider()
                                    }
                                }
                            }
                        }
                        if (hasMore) {
                            item {
                                VicuSecondaryButton(
                                    text = if (isLoading) {
                                        resources.getString(R.string.common_loading_more)
                                    } else {
                                        resources.getString(R.string.android_asset_load_more)
                                    },
                                    enabled = !isLoading,
                                    onClick = onLoadMore,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuoteHistoryRow(quote: AlpacaStockQuote) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val timeText = remember(quote.timestamp) {
        val ms = AlpacaDateParser.parseEpochMillis(quote.timestamp) ?: return@remember AppFormatting.PLACEHOLDER
        "${QUOTE_TIME_FMT.format(Instant.ofEpochMilli(ms))} ET"
    }
    val bidText = AppFormatting.money(quote.bidPrice)
    val askText = AppFormatting.money(quote.askPrice)
    val spreadText = AppFormatting.money(quote.spread)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = timeText,
                style = typography.withTabularNumbers(typography.caption).copy(fontWeight = FontWeight.SemiBold),
                color = colors.textPrimary,
            )
            Text(
                text = "Spread $spreadText",
                style = typography.withTabularNumbers(typography.caption),
                color = colors.textSecondary,
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = bidText,
                    style = typography.withTabularNumbers(typography.rowValue),
                    color = colors.positive,
                )
                Text(
                    text = quote.bidSize?.let { "×${AppFormatting.compactNumber(it)}" } ?: "",
                    style = typography.withTabularNumbers(typography.caption),
                    color = colors.textSecondary,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = askText,
                    style = typography.withTabularNumbers(typography.rowValue),
                    color = colors.negative,
                )
                Text(
                    text = quote.askSize?.let { "×${AppFormatting.compactNumber(it)}" } ?: "",
                    style = typography.withTabularNumbers(typography.caption),
                    color = colors.textSecondary,
                )
            }
        }
    }
}
