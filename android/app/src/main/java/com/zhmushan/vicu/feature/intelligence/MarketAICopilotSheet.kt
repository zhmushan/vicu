package com.zhmushan.vicu.feature.intelligence

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zhmushan.vicu.R
import com.zhmushan.vicu.core.designsystem.VicuActionSheet
import com.zhmushan.vicu.core.designsystem.VicuCapsuleChip
import com.zhmushan.vicu.core.designsystem.VicuCard
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuStatusBadge
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.model.AlpacaPosition
import com.zhmushan.vicu.core.model.CloudThemeBrief
import com.zhmushan.vicu.core.model.InvestmentTheme
import com.zhmushan.vicu.core.model.InvestmentThemeDetail
import com.zhmushan.vicu.core.model.LocalMarketIntelligenceEngine
import com.zhmushan.vicu.core.model.MarketCopilotActionDestination
import com.zhmushan.vicu.core.model.MarketCopilotMessage
import com.zhmushan.vicu.core.model.MarketCopilotRole
import com.zhmushan.vicu.core.model.MarketIndexQuote
import com.zhmushan.vicu.core.model.MarketPulseSnapshot
import com.zhmushan.vicu.core.model.ThemeBriefRefreshPolicy
import com.zhmushan.vicu.core.model.ThemeDetailRecord
import com.zhmushan.vicu.core.model.VersionedThemeQuote
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MarketAICopilotSheet(
    pulseSnapshot: MarketPulseSnapshot?,
    themes: List<InvestmentTheme>,
    quotesBySlug: Map<String, VersionedThemeQuote>,
    indexQuotes: List<MarketIndexQuote>,
    positions: List<AlpacaPosition>,
    detailsBySlug: Map<String, ThemeDetailRecord>,
    initialBriefsBySlug: Map<String, CloudThemeBrief>,
    focusedTheme: InvestmentThemeDetail? = null,
    isChineseLocale: Boolean,
    initialPrompt: String? = null,
    onFetchThemeBrief: suspend (String) -> CloudThemeBrief?,
    onOpenThemeDetail: (String) -> Unit,
    onOpenAssetDetail: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val spacing = VicuTheme.spacing
    val resources = LocalContext.current.resources
    val scope = rememberCoroutineScope()

    var draftQuery by remember { mutableStateOf("") }
    var isThinking by remember { mutableStateOf(false) }
    val messages = remember { mutableStateListOf<MarketCopilotMessage>() }
    val briefsCache = remember {
        mutableStateMapOf<String, CloudThemeBrief>().apply {
            putAll(initialBriefsBySlug)
        }
    }

    fun submitQuery(raw: String) {
        val cleaned = raw.trim()
        if (cleaned.isEmpty() || isThinking) return
        messages += MarketCopilotMessage(
            role = MarketCopilotRole.USER,
            text = cleaned,
        )
        draftQuery = ""

        val matched = LocalMarketIntelligenceEngine.matchedTheme(cleaned, themes, focusedTheme)
        if (matched != null && !briefsCache.containsKey(matched.id)) {
            scope.launch {
                isThinking = true
                var attempts = 0
                while (attempts < 2) {
                    val brief = runCatching { onFetchThemeBrief(matched.id) }.getOrNull()
                    if (brief != null) {
                        briefsCache[matched.id] = brief
                        break
                    }
                    attempts++
                    if (attempts < 2) delay(ThemeBriefRefreshPolicy.PENDING_INTERVAL_MS / 2)
                }
                messages += LocalMarketIntelligenceEngine.respond(
                    query = cleaned,
                    themes = themes,
                    quotesBySlug = quotesBySlug,
                    indexQuotes = indexQuotes,
                    positions = positions,
                    detailsBySlug = detailsBySlug,
                    themeBriefsBySlug = briefsCache,
                    focusedTheme = focusedTheme,
                    isChineseLocale = isChineseLocale,
                )
                isThinking = false
            }
        } else {
            messages += LocalMarketIntelligenceEngine.respond(
                query = cleaned,
                themes = themes,
                quotesBySlug = quotesBySlug,
                indexQuotes = indexQuotes,
                positions = positions,
                detailsBySlug = detailsBySlug,
                themeBriefsBySlug = briefsCache,
                focusedTheme = focusedTheme,
                isChineseLocale = isChineseLocale,
            )
        }
    }

    LaunchedEffect(initialPrompt) {
        if (!initialPrompt.isNullOrBlank() && messages.isEmpty()) {
            submitQuery(initialPrompt)
        }
    }

    VicuActionSheet(
        title = stringResource(R.string.assistant_title),
        onDismissRequest = onDismiss,
        closeContentDescription = stringResource(R.string.common_close),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 360.dp, max = 560.dp)
                .padding(horizontal = spacing.pageHorizontal, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                VicuCard(contentPadding = PaddingValues(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = focusedTheme?.theme?.title
                                ?: stringResource(R.string.android_markets_copilot_welcome_title),
                            style = typography.sectionHeader,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        pulseSnapshot?.breadthSummary?.takeIf { it.isNotBlank() }?.let { breadth ->
                            VicuStatusBadge(text = breadth, tint = colors.brandText, showDot = true)
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = pulseSnapshot?.summaryText?.takeIf { it.isNotBlank() }
                            ?: stringResource(R.string.android_markets_copilot_welcome_subtitle),
                        style = typography.caption,
                        color = colors.textSecondary,
                    )
                }

                val prompts = pulseSnapshot?.suggestedPrompts.orEmpty().ifEmpty {
                    listOf(
                        stringResource(R.string.markets_pulse_ask_copilot),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    prompts.forEach { prompt ->
                        VicuCapsuleChip(
                            label = prompt,
                            selected = false,
                            onClick = { submitQuery(prompt) },
                        )
                    }
                }

                messages.forEach { msg ->
                    val isUser = msg.role == MarketCopilotRole.USER
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (isUser) colors.actionPrimary else colors.groupedSurface)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            Text(
                                text = msg.text,
                                style = typography.rowMeta,
                                color = if (isUser) colors.actionPrimaryForeground else colors.textPrimary,
                            )
                        }

                        if (!isUser && msg.actions.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                msg.actions.forEach { action ->
                                    VicuCapsuleChip(
                                        label = resources.getString(R.string.android_ai_copilot_open_destination, action.title),
                                        selected = true,
                                        onClick = {
                                            onDismiss()
                                            when (val dest = action.destination) {
                                                is MarketCopilotActionDestination.Theme -> onOpenThemeDetail(dest.slug)
                                                is MarketCopilotActionDestination.Asset -> onOpenAssetDetail(dest.symbol)
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                if (isThinking) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(vertical = 4.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = colors.brand,
                            strokeWidth = 2.dp,
                        )
                        Text(
                            text = stringResource(R.string.markets_theme_brief_pending),
                            style = typography.caption,
                            color = colors.textSecondary,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = draftQuery,
                    onValueChange = { draftQuery = it },
                    placeholder = {
                        Text(
                            text = stringResource(R.string.assistant_composer_placeholder),
                            style = typography.caption,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { submitQuery(draftQuery) }),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(if (draftQuery.isNotBlank() && !isThinking) colors.brand else colors.chipMutedFill)
                        .clickable(enabled = draftQuery.isNotBlank() && !isThinking, role = Role.Button) {
                            submitQuery(draftQuery)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = VicuIcons.Action.ArrowRight,
                        contentDescription = resources.getString(R.string.android_ai_copilot_send),
                        tint = if (draftQuery.isNotBlank() && !isThinking) colors.brandForeground else colors.textSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}
