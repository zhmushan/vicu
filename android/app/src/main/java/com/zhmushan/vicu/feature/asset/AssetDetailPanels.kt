package com.zhmushan.vicu.feature.asset

import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zhmushan.vicu.R
import com.zhmushan.vicu.core.designsystem.VicuCard
import com.zhmushan.vicu.core.designsystem.VicuCardDivider
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuMetricRow
import com.zhmushan.vicu.core.designsystem.VicuStatusBadge
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.model.AlpacaAsset
import com.zhmushan.vicu.core.model.AlpacaDateParser
import com.zhmushan.vicu.core.model.AlpacaNewsArticle
import com.zhmushan.vicu.core.model.AlpacaPosition
import com.zhmushan.vicu.core.model.AlpacaStockSnapshot
import com.zhmushan.vicu.core.model.AppFormatting
import com.zhmushan.vicu.core.model.AssetNewsHtmlDecoder
import com.zhmushan.vicu.core.model.BigDecimalMath
import com.zhmushan.vicu.core.model.CompanyBrief
import com.zhmushan.vicu.core.model.SymbolFifoSummary
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun AssetPositionSummaryCard(
    position: AlpacaPosition,
    resources: Resources,
    modifier: Modifier = Modifier,
    fifoSummary: SymbolFifoSummary? = null,
    hideAmounts: Boolean = false,
    onSharePosition: (() -> Unit)? = null,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val maskedAmount = "••••"

    val qtyText = position.quantityDecimal?.stripTrailingZeros()?.toPlainString() ?: AppFormatting.PLACEHOLDER
    val marketVal = if (hideAmounts) maskedAmount else AppFormatting.money(position.marketValueDecimal)
    val avgEntry = if (hideAmounts) maskedAmount else AppFormatting.money(position.averageEntryPriceDecimal)
    val unrealizedPl = position.unrealizedPlDecimal
    val unrealizedPct = position.unrealizedPlpcDecimal
    val isPlPositive = (unrealizedPl ?: BigDecimal.ZERO) >= BigDecimal.ZERO
    val plColor = if (isPlPositive) colors.positive else colors.negative
    val plText = when {
        unrealizedPl == null -> AppFormatting.PLACEHOLDER
        hideAmounts -> "$maskedAmount (${AppFormatting.signedPercent(unrealizedPct)})"
        else -> "${AppFormatting.signedMoney(unrealizedPl)} (${AppFormatting.signedPercent(unrealizedPct)})"
    }
    val intradayPl = position.unrealizedIntradayPl?.let { BigDecimalMath.parseFinite(it) }
    val intradayColor = if ((intradayPl ?: BigDecimal.ZERO) >= BigDecimal.ZERO) colors.positive else colors.negative

    VicuCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = resources.getString(R.string.position_detail_your_position),
                style = typography.sectionHeader,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                VicuStatusBadge(
                    text = "$qtyText ${resources.getString(R.string.asset_detail_l1_shares_unit)}",
                    tint = colors.textSecondary,
                )
                if (onSharePosition != null) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button, onClick = onSharePosition),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = VicuIcons.Action.Share,
                            contentDescription = resources.getString(R.string.asset_position_share_title),
                            tint = colors.textSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetricGridCell(
                label = resources.getString(R.string.position_detail_market_value),
                value = marketVal,
                valueColor = colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            MetricGridCell(
                label = resources.getString(R.string.position_detail_average_entry_price_short),
                value = avgEntry,
                valueColor = colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        VicuCardDivider()
        Spacer(modifier = Modifier.height(8.dp))

        VicuMetricRow(
            label = resources.getString(R.string.position_detail_unrealized_pl),
            value = plText,
            valueColor = plColor,
            isMonospaced = true,
        )
        if (intradayPl != null) {
            VicuCardDivider()
            VicuMetricRow(
                label = resources.getString(R.string.position_detail_intraday_pl),
                value = if (hideAmounts) maskedAmount else AppFormatting.signedMoney(intradayPl),
                valueColor = intradayColor,
                isMonospaced = true,
            )
        }
        if (fifoSummary != null && fifoSummary.hasRealizedHistory) {
            val realizedTint = when {
                fifoSummary.totalRealizedPnl > BigDecimal.ZERO -> colors.positive
                fifoSummary.totalRealizedPnl < BigDecimal.ZERO -> colors.negative
                else -> colors.textPrimary
            }
            VicuCardDivider()
            VicuMetricRow(
                label = resources.getString(R.string.android_orders_fifo_cumulative_realized),
                value = if (hideAmounts) maskedAmount else AppFormatting.signedMoney(fifoSummary.totalRealizedPnl),
                valueColor = realizedTint,
                isMonospaced = true,
            )
        }
    }
}

@Composable
fun AssetKeyStatsCard(
    snapshot: AlpacaStockSnapshot?,
    companyBrief: CompanyBrief?,
    previousClose: BigDecimal?,
    resources: Resources,
    modifier: Modifier = Modifier,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val dailyBar = snapshot?.dailyBar

    val openVal = AppFormatting.money(dailyBar?.open)
    val prevVal = AppFormatting.money(previousClose ?: snapshot?.prevDailyBar?.close)
    val highVal = AppFormatting.money(dailyBar?.high)
    val lowVal = AppFormatting.money(dailyBar?.low)
    val volVal = dailyBar?.volume?.let { AppFormatting.compactNumber(it) } ?: AppFormatting.PLACEHOLDER
    val marketCapVal = companyBrief?.marketCap?.let { AppFormatting.compactMoney(it) } ?: AppFormatting.PLACEHOLDER
    val peVal = companyBrief?.peRatio?.setScale(2, RoundingMode.HALF_UP)?.toPlainString() ?: AppFormatting.PLACEHOLDER
    val pbVal = companyBrief?.pbRatio?.setScale(2, RoundingMode.HALF_UP)?.toPlainString() ?: AppFormatting.PLACEHOLDER
    val range52w = if (companyBrief?.week52Low != null && companyBrief.week52High != null) {
        "${AppFormatting.money(companyBrief.week52Low)} – ${AppFormatting.money(companyBrief.week52High)}"
    } else {
        AppFormatting.PLACEHOLDER
    }
    val divYield = companyBrief?.dividendYieldPercent?.let {
        "${it.setScale(2, RoundingMode.HALF_UP).toPlainString()}%"
    } ?: AppFormatting.PLACEHOLDER

    VicuCard(modifier = modifier) {
        Text(
            text = resources.getString(R.string.android_asset_stats_title),
            style = typography.sectionHeader,
            color = colors.textPrimary,
        )
        Spacer(modifier = Modifier.height(10.dp))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetricGridCell(resources.getString(R.string.asset_share_open), openVal, colors.textPrimary, Modifier.weight(1f))
            MetricGridCell(resources.getString(R.string.android_asset_prev_close), prevVal, colors.textPrimary, Modifier.weight(1f))
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetricGridCell(resources.getString(R.string.asset_share_high), highVal, colors.textPrimary, Modifier.weight(1f))
            MetricGridCell(resources.getString(R.string.asset_share_low), lowVal, colors.textPrimary, Modifier.weight(1f))
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetricGridCell(resources.getString(R.string.asset_share_volume), volVal, colors.textPrimary, Modifier.weight(1f))
            MetricGridCell(resources.getString(R.string.markets_insight_figure_market_cap), marketCapVal, colors.textPrimary, Modifier.weight(1f))
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetricGridCell(resources.getString(R.string.markets_insight_figure_pe), peVal, colors.textPrimary, Modifier.weight(1f))
            MetricGridCell(resources.getString(R.string.markets_insight_figure_pb), pbVal, colors.textPrimary, Modifier.weight(1f))
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetricGridCell(resources.getString(R.string.android_asset_52w_range), range52w, colors.textPrimary, Modifier.weight(1f))
            MetricGridCell(resources.getString(R.string.markets_insight_figure_dividend_yield), divYield, colors.textPrimary, Modifier.weight(1f))
        }
    }
}

@Composable
fun AssetInsightEntryCard(
    symbol: String,
    resources: Resources,
    modifier: Modifier = Modifier,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography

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
                )
            }

            VicuStatusBadge(
                text = resources.getString(R.string.android_asset_phase3a_badge),
                tint = colors.textSecondary,
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = resources.getString(R.string.android_asset_insight_phase3a_body),
            style = typography.rowMeta,
            color = colors.textSecondary,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AssetAboutAndCapabilitiesCard(
    asset: AlpacaAsset?,
    companyBrief: CompanyBrief?,
    resources: Resources,
    modifier: Modifier = Modifier,
    onOpenOptionsChain: (() -> Unit)? = null,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography

    VicuCard(modifier = modifier) {
        Text(
            text = resources.getString(R.string.asset_detail_about_title),
            style = typography.sectionHeader,
            color = colors.textPrimary,
        )

        val description = companyBrief?.description?.takeIf { it.isNotBlank() }
        if (description != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = description,
                style = typography.rowMeta,
                color = colors.textSecondary,
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        VicuCardDivider()

        asset?.exchange?.takeIf { it.isNotBlank() }?.let { ex ->
            VicuMetricRow(
                label = resources.getString(R.string.asset_detail_about_exchange),
                value = ex,
            )
            VicuCardDivider()
        }

        val assetTypeText = when {
            asset?.assetClass?.contains("crypto", ignoreCase = true) == true ->
                resources.getString(R.string.asset_detail_about_type_crypto)
            asset?.assetClass?.contains("option", ignoreCase = true) == true ->
                resources.getString(R.string.asset_detail_about_type_option)
            else -> resources.getString(R.string.asset_detail_about_type_us_equity)
        }
        VicuMetricRow(
            label = resources.getString(R.string.asset_detail_about_type),
            value = assetTypeText,
        )

        companyBrief?.sector?.takeIf { it.isNotBlank() }?.let { sector ->
            val sectorLabel = listOf(sector, companyBrief.industry)
                .filter { it.isNotBlank() }
                .distinct()
                .joinToString(" · ")
            VicuCardDivider()
            VicuMetricRow(
                label = resources.getString(R.string.asset_detail_capabilities_title),
                value = sectorLabel,
            )
        }

        companyBrief?.headquarters?.takeIf { it.isNotBlank() }?.let { hq ->
            VicuCardDivider()
            VicuMetricRow(
                label = resources.getString(R.string.android_asset_headquarters),
                value = hq,
            )
        }

        companyBrief?.employees?.takeIf { it > 0L }?.let { emp ->
            VicuCardDivider()
            VicuMetricRow(
                label = resources.getString(R.string.android_asset_employees),
                value = AppFormatting.compactNumber(BigDecimal.valueOf(emp)),
                isMonospaced = true,
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = resources.getString(R.string.asset_detail_capabilities_title),
            style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
            color = colors.textSecondary,
        )
        Spacer(modifier = Modifier.height(8.dp))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (asset?.tradable != false) {
                CapabilityBadge(resources.getString(R.string.asset_detail_capabilities_tradable), true)
            }
            CapabilityBadge(resources.getString(R.string.asset_detail_capabilities_fractional), asset?.fractionable == true)
            CapabilityBadge(resources.getString(R.string.asset_detail_capabilities_margin), asset?.marginable == true)
            CapabilityBadge(resources.getString(R.string.asset_detail_capabilities_shortable), asset?.shortable == true)
            CapabilityBadge(resources.getString(R.string.asset_detail_capabilities_extended_hours), asset?.tradable != false)
            if (onOpenOptionsChain != null && asset?.assetClass?.contains("option", ignoreCase = true) != true) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(colors.brand.copy(alpha = 0.14f))
                        .clickable(role = Role.Button, onClick = onOpenOptionsChain)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = resources.getString(R.string.asset_detail_capabilities_options),
                        style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.brandText,
                    )
                    Icon(
                        imageVector = VicuIcons.Action.ChevronRight,
                        contentDescription = resources.getString(R.string.asset_detail_capabilities_opens_options_hint),
                        tint = colors.brandText,
                        modifier = Modifier.size(12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun CapabilityBadge(label: String, supported: Boolean) {
    val colors = VicuTheme.colors
    VicuStatusBadge(
        text = label,
        tint = if (supported) colors.brandText else colors.textSecondary.copy(alpha = 0.72f),
    )
}

@Composable
fun AssetNewsPreviewCard(
    symbol: String,
    articles: List<AlpacaNewsArticle>,
    isLoading: Boolean,
    resources: Resources,
    onSelectArticle: (AlpacaNewsArticle) -> Unit,
    onViewAllNews: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography

    VicuCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = VicuIcons.Action.Newspaper,
                    contentDescription = null,
                    tint = colors.textSecondary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = resources.getString(R.string.asset_detail_news_title_format, symbol),
                    style = typography.sectionHeader,
                    color = colors.textPrimary,
                )
            }

            if (articles.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onViewAllNews)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = resources.getString(R.string.asset_detail_more_news),
                        style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.brandText,
                    )
                    Icon(
                        imageVector = VicuIcons.Action.ChevronRight,
                        contentDescription = null,
                        tint = colors.brandText,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        when {
            isLoading && articles.isEmpty() -> {
                Text(
                    text = resources.getString(R.string.asset_detail_news_loading),
                    style = typography.rowMeta,
                    color = colors.textSecondary,
                )
            }
            articles.isEmpty() -> {
                Text(
                    text = resources.getString(R.string.asset_detail_empty_news_description_format, symbol),
                    style = typography.rowMeta,
                    color = colors.textSecondary,
                )
            }
            else -> {
                val preview = articles.take(4)
                preview.forEachIndexed { index, article ->
                    AssetNewsRow(
                        article = article,
                        onClick = { onSelectArticle(article) },
                    )
                    if (index < preview.lastIndex) {
                        VicuCardDivider()
                    }
                }
            }
        }
    }
}

@Composable
internal fun AssetNewsRow(
    article: AlpacaNewsArticle,
    onClick: () -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val headline = remember(article.headline) {
        AssetNewsHtmlDecoder.cleanText(article.headline) ?: article.headline.orEmpty()
    }
    val summary = remember(article.summary) {
        AssetNewsHtmlDecoder.cleanText(article.summary)
    }
    val metaLine = remember(article.source, article.effectiveTimestampIso) {
        val ts = article.effectiveTimestampIso?.let { formatShortNewsTime(it) }
        listOfNotNull(article.source?.takeIf { it.isNotBlank() }, ts).joinToString(" · ")
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (metaLine.isNotEmpty()) {
            Text(
                text = metaLine,
                style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = headline,
            style = typography.rowTitle.copy(fontWeight = FontWeight.SemiBold),
            color = colors.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (!summary.isNullOrBlank()) {
            Text(
                text = summary,
                style = typography.rowMeta,
                color = colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun MetricGridCell(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = typography.caption,
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = typography.withTabularNumbers(typography.rowValue),
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

internal fun formatShortNewsTime(iso: String): String? {
    val ms = AlpacaDateParser.parseEpochMillis(iso) ?: return null
    val dtf = DateTimeFormatter.ofPattern("MMM d, HH:mm", Locale.US)
        .withZone(ZoneId.systemDefault())
    return dtf.format(Instant.ofEpochMilli(ms))
}
