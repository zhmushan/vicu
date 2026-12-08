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
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.zhmushan.vicu.core.model.AlpacaAccount
import com.zhmushan.vicu.core.model.AlpacaOrder
import com.zhmushan.vicu.core.model.AlpacaPosition
import com.zhmushan.vicu.core.model.LocalPortfolioIntelligenceEngine
import com.zhmushan.vicu.core.model.PortfolioAIActionDestination
import com.zhmushan.vicu.core.model.PortfolioCopilotMessage
import com.zhmushan.vicu.core.model.PortfolioCopilotRole
import com.zhmushan.vicu.core.model.PortfolioIntelligenceSnapshot
import com.zhmushan.vicu.core.model.PortfolioTagTone

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeAICopilotSheet(
    account: AlpacaAccount?,
    positions: List<AlpacaPosition>,
    orders: List<AlpacaOrder>,
    snapshot: PortfolioIntelligenceSnapshot,
    isChineseLocale: Boolean,
    initialPrompt: String? = null,
    onNavigateDestination: (PortfolioAIActionDestination) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val spacing = VicuTheme.spacing
    val resources = LocalContext.current.resources

    var draftQuery by remember { mutableStateOf("") }
    val messages = remember {
        mutableStateListOf<PortfolioCopilotMessage>().apply {
            if (!initialPrompt.isNullOrBlank()) {
                add(
                    PortfolioCopilotMessage(
                        role = PortfolioCopilotRole.USER,
                        text = initialPrompt.trim(),
                    ),
                )
                add(
                    LocalPortfolioIntelligenceEngine.respond(
                        query = initialPrompt.trim(),
                        account = account,
                        positions = positions,
                        orders = orders,
                        snapshot = snapshot,
                        isChineseLocale = isChineseLocale,
                    ),
                )
            }
        }
    }

    fun submitQuery(raw: String) {
        val cleaned = raw.trim()
        if (cleaned.isEmpty()) return
        messages += PortfolioCopilotMessage(
            role = PortfolioCopilotRole.USER,
            text = cleaned,
        )
        messages += LocalPortfolioIntelligenceEngine.respond(
            query = cleaned,
            account = account,
            positions = positions,
            orders = orders,
            snapshot = snapshot,
            isChineseLocale = isChineseLocale,
        )
        draftQuery = ""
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
                // Live Portfolio Health Summary Banner
                VicuCard(contentPadding = PaddingValues(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = stringResource(R.string.android_home_copilot_welcome_title),
                                style = typography.sectionHeader,
                                color = colors.textPrimary,
                            )
                            Text(
                                text = snapshot.briefing.headline,
                                style = typography.caption,
                                color = colors.textSecondary,
                            )
                        }
                        VicuStatusBadge(
                            text = "${snapshot.health.score}/100",
                            tint = colors.brandText,
                            showDot = true,
                        )
                    }
                    if (messages.isEmpty()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.android_home_copilot_welcome_subtitle),
                            style = typography.caption,
                            color = colors.textSecondary,
                        )
                    }
                }

                // Suggested Prompts Strip
                if (snapshot.suggestedPrompts.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.android_ai_copilot_prompts_title),
                        style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.textSecondary,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        snapshot.suggestedPrompts.forEach { item ->
                            VicuCapsuleChip(
                                label = item.title,
                                selected = false,
                                onClick = { submitQuery(item.prompt) },
                            )
                        }
                    }
                }

                // Conversation History
                messages.forEach { msg ->
                    val isUser = msg.role == PortfolioCopilotRole.USER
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

                        if (!isUser && msg.highlights.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                msg.highlights.forEach { metric ->
                                    val toneTint = when (metric.tone) {
                                        PortfolioTagTone.POSITIVE -> colors.positive
                                        PortfolioTagTone.NEGATIVE -> colors.negative
                                        PortfolioTagTone.WARNING -> colors.warning
                                        PortfolioTagTone.BRAND -> colors.brandText
                                        PortfolioTagTone.NEUTRAL -> colors.textSecondary
                                    }
                                    VicuStatusBadge(
                                        text = "${metric.label}: ${metric.value}",
                                        tint = toneTint,
                                    )
                                }
                            }
                        }

                        if (!isUser && msg.destination != null && msg.ctaTitle != null) {
                            val dest = msg.destination!!
                            if (dest is PortfolioAIActionDestination.Copilot) {
                                VicuCapsuleChip(
                                    label = msg.ctaTitle!!,
                                    selected = false,
                                    onClick = { submitQuery(dest.prompt) },
                                )
                            } else {
                                VicuCapsuleChip(
                                    label = msg.ctaTitle!!,
                                    selected = true,
                                    onClick = {
                                        onDismiss()
                                        onNavigateDestination(dest)
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // Query Composer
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
                        .background(if (draftQuery.isNotBlank()) colors.brand else colors.chipMutedFill)
                        .clickable(enabled = draftQuery.isNotBlank(), role = Role.Button) {
                            submitQuery(draftQuery)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = VicuIcons.Action.ArrowRight,
                        contentDescription = resources.getString(R.string.android_ai_copilot_send),
                        tint = if (draftQuery.isNotBlank()) colors.brandForeground else colors.textSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}
