package com.zhmushan.vicu

import android.content.res.Configuration
import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zhmushan.vicu.core.charts.ChartGesturePolicy
import com.zhmushan.vicu.core.designsystem.VicuBrandMark
import com.zhmushan.vicu.core.designsystem.VicuCard
import com.zhmushan.vicu.core.designsystem.VicuCardDivider
import com.zhmushan.vicu.core.designsystem.VicuGlassPillBar
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.designsystem.rememberVicuGlassSupported
import com.zhmushan.vicu.core.model.DecimalParser
import com.zhmushan.vicu.core.model.FifoFill
import com.zhmushan.vicu.core.model.FifoPnlCalculator
import com.zhmushan.vicu.core.model.Money
import com.zhmushan.vicu.core.network.VicuEndpoints
import com.zhmushan.vicu.core.network.VicuSignatureSpec
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import java.math.BigDecimal
import java.util.Locale

enum class AppearanceChoice(val label: String) {
    System("Auto"),
    Light("Light"),
    Dark("Dark"),
}

enum class LocaleChoice(val label: String, val locale: Locale?) {
    System("Sys", null),
    English("EN", Locale.US),
    Chinese("中文", Locale.SIMPLIFIED_CHINESE),
}

enum class VicuShellTab {
    Home,
    Markets,
    Orders,
    More,
}

@Composable
fun Phase0ShellScreen(
    appearanceChoice: AppearanceChoice,
    onAppearanceChange: (AppearanceChoice) -> Unit,
    lastDeepLinkUri: String?,
) {
    val context = LocalContext.current
    var localeChoice by remember { mutableStateOf(LocaleChoice.System) }
    var selectedTab by remember { mutableStateOf(VicuShellTab.Home) }
    val hazeState = rememberHazeState()
    val glassSupported = rememberVicuGlassSupported()

    val localizedResources: Resources = remember(context, localeChoice) {
        val targetLocale = localeChoice.locale
        if (targetLocale == null) {
            context.resources
        } else {
            val config = Configuration(context.resources.configuration)
            config.setLocale(targetLocale)
            context.createConfigurationContext(config).resources
        }
    }

    // Exact BigDecimal sample calculations verifying precision & FIFO engine on Phase 0 shell.
    val equity = remember { Money.usd("128450.25") }
    val buyingPower = remember { Money.usd("42310.80") }
    val cash = remember { Money.usd("21155.40") }
    val longMarketValue = remember { Money.usd("107294.85") }
    val dayDelta = remember { Money.usd("1842.60") }

    val fifoSample = remember {
        FifoPnlCalculator.calculate(
            fills = listOf(
                FifoFill(
                    isBuy = true,
                    quantity = BigDecimal("2"),
                    price = BigDecimal("3.25"),
                    multiplier = BigDecimal("100"),
                ),
                FifoFill(
                    isBuy = false,
                    quantity = BigDecimal("2"),
                    price = BigDecimal("4.50"),
                    multiplier = BigDecimal("100"),
                ),
            ),
        )
    }
    val commaParsed = remember { DecimalParser.parse("123,45") ?: BigDecimal.ZERO }

    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val spacing = VicuTheme.spacing
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.pageBackground),
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .hazeSource(state = hazeState),
            contentPadding = PaddingValues(
                start = spacing.pageHorizontal,
                end = spacing.pageHorizontal,
                top = spacing.pageTop,
                bottom = navBarBottom + 96.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(spacing.group),
        ) {
            item {
                Spacer(modifier = Modifier.statusBarsPadding())
                Phase0Header(
                    subtitle = localizedResources.getString(R.string.alpaca_onboarding_subtitle),
                    localeChoice = localeChoice,
                    onLocaleChange = { localeChoice = it },
                    appearanceChoice = appearanceChoice,
                    onAppearanceChange = onAppearanceChange,
                )
            }

            item {
                VicuCard {
                    Text(
                        text = localizedResources.getString(R.string.account_section_title),
                        style = typography.sectionHeader,
                        color = colors.textSecondary,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = equity.formatUsd(),
                        style = typography.heroValue,
                        color = colors.textPrimary,
                        maxLines = 1,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${dayDelta.formatUsd(includePositiveSign = true)} (+1.46%)",
                        style = typography.heroDelta,
                        color = colors.positive,
                        maxLines = 1,
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    VicuCardDivider()
                    MetricLine(
                        label = localizedResources.getString(R.string.account_buying_power),
                        value = buyingPower.formatUsd(),
                    )
                    VicuCardDivider()
                    MetricLine(
                        label = localizedResources.getString(R.string.account_cash),
                        value = cash.formatUsd(),
                    )
                    VicuCardDivider()
                    MetricLine(
                        label = localizedResources.getString(R.string.account_long_market_value),
                        value = longMarketValue.formatUsd(),
                    )
                }
            }

            item {
                VicuCard {
                    Text(
                        text = "L10n Pipeline · 1,243 Keys",
                        style = typography.sectionHeader,
                        color = colors.brandText,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    L10nVerificationItem(
                        title = "Positional %1\$s + %%",
                        text = localizedResources.getString(R.string.home_ai_rebalance_within_limit, "AAPL"),
                    )
                    VicuCardDivider()
                    L10nVerificationItem(
                        title = "Multi-arg %1\$d / %2\$d",
                        text = localizedResources.getString(R.string.asset_detail_capabilities_summary_count_format, 4, 5),
                    )
                    VicuCardDivider()
                    L10nVerificationItem(
                        title = "formatted=\"false\" (±3%)",
                        text = localizedResources.getString(R.string.trade_simple_extended_hours_protective_hint),
                    )
                    VicuCardDivider()
                    L10nVerificationItem(
                        title = "<plurals> (%lld → %1\$d)",
                        text = localizedResources.getQuantityString(
                            R.plurals.watchlists_delete_confirm_detail_format,
                            3,
                            3,
                        ),
                    )
                }
            }

            item {
                VicuCard {
                    Text(
                        text = "Phase 0 Engine & Architecture",
                        style = typography.sectionHeader,
                        color = colors.textSecondary,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    MetricLine(label = "Application ID", value = BuildConfigContract.APPLICATION_ID)
                    VicuCardDivider()
                    MetricLine(
                        label = "OAuth Callback",
                        value = lastDeepLinkUri ?: "${VicuEndpoints.OAUTH_CALLBACK_SCHEME}:// (Ready)",
                    )
                    VicuCardDivider()
                    MetricLine(label = "Gradle Modules", value = "6 (:app + 5 :core)")
                    VicuCardDivider()
                    MetricLine(
                        label = "Haze Liquid Glass",
                        value = if (glassSupported) "Active (API ${android.os.Build.VERSION.SDK_INT})" else "Fallback Tint",
                    )
                    VicuCardDivider()
                    MetricLine(
                        label = "BigDecimal FIFO (100x)",
                        value = Money(fifoSample.realizedPnl).formatUsd(includePositiveSign = true),
                        valueColor = colors.positive,
                    )
                    VicuCardDivider()
                    MetricLine(
                        label = "DecimalParser(\"123,45\")",
                        value = commaParsed.toPlainString(),
                    )
                    VicuCardDivider()
                    MetricLine(
                        label = "SIG-V1 Empty Digest",
                        value = VicuSignatureSpec.sha256Base64Url(ByteArray(0)).take(16) + "...",
                    )
                    VicuCardDivider()
                    MetricLine(
                        label = "Chart Back Exclusion",
                        value = "${ChartGesturePolicy.EDGE_BACK_EXCLUSION_DP}dp",
                    )
                }
            }
        }

        VicuGlassPillBar(
            hazeState = hazeState,
            glassEnabled = glassSupported,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            VicuShellTab.entries.forEach { tab ->
                val tabLabel = when (tab) {
                    VicuShellTab.Home -> localizedResources.getString(R.string.tab_home)
                    VicuShellTab.Markets -> localizedResources.getString(R.string.tab_markets)
                    VicuShellTab.Orders -> localizedResources.getString(R.string.tab_orders)
                    VicuShellTab.More -> localizedResources.getString(R.string.tab_more)
                }
                val isSelected = tab == selectedTab
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (isSelected) colors.actionPrimary else colors.pageBackground.copy(alpha = 0f))
                        .clickable { selectedTab = tab }
                        .heightIn(min = 44.dp)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = tabLabel,
                        style = typography.chip,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (isSelected) colors.actionPrimaryForeground else colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private object BuildConfigContract {
    const val APPLICATION_ID = "com.zhmushan.vicu"
}

@Composable
private fun Phase0Header(
    subtitle: String,
    localeChoice: LocaleChoice,
    onLocaleChange: (LocaleChoice) -> Unit,
    appearanceChoice: AppearanceChoice,
    onAppearanceChange: (AppearanceChoice) -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VicuBrandMark(modifier = Modifier.size(44.dp))
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Vicu Android",
                    style = typography.pageTitle,
                    color = colors.textPrimary,
                    maxLines = 1,
                )
                Text(
                    text = subtitle.replace("\n", " "),
                    style = typography.rowMeta,
                    color = colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CapsuleSelectorGroup(
                items = LocaleChoice.entries,
                selected = localeChoice,
                labelProvider = { it.label },
                onSelect = onLocaleChange,
            )
            Spacer(modifier = Modifier.weight(1f))
            CapsuleSelectorGroup(
                items = AppearanceChoice.entries,
                selected = appearanceChoice,
                labelProvider = { it.label },
                onSelect = onAppearanceChange,
            )
        }
    }
}

@Composable
private fun <T> CapsuleSelectorGroup(
    items: List<T>,
    selected: T,
    labelProvider: (T) -> String,
    onSelect: (T) -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(colors.chipMutedFill)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        items.forEach { item ->
            val isSelected = item == selected
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (isSelected) colors.actionPrimary else colors.pageBackground.copy(alpha = 0f))
                    .clickable { onSelect(item) }
                    .heightIn(min = 32.dp)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = labelProvider(item),
                    style = typography.chip,
                    color = if (isSelected) colors.actionPrimaryForeground else colors.textSecondary,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun MetricLine(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color = VicuTheme.colors.textPrimary,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = typography.rowMeta,
            color = colors.textSecondary,
            modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            style = typography.rowValue,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun L10nVerificationItem(
    title: String,
    text: String,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
    ) {
        Text(
            text = title,
            style = typography.caption,
            color = colors.textSecondary,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = text,
            style = typography.rowTitle,
            color = colors.textPrimary,
        )
    }
}
