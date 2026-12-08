package com.zhmushan.vicu.feature.intelligence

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.zhmushan.vicu.core.designsystem.VicuStatusBadge
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.model.AppFormatting
import com.zhmushan.vicu.core.model.CloudMarketPulse
import com.zhmushan.vicu.core.model.MarketPulseSnapshot

@Composable
fun AIMarketPulseCard(
    snapshot: MarketPulseSnapshot?,
    cloudPulse: CloudMarketPulse?,
    isChineseLocale: Boolean,
    resources: Resources,
    onOpenDetail: () -> Unit,
    onAskCopilot: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val summaryText = cloudPulse?.localizedSummary(isChineseLocale)?.takeIf { it.isNotBlank() }
        ?: snapshot?.summaryText?.takeIf { it.isNotBlank() }
        ?: resources.getString(R.string.markets_pulse_unavailable)
    val breadthBadge = when {
        cloudPulse != null && cloudPulse.totalThemes > 0 ->
            resources.getString(R.string.markets_pulse_breadth_format, cloudPulse.risingThemes, cloudPulse.totalThemes)
        snapshot != null && snapshot.breadthSummary.isNotBlank() -> snapshot.breadthSummary
        else -> null
    }

    VicuCard(
        modifier = modifier.clickable(role = Role.Button, onClick = onOpenDetail),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = VicuIcons.State.Sparkles,
                contentDescription = null,
                tint = colors.brandText,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = resources.getString(R.string.markets_pulse_title),
                style = typography.sectionHeader,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            breadthBadge?.let { badge ->
                VicuStatusBadge(
                    text = badge,
                    tint = colors.brandText,
                    showDot = true,
                )
            }
            Icon(
                imageVector = VicuIcons.Action.ChevronRight,
                contentDescription = resources.getString(R.string.markets_pulse_open_hint),
                tint = colors.textSecondary,
                modifier = Modifier.size(16.dp),
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = summaryText,
            style = typography.rowMeta,
            color = colors.textSecondary,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )

        if (snapshot?.leadingTheme != null || snapshot?.laggingTheme != null) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                snapshot.leadingTheme?.let { leader ->
                    PulseMoverMiniChip(
                        title = "${resources.getString(R.string.markets_pulse_leader)} · ${leader.title}",
                        value = AppFormatting.signedPercent(leader.changeFraction),
                        tint = colors.positive,
                        modifier = Modifier.weight(1f),
                    )
                }
                snapshot.laggingTheme?.let { laggard ->
                    PulseMoverMiniChip(
                        title = "${resources.getString(R.string.markets_pulse_laggard)} · ${laggard.title}",
                        value = AppFormatting.signedPercent(laggard.changeFraction),
                        tint = colors.negative,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        VicuCardDivider()
        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colors.chipMutedFill)
                .clickable(role = Role.Button, onClick = onAskCopilot)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(colors.brand.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = VicuIcons.State.Sparkles,
                    contentDescription = null,
                    tint = colors.brandText,
                    modifier = Modifier.size(14.dp),
                )
            }
            Text(
                text = resources.getString(R.string.markets_pulse_ask_copilot),
                style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textPrimary,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(
                imageVector = VicuIcons.Action.ArrowRight,
                contentDescription = null,
                tint = colors.brandText,
                modifier = Modifier.size(15.dp),
            )
        }
    }
}

@Composable
private fun PulseMoverMiniChip(
    title: String,
    value: String,
    tint: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(colors.chipMutedFill)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = title,
            style = typography.caption,
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = typography.withTabularNumbers(typography.caption.copy(fontWeight = FontWeight.Bold)),
            color = tint,
            maxLines = 1,
        )
    }
}
