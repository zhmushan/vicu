package com.zhmushan.vicu.feature.notifications

import android.Manifest
import android.content.Intent
import android.content.res.Resources
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.zhmushan.vicu.R
import com.zhmushan.vicu.core.designsystem.VicuBannerTone
import com.zhmushan.vicu.core.designsystem.VicuCard
import com.zhmushan.vicu.core.designsystem.VicuCardDivider
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuInlineBanner
import com.zhmushan.vicu.core.designsystem.VicuSecondaryButton
import com.zhmushan.vicu.core.designsystem.VicuSectionHeader
import com.zhmushan.vicu.core.designsystem.VicuStatusBadge
import com.zhmushan.vicu.core.designsystem.VicuStatusBarScrim
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.model.AlpacaAccount
import com.zhmushan.vicu.core.model.AlpacaOrder
import com.zhmushan.vicu.core.model.AppNotificationPreferences
import com.zhmushan.vicu.core.model.AssetSessionInterval
import com.zhmushan.vicu.core.model.AssetSessionProgress
import com.zhmushan.vicu.core.model.LiveActivityPresentation
import com.zhmushan.vicu.core.model.LiveActivitySettings
import com.zhmushan.vicu.core.model.MarketSessionKind
import com.zhmushan.vicu.core.model.OrderActivitySide

@Composable
fun NotificationSettingsScreen(
    preferences: AppNotificationPreferences,
    liveSettings: LiveActivitySettings,
    isChineseLocale: Boolean,
    hasSystemPermission: () -> Boolean,
    resources: Resources,
    onUpdatePreferences: (AppNotificationPreferences) -> Unit,
    onUpdateLiveSettings: (LiveActivitySettings) -> Unit,
    onSendTestNotification: () -> Boolean,
    onBack: () -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val spacing = VicuTheme.spacing
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var systemPermissionGranted by remember { mutableStateOf(hasSystemPermission()) }
    var testBannerState by remember { mutableStateOf<Pair<String, VicuBannerTone>?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        systemPermissionGranted = granted || hasSystemPermission()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                systemPermissionGranted = hasSystemPermission()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun openAndroidNotificationSettings() {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val fallback = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null),
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
            .onFailure { runCatching { context.startActivity(fallback) } }
    }

    val sampleOrderContent = remember(isChineseLocale) {
        LiveActivityPresentation.orderContent(
            order = AlpacaOrder(
                id = "sample-aapl-limit-001",
                symbol = "AAPL",
                quantity = "10",
                filledQuantity = "4",
                filledAveragePrice = "223.85",
                orderType = "limit",
                type = "limit",
                side = "buy",
                limitPrice = "224.00",
                status = "partially_filled",
            ),
            additionalWorkingCount = 1,
            isChinese = isChineseLocale,
        )
    }

    val sampleSessionContent = remember(isChineseLocale) {
        val now = System.currentTimeMillis()
        val regular = AssetSessionInterval(
            session = MarketSessionKind.REGULAR,
            startEpochMillis = now - 2L * 3600_000L,
            endEpochMillis = now + 4L * 3600_000L,
            marketDate = "2026-12-08",
        )
        LiveActivityPresentation.sessionContent(
            activeInterval = regular,
            progress = AssetSessionProgress(
                intervals = listOf(
                    AssetSessionInterval(
                        session = MarketSessionKind.PRE_MARKET,
                        startEpochMillis = now - 7L * 3600_000L,
                        endEpochMillis = regular.startEpochMillis,
                        marketDate = "2026-12-08",
                    ),
                    regular,
                    AssetSessionInterval(
                        session = MarketSessionKind.AFTER_HOURS,
                        startEpochMillis = regular.endEpochMillis,
                        endEpochMillis = regular.endEpochMillis + 4L * 3600_000L,
                        marketDate = "2026-12-08",
                    ),
                ),
                referenceEpochMillis = now,
            ),
            account = AlpacaAccount(
                id = "sample-acct",
                equity = "102480.00",
                lastEquity = "100950.00",
            ),
            workingOrders = 2,
            marketName = "US Equities",
            isChinese = isChineseLocale,
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.pageBackground),
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(
                start = spacing.pageHorizontal,
                end = spacing.pageHorizontal,
                top = spacing.pageTop,
                bottom = 32.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(spacing.group),
        ) {
            item {
                Spacer(modifier = Modifier.statusBarsPadding())
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button, onClick = onBack),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = VicuIcons.Action.ChevronLeft,
                            contentDescription = resources.getString(R.string.common_back),
                            tint = colors.textPrimary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = resources.getString(R.string.notifications_title),
                        style = typography.pageTitle,
                        color = colors.textPrimary,
                    )
                }
            }

            if (!systemPermissionGranted) {
                item {
                    VicuCard {
                        VicuInlineBanner(
                            message = resources.getString(R.string.android_notifications_permission_denied),
                            tone = VicuBannerTone.Warning,
                            icon = VicuIcons.State.Warning,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        VicuSecondaryButton(
                            text = resources.getString(R.string.asset_position_share_open_settings),
                            leadingIcon = VicuIcons.Settings.Settings,
                            onClick = ::openAndroidNotificationSettings,
                        )
                    }
                }
            }

            item {
                VicuCard {
                    NotificationToggleRow(
                        title = resources.getString(R.string.notifications_allow),
                        icon = VicuIcons.Settings.Notifications,
                        checked = preferences.isEnabled,
                        enabled = true,
                        onCheckedChange = { enabled ->
                            onUpdatePreferences(preferences.copy(isEnabled = enabled))
                            if (enabled && !systemPermissionGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                    )
                    VicuCardDivider()
                    NotificationToggleRow(
                        title = resources.getString(R.string.notifications_trade_order_submitted),
                        icon = VicuIcons.Tab.Orders,
                        checked = preferences.tradeOrderSubmittedNotificationsEnabled,
                        enabled = preferences.isEnabled,
                        onCheckedChange = { checked ->
                            onUpdatePreferences(preferences.copy(tradeOrderSubmittedNotificationsEnabled = checked))
                        },
                    )
                    VicuCardDivider()
                    NotificationToggleRow(
                        title = resources.getString(R.string.notifications_trade_order_status),
                        icon = VicuIcons.Account.Activity,
                        checked = preferences.tradeOrderStatusNotificationsEnabled,
                        enabled = preferences.isEnabled,
                        onCheckedChange = { checked ->
                            onUpdatePreferences(preferences.copy(tradeOrderStatusNotificationsEnabled = checked))
                        },
                    )
                    VicuCardDivider()
                    NotificationToggleRow(
                        title = resources.getString(R.string.notifications_account_activity),
                        icon = VicuIcons.Account.Wallet,
                        checked = preferences.accountActivityNotificationsEnabled,
                        enabled = preferences.isEnabled,
                        onCheckedChange = { checked ->
                            onUpdatePreferences(preferences.copy(accountActivityNotificationsEnabled = checked))
                        },
                    )
                }
            }

            item {
                Text(
                    text = resources.getString(R.string.notifications_footer),
                    style = typography.caption,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }

            item {
                VicuSectionHeader(title = resources.getString(R.string.live_activity_settings_title))
            }

            item {
                VicuCard {
                    NotificationToggleRow(
                        title = resources.getString(R.string.live_activity_settings_enabled),
                        icon = VicuIcons.Account.Lock,
                        checked = liveSettings.isEnabled,
                        enabled = true,
                        onCheckedChange = { enabled ->
                            onUpdateLiveSettings(liveSettings.copy(isEnabled = enabled))
                            if (enabled && !systemPermissionGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                    )
                    VicuCardDivider()
                    NotificationToggleRow(
                        title = resources.getString(R.string.live_activity_settings_order_card),
                        icon = VicuIcons.Tab.Orders,
                        checked = liveSettings.orderCardEnabled,
                        enabled = liveSettings.isEnabled,
                        onCheckedChange = { checked ->
                            onUpdateLiveSettings(liveSettings.copy(orderCardEnabled = checked))
                        },
                    )
                    VicuCardDivider()
                    NotificationToggleRow(
                        title = resources.getString(R.string.live_activity_settings_session_card),
                        icon = VicuIcons.State.Clock,
                        checked = liveSettings.sessionCardEnabled,
                        enabled = liveSettings.isEnabled,
                        onCheckedChange = { checked ->
                            onUpdateLiveSettings(liveSettings.copy(sessionCardEnabled = checked))
                        },
                    )
                }
            }

            item {
                Text(
                    text = resources.getString(R.string.android_live_activity_android_footer),
                    style = typography.caption,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }

            item {
                VicuSectionHeader(title = resources.getString(R.string.live_activity_preview_title))
            }

            item {
                VicuCard {
                    Text(
                        text = resources.getString(R.string.android_live_activity_preview_order_title),
                        style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.textSecondary,
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    val sideTint = if (sampleOrderContent.side == OrderActivitySide.BUY) colors.positive else colors.negative
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = sampleOrderContent.symbol,
                                    style = typography.rowValue.copy(fontWeight = FontWeight.Bold),
                                    color = colors.textPrimary,
                                )
                                VicuStatusBadge(
                                    text = sampleOrderContent.sideLabel,
                                    tint = sideTint,
                                )
                            }
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = "${sampleOrderContent.orderTypeLabel} · ${sampleOrderContent.detailLine}",
                                style = typography.rowMeta,
                                color = colors.textSecondary,
                            )
                        }
                        VicuStatusBadge(
                            text = sampleOrderContent.statusTitle,
                            tint = colors.brandText,
                            showDot = true,
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { sampleOrderContent.fillProgress.toFloat() },
                        color = colors.brandText,
                        trackColor = colors.chipMutedFill,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = resources.getString(
                                R.string.android_live_activity_preview_filled_progress_format,
                                "4",
                                "10",
                            ),
                            style = typography.withTabularNumbers(typography.caption),
                            color = colors.textSecondary,
                        )
                        Text(
                            text = sampleOrderContent.asOfText,
                            style = typography.caption,
                            color = colors.textSecondary,
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    VicuCardDivider()
                    Spacer(modifier = Modifier.height(12.dp))

                    Text(
                        text = resources.getString(R.string.android_live_activity_preview_session_title),
                        style = typography.caption.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.textSecondary,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "${sampleSessionContent.marketName} · ${sampleSessionContent.phaseTitle}",
                            style = typography.rowTitle,
                            color = colors.textPrimary,
                        )
                        VicuStatusBadge(
                            text = sampleSessionContent.trailingText.orEmpty(),
                            tint = colors.textSecondary,
                        )
                    }
                    sampleSessionContent.summaryText?.let { summary ->
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = summary,
                            style = typography.withTabularNumbers(typography.rowMeta),
                            color = if (sampleSessionContent.summaryIsNegative) colors.negative else colors.positive,
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = resources.getString(R.string.live_activity_preview_footnote),
                        style = typography.caption,
                        color = colors.textSecondary,
                    )
                }
            }

            item {
                VicuSectionHeader(title = resources.getString(R.string.notifications_preview))
            }

            item {
                VicuCard {
                    NotificationPreviewSampleRow(
                        title = resources.getString(R.string.android_notifications_preview_submitted_title),
                        body = resources.getString(R.string.android_notifications_preview_submitted_body),
                        icon = VicuIcons.Tab.Orders,
                    )
                    VicuCardDivider()
                    NotificationPreviewSampleRow(
                        title = resources.getString(R.string.android_notifications_preview_filled_title),
                        body = resources.getString(R.string.android_notifications_preview_filled_body),
                        icon = VicuIcons.State.Success,
                    )
                    VicuCardDivider()
                    NotificationPreviewSampleRow(
                        title = resources.getString(R.string.android_notifications_preview_activity_title),
                        body = resources.getString(R.string.android_notifications_preview_activity_body),
                        icon = VicuIcons.Account.Wallet,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    testBannerState?.let { (message, tone) ->
                        VicuInlineBanner(message = message, tone = tone)
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                    VicuSecondaryButton(
                        text = resources.getString(R.string.android_notifications_send_test),
                        leadingIcon = VicuIcons.Settings.Notifications,
                        onClick = {
                            systemPermissionGranted = hasSystemPermission()
                            val posted = onSendTestNotification()
                            testBannerState = if (posted) {
                                resources.getString(R.string.android_notifications_test_sent) to VicuBannerTone.Info
                            } else {
                                resources.getString(R.string.android_notifications_test_permission_missing) to VicuBannerTone.Warning
                            }
                        },
                    )
                }
            }
        }
        VicuStatusBarScrim(modifier = Modifier.align(Alignment.TopCenter))
    }
}

@Composable
private fun NotificationToggleRow(
    title: String,
    icon: ImageVector,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.52f)
            .padding(vertical = 6.dp),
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
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = colors.brand,
            ),
        )
    }
}

@Composable
private fun NotificationPreviewSampleRow(
    title: String,
    body: String,
    icon: ImageVector,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(colors.chipMutedFill),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.textPrimary,
                modifier = Modifier.size(16.dp),
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = typography.rowTitle,
                color = colors.textPrimary,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = body,
                style = typography.rowMeta,
                color = colors.textSecondary,
            )
        }
    }
}
