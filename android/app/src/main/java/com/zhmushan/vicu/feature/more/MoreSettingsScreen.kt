package com.zhmushan.vicu.feature.more

import android.content.res.Resources
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.zhmushan.vicu.R
import com.zhmushan.vicu.VicuAppUiState
import com.zhmushan.vicu.core.designsystem.VicuActionSheet
import com.zhmushan.vicu.core.designsystem.VicuBrandMark
import com.zhmushan.vicu.core.designsystem.VicuCard
import com.zhmushan.vicu.core.designsystem.VicuCardDivider
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuMetricRow
import com.zhmushan.vicu.core.designsystem.VicuPrimaryButton
import com.zhmushan.vicu.core.designsystem.VicuSecondaryButton
import com.zhmushan.vicu.core.designsystem.VicuSectionHeader
import com.zhmushan.vicu.core.designsystem.VicuSegmentedControl
import com.zhmushan.vicu.core.designsystem.VicuSheetActionButton
import com.zhmushan.vicu.core.designsystem.VicuSheetInfoCard
import com.zhmushan.vicu.core.designsystem.VicuSheetInfoItem
import com.zhmushan.vicu.core.designsystem.VicuSheetWarningNote
import com.zhmushan.vicu.core.designsystem.VicuStatusBarScrim
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.designsystem.rememberVicuGlassSupported
import com.zhmushan.vicu.core.designsystem.vicuFloatingBarContentPadding
import com.zhmushan.vicu.core.model.AccountConnectionModeKind
import com.zhmushan.vicu.core.model.AppAppearanceMode
import com.zhmushan.vicu.core.model.AppLanguage
import com.zhmushan.vicu.core.model.TradeEnvironment

@Composable
fun MoreSettingsScreen(
    uiState: VicuAppUiState,
    resources: Resources,
    onAppearanceChange: (AppAppearanceMode) -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onEnvironmentChange: (TradeEnvironment) -> Unit,
    onOpenLogin: () -> Unit,
    onSignOutConfirmed: (onDone: () -> Unit) -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val spacing = VicuTheme.spacing
    val glassSupported = rememberVicuGlassSupported()
    var showSignOutSheet by rememberSaveable { mutableStateOf(false) }

    val connectionModeLabel = when {
        uiState.connectionModeKind == AccountConnectionModeKind.VICU_MANAGED ->
            resources.getString(R.string.vicu_oauth_mode_managed)
        uiState.connectionModeKind == AccountConnectionModeKind.HYBRID ->
            resources.getString(R.string.vicu_oauth_mode_hybrid)
        uiState.connectionModeKind == AccountConnectionModeKind.DIRECT_ONLY ->
            resources.getString(R.string.vicu_oauth_mode_direct_only)
        uiState.isDemoMode ->
            resources.getString(R.string.android_more_mode_demo)
        else ->
            resources.getString(R.string.alpaca_account_status_not_configured)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.pageBackground),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = vicuFloatingBarContentPadding(),
            verticalArrangement = Arrangement.spacedBy(spacing.group),
        ) {
        item {
            Spacer(modifier = Modifier.statusBarsPadding())
            Text(
                text = resources.getString(R.string.more_title),
                style = typography.pageTitle,
                color = colors.textPrimary,
            )
        }

        item {
            VicuSectionHeader(title = resources.getString(R.string.android_more_connection_card_title))
        }

        item {
            VicuCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VicuBrandMark(modifier = Modifier.size(46.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = uiState.activeAccountContext?.displayLabel
                                ?: uiState.portfolio.account?.accountNumber
                                ?: resources.getString(R.string.more_account_default_title),
                            style = typography.rowValue,
                            color = colors.textPrimary,
                        )
                        Text(
                            text = connectionModeLabel,
                            style = typography.rowMeta,
                            color = colors.textSecondary,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                VicuCardDivider()
                VicuMetricRow(
                    label = resources.getString(R.string.alpaca_environment),
                    value = when (uiState.environment) {
                        TradeEnvironment.LIVE -> resources.getString(R.string.environment_live)
                        TradeEnvironment.PAPER -> resources.getString(R.string.environment_paper)
                    },
                )
                VicuCardDivider()
                VicuMetricRow(
                    label = resources.getString(R.string.android_more_hardware_backing),
                    value = uiState.hardwareBacking.name,
                    isMonospaced = true,
                )
                VicuCardDivider()
                VicuMetricRow(
                    label = resources.getString(R.string.android_more_signing_key_id),
                    value = uiState.activeSigningKeyIdPrefix?.let { "$it…" }
                        ?: resources.getString(R.string.android_more_not_bound),
                    isMonospaced = true,
                )
                Spacer(modifier = Modifier.height(12.dp))
                VicuSecondaryButton(
                    text = resources.getString(R.string.android_more_connect_or_switch),
                    leadingIcon = VicuIcons.Account.Key,
                    onClick = onOpenLogin,
                )
            }
        }

        item {
            VicuSectionHeader(title = resources.getString(R.string.alpaca_environment))
        }

        item {
            VicuCard {
                VicuSegmentedControl(
                    items = listOf(TradeEnvironment.LIVE, TradeEnvironment.PAPER),
                    selected = uiState.environment,
                    labelProvider = { env ->
                        when (env) {
                            TradeEnvironment.LIVE -> resources.getString(R.string.environment_live)
                            TradeEnvironment.PAPER -> resources.getString(R.string.environment_paper)
                        }
                    },
                    onSelect = onEnvironmentChange,
                )
            }
        }

        item {
            VicuSectionHeader(title = resources.getString(R.string.settings_appearance))
        }

        item {
            VicuCard {
                VicuSegmentedControl(
                    items = AppAppearanceMode.entries,
                    selected = uiState.appearanceMode,
                    labelProvider = { mode ->
                        when (mode) {
                            AppAppearanceMode.SYSTEM -> resources.getString(R.string.settings_theme_system)
                            AppAppearanceMode.LIGHT -> resources.getString(R.string.settings_theme_light)
                            AppAppearanceMode.DARK -> resources.getString(R.string.settings_theme_dark)
                        }
                    },
                    onSelect = onAppearanceChange,
                )
            }
        }

        item {
            VicuSectionHeader(title = resources.getString(R.string.settings_language))
        }

        item {
            VicuCard {
                VicuSegmentedControl(
                    items = AppLanguage.entries,
                    selected = uiState.appLanguage,
                    labelProvider = { lang ->
                        when (lang) {
                            AppLanguage.SYSTEM -> resources.getString(R.string.settings_language_system)
                            AppLanguage.ENGLISH -> "EN"
                            AppLanguage.SIMPLIFIED_CHINESE -> "中文"
                        }
                    },
                    onSelect = onLanguageChange,
                )
            }
        }

        item {
            VicuSectionHeader(title = resources.getString(R.string.settings_about))
        }

        item {
            VicuCard {
                VicuMetricRow(
                    label = resources.getString(R.string.android_more_liquid_glass),
                    value = if (glassSupported) {
                        resources.getString(R.string.android_more_glass_active, Build.VERSION.SDK_INT)
                    } else {
                        resources.getString(R.string.android_more_glass_fallback)
                    },
                )
                VicuCardDivider()
                VicuMetricRow(
                    label = resources.getString(R.string.android_cache_synced_label),
                    value = resources.getString(R.string.android_cache_synced_active),
                    valueColor = colors.brandText,
                )
                VicuCardDivider()
                VicuMetricRow(
                    label = resources.getString(R.string.settings_version),
                    value = resources.getString(R.string.android_app_version_phase2a),
                    isMonospaced = true,
                )
            }
        }

        if (uiState.isConnectedOrDemo) {
            item {
                Spacer(modifier = Modifier.height(4.dp))
                VicuPrimaryButton(
                    text = resources.getString(R.string.android_more_sign_out_clear),
                    containerColor = colors.negative,
                    contentColor = colors.brandForeground,
                    leadingIcon = VicuIcons.Action.LogOut,
                    onClick = { showSignOutSheet = true },
                )
            }
        }
    }

    if (showSignOutSheet) {
        VicuActionSheet(
            title = resources.getString(R.string.android_more_sign_out_sheet_title),
            onDismissRequest = { showSignOutSheet = false },
            isSubmitting = uiState.isSigningOut,
            closeContentDescription = resources.getString(R.string.common_close),
        ) {
            VicuSheetInfoCard(
                items = listOf(
                    VicuSheetInfoItem(
                        title = resources.getString(R.string.android_more_sign_out_scope_keys),
                        value = resources.getString(R.string.android_more_sign_out_scope_action_wipe),
                        tint = colors.negative,
                        showStatusDot = true,
                    ),
                    VicuSheetInfoItem(
                        title = resources.getString(R.string.android_more_sign_out_scope_signing),
                        value = resources.getString(R.string.android_more_sign_out_scope_action_wipe),
                        tint = colors.negative,
                        showStatusDot = true,
                    ),
                    VicuSheetInfoItem(
                        title = resources.getString(R.string.android_more_sign_out_scope_cache),
                        value = resources.getString(R.string.android_more_sign_out_scope_action_wipe),
                    ),
                ),
            )

            VicuSheetWarningNote(
                message = resources.getString(R.string.android_more_sign_out_warning),
                icon = VicuIcons.State.Warning,
                tint = colors.warning,
            )

            VicuSheetActionButton(
                text = resources.getString(R.string.android_more_sign_out_confirm_cta),
                tint = colors.negative,
                foreground = colors.brandForeground,
                isSubmitting = uiState.isSigningOut,
                onClick = {
                    onSignOutConfirmed {
                        showSignOutSheet = false
                    }
                },
            )

            VicuSecondaryButton(
                text = resources.getString(R.string.common_cancel),
                enabled = !uiState.isSigningOut,
                onClick = { showSignOutSheet = false },
            )
        }
    }
        VicuStatusBarScrim(modifier = Modifier.align(Alignment.TopCenter))
    }
}
