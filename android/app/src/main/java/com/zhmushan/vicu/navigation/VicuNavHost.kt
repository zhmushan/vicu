package com.zhmushan.vicu.navigation

import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.zhmushan.vicu.AlpacaOAuthLauncher
import com.zhmushan.vicu.R
import com.zhmushan.vicu.VicuAppEvent
import com.zhmushan.vicu.VicuAppUiState
import com.zhmushan.vicu.VicuAppViewModel
import com.zhmushan.vicu.core.designsystem.VicuGlassPillBar
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.designsystem.rememberVicuGlassSupported
import com.zhmushan.vicu.feature.home.PortfolioHomeScreen
import com.zhmushan.vicu.feature.markets.MarketsPlaceholderScreen
import com.zhmushan.vicu.feature.more.MoreSettingsScreen
import com.zhmushan.vicu.feature.onboarding.LoginScreen
import com.zhmushan.vicu.feature.orders.OrdersPlaceholderScreen
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

object VicuRoutes {
    const val ONBOARDING = "onboarding"
    const val HOME = "home"
    const val MARKETS = "markets"
    const val ORDERS = "orders"
    const val MORE = "more"
}

enum class VicuTabItem(
    val route: String,
    val titleRes: Int,
    val icon: ImageVector,
) {
    HOME(VicuRoutes.HOME, R.string.tab_home, VicuIcons.Tab.Home),
    MARKETS(VicuRoutes.MARKETS, R.string.tab_markets, VicuIcons.Tab.Markets),
    ORDERS(VicuRoutes.ORDERS, R.string.tab_orders, VicuIcons.Tab.Orders),
    MORE(VicuRoutes.MORE, R.string.tab_more, VicuIcons.Tab.More),
}

@Composable
fun VicuRootNavHost(
    viewModel: VicuAppViewModel,
    uiState: VicuAppUiState,
    resources: Resources,
) {
    val navController = rememberNavController()
    val context = LocalContext.current
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val hazeState = rememberHazeState()
    val glassSupported = rememberVicuGlassSupported()

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showBottomPillBar = currentRoute in VicuTabItem.entries.map { it.route }

    val startDestination = if (uiState.isConnectedOrDemo) {
        VicuRoutes.HOME
    } else {
        VicuRoutes.ONBOARDING
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                VicuAppEvent.NavigateToHome -> {
                    navController.navigate(VicuRoutes.HOME) {
                        popUpTo(navController.graph.findStartDestination().id) { inclusive = true }
                        launchSingleTop = true
                    }
                }
                VicuAppEvent.NavigateToOnboarding -> {
                    navController.navigate(VicuRoutes.ONBOARDING) {
                        popUpTo(navController.graph.findStartDestination().id) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.pageBackground),
    ) {
        NavHost(
            navController = navController,
            startDestination = startDestination,
            modifier = Modifier
                .fillMaxSize()
                .hazeSource(state = hazeState),
        ) {
            composable(VicuRoutes.ONBOARDING) {
                LoginScreen(
                    uiState = uiState,
                    resources = resources,
                    canNavigateBack = navController.previousBackStackEntry != null,
                    onBack = { navController.popBackStack() },
                    onEnvironmentSelected = viewModel::setEnvironment,
                    onContinueOAuth = {
                        viewModel.startOAuthLogin { url ->
                            AlpacaOAuthLauncher.launch(context, url)
                        }
                    },
                    onConnectDirectKey = viewModel::connectDirectApiKey,
                    onEnterDemo = viewModel::enterDemoMode,
                    onClearError = viewModel::clearAuthError,
                )
            }

            composable(VicuRoutes.HOME) {
                PortfolioHomeScreen(
                    uiState = uiState,
                    resources = resources,
                    onRefresh = viewModel::refreshPortfolio,
                    onOpenLogin = { navController.navigate(VicuRoutes.ONBOARDING) },
                    onEnterDemo = viewModel::enterDemoMode,
                )
            }

            composable(VicuRoutes.MARKETS) {
                MarketsPlaceholderScreen(resources = resources)
            }

            composable(VicuRoutes.ORDERS) {
                OrdersPlaceholderScreen(resources = resources)
            }

            composable(VicuRoutes.MORE) {
                MoreSettingsScreen(
                    uiState = uiState,
                    resources = resources,
                    onAppearanceChange = viewModel::setAppearanceMode,
                    onLanguageChange = viewModel::setAppLanguage,
                    onEnvironmentChange = viewModel::setEnvironment,
                    onOpenLogin = { navController.navigate(VicuRoutes.ONBOARDING) },
                    onSignOutConfirmed = { onDone ->
                        viewModel.signOutAndClearKeys(onComplete = onDone)
                    },
                )
            }
        }

        if (showBottomPillBar) {
            VicuGlassPillBar(
                hazeState = hazeState,
                glassEnabled = glassSupported,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 14.dp),
            ) {
                VicuTabItem.entries.forEach { tab ->
                    val isSelected = backStackEntry?.destination?.hierarchy?.any { it.route == tab.route } == true
                    val label = resources.getString(tab.titleRes)
                    val fg = if (isSelected) colors.actionPrimaryForeground else colors.textSecondary
                    val bg = if (isSelected) colors.actionPrimary else Color.Transparent

                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(bg)
                            .clickable(role = Role.Tab) {
                                navController.navigate(tab.route) {
                                    popUpTo(VicuRoutes.HOME) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                            .semantics { selected = isSelected }
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 11.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = label,
                            tint = fg,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = label,
                            style = typography.caption.copy(
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            ),
                            color = fg,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
