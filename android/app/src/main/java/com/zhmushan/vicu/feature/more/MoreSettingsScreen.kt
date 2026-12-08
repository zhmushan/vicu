package com.zhmushan.vicu.feature.more

import android.content.res.Resources
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zhmushan.vicu.BuildConfig
import com.zhmushan.vicu.R
import com.zhmushan.vicu.VicuAppUiState
import com.zhmushan.vicu.core.designsystem.VicuActionSheet
import com.zhmushan.vicu.core.designsystem.VicuBannerTone
import com.zhmushan.vicu.core.designsystem.VicuBrandMark
import com.zhmushan.vicu.core.designsystem.VicuCard
import com.zhmushan.vicu.core.designsystem.VicuCardDivider
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuInlineBanner
import com.zhmushan.vicu.core.designsystem.VicuMetricRow
import com.zhmushan.vicu.core.designsystem.VicuPrimaryButton
import com.zhmushan.vicu.core.designsystem.VicuSecondaryButton
import com.zhmushan.vicu.core.designsystem.VicuSectionHeader
import com.zhmushan.vicu.core.designsystem.VicuSegmentedControl
import com.zhmushan.vicu.core.designsystem.VicuSheetActionButton
import com.zhmushan.vicu.core.designsystem.VicuSheetInfoCard
import com.zhmushan.vicu.core.designsystem.VicuSheetInfoItem
import com.zhmushan.vicu.core.designsystem.VicuSheetWarningNote
import com.zhmushan.vicu.core.designsystem.VicuStatusBadge
import com.zhmushan.vicu.core.designsystem.VicuStatusBarScrim
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.designsystem.rememberVicuGlassSupported
import com.zhmushan.vicu.core.designsystem.vicuFloatingBarContentPadding
import com.zhmushan.vicu.core.model.AccountConnectionModeKind
import com.zhmushan.vicu.core.model.AppAppearanceMode
import com.zhmushan.vicu.core.model.AppLanguage
import com.zhmushan.vicu.core.model.MarketDataSourcePreference
import com.zhmushan.vicu.core.model.TradeEnvironment
import kotlinx.coroutines.delay

@Composable
fun MoreSettingsScreen(
    uiState: VicuAppUiState,
    resources: Resources,
    onAppearanceChange: (AppAppearanceMode) -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onEnvironmentChange: (TradeEnvironment) -> Unit,
    onOpenNotifications: () -> Unit = {},
    onHideAmountsChange: (Boolean) -> Unit = {},
    onFractionalSharesChange: (Boolean) -> Unit = {},
    onShowsChartTradeMarkersChange: (Boolean) -> Unit = {},
    onMarketDataSourceChange: (MarketDataSourcePreference) -> Unit = {},
    onClearCache: (onDone: () -> Unit) -> Unit = { it() },
    onOpenLogin: () -> Unit,
    onSignOutConfirmed: (onDone: () -> Unit) -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val spacing = VicuTheme.spacing
    val glassSupported = rememberVicuGlassSupported()
    val uriHandler = LocalUriHandler.current

    var showSignOutSheet by rememberSaveable { mutableStateOf(false) }
    var showClearCacheSheet by rememberSaveable { mutableStateOf(false) }
    var isClearingCache by rememberSaveable { mutableStateOf(false) }
    var cacheClearedBannerVisible by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(cacheClearedBannerVisible) {
        if (cacheClearedBannerVisible) {
            delay(2_800L)
            cacheClearedBannerVisible = false
        }
    }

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

    val isManagedOAuth = uiState.connectionModeKind == AccountConnectionModeKind.VICU_MANAGED
    val marketDataFooter = when {
        isManagedOAuth -> resources.getString(R.string.settings_market_data_footer_managed)
        uiState.marketDataSourcePreference == MarketDataSourcePreference.AUTO ->
            resources.getString(R.string.settings_market_data_footer_auto)
        uiState.marketDataSourcePreference == MarketDataSourcePreference.VICU_SERVER -> if (uiState.hasVicuSession) {
            resources.getString(R.string.settings_market_data_footer_vicu_server)
        } else {
            resources.getString(R.string.settings_market_data_footer_vicu_session_required)
        }
        else -> resources.getString(R.string.settings_market_data_footer_alpaca_direct)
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
                    text = resources.getString(R.string.settings_title),
                    style = typography.pageTitle,
                    color = colors.textPrimary,
                )
            }

            if (cacheClearedBannerVisible) {
                item {
                    VicuInlineBanner(
                        message = resources.getString(R.string.android_more_cache_cleared_toast),
                        tone = VicuBannerTone.Info,
                        icon = VicuIcons.State.Success,
                    )
                }
            }

            // Appearance visual preview grid
            item {
                VicuSectionHeader(title = resources.getString(R.string.settings_appearance))
            }
            item {
                VicuCard {
                    AppearanceModeGrid(
                        selection = uiState.appearanceMode,
                        resources = resources,
                        onSelect = onAppearanceChange,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = resources.getString(R.string.settings_theme_mode_footer),
                        style = typography.caption,
                        color = colors.textSecondary,
                    )
                }
            }

            // Instant Language hot-switch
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
                                AppLanguage.ENGLISH -> resources.getString(R.string.settings_language_english)
                                AppLanguage.SIMPLIFIED_CHINESE -> resources.getString(R.string.settings_language_simplified_chinese)
                            }
                        },
                        onSelect = onLanguageChange,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = resources.getString(R.string.settings_language_footer),
                        style = typography.caption,
                        color = colors.textSecondary,
                    )
                }
            }

            // Notifications & Lock-Screen Live Order Notifications
            item {
                VicuSectionHeader(title = resources.getString(R.string.notifications_title))
            }
            item {
                val anyEnabled = uiState.notificationPreferences.isEnabled || uiState.liveActivitySettings.isEnabled
                VicuCard(
                    modifier = Modifier.clickable(role = Role.Button, onClick = onOpenNotifications),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(colors.chipMutedFill),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = VicuIcons.Settings.Notifications,
                                contentDescription = null,
                                tint = colors.brandText,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = resources.getString(R.string.more_notifications_title),
                                style = typography.rowTitle,
                                color = colors.textPrimary,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = resources.getString(R.string.android_settings_notifications_live_hint),
                                style = typography.caption,
                                color = colors.textSecondary,
                            )
                        }
                        VicuStatusBadge(
                            text = if (anyEnabled) {
                                resources.getString(R.string.more_notifications_on)
                            } else {
                                resources.getString(R.string.more_notifications_off)
                            },
                            tint = if (anyEnabled) colors.brandText else colors.textSecondary,
                            showDot = true,
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = VicuIcons.Action.ChevronRight,
                            contentDescription = null,
                            tint = colors.textSecondary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            // Privacy & Chart Display
            item {
                VicuSectionHeader(title = resources.getString(R.string.android_settings_privacy_section))
            }
            item {
                VicuCard {
                    SettingsSwitchRow(
                        title = resources.getString(R.string.android_settings_hide_amounts_title),
                        subtitle = resources.getString(R.string.android_settings_hide_amounts_footer),
                        icon = if (uiState.hideAmounts) VicuIcons.Action.EyeOff else VicuIcons.Action.Eye,
                        checked = uiState.hideAmounts,
                        onCheckedChange = onHideAmountsChange,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    VicuCardDivider()
                    Spacer(modifier = Modifier.height(8.dp))
                    SettingsSwitchRow(
                        title = resources.getString(R.string.chart_trade_markers_title),
                        subtitle = resources.getString(R.string.chart_trade_markers_footer),
                        icon = VicuIcons.State.LineChart,
                        checked = uiState.showsChartTradeMarkers,
                        onCheckedChange = onShowsChartTradeMarkersChange,
                    )
                }
            }

            // Trading & Market Data
            item {
                VicuSectionHeader(title = resources.getString(R.string.settings_trading))
            }
            item {
                VicuCard {
                    SettingsSwitchRow(
                        title = resources.getString(R.string.settings_fractional_shares),
                        subtitle = resources.getString(R.string.settings_fractional_shares_footer),
                        icon = VicuIcons.Action.Tag,
                        checked = uiState.allowsFractionalShares,
                        onCheckedChange = onFractionalSharesChange,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    VicuCardDivider()
                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = resources.getString(R.string.settings_market_data_source),
                        style = typography.rowTitle,
                        color = colors.textPrimary,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    if (isManagedOAuth) {
                        VicuMetricRow(
                            label = resources.getString(R.string.settings_market_data),
                            value = resources.getString(R.string.settings_market_data_vicu_server),
                            valueColor = colors.brandText,
                        )
                    } else {
                        VicuSegmentedControl(
                            items = MarketDataSourcePreference.entries,
                            selected = uiState.marketDataSourcePreference,
                            labelProvider = { source ->
                                when (source) {
                                    MarketDataSourcePreference.AUTO ->
                                        resources.getString(R.string.settings_market_data_auto)
                                    MarketDataSourcePreference.VICU_SERVER ->
                                        resources.getString(R.string.settings_market_data_vicu_server)
                                    MarketDataSourcePreference.ALPACA_DIRECT ->
                                        resources.getString(R.string.settings_market_data_alpaca_direct)
                                }
                            },
                            onSelect = onMarketDataSourceChange,
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = marketDataFooter,
                        style = typography.caption,
                        color = colors.textSecondary,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    VicuCardDivider()
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = resources.getString(R.string.alpaca_environment),
                        style = typography.rowTitle,
                        color = colors.textPrimary,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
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

            // Account, Security & Cache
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

            // Local Cache
            item {
                VicuSectionHeader(title = resources.getString(R.string.android_more_cache_section))
            }
            item {
                VicuCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Button) { showClearCacheSheet = true }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(colors.chipMutedFill),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = VicuIcons.Account.Database,
                                contentDescription = null,
                                tint = colors.textPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = resources.getString(R.string.android_more_cache_clear_title),
                                style = typography.rowTitle,
                                color = colors.textPrimary,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = resources.getString(R.string.android_more_cache_clear_subtitle),
                                style = typography.caption,
                                color = colors.textSecondary,
                            )
                        }
                        Icon(
                            imageVector = VicuIcons.Action.Trash,
                            contentDescription = resources.getString(R.string.android_more_cache_clear_title),
                            tint = colors.negative,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            // Privacy & Support Links
            item {
                VicuSectionHeader(title = resources.getString(R.string.settings_privacy_and_support))
            }
            item {
                VicuCard {
                    SettingsExternalLinkRow(
                        title = resources.getString(R.string.settings_terms_of_use),
                        onClick = { runCatching { uriHandler.openUri("https://vicu.trading/terms/") } },
                    )
                    VicuCardDivider()
                    SettingsExternalLinkRow(
                        title = resources.getString(R.string.settings_privacy_policy),
                        onClick = { runCatching { uriHandler.openUri("https://vicu.trading/privacy/") } },
                    )
                    VicuCardDivider()
                    SettingsExternalLinkRow(
                        title = resources.getString(R.string.settings_support),
                        onClick = { runCatching { uriHandler.openUri("https://github.com/starriv/vicu/issues") } },
                    )
                }
            }

            // About & Upstream Sync & License Boundary Notice
            item {
                VicuSectionHeader(title = resources.getString(R.string.android_more_upstream_section))
            }
            item {
                VicuCard {
                    VicuMetricRow(
                        label = resources.getString(R.string.settings_version),
                        value = BuildConfig.VERSION_NAME,
                        isMonospaced = true,
                    )
                    VicuCardDivider()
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
                        label = resources.getString(R.string.android_more_upstream_repo_label),
                        value = resources.getString(R.string.android_more_upstream_repo_value),
                        isMonospaced = true,
                    )
                    VicuCardDivider()
                    VicuMetricRow(
                        label = resources.getString(R.string.android_more_upstream_commit_label),
                        value = BuildConfig.UPSTREAM_SHORT_SHA,
                        valueColor = colors.brandText,
                        isMonospaced = true,
                    )
                    VicuCardDivider()
                    VicuMetricRow(
                        label = resources.getString(R.string.android_more_upstream_branch_label),
                        value = BuildConfig.UPSTREAM_BRANCH,
                        isMonospaced = true,
                    )

                    Spacer(modifier = Modifier.height(12.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.warning.copy(alpha = 0.08f))
                            .border(1.dp, colors.warning.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = VicuIcons.Account.ShieldAlert,
                                contentDescription = null,
                                tint = colors.warning,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = resources.getString(R.string.android_more_license_notice_title),
                                style = typography.rowMeta.copy(fontWeight = FontWeight.Bold),
                                color = colors.textPrimary,
                            )
                        }
                        Text(
                            text = resources.getString(R.string.android_more_license_notice_body),
                            style = typography.caption,
                            color = colors.textSecondary,
                        )
                    }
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

        if (showClearCacheSheet) {
            VicuActionSheet(
                title = resources.getString(R.string.android_more_cache_clear_confirm_title),
                onDismissRequest = { if (!isClearingCache) showClearCacheSheet = false },
                isSubmitting = isClearingCache,
                closeContentDescription = resources.getString(R.string.common_close),
            ) {
                VicuSheetWarningNote(
                    message = resources.getString(R.string.android_more_cache_clear_confirm_message),
                    icon = VicuIcons.Account.Database,
                    tint = colors.brandText,
                )
                VicuSheetActionButton(
                    text = resources.getString(R.string.android_more_cache_clear_confirm_cta),
                    tint = colors.negative,
                    foreground = colors.brandForeground,
                    isSubmitting = isClearingCache,
                    onClick = {
                        isClearingCache = true
                        onClearCache {
                            isClearingCache = false
                            showClearCacheSheet = false
                            cacheClearedBannerVisible = true
                        }
                    },
                )
                VicuSecondaryButton(
                    text = resources.getString(R.string.common_cancel),
                    enabled = !isClearingCache,
                    onClick = { showClearCacheSheet = false },
                )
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

@Composable
private fun AppearanceModeGrid(
    selection: AppAppearanceMode,
    resources: Resources,
    onSelect: (AppAppearanceMode) -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val options = listOf(AppAppearanceMode.SYSTEM, AppAppearanceMode.LIGHT, AppAppearanceMode.DARK)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        options.forEach { mode ->
            val selected = selection == mode
            val label = when (mode) {
                AppAppearanceMode.SYSTEM -> resources.getString(R.string.settings_theme_system)
                AppAppearanceMode.LIGHT -> resources.getString(R.string.settings_theme_light)
                AppAppearanceMode.DARK -> resources.getString(R.string.settings_theme_dark)
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .border(
                        width = if (selected) 2.dp else 1.dp,
                        color = if (selected) colors.brandText else colors.divider,
                        shape = RoundedCornerShape(14.dp),
                    )
                    .clickable(role = Role.RadioButton) { onSelect(mode) }
                    .padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AppearancePreviewThumb(mode = mode)
                Text(
                    text = label,
                    style = typography.caption.copy(
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    ),
                    color = if (selected) colors.brandText else colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun AppearancePreviewThumb(mode: AppAppearanceMode) {
    val lightBg = Color(0xFFF3F4F6)
    val darkBg = Color(0xFF141820)
    val shape = RoundedCornerShape(8.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(42.dp)
            .clip(shape),
    ) {
        when (mode) {
            AppAppearanceMode.LIGHT -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(lightBg)
                        .padding(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0xFF059669)),
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth(0.65f)
                            .height(10.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color.White),
                    )
                }
            }
            AppAppearanceMode.DARK -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(darkBg)
                        .padding(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0xFF34D399)),
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth(0.65f)
                            .height(10.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0xFF232934)),
                    )
                }
            }
            AppAppearanceMode.SYSTEM -> {
                Row(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                            .background(lightBg)
                            .padding(start = 5.dp, top = 6.dp, bottom = 6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .background(Color(0xFF059669)),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                            .background(darkBg)
                            .padding(end = 5.dp, top = 6.dp, bottom = 6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .background(Color(0xFF34D399)),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.brandText,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = title,
                style = typography.rowTitle,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = colors.brand,
                ),
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = subtitle,
            style = typography.caption,
            color = colors.textSecondary,
        )
    }
}

@Composable
private fun SettingsExternalLinkRow(
    title: String,
    onClick: () -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = typography.rowTitle,
            color = colors.textPrimary,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = VicuIcons.Action.ExternalLink,
            contentDescription = null,
            tint = colors.textSecondary,
            modifier = Modifier.size(16.dp),
        )
    }
}
