package com.zhmushan.vicu.feature.watchlists

import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.dp
import com.zhmushan.vicu.R
import com.zhmushan.vicu.core.designsystem.VicuActionSheet
import com.zhmushan.vicu.core.designsystem.VicuCapsuleChip
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuPrimaryButton
import com.zhmushan.vicu.core.designsystem.VicuSecondaryButton
import com.zhmushan.vicu.core.designsystem.VicuSheetActionButton
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.model.WatchlistSymbolParser

@Composable
fun CreateWatchlistSheet(
    suggestedPositionSymbols: List<String>,
    isSubmitting: Boolean,
    resources: Resources,
    onDismiss: () -> Unit,
    onSubmit: (name: String, symbols: List<String>) -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    var name by rememberSaveable { mutableStateOf("") }
    var symbolsRaw by rememberSaveable { mutableStateOf("") }
    val parsedSymbols = remember(symbolsRaw) { WatchlistSymbolParser.parse(symbolsRaw) }

    VicuActionSheet(
        title = resources.getString(R.string.watchlists_create_title),
        onDismissRequest = onDismiss,
        isSubmitting = isSubmitting,
        closeContentDescription = resources.getString(R.string.common_close),
    ) {
        Text(
            text = resources.getString(R.string.watchlists_name_title),
            style = typography.caption,
            color = colors.textSecondary,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.groupedSurface)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            if (name.isEmpty()) {
                Text(
                    text = resources.getString(R.string.watchlists_name_placeholder),
                    style = typography.rowTitle,
                    color = colors.textSecondary.copy(alpha = 0.72f),
                )
            }
            BasicTextField(
                value = name,
                onValueChange = { updated: String -> name = updated },
                singleLine = true,
                textStyle = typography.rowTitle.copy(color = colors.textPrimary),
                cursorBrush = SolidColor(colors.brandText),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = resources.getString(R.string.watchlists_add_symbol_title),
            style = typography.caption,
            color = colors.textSecondary,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.groupedSurface)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            if (symbolsRaw.isEmpty()) {
                Text(
                    text = "NVDA, AAPL, QQQ",
                    style = typography.rowTitle,
                    color = colors.textSecondary.copy(alpha = 0.72f),
                )
            }
            BasicTextField(
                value = symbolsRaw,
                onValueChange = { updated: String -> symbolsRaw = updated },
                singleLine = true,
                textStyle = typography.rowTitle.copy(color = colors.textPrimary),
                cursorBrush = SolidColor(colors.brandText),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (suggestedPositionSymbols.isNotEmpty()) {
            Text(
                text = resources.getString(R.string.watchlists_from_positions_title),
                style = typography.caption,
                color = colors.textSecondary,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                suggestedPositionSymbols.forEach { sym ->
                    val included = sym in parsedSymbols
                    VicuCapsuleChip(
                        label = sym,
                        selected = included,
                        leadingIcon = if (included) VicuIcons.Action.Check else VicuIcons.Action.Plus,
                        onClick = {
                            val next = if (included) parsedSymbols - sym else parsedSymbols + sym
                            symbolsRaw = next.joinToString(", ")
                        },
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        VicuPrimaryButton(
            text = resources.getString(R.string.watchlists_create_action),
            enabled = name.trim().isNotEmpty() && !isSubmitting,
            loading = isSubmitting,
            onClick = { onSubmit(name.trim(), parsedSymbols) },
        )
        VicuSecondaryButton(
            text = resources.getString(R.string.common_cancel),
            enabled = !isSubmitting,
            onClick = onDismiss,
        )
    }
}

@Composable
fun RenameWatchlistSheet(
    currentName: String,
    isSubmitting: Boolean,
    resources: Resources,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    var name by rememberSaveable(currentName) { mutableStateOf(currentName) }

    VicuActionSheet(
        title = resources.getString(R.string.watchlists_edit_title),
        onDismissRequest = onDismiss,
        isSubmitting = isSubmitting,
        closeContentDescription = resources.getString(R.string.common_close),
    ) {
        Text(
            text = resources.getString(R.string.watchlists_name_title),
            style = typography.caption,
            color = colors.textSecondary,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.groupedSurface)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            BasicTextField(
                value = name,
                onValueChange = { updated: String -> name = updated },
                singleLine = true,
                textStyle = typography.rowTitle.copy(color = colors.textPrimary),
                cursorBrush = SolidColor(colors.brandText),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        VicuPrimaryButton(
            text = resources.getString(R.string.watchlists_save_action),
            enabled = name.trim().isNotEmpty() && !isSubmitting,
            loading = isSubmitting,
            onClick = { onSubmit(name.trim()) },
        )
        VicuSecondaryButton(
            text = resources.getString(R.string.common_cancel),
            enabled = !isSubmitting,
            onClick = onDismiss,
        )
    }
}

@Composable
fun AddSymbolsSheet(
    watchlistName: String,
    existingSymbols: Set<String>,
    suggestedSymbols: List<String>,
    isSubmitting: Boolean,
    resources: Resources,
    onDismiss: () -> Unit,
    onSubmit: (List<String>) -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    var rawInput by rememberSaveable { mutableStateOf("") }
    val parsed = remember(rawInput) { WatchlistSymbolParser.parse(rawInput) }
    val newOnly = remember(parsed, existingSymbols) {
        parsed.filterNot { it.uppercase() in existingSymbols }
    }

    VicuActionSheet(
        title = "${resources.getString(R.string.watchlists_add_symbol_title)} · $watchlistName",
        onDismissRequest = onDismiss,
        isSubmitting = isSubmitting,
        closeContentDescription = resources.getString(R.string.common_close),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.groupedSurface)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            if (rawInput.isEmpty()) {
                Text(
                    text = resources.getString(R.string.watchlists_asset_search_prompt),
                    style = typography.rowTitle,
                    color = colors.textSecondary.copy(alpha = 0.72f),
                )
            }
            BasicTextField(
                value = rawInput,
                onValueChange = { updated: String -> rawInput = updated },
                singleLine = true,
                textStyle = typography.rowTitle.copy(color = colors.textPrimary),
                cursorBrush = SolidColor(colors.brandText),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        val candidates = remember(suggestedSymbols, existingSymbols) {
            suggestedSymbols.filterNot { it.uppercase() in existingSymbols }
        }
        if (candidates.isNotEmpty()) {
            Text(
                text = resources.getString(R.string.watchlists_available_assets_title),
                style = typography.caption,
                color = colors.textSecondary,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                candidates.take(12).forEach { sym ->
                    val picked = sym in parsed
                    VicuCapsuleChip(
                        label = sym,
                        selected = picked,
                        leadingIcon = if (picked) VicuIcons.Action.Check else VicuIcons.Action.Plus,
                        onClick = {
                            val next = if (picked) parsed - sym else parsed + sym
                            rawInput = next.joinToString(", ")
                        },
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        VicuPrimaryButton(
            text = resources.getString(R.string.watchlists_add_symbol_title),
            enabled = newOnly.isNotEmpty() && !isSubmitting,
            loading = isSubmitting,
            onClick = { onSubmit(newOnly) },
        )
        VicuSecondaryButton(
            text = resources.getString(R.string.common_cancel),
            enabled = !isSubmitting,
            onClick = onDismiss,
        )
    }
}

/**
 * Calm delete confirmation sheet aligning strictly with upstream `6cc1949`:
 * single calm secondary line, zero alarm banners, zero red badge count pills.
 */
@Composable
fun DeleteWatchlistConfirmSheet(
    watchlistName: String,
    assetCount: Int,
    isSubmitting: Boolean,
    resources: Resources,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val calmDetail = if (assetCount == 0) {
        resources.getString(R.string.watchlists_delete_confirm_detail_empty)
    } else {
        resources.getQuantityString(R.plurals.watchlists_delete_confirm_detail_format, assetCount, assetCount)
    }

    VicuActionSheet(
        title = resources.getString(R.string.watchlists_delete_confirm_title),
        onDismissRequest = onDismiss,
        isSubmitting = isSubmitting,
        closeContentDescription = resources.getString(R.string.common_close),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = watchlistName,
                style = typography.sectionHeader,
                color = colors.textPrimary,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = calmDetail,
                style = typography.rowMeta,
                color = colors.textSecondary,
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        VicuSheetActionButton(
            text = resources.getString(R.string.watchlists_delete_list_action),
            tint = colors.negative,
            foreground = colors.brandForeground,
            isSubmitting = isSubmitting,
            onClick = onConfirm,
        )
        VicuSecondaryButton(
            text = resources.getString(R.string.common_cancel),
            enabled = !isSubmitting,
            onClick = onDismiss,
        )
    }
}
