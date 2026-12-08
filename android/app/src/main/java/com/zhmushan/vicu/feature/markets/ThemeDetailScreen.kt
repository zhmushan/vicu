package com.zhmushan.vicu.feature.markets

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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zhmushan.vicu.R
import com.zhmushan.vicu.ThemesUiState
import com.zhmushan.vicu.core.designsystem.VicuCapsuleChip
import com.zhmushan.vicu.core.designsystem.VicuCard
import com.zhmushan.vicu.core.designsystem.VicuCardDivider
import com.zhmushan.vicu.core.designsystem.VicuEmptyStateView
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuPositionListSkeleton
import com.zhmushan.vicu.core.designsystem.VicuSectionHeader
import com.zhmushan.vicu.core.designsystem.VicuStatusBadge
import com.zhmushan.vicu.core.designsystem.VicuStatusBarScrim
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.model.AppFormatting
import com.zhmushan.vicu.core.model.BigDecimalMath
import com.zhmushan.vicu.core.model.CloudThemeBrief
import com.zhmushan.vicu.core.model.LocalMarketIntelligenceEngine
import com.zhmushan.vicu.core.model.ThemeHeat
import com.zhmushan.vicu.core.model.ThemeMember
import com.zhmushan.vicu.core.model.ThemeMemberSort
import com.zhmushan.vicu.core.model.ThemeSharePayloadModel
import com.zhmushan.vicu.core.network.vicuserver.VicuMarketStreamState
import com.zhmushan.vicu.feature.intelligence.AIThemeBriefCard
import java.math.BigDecimal
import java.math.RoundingMode

@Composable
fun ThemeDetailScreen(
    slug: String,
    themesState: ThemesUiState,
    heldSymbols: Set<String>,
    isDemoMode: Boolean,
    streamState: VicuMarketStreamState,
    resources: Resources,
    onOpenDetail: (String) -> Unit,
    onCloseDetail: (String) -> Unit,
    onSelectMemberSort: (ThemeMemberSort) -> Unit,
    onBack: () -> Unit,
    onOpenAssetDetail: (String) -> Unit,
    cloudThemeBrief: CloudThemeBrief? = null,
    isChineseLocale: Boolean = false,
    onLoadThemeBrief: (String) -> Unit = {},
    onOpenThemeBrief: (String) -> Unit = {},
    onOpenMarketCopilot: () -> Unit = {},
    onOpenThemeShare: (ThemeSharePayloadModel) -> Unit = {},
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val spacing = VicuTheme.spacing

    LaunchedEffect(slug) {
        onOpenDetail(slug)
        onLoadThemeBrief(slug)
    }
    DisposableEffect(slug) {
        onDispose { onCloseDetail(slug) }
    }

    val record = themesState.detailsBySlug[slug]
    val detail = record?.detail
    val fallbackTheme = themesState.catalog.firstOrNull { it.id == slug }
    val activeQuote = themesState.quotesBySlug[slug]?.quote ?: detail?.theme?.quote
    val heat = detail?.theme?.heat ?: fallbackTheme?.heat
    val title = detail?.theme?.title ?: fallbackTheme?.title ?: slug
    val sortedMembers = remember(detail, themesState.memberSortOrder) {
        sortThemeMembers(detail?.members.orEmpty(), themesState.memberSortOrder)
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
                        text = title,
                        style = typography.sectionHeader.copy(fontWeight = FontWeight.Bold),
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    val shareTheme = detail?.theme ?: fallbackTheme
                    if (shareTheme != null && (detail != null || activeQuote != null)) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .clickable(role = Role.Button) {
                                    onOpenThemeShare(
                                        ThemeSharePayloadModel.create(
                                            theme = shareTheme,
                                            quote = activeQuote,
                                            members = detail?.members.orEmpty(),
                                            cloudBrief = cloudThemeBrief,
                                            isChinese = isChineseLocale,
                                        ),
                                    )
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = VicuIcons.Action.Share,
                                contentDescription = resources.getString(R.string.theme_share_title),
                                tint = colors.textPrimary,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                    VicuStatusBadge(
                        text = when {
                            isDemoMode -> resources.getString(R.string.android_demo_badge)
                            streamState == VicuMarketStreamState.CONNECTED -> resources.getString(R.string.android_markets_stream_live)
                            else -> resources.getString(R.string.android_markets_stream_polling)
                        },
                        tint = if (streamState == VicuMarketStreamState.CONNECTED && !isDemoMode) {
                            colors.brandText
                        } else {
                            colors.textSecondary
                        },
                        showDot = streamState == VicuMarketStreamState.CONNECTED && !isDemoMode,
                    )
                }
            }

            item {
                val pct = activeQuote?.changePercent
                val pctColor = when {
                    pct == null || pct.compareTo(BigDecimal.ZERO) == 0 -> colors.textSecondary
                    pct > BigDecimal.ZERO -> colors.positive
                    else -> colors.negative
                }
                val ratio = pct?.divide(BigDecimalMath.ONE_HUNDRED, 6, RoundingMode.HALF_UP)

                VicuCard {
                    Text(
                        text = resources.getString(R.string.markets_theme_equal_weight_label),
                        style = typography.rowMeta,
                        color = colors.textSecondary,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = AppFormatting.signedPercent(ratio),
                        style = typography.heroValue,
                        color = pctColor,
                    )
                    if (activeQuote != null) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = resources.getString(
                                R.string.markets_themes_breadth_format,
                                activeQuote.advancers,
                                activeQuote.decliners,
                            ),
                            style = typography.rowMeta,
                            color = colors.textSecondary,
                        )
                    }
                    val subtitle = detail?.theme?.subtitle ?: fallbackTheme?.subtitle.orEmpty()
                    if (subtitle.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = subtitle,
                            style = typography.rowTitle,
                            color = colors.textPrimary,
                        )
                    }
                }
            }

            if (heat != null) {
                item {
                    ThemeHeatCard(heat = heat, resources = resources)
                }
            }

            item {
                val fallbackSnapshot = remember(detail, isChineseLocale) {
                    detail?.let { LocalMarketIntelligenceEngine.buildThemeBrief(it, isChineseLocale) }
                }
                AIThemeBriefCard(
                    cloudBrief = cloudThemeBrief,
                    fallbackSnapshot = fallbackSnapshot,
                    isChineseLocale = isChineseLocale,
                    resources = resources,
                    onOpenDetail = { onOpenThemeBrief(slug) },
                )
            }

            when {
                themesState.isLoadingDetail && detail == null -> {
                    item { VicuPositionListSkeleton(rowCount = 5) }
                }
                detail == null -> {
                    item {
                        VicuCard {
                            VicuEmptyStateView(
                                title = resources.getString(R.string.markets_themes_load_failed),
                                message = themesState.detailErrorMessage ?: resources.getString(R.string.markets_pull_to_refresh),
                                icon = VicuIcons.State.Layers,
                                actionLabel = resources.getString(R.string.common_retry),
                                onAction = { onOpenDetail(slug) },
                            )
                        }
                    }
                }
                else -> {
                    if (detail.thesis.isNotBlank() || detail.catalysts.isNotEmpty()) {
                        item {
                            VicuCard {
                                if (detail.thesis.isNotBlank()) {
                                    Text(
                                        text = detail.thesis,
                                        style = typography.rowTitle,
                                        color = colors.textPrimary,
                                    )
                                }
                                detail.catalysts.forEach { catalyst ->
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = "• $catalyst",
                                        style = typography.rowMeta,
                                        color = colors.textSecondary,
                                    )
                                }
                            }
                        }
                    }

                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            VicuSectionHeader(
                                title = resources.getString(R.string.markets_theme_members_header_format, sortedMembers.size),
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                val options = listOf(
                                    ThemeMemberSort.CHANGE_DESC to resources.getString(R.string.watchlists_sort_gainers),
                                    ThemeMemberSort.CHANGE_ASC to resources.getString(R.string.watchlists_sort_losers),
                                    ThemeMemberSort.SYMBOL_ASC to resources.getString(R.string.watchlists_sort_symbol),
                                )
                                options.forEach { (sort, label) ->
                                    VicuCapsuleChip(
                                        label = label,
                                        selected = themesState.memberSortOrder == sort,
                                        onClick = { onSelectMemberSort(sort) },
                                    )
                                }
                            }
                        }
                    }

                    item {
                        VicuCard {
                            sortedMembers.forEachIndexed { idx, member ->
                                ThemeMemberRow(
                                    member = member,
                                    isHeld = member.symbol.uppercase() in heldSymbols,
                                    resources = resources,
                                    onClick = { onOpenAssetDetail(member.symbol) },
                                )
                                if (idx < sortedMembers.lastIndex) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    VicuCardDivider()
                                    Spacer(modifier = Modifier.height(10.dp))
                                }
                            }
                        }
                    }

                    item {
                        Text(
                            text = resources.getString(R.string.markets_theme_alpaca_verified_footnote),
                            style = typography.caption,
                            color = colors.textSecondary,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }
            }
        }
        VicuStatusBarScrim(modifier = Modifier.align(Alignment.TopCenter))
    }
}

@Composable
private fun ThemeHeatCard(
    heat: ThemeHeat,
    resources: Resources,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val scoreFormatted = heat.score.setScale(1, RoundingMode.HALF_UP).toPlainString()
    val r5 = heat.change5dPercent.divide(BigDecimalMath.ONE_HUNDRED, 6, RoundingMode.HALF_UP)
    val r20 = heat.change20dPercent.divide(BigDecimalMath.ONE_HUNDRED, 6, RoundingMode.HALF_UP)

    VicuCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = VicuIcons.State.Flame,
                contentDescription = null,
                tint = colors.brandText,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = resources.getString(R.string.markets_themes_heat_rank_label),
                style = typography.sectionHeader,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            VicuStatusBadge(
                text = resources.getString(R.string.markets_themes_heat_rank_format, heat.rank),
                tint = colors.brandText,
                showDot = true,
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = resources.getString(R.string.android_markets_temperature_score_label),
                    style = typography.caption,
                    color = colors.textSecondary,
                )
                Text(
                    text = resources.getString(R.string.android_markets_heat_score_format, scoreFormatted),
                    style = typography.rowValue,
                    color = colors.textPrimary,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = resources.getString(R.string.markets_themes_heat_change_5d),
                    style = typography.caption,
                    color = colors.textSecondary,
                )
                Text(
                    text = AppFormatting.signedPercent(r5),
                    style = typography.rowValue,
                    color = if (heat.change5dPercent >= BigDecimal.ZERO) colors.positive else colors.negative,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = resources.getString(R.string.markets_themes_heat_change_20d),
                    style = typography.caption,
                    color = colors.textSecondary,
                )
                Text(
                    text = AppFormatting.signedPercent(r20),
                    style = typography.rowValue,
                    color = if (heat.change20dPercent >= BigDecimal.ZERO) colors.positive else colors.negative,
                )
            }
        }
        heat.sessionDateIso?.let { dateIso ->
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = resources.getString(R.string.markets_themes_heat_as_of_close_format, dateIso),
                style = typography.caption,
                color = colors.textSecondary,
            )
        }
    }
}

@Composable
private fun ThemeMemberRow(
    member: ThemeMember,
    isHeld: Boolean,
    resources: Resources,
    onClick: () -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val q = member.quote
    val pct = q?.changePercent
    val pctColor = when {
        pct == null || pct.compareTo(BigDecimal.ZERO) == 0 -> colors.textSecondary
        pct > BigDecimal.ZERO -> colors.positive
        else -> colors.negative
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = member.symbol,
                    style = typography.rowTitle,
                    color = colors.textPrimary,
                )
                if (isHeld) {
                    Spacer(modifier = Modifier.width(6.dp))
                    VicuStatusBadge(
                        text = resources.getString(R.string.markets_theme_held_badge),
                        tint = colors.brandText,
                    )
                }
            }
            val sub = listOf(member.name, member.role).filter { it.isNotBlank() }.joinToString(" · ")
            if (sub.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = sub,
                    style = typography.rowMeta,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = AppFormatting.money(q?.lastPrice),
                style = typography.rowValue,
                color = colors.textPrimary,
            )
            val ratio = pct?.divide(BigDecimalMath.ONE_HUNDRED, 6, RoundingMode.HALF_UP)
            Text(
                text = AppFormatting.signedPercent(ratio),
                style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
                color = pctColor,
            )
        }
    }
}

private fun sortThemeMembers(
    members: List<ThemeMember>,
    sortOrder: ThemeMemberSort,
): List<ThemeMember> = when (sortOrder) {
    ThemeMemberSort.CHANGE_DESC -> members.sortedByDescending { it.quote?.changePercent ?: BigDecimal.ZERO }
    ThemeMemberSort.CHANGE_ASC -> members.sortedBy { it.quote?.changePercent ?: BigDecimal.ZERO }
    ThemeMemberSort.SYMBOL_ASC -> members.sortedBy { it.symbol.uppercase() }
}
