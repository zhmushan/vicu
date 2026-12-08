package com.zhmushan.vicu.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Unified bottom sheet container matching iOS `AppActionSheetContainer` (`AppConfirmationSheet.swift`).
 * Prevents dismissal while [isSubmitting] is true and handles keyboard + nav bar clearance cleanly.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VicuActionSheet(
    title: String,
    onDismissRequest: () -> Unit,
    isSubmitting: Boolean = false,
    closeContentDescription: String = "Close",
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { target ->
            !isSubmitting || target != SheetValue.Hidden
        },
    )

    ModalBottomSheet(
        onDismissRequest = {
            if (!isSubmitting) onDismissRequest()
        },
        sheetState = sheetState,
        containerColor = colors.pageBackground,
        contentColor = colors.textPrimary,
        dragHandle = {
            BottomSheetDefaults.DragHandle(color = colors.divider.copy(alpha = 0.8f))
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = VicuTheme.spacing.pageHorizontal, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = typography.sectionHeader.copy(fontWeight = FontWeight.Bold),
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                VicuSheetCloseButton(
                    enabled = !isSubmitting,
                    contentDescription = closeContentDescription,
                    onClick = onDismissRequest,
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = VicuTheme.spacing.pageHorizontal)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                content = content,
            )
        }
    }
}

@Composable
fun VicuSheetCloseButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentDescription: String = "Close",
) {
    val colors = VicuTheme.colors
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(colors.chipMutedFill),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = VicuIcons.Action.Close,
                contentDescription = null,
                tint = if (enabled) colors.textSecondary else colors.textSecondary.copy(alpha = 0.4f),
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

data class VicuSheetInfoItem(
    val title: String,
    val value: String,
    val tint: Color? = null,
    val isMonospaced: Boolean = false,
    val showStatusDot: Boolean = false,
)

@Composable
fun VicuSheetInfoCard(
    items: List<VicuSheetInfoItem>,
    modifier: Modifier = Modifier,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography

    VicuCard(modifier = modifier) {
        items.forEachIndexed { index, item ->
            val resolvedTint = item.tint ?: colors.textPrimary
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = item.title,
                    style = typography.rowMeta,
                    color = colors.textSecondary,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.width(12.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (item.showStatusDot) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(resolvedTint),
                        )
                    }
                    Text(
                        text = item.value,
                        style = if (item.isMonospaced) {
                            typography.rowValue.copy(fontFamily = FontFamily.Monospace)
                        } else {
                            typography.rowValue
                        },
                        color = if (item.showStatusDot) colors.textPrimary else resolvedTint,
                        textAlign = TextAlign.End,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (index < items.lastIndex) {
                VicuCardDivider()
            }
        }
    }
}

@Composable
fun VicuSheetWarningNote(
    message: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = VicuIcons.State.Error,
    tint: Color = VicuTheme.colors.textSecondary,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(16.dp),
        )
        Text(
            text = message,
            style = typography.rowMeta,
            color = colors.textSecondary,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
fun VicuSheetActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = VicuTheme.colors.actionPrimary,
    foreground: Color? = null,
    enabled: Boolean = true,
    isSubmitting: Boolean = false,
) {
    val resolvedFg = foreground ?: if (tint == VicuTheme.colors.actionPrimary) {
        VicuTheme.colors.actionPrimaryForeground
    } else {
        Color.White
    }
    VicuPrimaryButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        loading = isSubmitting,
        containerColor = tint,
        contentColor = resolvedFg,
    )
}
