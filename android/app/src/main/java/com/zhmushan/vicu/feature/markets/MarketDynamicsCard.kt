package com.zhmushan.vicu.feature.markets

import android.content.res.Resources
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zhmushan.vicu.R
import com.zhmushan.vicu.core.designsystem.VicuCard
import com.zhmushan.vicu.core.designsystem.VicuCardDivider
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuStatusBadge
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.model.AlpacaDateParser
import com.zhmushan.vicu.core.model.AppFormatting
import com.zhmushan.vicu.core.model.BigDecimalMath
import com.zhmushan.vicu.core.model.CloudMarketPulse
import com.zhmushan.vicu.core.model.CloudMarketTemperature
import com.zhmushan.vicu.core.model.MarketDynamicsMeta
import com.zhmushan.vicu.core.model.MarketPulsePoint
import com.zhmushan.vicu.core.model.MarketPulsePointTag
import com.zhmushan.vicu.core.model.MarketPulseSnapshot
import com.zhmushan.vicu.core.model.ThemeBriefSlot
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Unified Market Dynamics card aligned with upstream
 * `Features/Markets/Components/MarketDynamicsCard.swift`.
 * Merges the one-sentence market read and live temperature gauge into one entry point
 * (falling back to the local mover summary when server intelligence is absent).
 */
@Composable
fun MarketDynamicsCard(
    pulse: MarketPulseSnapshot?,
    cloudPulse: CloudMarketPulse?,
    temperature: CloudMarketTemperature?,
    isChineseLocale: Boolean,
    resources: Resources,
    onSelectTheme: (String) -> Unit,
    onAskCopilot: () -> Unit,
    onOpenDetail: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val detailedPulse = cloudPulse?.takeIf { it.hasDetail }
    if (detailedPulse != null || temperature != null) {
        val points = remember(detailedPulse, isChineseLocale) {
            val seen = HashSet<MarketPulsePointTag>()
            detailedPulse?.points.orEmpty()
                .filter { !it.localizedText(isChineseLocale).isNullOrBlank() && seen.add(it.tag) }
                .take(3)
        }
        DynamicsUnifiedCard(
            cloudPulse = cloudPulse,
            temperature = temperature,
            points = points,
            isChineseLocale = isChineseLocale,
            resources = resources,
            onOpenDetail = onOpenDetail,
            modifier = modifier,
        )
    } else {
        FallbackSummaryCard(
            pulse = pulse,
            resources = resources,
            onSelectTheme = onSelectTheme,
            onAskCopilot = onAskCopilot,
            modifier = modifier,
        )
    }
}

@Composable
private fun DynamicsUnifiedCard(
    cloudPulse: CloudMarketPulse?,
    temperature: CloudMarketTemperature?,
    points: List<MarketPulsePoint>,
    isChineseLocale: Boolean,
    resources: Resources,
    onOpenDetail: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val meta = remember(cloudPulse, temperature) {
        MarketDynamicsMeta.resolve(pulse = cloudPulse, temperature = temperature)
    }
    val metaText = remember(meta, resources) {
        formatDynamicsMetaLine(meta, resources)
    }
    val summary = cloudPulse?.localizedSummary(isChineseLocale).orEmpty()

    VicuCard(
        modifier = modifier
            .clickable(role = Role.Button, onClick = onOpenDetail)
            .semantics {
                contentDescription = resources.getString(R.string.markets_dynamics_open_hint)
            },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = VicuIcons.State.Sparkles,
                contentDescription = null,
                tint = colors.brandText,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = resources.getString(R.string.markets_dynamics_title),
                style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
                color = colors.brandText,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            if (metaText.isNotBlank()) {
                Text(
                    text = metaText,
                    style = typography.withTabularNumbers(typography.caption),
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = VicuIcons.Action.ChevronRight,
                contentDescription = null,
                tint = colors.textSecondary,
                modifier = Modifier.size(15.dp),
            )
        }

        if (summary.isNotBlank()) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = summary,
                style = typography.sectionHeader,
                color = colors.textPrimary,
            )
        }

        if (temperature != null) {
            Spacer(modifier = Modifier.height(10.dp))
            MarketTemperatureReadout(temperature = temperature, resources = resources)
        } else if (points.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            MarketPulsePointList(
                points = points,
                isChineseLocale = isChineseLocale,
                resources = resources,
                lineLimit = 2,
            )
        }
    }
}

@Composable
private fun FallbackSummaryCard(
    pulse: MarketPulseSnapshot?,
    resources: Resources,
    onSelectTheme: (String) -> Unit,
    onAskCopilot: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val summary = pulse?.summaryText?.takeIf { it.isNotBlank() }
        ?: resources.getString(R.string.markets_dynamics_unavailable)

    VicuCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = VicuIcons.State.Sparkles,
                contentDescription = null,
                tint = colors.brandText,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = resources.getString(R.string.markets_dynamics_title),
                style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
                color = colors.brandText,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            pulse?.breadthSummary?.takeIf { it.isNotBlank() }?.let { breadth ->
                Text(
                    text = breadth,
                    style = typography.withTabularNumbers(typography.caption),
                    color = colors.textSecondary,
                    maxLines = 1,
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = summary,
            style = typography.rowTitle,
            color = colors.textPrimary,
        )

        val leader = pulse?.leadingTheme
        val laggard = pulse?.laggingTheme
        if (leader != null || laggard != null) {
            Spacer(modifier = Modifier.height(12.dp))
            VicuCardDivider()
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                leader?.let { item ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.chipMutedFill)
                            .clickable(role = Role.Button) { onSelectTheme(item.slug) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = resources.getString(R.string.markets_pulse_leader),
                            style = typography.caption,
                            color = colors.textSecondary,
                            maxLines = 1,
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = item.title,
                                style = typography.rowMeta.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = AppFormatting.signedPercent(item.changeFraction),
                                style = typography.withTabularNumbers(typography.caption.copy(fontWeight = FontWeight.SemiBold)),
                                color = if (item.isPositive) colors.positive else colors.negative,
                            )
                        }
                    }
                }
                laggard?.let { item ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.chipMutedFill)
                            .clickable(role = Role.Button) { onSelectTheme(item.slug) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = resources.getString(R.string.markets_pulse_laggard),
                            style = typography.caption,
                            color = colors.textSecondary,
                            maxLines = 1,
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = item.title,
                                style = typography.rowMeta.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = AppFormatting.signedPercent(item.changeFraction),
                                style = typography.withTabularNumbers(typography.caption.copy(fontWeight = FontWeight.SemiBold)),
                                color = if (item.isPositive) colors.positive else colors.negative,
                            )
                        }
                    }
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
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = resources.getString(R.string.markets_pulse_ask_copilot),
                style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textSecondary,
            )
            Icon(
                imageVector = VicuIcons.Action.ChevronRight,
                contentDescription = null,
                tint = colors.textSecondary,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

@Composable
internal fun MarketTemperatureReadout(
    temperature: CloudMarketTemperature,
    resources: Resources,
    modifier: Modifier = Modifier,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val scoreInt = temperature.score.setScale(0, RoundingMode.HALF_UP).toInt().coerceIn(0, 100)
    val a11yLabel = resources.getString(R.string.markets_temperature_score_a11y_format, scoreInt)
    val fraction = temperature.score
        .divide(BigDecimalMath.ONE_HUNDRED, 4, RoundingMode.HALF_UP)
        .coerceIn(BigDecimal.ZERO, BigDecimal.ONE)
        .toFloat()

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = a11yLabel },
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = temperature.score.setScale(1, RoundingMode.HALF_UP).toPlainString(),
                    style = typography.heroValue,
                    color = colors.textPrimary,
                )
                temperature.previousScore?.let { prev ->
                    Spacer(modifier = Modifier.width(8.dp))
                    val prevInt = prev.setScale(0, RoundingMode.HALF_UP).toInt()
                    Text(
                        text = resources.getString(R.string.markets_temperature_previous_format, prevInt),
                        style = typography.caption,
                        color = colors.textSecondary,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
            }
            VicuStatusBadge(
                text = temperatureLevelLabel(temperature.level, resources),
                tint = temperatureTint(temperature.level, colors),
                showDot = true,
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp),
        ) {
            drawRoundRect(
                color = colors.chipMutedFill,
                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
            )
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    listOf(
                        Color(0xFF38BDF8),
                        Color(0xFF10B981),
                        Color(0xFFF59E0B),
                        Color(0xFFEF4444),
                    ),
                ),
                size = Size(width = size.width * fraction, height = size.height),
                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
            )
            drawCircle(
                color = colors.textPrimary,
                radius = 5.dp.toPx(),
                center = Offset(
                    x = (size.width * fraction).coerceIn(5.dp.toPx(), (size.width - 5.dp.toPx()).coerceAtLeast(5.dp.toPx())),
                    y = size.height / 2f,
                ),
            )
        }
    }
}

@Composable
internal fun MarketPulsePointList(
    points: List<MarketPulsePoint>,
    isChineseLocale: Boolean,
    resources: Resources,
    lineLimit: Int? = null,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        points.forEach { pt ->
            val text = pt.localizedText(isChineseLocale)
            if (!text.isNullOrBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = dynamicsTagLabel(pt.tag, resources),
                        style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.textSecondary,
                        modifier = Modifier.width(58.dp),
                    )
                    Text(
                        text = text,
                        style = typography.rowMeta,
                        color = colors.textPrimary,
                        maxLines = lineLimit ?: Int.MAX_VALUE,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

internal fun dynamicsTagLabel(tag: MarketPulsePointTag, resources: Resources): String = when (tag) {
    MarketPulsePointTag.INDEX -> resources.getString(R.string.markets_pulse_tag_index)
    MarketPulsePointTag.FLOW -> resources.getString(R.string.markets_pulse_tag_flow)
    MarketPulsePointTag.THEMES -> resources.getString(R.string.markets_pulse_tag_themes)
    MarketPulsePointTag.NEWS -> resources.getString(R.string.markets_pulse_tag_news)
    MarketPulsePointTag.EVENT -> resources.getString(R.string.markets_pulse_tag_event)
}

internal fun formatDynamicsMetaLine(
    meta: MarketDynamicsMeta,
    resources: Resources,
): String {
    val slotStr = when (meta.slot) {
        ThemeBriefSlot.PRE_MARKET -> resources.getString(R.string.markets_theme_brief_slot_pre_market)
        ThemeBriefSlot.INTRADAY -> resources.getString(R.string.markets_theme_brief_slot_intraday)
        ThemeBriefSlot.POST_MARKET -> resources.getString(R.string.markets_theme_brief_slot_post_market)
        null -> null
    }
    val timeStr = meta.generatedAtIso?.let { AlpacaDateParser.parseEpochMillis(it) }?.let { epoch ->
        DateTimeFormatter.ofPattern("HH:mm", Locale.US)
            .withZone(ZoneId.of("America/New_York"))
            .format(Instant.ofEpochMilli(epoch)) + " ET"
    }
    return listOfNotNull(slotStr, timeStr).joinToString(" · ")
}
