package com.zhmushan.vicu.navigation

import android.content.res.Resources
import android.net.Uri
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.zhmushan.vicu.AlpacaOAuthLauncher
import com.zhmushan.vicu.R
import com.zhmushan.vicu.VicuAppEvent
import com.zhmushan.vicu.VicuAppUiState
import com.zhmushan.vicu.VicuAppViewModel
import com.zhmushan.vicu.core.designsystem.VicuGlassPillBar
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.designsystem.rememberVicuGlassSupported
import com.zhmushan.vicu.core.model.BigDecimalMath
import com.zhmushan.vicu.core.model.OrderSide
import com.zhmushan.vicu.feature.asset.AssetDetailScreen
import com.zhmushan.vicu.feature.home.AccountActivityScreen
import com.zhmushan.vicu.feature.home.AccountDetailScreen
import com.zhmushan.vicu.feature.home.PortfolioHomeScreen
import com.zhmushan.vicu.feature.markets.MarketTemperatureDetailScreen
import com.zhmushan.vicu.feature.markets.MarketsScreen
import com.zhmushan.vicu.feature.markets.ThemeDetailScreen
import com.zhmushan.vicu.feature.markets.ThemesDirectoryScreen
import com.zhmushan.vicu.feature.more.MoreSettingsScreen
import com.zhmushan.vicu.feature.onboarding.LoginScreen
import com.zhmushan.vicu.feature.orders.OrderDetailScreen
import com.zhmushan.vicu.feature.orders.OrdersScreen
import com.zhmushan.vicu.feature.search.MarketSearchScreen
import com.zhmushan.vicu.feature.trade.TradeScreen
import com.zhmushan.vicu.feature.watchlists.WatchlistsScreen
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

object VicuRoutes {
    const val ONBOARDING = "onboarding"
    const val HOME = "home"
    const val ACCOUNT_DETAIL = "account_detail"
    const val ACCOUNT_ACTIVITY = "account_activity"
    const val MARKETS = "markets"
    const val MARKET_TEMPERATURE = "markets/temperature"
    const val THEMES_DIRECTORY = "themes"
    const val THEME_DETAIL = "themes/{slug}"
    const val SEARCH = "search"
    const val WATCHLISTS = "watchlists"
    const val ASSET_DETAIL = "asset/{symbol}"
    const val TRADE_TICKET = "trade/{symbol}/{side}?price={price}"
    const val ORDERS = "orders"
    const val ORDER_DETAIL = "order/{orderId}"
    const val MORE = "more"

    fun themeDetailRoute(slug: String): String = "themes/${Uri.encode(slug)}"
    fun assetDetailRoute(symbol: String): String = "asset/${Uri.encode(symbol.trim().uppercase())}"
    fun tradeTicketRoute(symbol: String, side: String, price: String? = null): String {
        val base = "trade/${Uri.encode(symbol.trim().uppercase())}/${Uri.encode(side.lowercase())}"
        return if (!price.isNullOrBlank()) "$base?price=${Uri.encode(price)}" else base
    }
    fun orderDetailRoute(orderId: String): String = "order/${Uri.encode(orderId)}"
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

    val themesState by viewModel.themesState.collectAsStateWithLifecycle()
    val searchState by viewModel.searchState.collectAsStateWithLifecycle()
    val watchlistsState by viewModel.watchlistsState.collectAsStateWithLifecycle()

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showBottomPillBar = currentRoute in VicuTabItem.entries.map { it.route }

    val heldSymbols = remember(uiState.portfolio.positions) {
        uiState.portfolio.positions.mapTo(HashSet()) { it.symbol.uppercase() }
    }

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
                    watchlistsState = watchlistsState,
                    resources = resources,
                    onRefresh = viewModel::refreshPortfolio,
                    onOpenLogin = { navController.navigate(VicuRoutes.ONBOARDING) },
                    onEnterDemo = viewModel::enterDemoMode,
                    onOpenAccountDetail = { navController.navigate(VicuRoutes.ACCOUNT_DETAIL) },
                    onOpenWatchlists = { navController.navigate(VicuRoutes.WATCHLISTS) },
                    onOpenOrders = {
                        navController.navigate(VicuRoutes.ORDERS) {
                            popUpTo(VicuRoutes.HOME) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onOpenOrder = { orderId ->
                        navController.navigate(VicuRoutes.orderDetailRoute(orderId))
                    },
                    onOpenAssetDetail = { sym ->
                        navController.navigate(VicuRoutes.assetDetailRoute(sym))
                    },
                    onSelectCategoryFilter = viewModel::setPositionCategoryFilter,
                    onSelectSortOrder = viewModel::setPositionSortOrder,
                )
            }

            composable(VicuRoutes.ACCOUNT_DETAIL) {
                AccountDetailScreen(
                    uiState = uiState,
                    resources = resources,
                    onBack = { navController.popBackStack() },
                    onOpenActivity = { navController.navigate(VicuRoutes.ACCOUNT_ACTIVITY) },
                )
            }

            composable(VicuRoutes.ACCOUNT_ACTIVITY) {
                AccountActivityScreen(
                    activityState = uiState.accountActivity,
                    resources = resources,
                    onBack = { navController.popBackStack() },
                    onLoadFilter = viewModel::loadAccountActivities,
                    onLoadMore = viewModel::loadMoreAccountActivities,
                )
            }

            composable(VicuRoutes.MARKETS) {
                MarketsScreen(
                    uiState = uiState,
                    themesState = themesState,
                    watchlistsState = watchlistsState,
                    resources = resources,
                    onRefresh = viewModel::refreshMarkets,
                    onSelectSegment = viewModel::setMarketsSegment,
                    onSelectThemeSort = viewModel::setThemesSortOrder,
                    onSelectWatchlist = viewModel::selectWatchlist,
                    onOpenSearch = { navController.navigate(VicuRoutes.SEARCH) },
                    onOpenTemperatureDetail = { navController.navigate(VicuRoutes.MARKET_TEMPERATURE) },
                    onOpenThemesDirectory = { navController.navigate(VicuRoutes.THEMES_DIRECTORY) },
                    onOpenThemeDetail = { slug -> navController.navigate(VicuRoutes.themeDetailRoute(slug)) },
                    onOpenWatchlists = { navController.navigate(VicuRoutes.WATCHLISTS) },
                    onOpenAssetDetail = { sym -> navController.navigate(VicuRoutes.assetDetailRoute(sym)) },
                )
            }

            composable(VicuRoutes.MARKET_TEMPERATURE) {
                MarketTemperatureDetailScreen(
                    marketsState = uiState.markets,
                    resources = resources,
                    onBack = { navController.popBackStack() },
                    onRefresh = viewModel::refreshMarketTemperature,
                )
            }

            composable(VicuRoutes.THEMES_DIRECTORY) {
                ThemesDirectoryScreen(
                    themesState = themesState,
                    heldSymbols = heldSymbols,
                    resources = resources,
                    onBack = { navController.popBackStack() },
                    onSelectSort = viewModel::setThemesSortOrder,
                    onOpenThemeDetail = { slug -> navController.navigate(VicuRoutes.themeDetailRoute(slug)) },
                )
            }

            composable(
                route = VicuRoutes.THEME_DETAIL,
                arguments = listOf(navArgument("slug") { type = NavType.StringType }),
            ) { entry ->
                val slug = Uri.decode(entry.arguments?.getString("slug").orEmpty())
                ThemeDetailScreen(
                    slug = slug,
                    themesState = themesState,
                    heldSymbols = heldSymbols,
                    isDemoMode = uiState.isDemoMode,
                    streamState = uiState.markets.streamState,
                    resources = resources,
                    onOpenDetail = viewModel::openThemeDetail,
                    onCloseDetail = viewModel::closeThemeDetail,
                    onSelectMemberSort = viewModel::setThemeMemberSortOrder,
                    onBack = { navController.popBackStack() },
                    onOpenAssetDetail = { sym -> navController.navigate(VicuRoutes.assetDetailRoute(sym)) },
                )
            }

            composable(VicuRoutes.SEARCH) {
                MarketSearchScreen(
                    searchState = searchState,
                    marketsState = uiState.markets,
                    heldSymbols = heldSymbols,
                    favoriteSymbols = watchlistsState.favoriteSymbols,
                    resources = resources,
                    onQueryChange = viewModel::setSearchQuery,
                    onScopeChange = viewModel::setSearchScope,
                    onRetryRemote = viewModel::retryRemoteSearch,
                    onClearRecent = viewModel::clearRecentSearches,
                    onToggleFavorite = viewModel::toggleFavoriteSymbol,
                    onSelectAsset = { sym ->
                        viewModel.recordRecentSearch(sym)
                        navController.navigate(VicuRoutes.assetDetailRoute(sym))
                    },
                    onSelectTheme = { slug ->
                        navController.navigate(VicuRoutes.themeDetailRoute(slug))
                    },
                    onBack = { navController.popBackStack() },
                )
            }

            composable(VicuRoutes.WATCHLISTS) {
                WatchlistsScreen(
                    watchlistsState = watchlistsState,
                    heldSymbols = uiState.portfolio.positions.map { it.symbol.uppercase() }.distinct(),
                    suggestedSymbols = uiState.markets.overview?.mostActivesByTrades?.map { it.symbol }.orEmpty(),
                    resources = resources,
                    onBack = { navController.popBackStack() },
                    onRefresh = viewModel::refreshWatchlists,
                    onSelectWatchlist = viewModel::selectWatchlist,
                    onSelectSortOrder = viewModel::setWatchlistSortOrder,
                    onToggleChangeDisplay = viewModel::toggleWatchlistChangeDisplay,
                    onCreateWatchlist = viewModel::createWatchlist,
                    onRenameWatchlist = viewModel::renameWatchlist,
                    onDeleteWatchlist = viewModel::deleteWatchlist,
                    onAddSymbols = viewModel::addSymbolsToWatchlist,
                    onRemoveSymbol = viewModel::removeSymbolFromWatchlist,
                    onMoveSymbol = viewModel::moveWatchlistSymbol,
                    onOpenAssetDetail = { sym -> navController.navigate(VicuRoutes.assetDetailRoute(sym)) },
                )
            }

            composable(
                route = VicuRoutes.ASSET_DETAIL,
                arguments = listOf(navArgument("symbol") { type = NavType.StringType }),
            ) { entry ->
                val rawSym = Uri.decode(entry.arguments?.getString("symbol").orEmpty()).uppercase()
                val position = uiState.portfolio.positions.firstOrNull { it.symbol.equals(rawSym, ignoreCase = true) }
                val isChineseLocale = remember(uiState.appLanguage, resources.configuration) {
                    val tag = uiState.appLanguage.languageTag
                        ?: resources.configuration.locales[0]?.toLanguageTag()
                        ?: "en"
                    tag.startsWith("zh", ignoreCase = true)
                }
                val assetScope = rememberCoroutineScope()
                val store = remember(rawSym, uiState.isDemoMode, uiState.activeAccountContext, isChineseLocale) {
                    viewModel.createAssetDetailStore(
                        symbol = rawSym,
                        scope = assetScope,
                        isChineseLocale = isChineseLocale,
                    )
                }
                LaunchedEffect(store) {
                    store.loadInitial()
                }
                LaunchedEffect(store, position) {
                    store.updatePosition(position)
                }
                DisposableEffect(rawSym, uiState.isDemoMode, uiState.activeAccountContext) {
                    viewModel.subscribeAssetDetailStream(rawSym)
                    onDispose {
                        viewModel.unsubscribeAssetDetailStream(rawSym)
                    }
                }
                AssetDetailScreen(
                    store = store,
                    isFavorite = rawSym in watchlistsState.favoriteSymbols,
                    isChineseLocale = isChineseLocale,
                    resources = resources,
                    onToggleFavorite = { viewModel.toggleFavoriteSymbol(rawSym) },
                    onBack = { navController.popBackStack() },
                    onOpenTrade = { sym, side, lastPrice ->
                        navController.navigate(
                            VicuRoutes.tradeTicketRoute(sym, side, lastPrice?.stripTrailingZeros()?.toPlainString()),
                        )
                    },
                )
            }

            composable(
                route = VicuRoutes.TRADE_TICKET,
                arguments = listOf(
                    navArgument("symbol") { type = NavType.StringType },
                    navArgument("side") { type = NavType.StringType },
                    navArgument("price") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    },
                ),
            ) { entry ->
                val rawSym = Uri.decode(entry.arguments?.getString("symbol").orEmpty()).uppercase()
                val rawSide = Uri.decode(entry.arguments?.getString("side").orEmpty()).lowercase()
                val rawPrice = entry.arguments?.getString("price")?.let(Uri::decode)
                val initialSide = if (rawSide.equals("sell", ignoreCase = true)) OrderSide.SELL else OrderSide.BUY
                val seedPrice = rawPrice?.let { BigDecimalMath.parseFinite(it) }
                val tradeScope = rememberCoroutineScope()
                val store = remember(
                    rawSym,
                    initialSide,
                    uiState.isDemoMode,
                    uiState.activeAccountContext,
                ) {
                    viewModel.createTradeStore(
                        symbol = rawSym,
                        initialSide = initialSide,
                        seedPrice = seedPrice,
                        scope = tradeScope,
                    )
                }
                LaunchedEffect(store, uiState.allowsFractionalShares) {
                    store.updateAllowsFractionalShares(uiState.allowsFractionalShares)
                }
                TradeScreen(
                    store = store,
                    resources = resources,
                    onSubscribeStream = viewModel::subscribeAssetDetailStream,
                    onUnsubscribeStream = viewModel::unsubscribeAssetDetailStream,
                    onBack = { navController.popBackStack() },
                    onOrderSubmitted = { orderId ->
                        navController.navigate(VicuRoutes.orderDetailRoute(orderId)) {
                            popUpTo(VicuRoutes.TRADE_TICKET) { inclusive = true }
                        }
                    },
                )
            }

            composable(VicuRoutes.ORDERS) {
                OrdersScreen(
                    portfolio = uiState.portfolio,
                    tradeUpdateStatus = uiState.tradeUpdateStatus,
                    liveQuotesBySymbol = uiState.markets.liveQuotesBySymbol,
                    isDemoMode = uiState.isDemoMode,
                    hazeState = hazeState,
                    resources = resources,
                    onRefresh = viewModel::refreshPortfolio,
                    onOpenOrderDetail = { orderId ->
                        navController.navigate(VicuRoutes.orderDetailRoute(orderId))
                    },
                    onReplaceOrder = viewModel::replaceOrder,
                    onCancelOrder = viewModel::cancelOrder,
                )
            }

            composable(
                route = VicuRoutes.ORDER_DETAIL,
                arguments = listOf(navArgument("orderId") { type = NavType.StringType }),
            ) { entry ->
                val orderId = Uri.decode(entry.arguments?.getString("orderId").orEmpty())
                val cachedOrder = uiState.portfolio.recentOrders.firstOrNull { it.id == orderId }
                OrderDetailScreen(
                    orderId = orderId,
                    cachedOrder = cachedOrder,
                    liveQuotesBySymbol = uiState.markets.liveQuotesBySymbol,
                    isDemoMode = uiState.isDemoMode,
                    resources = resources,
                    onFetchOrder = viewModel::fetchOrderDetail,
                    onFetchSymbolOrders = viewModel::fetchSymbolOrders,
                    onReplaceOrder = viewModel::replaceOrder,
                    onCancelOrder = viewModel::cancelOrder,
                    onOpenOrderDetail = { nextOrderId ->
                        navController.navigate(VicuRoutes.orderDetailRoute(nextOrderId))
                    },
                    onOpenAssetDetail = { sym ->
                        navController.navigate(VicuRoutes.assetDetailRoute(sym))
                    },
                    onBack = { navController.popBackStack() },
                )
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
                    val unselectedFg = if (colors.isDark) colors.textSecondary else colors.textPrimary.copy(alpha = 0.72f)
                    val fg = if (isSelected) colors.actionPrimaryForeground else unselectedFg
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
