package com.zhmushan.vicu.feature.trade

import android.content.res.Resources
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhmushan.vicu.R
import com.zhmushan.vicu.core.designsystem.VicuCapsuleChip
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuTheme
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Calm vertical focus cursor rendered inside custom keypad-driven numeric displays
 * (no Android `TextField` focus / IME activation).
 */
@Composable
fun TradeBlinkingCursor(
    tint: Color,
    height: Dp = 28.dp,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "trade_cursor")
    val alpha by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 550),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "trade_cursor_alpha",
    )
    Box(
        modifier = modifier
            .width(2.dp)
            .height(height)
            .alpha(alpha)
            .clip(RoundedCornerShape(1.dp))
            .background(tint),
    )
}

@Composable
fun TradeQuickFillRow(
    chips: List<TradeQuickFillChip>,
    activeChipId: String?,
    currencyCode: String,
    resources: Resources,
    onSelect: (TradeQuickFillChip) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        chips.forEach { chip ->
            val label = when (chip) {
                is TradeQuickFillChip.FixedDollar -> {
                    val sym = if (currencyCode.equals("USD", ignoreCase = true)) "$" else "$currencyCode "
                    "$sym${chip.amount.setScale(0, RoundingMode.HALF_UP).toPlainString()}"
                }
                is TradeQuickFillChip.Percent -> {
                    if (chip.isMax) {
                        resources.getString(R.string.trade_simple_max)
                    } else {
                        val pct = chip.fraction.multiply(BigDecimal("100"))
                            .setScale(0, RoundingMode.HALF_UP)
                            .toPlainString()
                        "$pct%"
                    }
                }
            }
            VicuCapsuleChip(
                label = label,
                selected = activeChipId == chip.id,
                onClick = { onSelect(chip) },
            )
        }
    }
}

/**
 * 0ms zero-latency custom Compose numeric keypad mirroring iOS `TradeNumberPad`.
 * Directly updates [TradeStore] state on tap with haptic feedback and never opens the system IME.
 */
@Composable
fun TradeNumericKeypad(
    enabled: Boolean,
    decimalEnabled: Boolean,
    resources: Resources,
    onKeyPress: (TradeNumberPadKey) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rows: List<List<TradeNumberPadKey>> = listOf(
        listOf(
            TradeNumberPadKey.Digit("1"),
            TradeNumberPadKey.Digit("2"),
            TradeNumberPadKey.Digit("3"),
        ),
        listOf(
            TradeNumberPadKey.Digit("4"),
            TradeNumberPadKey.Digit("5"),
            TradeNumberPadKey.Digit("6"),
        ),
        listOf(
            TradeNumberPadKey.Digit("7"),
            TradeNumberPadKey.Digit("8"),
            TradeNumberPadKey.Digit("9"),
        ),
        listOf(
            TradeNumberPadKey.Decimal,
            TradeNumberPadKey.Digit("0"),
            TradeNumberPadKey.Backspace,
        ),
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        rows.forEach { rowKeys ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                rowKeys.forEach { key ->
                    val keyEnabled = enabled && (key != TradeNumberPadKey.Decimal || decimalEnabled)
                    TradeKeypadButton(
                        key = key,
                        enabled = keyEnabled,
                        resources = resources,
                        onPress = { onKeyPress(key) },
                        onLongClear = { onKeyPress(TradeNumberPadKey.Clear) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TradeKeypadButton(
    key: TradeNumberPadKey,
    enabled: Boolean,
    resources: Resources,
    onPress: () -> Unit,
    onLongClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val haptics = LocalHapticFeedback.current

    val accessibilityLabel = when (key) {
        is TradeNumberPadKey.Digit -> key.value
        TradeNumberPadKey.Decimal -> resources.getString(R.string.trade_simple_decimal_point)
        TradeNumberPadKey.Backspace -> resources.getString(R.string.trade_simple_delete)
        TradeNumberPadKey.Clear -> resources.getString(R.string.android_trade_clear_input)
    }

    val fgColor = if (enabled) colors.textPrimary else colors.textSecondary.copy(alpha = 0.35f)
    val bgColor = if (key == TradeNumberPadKey.Backspace || key == TradeNumberPadKey.Decimal) {
        Color.Transparent
    } else {
        colors.groupedSurface
    }

    Box(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor)
            .combinedClickable(
                enabled = enabled,
                role = Role.Button,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onPress()
                },
                onLongClick = if (key == TradeNumberPadKey.Backspace) {
                    {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLongClear()
                    }
                } else {
                    null
                },
            )
            .semantics { contentDescription = accessibilityLabel }
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        when (key) {
            is TradeNumberPadKey.Digit -> Text(
                text = key.value,
                style = typography.heroValue.copy(
                    fontSize = 22.sp,
                    lineHeight = 26.sp,
                    fontWeight = FontWeight.Medium,
                    fontFeatureSettings = "tnum",
                ),
                color = fgColor,
            )
            TradeNumberPadKey.Decimal -> Text(
                text = ".",
                style = typography.heroValue.copy(
                    fontSize = 24.sp,
                    lineHeight = 26.sp,
                    fontWeight = FontWeight.Bold,
                ),
                color = fgColor,
            )
            TradeNumberPadKey.Backspace -> Icon(
                imageVector = VicuIcons.Action.Backspace,
                contentDescription = accessibilityLabel,
                tint = fgColor,
                modifier = Modifier.size(22.dp),
            )
            TradeNumberPadKey.Clear -> Unit
        }
    }
}
