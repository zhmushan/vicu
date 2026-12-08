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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zhmushan.vicu.R
import com.zhmushan.vicu.ThemesUiState
import com.zhmushan.vicu.core.designsystem.VicuCapsuleChip
import com.zhmushan.vicu.core.designsystem.VicuCard
import com.zhmushan.vicu.core.designsystem.VicuEmptyStateView
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuStatusBadge
import com.zhmushan.vicu.core.designsystem.VicuStatusBarScrim
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.model.AppFormatting
import com.zhmushan.vicu.core.model.BigDecimalMath
import com.zhmushan.vicu.core.model.InvestmentThemeSort
import java.math.BigDecimal
import java.math.RoundingMode

@Composable
fun ThemesDirectoryScreen(
    themesState: ThemesUiState,
    heldSymbols: Set<String>,
    resources: Resources,
    onBack: () -> Unit,
    onSelectSort: (InvestmentThemeSort) -> Unit,
    onOpenThemeDetail: (String) -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val spacing = VicuTheme.spacing
    var query by rememberSaveable { mutableStateOf("") }

    val filteredThemes = remember(themesState.sortedThemes, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) {
            themesState.sortedThemes
        } else {
            themesState.sortedThemes.filter { t ->
                t.title.lowercase().contains(q) ||
                    t.subtitle.lowercase().contains(q) ||
                    t.sampleTickers.any { it.lowercase().contains(q) }
            }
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
                        text = resources.getString(R.string.markets_themes_title),
                        style = typography.pageTitle,
                        color = colors.textPrimary,
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.groupedSurface)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = VicuIcons.Action.Search,
                        contentDescription = null,
                        tint = colors.textSecondary,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (query.isEmpty()) {
                            Text(
                                text = resources.getString(R.string.markets_themes_search_prompt),
                                style = typography.rowTitle,
                                color = colors.textSecondary.copy(alpha = 0.72f),
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { updated: String -> query = updated },
                            singleLine = true,
                            textStyle = typography.rowTitle.copy(color = colors.textPrimary),
                            cursorBrush = SolidColor(colors.brandText),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (query.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .clickable(role = Role.Button) { query = "" },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = VicuIcons.Action.Close,
                                contentDescription = resources.getString(R.string.common_clear),
                                tint = colors.textSecondary,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    InvestmentThemeSort.entries.forEach { order ->
                        VicuCapsuleChip(
                            label = themeSortLabel(order, resources),
                            selected = themesState.sortOrder == order,
                            leadingIcon = if (order == InvestmentThemeSort.HOT) VicuIcons.State.Flame else null,
                            onClick = { onSelectSort(order) },
                        )
                    }
                }
            }

            if (filteredThemes.isEmpty()) {
                item {
                    VicuCard {
                        VicuEmptyStateView(
                            title = resources.getString(R.string.markets_themes_empty),
                            message = resources.getString(R.string.markets_search_no_results_description),
                            icon = VicuIcons.State.Layers,
                        )
                    }
                }
            } else {
                items(filteredThemes, key = { it.id }) { theme ->
                    val quote = themesState.quoteFor(theme)
                    val pct = quote?.changePercent
                    val chgColor = when {
                        pct == null || pct.compareTo(BigDecimal.ZERO) == 0 -> colors.textSecondary
                        pct > BigDecimal.ZERO -> colors.positive
                        else -> colors.negative
                    }
                    val heldCount = theme.heldMembers(heldSymbols).size

                    VicuCard(
                        modifier = Modifier.clickable(role = Role.Button) { onOpenThemeDetail(theme.id) },
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    theme.heat?.let { heat ->
                                        VicuStatusBadge(
                                            text = resources.getString(R.string.markets_themes_heat_rank_format, heat.rank),
                                            tint = colors.brandText,
                                        )
                                    }
                                    Text(
                                        text = theme.title,
                                        style = typography.rowTitle,
                                        color = colors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (theme.subtitle.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = theme.subtitle,
                                        style = typography.rowMeta,
                                        color = colors.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = if (quote != null) {
                                            resources.getString(R.string.markets_themes_breadth_format, quote.advancers, quote.decliners)
                                        } else {
                                            resources.getString(R.string.markets_themes_member_count_format, theme.memberCount)
                                        },
                                        style = typography.caption,
                                        color = colors.textSecondary,
                                    )
                                    if (heldCount > 0) {
                                        VicuStatusBadge(
                                            text = resources.getString(R.string.markets_themes_held_badge_format, heldCount),
                                            tint = colors.textSecondary,
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(horizontalAlignment = Alignment.End) {
                                val ratio = pct?.divide(BigDecimalMath.ONE_HUNDRED, 6, RoundingMode.HALF_UP)
                                Text(
                                    text = AppFormatting.signedPercent(ratio),
                                    style = typography.rowValue,
                                    color = chgColor,
                                )
                                theme.heat?.let { heat ->
                                    val r5 = heat.change5dPercent.divide(BigDecimalMath.ONE_HUNDRED, 6, RoundingMode.HALF_UP)
                                    Text(
                                        text = "5D ${AppFormatting.signedPercent(r5)}",
                                        style = typography.caption,
                                        color = colors.textSecondary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        VicuStatusBarScrim(modifier = Modifier.align(Alignment.TopCenter))
    }
}
