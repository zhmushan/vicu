package com.zhmushan.vicu.feature.intelligence

import android.content.res.Resources
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.zhmushan.vicu.core.model.CloudThemeBrief
import com.zhmushan.vicu.core.model.ThemeBriefMode
import com.zhmushan.vicu.core.model.ThemeBriefSnapshot
import java.math.BigDecimal

@Composable
fun AIThemeBriefCard(
    cloudBrief: CloudThemeBrief?,
    fallbackSnapshot: ThemeBriefSnapshot?,
    isChineseLocale: Boolean,
    resources: Resources,
    onOpenDetail: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val snapshot = cloudBrief?.toBriefSnapshot(isChineseLocale) ?: fallbackSnapshot

    val hasContent = snapshot != null && (snapshot.headline.isNotBlank() || !snapshot.analysis.isNullOrBlank())

    VicuCard(
        modifier = modifier.then(
            if (hasContent) Modifier.clickable(role = Role.Button, onClick = onOpenDetail) else Modifier,
        ),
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
                text = themeBriefSectionHeading(snapshot, resources),
                style = typography.sectionHeader,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            slotLabel(snapshot?.slot, resources)?.let { slot ->
                VicuStatusBadge(text = slot, tint = colors.brandText)
            }
            if (hasContent) {
                Icon(
                    imageVector = VicuIcons.Action.ChevronRight,
                    contentDescription = resources.getString(R.string.markets_theme_brief_open_hint),
                    tint = colors.textSecondary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (snapshot == null || (snapshot.headline.isBlank() && snapshot.analysis.isNullOrBlank())) {
            Text(
                text = resources.getString(R.string.markets_theme_brief_unavailable),
                style = typography.rowMeta,
                color = colors.textSecondary,
            )
        } else {
            if (snapshot.headline.isNotBlank()) {
                Text(
                    text = snapshot.headline,
                    style = typography.rowValue,
                    color = colors.textPrimary,
                )
                Spacer(modifier = Modifier.height(6.dp))
            }
            snapshot.analysis?.takeIf { it.isNotBlank() }?.let { analysis ->
                Text(
                    text = analysis,
                    style = typography.rowMeta,
                    color = colors.textSecondary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            val previewPoints = snapshot.points.take(2)
            if (previewPoints.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                VicuCardDivider()
                Spacer(modifier = Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    previewPoints.forEach { pt ->
                        Text(
                            text = "• $pt",
                            style = typography.caption,
                            color = colors.textSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

internal fun themeBriefSectionHeading(
    snapshot: ThemeBriefSnapshot?,
    resources: Resources,
): String {
    snapshot ?: return resources.getString(R.string.markets_theme_brief_title)
    return when (snapshot.mode) {
        ThemeBriefMode.MOVE -> {
            val pct = snapshot.changePercent ?: BigDecimal.ZERO
            if (pct >= BigDecimal.ZERO) {
                resources.getString(R.string.markets_theme_brief_section_why_up)
            } else {
                resources.getString(R.string.markets_theme_brief_section_why_down)
            }
        }
        ThemeBriefMode.SUMMARY -> resources.getString(R.string.markets_theme_brief_section_summary)
    }
}
