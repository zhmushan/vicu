package com.zhmushan.vicu.feature.intelligence

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zhmushan.vicu.R
import com.zhmushan.vicu.core.designsystem.VicuCard
import com.zhmushan.vicu.core.designsystem.VicuCardDivider
import com.zhmushan.vicu.core.designsystem.VicuEmptyStateView
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuPrimaryButton
import com.zhmushan.vicu.core.designsystem.VicuSectionHeader
import com.zhmushan.vicu.core.designsystem.VicuStatusBadge
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.model.AppFormatting
import com.zhmushan.vicu.core.model.CloudThemeBrief
import com.zhmushan.vicu.core.model.ThemeBriefSnapshot
import kotlinx.coroutines.launch
import java.math.BigDecimal

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemeBriefDetailScreen(
    slug: String,
    themeTitle: String,
    initialCloudBrief: CloudThemeBrief?,
    fallbackSnapshot: ThemeBriefSnapshot?,
    isChineseLocale: Boolean,
    onRefreshBrief: suspend (String) -> CloudThemeBrief?,
    onAskCopilot: () -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val spacing = VicuTheme.spacing
    val resources = LocalContext.current.resources
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()

    var cloudBrief by remember(slug) { mutableStateOf(initialCloudBrief) }
    var isRefreshing by remember { mutableStateOf(false) }

    LaunchedEffect(slug) {
        if (cloudBrief == null) {
            isRefreshing = true
            runCatching { onRefreshBrief(slug) }.onSuccess { if (it != null) cloudBrief = it }
            isRefreshing = false
        }
    }

    val snapshot = cloudBrief?.toBriefSnapshot(isChineseLocale) ?: fallbackSnapshot

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = colors.pageBackground,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.pageBackground,
                    titleContentColor = colors.textPrimary,
                ),
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = VicuIcons.Action.ChevronLeft,
                            contentDescription = stringResource(R.string.common_back),
                        )
                    }
                },
                title = {
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = themeTitle,
                            style = typography.sectionHeader.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(R.string.markets_theme_brief_title),
                            style = typography.caption,
                            color = colors.textSecondary,
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = {
                scope.launch {
                    isRefreshing = true
                    runCatching { onRefreshBrief(slug) }.onSuccess { if (it != null) cloudBrief = it }
                    isRefreshing = false
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(
                    start = spacing.pageHorizontal,
                    end = spacing.pageHorizontal,
                    top = 8.dp,
                    bottom = 32.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(spacing.group),
            ) {
                if (snapshot == null) {
                    item(key = "empty") {
                        VicuEmptyStateView(
                            icon = VicuIcons.State.Sparkles,
                            title = stringResource(R.string.markets_theme_brief_unavailable),
                            message = stringResource(R.string.markets_pull_to_refresh),
                        )
                    }
                } else {
                    item(key = "hero") {
                        VicuCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                slotLabel(snapshot.slot, resources)?.let { slot ->
                                    VicuStatusBadge(text = slot, tint = colors.brandText, showDot = true)
                                }
                                snapshot.changePercent?.let { chg ->
                                    val tint = if (chg >= BigDecimal.ZERO) colors.positive else colors.negative
                                    VicuStatusBadge(
                                        text = AppFormatting.signedPercentFromPoints(chg),
                                        tint = tint,
                                    )
                                }
                            }
                            if (snapshot.headline.isNotBlank()) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = themeBriefSectionHeading(snapshot, resources),
                                    style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.brandText,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = snapshot.headline,
                                    style = typography.heroLabel.copy(fontWeight = FontWeight.Bold),
                                    color = colors.textPrimary,
                                )
                            }
                            snapshot.analysis?.takeIf { it.isNotBlank() }?.let { analysis ->
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = analysis,
                                    style = typography.rowMeta,
                                    color = colors.textSecondary,
                                )
                            }
                            formatUpdatedMeta(snapshot.generatedAtIso, resources)?.let { meta ->
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = meta,
                                    style = typography.caption,
                                    color = colors.textSecondary,
                                )
                            }
                        }
                    }

                    if (snapshot.points.isNotEmpty()) {
                        item(key = "points_h") { VicuSectionHeader(stringResource(R.string.markets_theme_brief_section_points)) }
                        item(key = "points") {
                            VicuCard {
                                snapshot.points.forEachIndexed { idx, pt ->
                                    Text(
                                        text = "• $pt",
                                        style = typography.rowMeta,
                                        color = colors.textPrimary,
                                        modifier = Modifier.padding(vertical = 6.dp),
                                    )
                                    if (idx < snapshot.points.lastIndex) {
                                        VicuCardDivider()
                                    }
                                }
                            }
                        }
                    }

                    snapshot.watch?.takeIf { it.isNotBlank() }?.let { watch ->
                        item(key = "watch_h") { VicuSectionHeader(stringResource(R.string.markets_theme_brief_section_watch)) }
                        item(key = "watch") {
                            VicuCard {
                                Text(text = watch, style = typography.rowMeta, color = colors.textPrimary)
                            }
                        }
                    }

                    if (snapshot.sources.isNotEmpty()) {
                        item(key = "sources_h") { VicuSectionHeader(stringResource(R.string.markets_theme_brief_section_sources)) }
                        item(key = "sources") {
                            VicuCard {
                                snapshot.sources.forEachIndexed { idx, src ->
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .then(
                                                if (!src.url.isNullOrBlank()) {
                                                    Modifier.clickable(role = Role.Button) {
                                                        runCatching { uriHandler.openUri(src.url!!) }
                                                    }
                                                } else {
                                                    Modifier
                                                },
                                            )
                                            .padding(vertical = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(3.dp),
                                    ) {
                                        Text(text = src.headline, style = typography.rowValue, color = colors.textPrimary)
                                        if (src.source.isNotBlank()) {
                                            Text(text = src.source, style = typography.caption, color = colors.textSecondary)
                                        }
                                    }
                                    if (idx < snapshot.sources.lastIndex) {
                                        VicuCardDivider()
                                    }
                                }
                            }
                        }
                    }

                    item(key = "ask_ai") {
                        VicuPrimaryButton(
                            text = stringResource(R.string.markets_pulse_ask_copilot),
                            leadingIcon = VicuIcons.State.Sparkles,
                            containerColor = colors.brand,
                            contentColor = colors.brandForeground,
                            onClick = onAskCopilot,
                        )
                    }

                    item(key = "disclaimer") {
                        Text(
                            text = stringResource(R.string.markets_theme_brief_disclaimer),
                            style = typography.caption,
                            color = colors.textSecondary,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }
            }
        }
    }
}
