package com.zhmushan.vicu.core.designsystem

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * Neutral monochrome skeleton placeholder block (never leaks fake positive/negative P&L hues).
 */
@Composable
fun VicuSkeletonBlock(
    modifier: Modifier = Modifier,
    cornerRadius: Int = 8,
) {
    val colors = VicuTheme.colors
    val transition = rememberInfiniteTransition(label = "vicu_skeleton")
    val alpha by transition.animateFloat(
        initialValue = 0.55f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "vicu_skeleton_alpha",
    )

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius.dp))
            .background(colors.chipMutedFill.copy(alpha = alpha)),
    )
}

@Composable
fun VicuPortfolioSkeletonCard(modifier: Modifier = Modifier) {
    VicuCard(modifier = modifier) {
        VicuSkeletonBlock(
            modifier = Modifier
                .width(96.dp)
                .height(16.dp),
        )
        Spacer(modifier = Modifier.height(10.dp))
        VicuSkeletonBlock(
            modifier = Modifier
                .width(196.dp)
                .height(36.dp),
            cornerRadius = 10,
        )
        Spacer(modifier = Modifier.height(8.dp))
        VicuSkeletonBlock(
            modifier = Modifier
                .width(136.dp)
                .height(18.dp),
        )
        Spacer(modifier = Modifier.height(16.dp))
        VicuCardDivider()
        Spacer(modifier = Modifier.height(14.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                VicuSkeletonBlock(modifier = Modifier.width(72.dp).height(12.dp))
                VicuSkeletonBlock(modifier = Modifier.width(96.dp).height(20.dp))
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                VicuSkeletonBlock(modifier = Modifier.width(64.dp).height(12.dp))
                VicuSkeletonBlock(modifier = Modifier.width(88.dp).height(20.dp))
            }
        }
    }
}

@Composable
fun VicuPositionListSkeleton(
    rowCount: Int = 3,
    modifier: Modifier = Modifier,
) {
    VicuCard(modifier = modifier) {
        repeat(rowCount) { index ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VicuSkeletonBlock(
                    modifier = Modifier.size(36.dp),
                    cornerRadius = 18,
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    VicuSkeletonBlock(modifier = Modifier.width(68.dp).height(16.dp))
                    VicuSkeletonBlock(modifier = Modifier.width(104.dp).height(12.dp))
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    VicuSkeletonBlock(modifier = Modifier.width(74.dp).height(16.dp))
                    VicuSkeletonBlock(modifier = Modifier.width(56.dp).height(12.dp))
                }
            }
            if (index < rowCount - 1) {
                VicuCardDivider()
            }
        }
    }
}

@Composable
fun VicuEmptyStateView(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = VicuIcons.State.Empty,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography

    VicuCard(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 148.dp)
                .padding(vertical = 12.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(colors.chipMutedFill),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = colors.textSecondary,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = title,
                style = typography.sectionHeader.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textPrimary,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = message,
                style = typography.rowMeta,
                color = colors.textSecondary,
                textAlign = TextAlign.Center,
            )
            if (actionLabel != null && onAction != null) {
                Spacer(modifier = Modifier.height(16.dp))
                VicuSecondaryButton(
                    text = actionLabel,
                    onClick = onAction,
                )
            }
        }
    }
}

/**
 * Distinct error state with explicit Retry action (never silently falls back to empty state or uses green tint).
 */
@Composable
fun VicuErrorStateView(
    title: String,
    message: String,
    retryLabel: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector = VicuIcons.State.Error,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography

    VicuCard(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(colors.negative.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = colors.negative,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = title,
                style = typography.sectionHeader.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textPrimary,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = message,
                style = typography.rowMeta,
                color = colors.textSecondary,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(16.dp))
            VicuPrimaryButton(
                text = retryLabel,
                onClick = onRetry,
                leadingIcon = VicuIcons.Action.Refresh,
            )
        }
    }
}

enum class VicuBannerTone {
    Neutral,
    Info,
    Warning,
    Error,
}

@Composable
fun VicuInlineBanner(
    message: String,
    modifier: Modifier = Modifier,
    tone: VicuBannerTone = VicuBannerTone.Neutral,
    icon: ImageVector? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography

    val accentTint: Color = when (tone) {
        VicuBannerTone.Neutral -> colors.textSecondary
        VicuBannerTone.Info -> colors.brandText
        VicuBannerTone.Warning -> colors.warning
        VicuBannerTone.Error -> colors.negative
    }
    val resolvedIcon = icon ?: when (tone) {
        VicuBannerTone.Neutral -> VicuIcons.Settings.Info
        VicuBannerTone.Info -> VicuIcons.Settings.Info
        VicuBannerTone.Warning -> VicuIcons.State.Warning
        VicuBannerTone.Error -> VicuIcons.State.Error
    }

    VicuCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = resolvedIcon,
                contentDescription = null,
                tint = accentTint,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = message,
                style = typography.rowMeta,
                color = if (tone == VicuBannerTone.Error) colors.negative else colors.textSecondary,
                modifier = Modifier.weight(1f),
            )
            if (actionLabel != null && onAction != null) {
                VicuCapsuleChip(
                    label = actionLabel,
                    selected = false,
                    onClick = onAction,
                )
            }
        }
    }
}
