package com.zhmushan.vicu.feature.asset

import android.content.Intent
import android.content.res.Resources
import android.net.Uri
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zhmushan.vicu.R
import com.zhmushan.vicu.core.designsystem.VicuCard
import com.zhmushan.vicu.core.designsystem.VicuCardDivider
import com.zhmushan.vicu.core.designsystem.VicuEmptyStateView
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuPrimaryButton
import com.zhmushan.vicu.core.designsystem.VicuSecondaryButton
import com.zhmushan.vicu.core.designsystem.VicuStatusBadge
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.model.AlpacaNewsArticle
import com.zhmushan.vicu.core.model.AssetNewsHtmlDecoder

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AssetNewsSheet(
    symbol: String,
    articles: List<AlpacaNewsArticle>,
    selectedArticle: AlpacaNewsArticle?,
    hasMore: Boolean,
    isLoadingMore: Boolean,
    resources: Resources,
    onSelectArticle: (AlpacaNewsArticle?) -> Unit,
    onLoadMore: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val context = LocalContext.current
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
                    modifier = Modifier.weight(1f),
                ) {
                    if (selectedArticle != null && articles.size > 1) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(colors.chipMutedFill)
                                .clickable(role = Role.Button) { onSelectArticle(null) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = VicuIcons.Action.ChevronLeft,
                                contentDescription = resources.getString(R.string.common_back),
                                tint = colors.textPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Text(
                        text = resources.getString(R.string.asset_detail_news_title_format, symbol),
                        style = typography.sectionHeader.copy(fontWeight = FontWeight.Bold),
                        color = colors.textPrimary,
                    )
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

            if (selectedArticle != null) {
                val cleanedHeadline = remember(selectedArticle.headline) {
                    AssetNewsHtmlDecoder.cleanText(selectedArticle.headline) ?: selectedArticle.headline.orEmpty()
                }
                val cleanedSummary = remember(selectedArticle.summary) {
                    AssetNewsHtmlDecoder.cleanText(selectedArticle.summary)
                }
                val ts = remember(selectedArticle.effectiveTimestampIso) {
                    selectedArticle.effectiveTimestampIso?.let(::formatShortNewsTime)
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 520.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    VicuCard {
                        val meta = listOfNotNull(
                            selectedArticle.source?.takeIf { it.isNotBlank() },
                            selectedArticle.author?.takeIf { it.isNotBlank() },
                            ts,
                        ).joinToString(" · ")
                        if (meta.isNotEmpty()) {
                            Text(
                                text = meta,
                                style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.textSecondary,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                        }
                        Text(
                            text = cleanedHeadline,
                            style = typography.rowValue.copy(fontWeight = FontWeight.Bold),
                            color = colors.textPrimary,
                        )
                        if (!cleanedSummary.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = cleanedSummary,
                                style = typography.rowMeta,
                                color = colors.textSecondary,
                            )
                        }
                        if (selectedArticle.symbols.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(12.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                selectedArticle.symbols.take(8).forEach { sym ->
                                    VicuStatusBadge(text = sym, tint = colors.textSecondary)
                                }
                            }
                        }
                    }

                    val targetUrl = selectedArticle.url?.takeIf { it.startsWith("http") }
                    if (targetUrl != null) {
                        VicuPrimaryButton(
                            text = resources.getString(R.string.android_asset_open_in_browser),
                            leadingIcon = VicuIcons.Action.ExternalLink,
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)))
                                }
                            },
                        )
                    }
                }
            } else if (articles.isEmpty()) {
                VicuEmptyStateView(
                    title = resources.getString(R.string.asset_detail_empty_news_title),
                    message = resources.getString(R.string.asset_detail_empty_news_description_format, symbol),
                    icon = VicuIcons.Action.Newspaper,
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 520.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item {
                        VicuCard {
                            articles.forEachIndexed { index, article ->
                                AssetNewsRow(
                                    article = article,
                                    onClick = { onSelectArticle(article) },
                                )
                                if (index < articles.lastIndex) {
                                    VicuCardDivider()
                                }
                            }
                        }
                    }
                    if (hasMore) {
                        item {
                            VicuSecondaryButton(
                                text = if (isLoadingMore) {
                                    resources.getString(R.string.common_loading_more)
                                } else {
                                    resources.getString(R.string.android_asset_load_more)
                                },
                                enabled = !isLoadingMore,
                                onClick = onLoadMore,
                            )
                        }
                    }
                }
            }
        }
    }
}
