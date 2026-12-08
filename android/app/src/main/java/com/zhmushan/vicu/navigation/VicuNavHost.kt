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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import com.zhmushan.vicu.core.model.AlpacaOptionSnapshot
import com.zhmushan.vicu.core.model.BigDecimalMath
import com.zhmushan.vicu.core.model.LocalMarketIntelligenceEngine
import com.zhmushan.vicu.core.model.OptionContractDescriptor
import com.zhmushan.vicu.core.model.OrderSide
import com.zhmushan.vicu.core.model.PortfolioAIActionDestination
import com.zhmushan.vicu.core.model.StockInsightFetch
import com.zhmushan.vicu.feature.asset.AssetDetailScreen
import com.zhmushan.vicu.feature.home.AccountActivityScreen
import com.zhmushan.vicu.feature.home.AccountDetailScreen
import com.zhmushan.vicu.feature.home.PortfolioHomeScreen
import com.zhmushan.vicu.feature.intelligence.HomeAICopilotSheet
import com.zhmushan.vicu.feature.intelligence.MarketAICopilotSheet
import com.zhmushan.vicu.feature.intelligence.MarketPulseDetailScreen
import com.zhmushan.vicu.feature.intelligence.StockInsightDetailScreen
import com.zhmushan.vicu.feature.intelligence.ThemeBriefDetailScreen
import com.zhmushan.vicu.feature.markets.MarketDynamicsDetailScreen
import com.zhmushan.vicu.feature.markets.MarketTemperatureDetailScreen
import com.zhmushan.vicu.feature.markets.MarketsScreen
import com.zhmushan.vicu.feature.markets.ThemeDetailScreen
import com.zhmushan.vicu.feature.markets.ThemesDirectoryScreen
import com.zhmushan.vicu.feature.more.MoreSettingsScreen
import com.zhmushan.vicu.feature.notifications.NotificationSettingsScreen
import com.zhmushan.vicu.feature.onboarding.LoginScreen
import com.zhmushan.vicu.feature.options.AssetOptionsScreen
import com.zhmushan.vicu.feature.options.OptionDetailScreen
import com.zhmushan.vicu.feature.options.OptionTradeScreen
import com.zhmushan.vicu.feature.orders.OrderDetailScreen
import com.zhmushan.vicu.feature.orders.OrdersScreen
import com.zhmushan.vicu.feature.search.MarketSearchScreen
import com.zhmushan.vicu.feature.share.PositionsSharePayload
import com.zhmushan.vicu.feature.share.SharePosterRequest
import com.zhmushan.vicu.feature.share.SharePosterSheet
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
    const val MARKET_PULSE = "markets/pulse"
    const val MARKET_DYNAMICS = "markets/dynamics"
    const val THEMES_DIRECTORY = "themes"
    const val THEME_DETAIL = "themes/{slug}"
    const val THEME_BRIEF = "themes/{slug}/brief"
    const val SEARCH = "search"
    const val WATCHLISTS = "watchlists"
    const val ASSET_DETAIL = "asset/{symbol}"
    const val ASSET_OPTIONS = "asset/{symbol}/options?name={name}&spot={spot}"
    const val STOCK_INSIGHT = "asset/{symbol}/insight"
    const val OPTION_DETAIL = "option/{contractSymbol}?spot={spot}"
    const val OPTION_TRADE = "option/{contractSymbol}/trade/{side}?price={price}&spot={spot}"
    const val TRADE_TICKET = "trade/{symbol}/{side}?price={price}"
    const val ORDERS = "orders"
    const val ORDER_DETAIL = "order/{orderId}?cancel={cancel}"
    const val MORE = "more"
    const val NOTIFICATIONS_SETTINGS = "settings/notifications"

    fun themeDetailRoute(slug: String): String = "themes/${Uri.encode(slug)}"
    fun themeBriefRoute(slug: String): String = "themes/${Uri.encode(slug)}/brief"
    fun assetDetailRoute(symbol: String): String = "asset/${Uri.encode(symbol.trim().uppercase())}"
    fun stockInsightRoute(symbol: String): String = "asset/${Uri.encode(symbol.trim().uppercase())}/insight"
    fun assetOptionsRoute(symbol: String, name: String? = null, spot: String? = null): String {
        val base = "asset/${Uri.encode(symbol.trim().uppercase())}/options"
        val query = buildList {
            if (!name.isNullOrBlank()) add("name=${Uri.encode(name)}")
            if (!spot.isNullOrBlank()) add("spot=${Uri.encode(spot)}")
        }.joinToString("&")
        return if (query.isEmpty()) base else "$base?$query"
    }
    fun optionDetailRoute(contractSymbol: String, spot: String? = null): String {
        val base = "option/${Uri.encode(contractSymbol.trim().uppercase())}"
        return if (!spot.isNullOrBlank()) "$base?spot=${Uri.encode(spot)}" else base
    }
    fun optionTradeRoute(
        contractSymbol: String,
        side: String,
        price: String? = null,
        spot: String? = null,
    ): String {
        val base = "option/${Uri.encode(contractSymbol.trim().uppercase())}/trade/${Uri.encode(side.lowercase())}"
        val query = buildList {
            if (!price.isNullOrBlank()) add("price=${Uri.encode(price)}")
            if (!spot.isNullOrBlank()) add("spot=${Uri.encode(spot)}")
        }.joinToString("&")
        return if (query.isEmpty()) base else "$base?$query"
    }
    fun tradeTicketRoute(symbol: String, side: String, price: String? = null): String {
        val base = "trade/${Uri.encode(symbol.trim().uppercase())}/${Uri.encode(side.lowercase())}"
        return if (!price.isNullOrBlank()) "$base?price=${Uri.encode(price)}" else base
    }
    fun orderDetailRoute(orderId: String, armsCancellation: Boolean = false): String =
        "order/${Uri.encode(orderId)}?cancel=$armsCancellation"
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
    val isChineseLocale = remember(uiState.appLanguage, resources.configuration) {
        val tag = uiState.appLanguage.languageTag
            ?: resources.configuration.locales[0]?.toLanguageTag()
            ?: "en"
        tag.startsWith("zh", ignoreCase = true)
    }
    var showHomeCopilotSheet by remember { mutableStateOf(false) }
    var showMarketCopilotSheet by remember { mutableStateOf(false) }
    var marketCopilotFocusedSlug by remember { mutableStateOf<String?>(null) }
    var cachedOptionSnapshot by remember { mutableStateOf<AlpacaOptionSnapshot?>(null) }
    var activeShareRequest by remember { mutableStateOf<SharePosterRequest?>(null) }

    fun navigateAssetOrOption(rawSymbol: String) {
        val clean = rawSymbol.trim().uppercase()
        if (OptionContractDescriptor.isOccSymbol(clean)) {
            navController.navigate(VicuRoutes.optionDetailRoute(clean))
        } else {
            navController.navigate(VicuRoutes.assetDetailRoute(clean))
        }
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
                is VicuAppEvent.NavigateToOrderDetail -> {
                    navController.navigate(
                        VicuRoutes.orderDetailRoute(
                            orderId = event.orderId,
                            armsCancellation = event.armsCancellation,
                        ),
                    ) {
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
                    onOpenAssetDetail = { sym -> navigateAssetOrOption(sym) },
                    onSelectCategoryFilter = viewModel::setPositionCategoryFilter,
                    onSelectSortOrder = viewModel::setPositionSortOrder,
                    onOpenCopilot = { showHomeCopilotSheet = true },
                    onOpenPositionsShare = {
                        activeShareRequest = SharePosterRequest.Positions(
                            PositionsSharePayload(
                                positions = uiState.portfolio.positions,
                                account = uiState.portfolio.account,
                            ),
                        )
                    },
                    hideAmounts = uiState.hideAmounts,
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
                    isChineseLocale = isChineseLocale,
                    onOpenMarketPulse = { navController.navigate(VicuRoutes.MARKET_DYNAMICS) },
                    onOpenMarketCopilot = {
                        marketCopilotFocusedSlug = null
                        showMarketCopilotSheet = true
                    },
                    onOpenMarketDynamics = { navController.navigate(VicuRoutes.MARKET_DYNAMICS) },
                )
            }

            composable(VicuRoutes.MARKET_DYNAMICS) {
                MarketDynamicsDetailScreen(
                    marketsState = uiState.markets,
                    themesBySlug = themesState.catalog.associateBy { it.id },
                    quotesBySlug = themesState.quotesBySlug,
                    isChineseLocale = isChineseLocale,
                    resources = resources,
                    onRefreshAll = viewModel::refreshMarketDynamics,
                    onOpenThemeDetail = { slug -> navController.navigate(VicuRoutes.themeDetailRoute(slug)) },
                    onOpenAssetDetail = { sym -> navigateAssetOrOption(sym) },
                    onAskCopilot = {
                        marketCopilotFocusedSlug = null
                        showMarketCopilotSheet = true
                    },
                    onNavigateBack = { navController.popBackStack() },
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

            composable(VicuRoutes.MARKET_PULSE) {
                val pulseSnapshot = remember(
                    themesState.catalog,
                    themesState.quotesBySlug,
                    uiState.markets.indexQuotes,
                    uiState.markets.pulse,
                    isChineseLocale,
                ) {
                    LocalMarketIntelligenceEngine.buildPulse(
                        themes = themesState.catalog,
                        quotesBySlug = themesState.quotesBySlug,
                        indexQuotes = uiState.markets.indexQuotes,
                        cloudPulse = uiState.markets.pulse,
                        isChineseLocale = isChineseLocale,
                    )
                }
                MarketPulseDetailScreen(
                    pulse = uiState.markets.pulse,
                    snapshot = pulseSnapshot,
                    themesBySlug = themesState.catalog.associateBy { it.id },
                    isChineseLocale = isChineseLocale,
                    onRefresh = viewModel::refreshMarketPulseNow,
                    onOpenThemeDetail = { slug -> navController.navigate(VicuRoutes.themeDetailRoute(slug)) },
                    onOpenAssetDetail = { sym -> navigateAssetOrOption(sym) },
                    onAskCopilot = {
                        marketCopilotFocusedSlug = null
                        showMarketCopilotSheet = true
                    },
                    onNavigateBack = { navController.popBackStack() },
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
                    cloudThemeBrief = uiState.markets.themeBriefsBySlug[slug],
                    isChineseLocale = isChineseLocale,
                    onLoadThemeBrief = viewModel::loadThemeBrief,
                    onOpenThemeBrief = { targetSlug -> navController.navigate(VicuRoutes.themeBriefRoute(targetSlug)) },
                    onOpenMarketCopilot = {
                        marketCopilotFocusedSlug = slug
                        showMarketCopilotSheet = true
                    },
                    onOpenThemeShare = { payload ->
                        activeShareRequest = SharePosterRequest.Theme(payload)
                    },
                )
            }

            composable(
                route = VicuRoutes.THEME_BRIEF,
                arguments = listOf(navArgument("slug") { type = NavType.StringType }),
            ) { entry ->
                val slug = Uri.decode(entry.arguments?.getString("slug").orEmpty())
                val record = themesState.detailsBySlug[slug]
                val detail = record?.detail
                val fallbackTheme = themesState.catalog.firstOrNull { it.id == slug }
                val title = detail?.theme?.title
                    ?: fallbackTheme?.title
                    ?: slug
                val fallbackSnapshot = remember(detail, isChineseLocale) {
                    detail?.let { LocalMarketIntelligenceEngine.buildThemeBrief(it, isChineseLocale) }
                }
                ThemeBriefDetailScreen(
                    slug = slug,
                    themeTitle = title,
                    initialCloudBrief = uiState.markets.themeBriefsBySlug[slug],
                    fallbackSnapshot = fallbackSnapshot,
                    isChineseLocale = isChineseLocale,
                    onRefreshBrief = { targetSlug -> viewModel.fetchOrRefreshThemeBrief(targetSlug, forceRefresh = true) },
                    onAskCopilot = {
                        marketCopilotFocusedSlug = slug
                        showMarketCopilotSheet = true
                    },
                    onNavigateBack = { navController.popBackStack() },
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
                LaunchedEffect(store, rawSym, uiState.isDemoMode, uiState.activeAccountContext) {
                    store.loadInitial()
                    viewModel.loadOrPollStockInsight(rawSym)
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
                val assetState by store.state.collectAsStateWithLifecycle()
                val insightFetch = uiState.markets.stockInsightsBySymbol[rawSym] ?: StockInsightFetch.Unavailable
                val fifoSummary = remember(
                    rawSym,
                    uiState.portfolio.recentOrders,
                    uiState.markets.liveQuotesBySymbol[rawSym]?.effectivePrice,
                    position?.currentPriceDecimal,
                ) {
                    val refPrice = uiState.markets.liveQuotesBySymbol[rawSym]?.effectivePrice
                        ?: position?.currentPriceDecimal
                        ?: assetState.snapshot?.effectivePrice
                    viewModel.fifoSummaryForSymbol(rawSym, refPrice)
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
                    stockInsightFetch = insightFetch,
                    fifoSummary = fifoSummary,
                    hideAmounts = uiState.hideAmounts,
                    onOpenOptionsChain = { sym, name, spot ->
                        navController.navigate(
                            VicuRoutes.assetOptionsRoute(
                                symbol = sym,
                                name = name,
                                spot = spot?.stripTrailingZeros()?.toPlainString(),
                            ),
                        )
                    },
                    onOpenStockInsight = { sym ->
                        navController.navigate(VicuRoutes.stockInsightRoute(sym))
                    },
                    onOpenAssetShare = { payload ->
                        activeShareRequest = SharePosterRequest.Asset(payload)
                    },
                    onOpenPositionShare = { payload ->
                        activeShareRequest = SharePosterRequest.AssetPosition(payload)
                    },
                )
            }

            composable(
                route = VicuRoutes.STOCK_INSIGHT,
                arguments = listOf(navArgument("symbol") { type = NavType.StringType }),
            ) { entry ->
                val rawSym = Uri.decode(entry.arguments?.getString("symbol").orEmpty()).uppercase()
                val initialFetch = uiState.markets.stockInsightsBySymbol[rawSym] ?: StockInsightFetch.Unavailable
                StockInsightDetailScreen(
                    symbol = rawSym,
                    initialFetch = initialFetch,
                    isChineseLocale = isChineseLocale,
                    onRefresh = viewModel::refreshStockInsightNow,
                    onNavigateBack = { navController.popBackStack() },
                )
            }

            composable(
                route = VicuRoutes.ASSET_OPTIONS,
                arguments = listOf(
                    navArgument("symbol") { type = NavType.StringType },
                    navArgument("name") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    },
                    navArgument("spot") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    },
                ),
            ) { entry ->
                val rawSym = Uri.decode(entry.arguments?.getString("symbol").orEmpty()).uppercase()
                val displayName = entry.arguments?.getString("name")?.let(Uri::decode) ?: rawSym
                val spotPrice = entry.arguments?.getString("spot")?.let(Uri::decode)?.let { BigDecimalMath.parseFinite(it) }
                    ?: uiState.markets.liveQuotesBySymbol[rawSym]?.effectivePrice
                val optionsScope = rememberCoroutineScope()
                val optionsStore = remember(rawSym, uiState.isDemoMode, uiState.activeAccountContext) {
                    viewModel.createAssetOptionsStore(
                        symbol = rawSym,
                        displayName = displayName,
                        underlyingSpot = spotPrice,
                        scope = optionsScope,
                    )
                }
                AssetOptionsScreen(
                    store = optionsStore,
                    hasFloatingBottomBar = false,
                    onNavigateBack = { navController.popBackStack() },
                    onSelectContract = { row ->
                        cachedOptionSnapshot = row.snapshot
                        navController.navigate(
                            VicuRoutes.optionDetailRoute(
                                contractSymbol = row.snapshot.contractSymbol,
                                spot = spotPrice?.stripTrailingZeros()?.toPlainString(),
                            ),
                        )
                    },
                )
            }

            composable(
                route = VicuRoutes.OPTION_DETAIL,
                arguments = listOf(
                    navArgument("contractSymbol") { type = NavType.StringType },
                    navArgument("spot") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    },
                ),
            ) { entry ->
                val contractSym = Uri.decode(entry.arguments?.getString("contractSymbol").orEmpty()).uppercase()
                val desc = remember(contractSym) { OptionContractDescriptor.parse(contractSym) }
                val spotPrice = entry.arguments?.getString("spot")?.let(Uri::decode)?.let { BigDecimalMath.parseFinite(it) }
                    ?: uiState.markets.liveQuotesBySymbol[desc.underlyingSymbol]?.effectivePrice
                    ?: uiState.portfolio.positions.firstOrNull {
                        it.symbol.equals(desc.underlyingSymbol, ignoreCase = true)
                    }?.currentPriceDecimal
                val detailScope = rememberCoroutineScope()
                val initialSnap = cachedOptionSnapshot?.takeIf { it.contractSymbol.equals(contractSym, ignoreCase = true) }
                val detailStore = remember(contractSym, uiState.isDemoMode, uiState.activeAccountContext) {
                    viewModel.createOptionDetailStore(
                        contractSymbol = contractSym,
                        underlyingSpot = spotPrice,
                        initialSnapshot = initialSnap,
                        scope = detailScope,
                    )
                }
                OptionDetailScreen(
                    store = detailStore,
                    onNavigateBack = { navController.popBackStack() },
                    onOpenTrade = { occ, side, limitPrice, snap ->
                        cachedOptionSnapshot = snap
                        navController.navigate(
                            VicuRoutes.optionTradeRoute(
                                contractSymbol = occ,
                                side = side.rawValue,
                                price = limitPrice?.stripTrailingZeros()?.toPlainString(),
                                spot = spotPrice?.stripTrailingZeros()?.toPlainString(),
                            ),
                        )
                    },
                )
            }

            composable(
                route = VicuRoutes.OPTION_TRADE,
                arguments = listOf(
                    navArgument("contractSymbol") { type = NavType.StringType },
                    navArgument("side") { type = NavType.StringType },
                    navArgument("price") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    },
                    navArgument("spot") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    },
                ),
            ) { entry ->
                val contractSym = Uri.decode(entry.arguments?.getString("contractSymbol").orEmpty()).uppercase()
                val rawSide = Uri.decode(entry.arguments?.getString("side").orEmpty()).lowercase()
                val initialSide = if (rawSide.equals("sell", ignoreCase = true)) OrderSide.SELL else OrderSide.BUY
                val seedPrice = entry.arguments?.getString("price")?.let(Uri::decode)?.let { BigDecimalMath.parseFinite(it) }
                val spotPrice = entry.arguments?.getString("spot")?.let(Uri::decode)?.let { BigDecimalMath.parseFinite(it) }
                val tradeScope = rememberCoroutineScope()
                val initialSnap = cachedOptionSnapshot?.takeIf { it.contractSymbol.equals(contractSym, ignoreCase = true) }
                val tradeStore = remember(
                    contractSym,
                    initialSide,
                    uiState.isDemoMode,
                    uiState.activeAccountContext,
                ) {
                    viewModel.createOptionTradeStore(
                        contractSymbol = contractSym,
                        initialSide = initialSide,
                        initialLimitPrice = seedPrice,
                        underlyingSpot = spotPrice,
                        initialSnapshot = initialSnap,
                        resources = resources,
                        scope = tradeScope,
                    )
                }
                OptionTradeScreen(
                    store = tradeStore,
                    onNavigateBack = { navController.popBackStack() },
                    onOrderSubmitted = { orderId ->
                        navController.navigate(VicuRoutes.orderDetailRoute(orderId)) {
                            popUpTo(VicuRoutes.OPTION_TRADE) { inclusive = true }
                        }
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
                arguments = listOf(
                    navArgument("orderId") { type = NavType.StringType },
                    navArgument("cancel") {
                        type = NavType.BoolType
                        defaultValue = false
                    },
                ),
            ) { entry ->
                val orderId = Uri.decode(entry.arguments?.getString("orderId").orEmpty())
                val armsCancellation = entry.arguments?.getBoolean("cancel") == true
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
                    onOpenAssetDetail = { sym -> navigateAssetOrOption(sym) },
                    onBack = { navController.popBackStack() },
                    positions = uiState.portfolio.positions,
                    armsCancellation = armsCancellation,
                )
            }

            composable(VicuRoutes.MORE) {
                MoreSettingsScreen(
                    uiState = uiState,
                    resources = resources,
                    onAppearanceChange = viewModel::setAppearanceMode,
                    onLanguageChange = viewModel::setAppLanguage,
                    onEnvironmentChange = viewModel::setEnvironment,
                    onOpenNotifications = { navController.navigate(VicuRoutes.NOTIFICATIONS_SETTINGS) },
                    onHideAmountsChange = viewModel::setHideAmounts,
                    onFractionalSharesChange = viewModel::setAllowsFractionalShares,
                    onShowsChartTradeMarkersChange = viewModel::setShowsChartTradeMarkers,
                    onMarketDataSourceChange = viewModel::setMarketDataSourcePreference,
                    onClearCache = { onDone -> viewModel.clearLocalCache(onComplete = onDone) },
                    onOpenLogin = { navController.navigate(VicuRoutes.ONBOARDING) },
                    onSignOutConfirmed = { onDone ->
                        viewModel.signOutAndClearKeys(onComplete = onDone)
                    },
                )
            }

            composable(VicuRoutes.NOTIFICATIONS_SETTINGS) {
                NotificationSettingsScreen(
                    preferences = uiState.notificationPreferences,
                    liveSettings = uiState.liveActivitySettings,
                    isChineseLocale = isChineseLocale,
                    hasSystemPermission = viewModel::hasNotificationPermission,
                    resources = resources,
                    onUpdatePreferences = viewModel::setNotificationPreferences,
                    onUpdateLiveSettings = viewModel::setLiveActivitySettings,
                    onSendTestNotification = viewModel::sendTestNotification,
                    onBack = { navController.popBackStack() },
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

        if (showHomeCopilotSheet) {
            val snapshot = remember(
                uiState.portfolio.account,
                uiState.portfolio.positions,
                uiState.portfolio.recentOrders,
                isChineseLocale,
            ) {
                viewModel.buildPortfolioIntelligenceSnapshot(isChineseLocale)
            }
            HomeAICopilotSheet(
                account = uiState.portfolio.account,
                positions = uiState.portfolio.positions,
                orders = uiState.portfolio.recentOrders,
                snapshot = snapshot,
                isChineseLocale = isChineseLocale,
                onNavigateDestination = { dest ->
                    when (dest) {
                        is PortfolioAIActionDestination.Position -> navigateAssetOrOption(dest.symbol)
                        is PortfolioAIActionDestination.Asset -> navigateAssetOrOption(dest.symbol)
                        is PortfolioAIActionDestination.Trade -> navController.navigate(
                            VicuRoutes.tradeTicketRoute(dest.symbol, dest.side.rawValue),
                        )
                        is PortfolioAIActionDestination.CloseOption -> navController.navigate(
                            VicuRoutes.optionTradeRoute(dest.symbol, dest.intent.side.rawValue),
                        )
                        PortfolioAIActionDestination.Account -> navController.navigate(VicuRoutes.ACCOUNT_DETAIL)
                        PortfolioAIActionDestination.Orders -> navController.navigate(VicuRoutes.ORDERS)
                        PortfolioAIActionDestination.Positions,
                        is PortfolioAIActionDestination.Copilot -> Unit
                    }
                },
                onDismiss = { showHomeCopilotSheet = false },
            )
        }

        if (showMarketCopilotSheet) {
            val pulseSnapshot = remember(
                themesState.catalog,
                themesState.quotesBySlug,
                uiState.markets.indexQuotes,
                uiState.markets.pulse,
                isChineseLocale,
            ) {
                LocalMarketIntelligenceEngine.buildPulse(
                    themes = themesState.catalog,
                    quotesBySlug = themesState.quotesBySlug,
                    indexQuotes = uiState.markets.indexQuotes,
                    cloudPulse = uiState.markets.pulse,
                    isChineseLocale = isChineseLocale,
                )
            }
            val focusedTheme = marketCopilotFocusedSlug?.let { themesState.detailsBySlug[it]?.detail }
            MarketAICopilotSheet(
                pulseSnapshot = pulseSnapshot,
                themes = themesState.catalog,
                quotesBySlug = themesState.quotesBySlug,
                indexQuotes = uiState.markets.indexQuotes,
                positions = uiState.portfolio.positions,
                detailsBySlug = themesState.detailsBySlug,
                initialBriefsBySlug = uiState.markets.themeBriefsBySlug,
                focusedTheme = focusedTheme,
                isChineseLocale = isChineseLocale,
                onFetchThemeBrief = { slug -> viewModel.fetchOrRefreshThemeBrief(slug, forceRefresh = false) },
                onOpenThemeDetail = { slug -> navController.navigate(VicuRoutes.themeDetailRoute(slug)) },
                onOpenAssetDetail = { sym -> navigateAssetOrOption(sym) },
                onDismiss = { showMarketCopilotSheet = false },
            )
        }

        activeShareRequest?.let { req ->
            SharePosterSheet(
                request = req,
                initialIsDark = colors.isDark,
                initialHideAmounts = uiState.hideAmounts,
                isChineseLocale = isChineseLocale,
                resources = resources,
                onHideAmountsChanged = viewModel::setHideAmounts,
                onDismiss = { activeShareRequest = null },
            )
        }
    }
}
