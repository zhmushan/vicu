package com.zhmushan.vicu

import android.content.res.Resources
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.zhmushan.vicu.core.model.AccountActivityKind
import com.zhmushan.vicu.core.model.AccountConnectionModeKind
import com.zhmushan.vicu.core.model.AccountContextResolver
import com.zhmushan.vicu.core.model.ActiveAccountContext
import com.zhmushan.vicu.core.model.AlpacaAccount
import com.zhmushan.vicu.core.model.AlpacaAccountActivity
import com.zhmushan.vicu.core.model.AlpacaAsset
import com.zhmushan.vicu.core.model.AlpacaCredentials
import com.zhmushan.vicu.core.model.AlpacaDateParser
import com.zhmushan.vicu.core.model.AlpacaMarketDataFeed
import com.zhmushan.vicu.core.model.AlpacaOptionSnapshot
import com.zhmushan.vicu.core.model.AlpacaOrder
import com.zhmushan.vicu.core.model.AlpacaPosition
import com.zhmushan.vicu.core.model.AlpacaReplaceOrderRequest
import com.zhmushan.vicu.core.model.AlpacaTradeUpdateEvent
import com.zhmushan.vicu.core.model.AlpacaTradeUpdateType
import com.zhmushan.vicu.core.model.AppAppearanceMode
import com.zhmushan.vicu.core.model.AppLanguage
import com.zhmushan.vicu.core.model.AppNotificationPreferences
import com.zhmushan.vicu.core.model.AssetRealtimeConnectionStatus
import com.zhmushan.vicu.core.model.BigDecimalMath
import com.zhmushan.vicu.core.model.BrokerExecutionRoute
import com.zhmushan.vicu.core.model.BrokerMarketSchedule
import com.zhmushan.vicu.core.model.CloudMarketPulse
import com.zhmushan.vicu.core.model.CloudMarketTemperature
import com.zhmushan.vicu.core.model.CloudThemeBrief
import com.zhmushan.vicu.core.model.FifoPerformanceEngine
import com.zhmushan.vicu.core.model.HomePositionSortOrder
import com.zhmushan.vicu.core.model.InvestmentThemeSort
import com.zhmushan.vicu.core.model.LiveActivitySettings
import com.zhmushan.vicu.core.model.LocalPortfolioIntelligenceEngine
import com.zhmushan.vicu.core.model.MarketDataSourcePreference
import com.zhmushan.vicu.core.model.MarketIndexQuote
import com.zhmushan.vicu.core.model.MarketOverview
import com.zhmushan.vicu.core.model.MarketSearchScope
import com.zhmushan.vicu.core.model.MarketSessionSchedule
import com.zhmushan.vicu.core.model.MarketSessionSnapshot
import com.zhmushan.vicu.core.model.OrderDraft
import com.zhmushan.vicu.core.model.OrderSide
import com.zhmushan.vicu.core.model.OrderType
import com.zhmushan.vicu.core.model.PortfolioIntelligenceSnapshot
import com.zhmushan.vicu.core.model.PositionAssetCategory
import com.zhmushan.vicu.core.model.StockInsightFetch
import com.zhmushan.vicu.core.model.SymbolFifoSummary
import com.zhmushan.vicu.core.model.ThemeMemberSort
import com.zhmushan.vicu.core.model.TradeEnvironment
import com.zhmushan.vicu.core.model.VicuDeepLink
import com.zhmushan.vicu.core.model.VicuDeepLinkDestination
import com.zhmushan.vicu.core.model.VicuLiveQuoteUpdate
import com.zhmushan.vicu.core.model.VicuSession
import com.zhmushan.vicu.core.model.WatchlistSortOrder
import com.zhmushan.vicu.core.network.alpaca.AlpacaService
import com.zhmushan.vicu.core.network.auth.AlpacaOAuthCallbackParser
import com.zhmushan.vicu.core.network.auth.AlpacaOAuthWebResult
import com.zhmushan.vicu.core.network.broker.AssetDetailGateway
import com.zhmushan.vicu.core.network.broker.BrokerGateway
import com.zhmushan.vicu.core.network.broker.DefaultOptionsGateway
import com.zhmushan.vicu.core.network.broker.MarketIntelligenceRepository
import com.zhmushan.vicu.core.network.broker.MarketsGateway
import com.zhmushan.vicu.core.network.broker.OptionsGateway
import com.zhmushan.vicu.core.network.broker.RealtimeEventCoordinator
import com.zhmushan.vicu.core.network.broker.WatchlistsGateway
import com.zhmushan.vicu.core.network.vicuserver.BrokerError
import com.zhmushan.vicu.core.network.vicuserver.VicuAuthService
import com.zhmushan.vicu.core.network.vicuserver.VicuMarketService
import com.zhmushan.vicu.core.network.vicuserver.VicuMarketStreamState
import com.zhmushan.vicu.core.network.vicuserver.VicuSessionCoordinator
import com.zhmushan.vicu.core.storage.AppPreferencesStore
import com.zhmushan.vicu.core.storage.CredentialStore
import com.zhmushan.vicu.core.storage.DeviceKeyHardwareBacking
import com.zhmushan.vicu.core.storage.DeviceKeyStoreContract
import com.zhmushan.vicu.core.storage.VicuSessionStore
import com.zhmushan.vicu.core.storage.cache.MarketCacheStore
import com.zhmushan.vicu.core.storage.cache.OptionDataCacheStore
import com.zhmushan.vicu.core.storage.cache.PortfolioCacheStore
import com.zhmushan.vicu.core.storage.cache.WatchlistCacheStore
import com.zhmushan.vicu.feature.asset.store.AssetDetailStore
import com.zhmushan.vicu.feature.asset.store.DemoAssetDetailDataSource
import com.zhmushan.vicu.feature.asset.store.DemoAssetDetailFixture
import com.zhmushan.vicu.feature.asset.store.LiveAssetDetailDataSource
import com.zhmushan.vicu.feature.notifications.AndroidOrderNotificationManager
import com.zhmushan.vicu.feature.options.AssetOptionsStore
import com.zhmushan.vicu.feature.options.DemoAssetOptionsDataSource
import com.zhmushan.vicu.feature.options.DemoOptionDetailDataSource
import com.zhmushan.vicu.feature.options.LiveAssetOptionsDataSource
import com.zhmushan.vicu.feature.options.LiveOptionDetailDataSource
import com.zhmushan.vicu.feature.options.OptionDetailStore
import com.zhmushan.vicu.feature.options.OptionTradeStore
import com.zhmushan.vicu.feature.trade.TradeContext
import com.zhmushan.vicu.feature.trade.TradeDataSource
import com.zhmushan.vicu.feature.trade.TradeSeedContext
import com.zhmushan.vicu.feature.trade.TradeStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.math.BigDecimal
import java.util.Locale

enum class MarketsSegment(val rawValue: String) {
    DISCOVER("discover"),
    WATCHLIST("watchlist"),
    ;

    companion object {
        fun fromRaw(raw: String): MarketsSegment =
            entries.firstOrNull { it.rawValue == raw } ?: DISCOVER
    }
}

data class PortfolioUiState(
    val account: AlpacaAccount? = null,
    val positions: List<AlpacaPosition> = emptyList(),
    val recentOrders: List<AlpacaOrder> = emptyList(),
    val positionCategoryFilter: PositionAssetCategory? = null,
    val positionSortOrder: HomePositionSortOrder = HomePositionSortOrder.DEFAULT,
    val isLoadingInitial: Boolean = false,
    val isRefreshing: Boolean = false,
    val isFromCache: Boolean = false,
    val cachedAtEpochMs: Long? = null,
    val errorMessage: String? = null,
)

data class AccountActivityUiState(
    val items: List<AlpacaAccountActivity> = emptyList(),
    val filterKind: AccountActivityKind = AccountActivityKind.ALL,
    val nextPageToken: String? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val isUnsupported: Boolean = false,
    val errorMessage: String? = null,
)

data class MarketsUiState(
    val segment: MarketsSegment = MarketsSegment.DISCOVER,
    val marketSchedule: BrokerMarketSchedule? = null,
    val sessionSnapshot: MarketSessionSnapshot? = null,
    val indexQuotes: List<MarketIndexQuote> = emptyList(),
    val overview: MarketOverview? = null,
    val temperature: CloudMarketTemperature? = null,
    val pulse: CloudMarketPulse? = null,
    val themeBriefsBySlug: Map<String, CloudThemeBrief> = emptyMap(),
    val stockInsightsBySymbol: Map<String, StockInsightFetch> = emptyMap(),
    val liveQuotesBySymbol: Map<String, VicuLiveQuoteUpdate> = emptyMap(),
    val streamState: VicuMarketStreamState = VicuMarketStreamState.DISCONNECTED,
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val isLoadingTemperature: Boolean = false,
    val isFromCache: Boolean = false,
    val errorMessage: String? = null,
    val temperatureErrorMessage: String? = null,
)

data class VicuAppUiState(
    val appearanceMode: AppAppearanceMode = AppAppearanceMode.SYSTEM,
    val appLanguage: AppLanguage = AppLanguage.SYSTEM,
    val environment: TradeEnvironment = TradeEnvironment.PAPER,
    val activeAccountContext: ActiveAccountContext? = null,
    val vicuSession: VicuSession? = null,
    val directCredentials: AlpacaCredentials? = null,
    val isDemoMode: Boolean = false,
    val isOAuthAuthorizing: Boolean = false,
    val isConnectingDirect: Boolean = false,
    val isSigningOut: Boolean = false,
    val pendingOAuthState: String? = null,
    val showOAuthRetryHint: Boolean = false,
    val authErrorMessage: String? = null,
    val lastDeepLinkUri: String? = null,
    val hardwareBacking: DeviceKeyHardwareBacking = DeviceKeyHardwareBacking.TEE,
    val activeSigningKeyIdPrefix: String? = null,
    val portfolio: PortfolioUiState = PortfolioUiState(),
    val accountActivity: AccountActivityUiState = AccountActivityUiState(),
    val markets: MarketsUiState = MarketsUiState(),
    val allowsFractionalShares: Boolean = true,
    val hideAmounts: Boolean = false,
    val showsChartTradeMarkers: Boolean = true,
    val marketDataSourcePreference: MarketDataSourcePreference = MarketDataSourcePreference.AUTO,
    val notificationPreferences: AppNotificationPreferences = AppNotificationPreferences.DEFAULT,
    val liveActivitySettings: LiveActivitySettings = LiveActivitySettings.DEFAULT,
    val tradeUpdateStatus: AssetRealtimeConnectionStatus = AssetRealtimeConnectionStatus.DISCONNECTED,
) {
    val isConnectedOrDemo: Boolean
        get() = activeAccountContext != null || isDemoMode

    val connectionModeKind: AccountConnectionModeKind?
        get() = activeAccountContext?.modeKind

    val hasVicuSession: Boolean
        get() = vicuSession != null

    val supportsBracketOrders: Boolean
        get() = activeAccountContext?.route !is BrokerExecutionRoute.VicuManaged
}

sealed interface VicuAppEvent {
    data object NavigateToHome : VicuAppEvent
    data object NavigateToOnboarding : VicuAppEvent
    data class NavigateToOrderDetail(
        val orderId: String,
        val armsCancellation: Boolean = false,
    ) : VicuAppEvent
}

class VicuAppViewModel(
    private val preferencesStore: AppPreferencesStore,
    private val deviceKeyStore: DeviceKeyStoreContract,
    private val credentialStore: CredentialStore,
    private val sessionStore: VicuSessionStore,
    private val portfolioCacheStore: PortfolioCacheStore,
    private val marketCacheStore: MarketCacheStore,
    private val watchlistCacheStore: WatchlistCacheStore,
    private val sessionCoordinator: VicuSessionCoordinator,
    private val authService: VicuAuthService,
    private val alpacaService: AlpacaService,
    private val brokerGateway: BrokerGateway,
    private val marketsGateway: MarketsGateway,
    private val watchlistsGateway: WatchlistsGateway,
    private val assetDetailGateway: AssetDetailGateway,
    private val realtimeCoordinator: RealtimeEventCoordinator,
    recentSearchPreferences: RecentSearchPreferences,
    watchlistPreferences: WatchlistPreferences,
    private val optionsGateway: OptionsGateway = DefaultOptionsGateway(
        alpacaService = alpacaService,
        marketService = object : VicuMarketService {
            override suspend fun getQuotes(symbols: List<String>) = emptyMap<String, VicuLiveQuoteUpdate>()
            override suspend fun getDepth(symbol: String) = throw UnsupportedOperationException()
            override suspend fun fetchIndexQuotes() = emptyList<MarketIndexQuote>()
        },
    ),
    private val marketIntelligenceRepository: MarketIntelligenceRepository = MarketIntelligenceRepository(marketsGateway),
    private val optionCacheStore: OptionDataCacheStore? = null,
    private val orderNotificationManager: AndroidOrderNotificationManager? = null,
    private val clearShareCacheAction: () -> Unit = {},
) : ViewModel() {

    private val settingsJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val _uiState = MutableStateFlow(createInitialUiState())
    val uiState: StateFlow<VicuAppUiState> = _uiState.asStateFlow()

    private val _events = Channel<VicuAppEvent>(Channel.BUFFERED)
    val events: Flow<VicuAppEvent> = _events.receiveAsFlow()

    val themesCoordinator: ThemesCoordinator = ThemesCoordinator(
        marketsGateway = marketsGateway,
        cacheStore = marketCacheStore,
        realtimeCoordinator = realtimeCoordinator,
        scope = viewModelScope,
    )
    val themesState: StateFlow<ThemesUiState> = themesCoordinator.state

    val searchStore: MarketSearchStore = MarketSearchStore(
        marketsGateway = marketsGateway,
        preferences = recentSearchPreferences,
        scope = viewModelScope,
    )
    val searchState: StateFlow<MarketSearchUiState> = searchStore.state

    val watchlistsStore: WatchlistsStore = WatchlistsStore(
        gateway = watchlistsGateway,
        cacheStore = watchlistCacheStore,
        preferences = watchlistPreferences,
        scope = viewModelScope,
    )
    val watchlistsState: StateFlow<WatchlistsUiState> = watchlistsStore.state

    private val submitMutex = Mutex()
    private val mutatingOrderLock = Any()
    private val mutatingOrderIds = mutableSetOf<String>()
    private var streamPortfolioRefreshJob: Job? = null

    private val pollingController = HomeAccountPollingController(
        scope = viewModelScope,
        onPollTick = {
            val ctx = _uiState.value.activeAccountContext
            if (ctx != null) {
                fetchRemotePortfolio(ctx, isPullRefresh = false)
            }
        },
    )

    init {
        sessionCoordinator.setSessionInvalidationHandler {
            viewModelScope.launch {
                realtimeCoordinator.onVicuSessionRefreshed()
                reconcileSessionState(shouldRefresh = false)
            }
        }
        observeRealtimeStreams()
        bootstrapInitialState()
    }

    private fun observeRealtimeStreams() {
        viewModelScope.launch {
            realtimeCoordinator.vicuConnectionState.collect { wsState ->
                _uiState.update { it.copy(markets = it.markets.copy(streamState = wsState)) }
            }
        }
        viewModelScope.launch {
            realtimeCoordinator.quoteUpdates.collect { update ->
                val sym = update.symbol.uppercase()
                watchlistsStore.applyLiveQuote(update)
                _uiState.update { current ->
                    val updatedQuotes = current.markets.liveQuotesBySymbol + (sym to update)
                    val updatedIndexes = current.markets.indexQuotes.map { idx ->
                        if (idx.symbol.equals(sym, ignoreCase = true)) {
                            val newPrice = update.effectivePrice ?: update.lastDone ?: idx.price
                            val newPrev = update.prevClose ?: idx.prevClose
                            val newChg = update.change ?: idx.change
                            val newPct = update.changePercent ?: idx.changePercent
                            idx.copy(
                                price = newPrice,
                                prevClose = newPrev,
                                change = newChg,
                                changePercent = newPct,
                                session = update.session ?: idx.session,
                                effectiveTimestampIso = update.effectiveTimestampIso ?: idx.effectiveTimestampIso,
                            )
                        } else {
                            idx
                        }
                    }
                    current.copy(
                        markets = current.markets.copy(
                            liveQuotesBySymbol = updatedQuotes,
                            indexQuotes = updatedIndexes,
                        ),
                    )
                }
            }
        }
        viewModelScope.launch {
            watchlistsState.collect { wlState ->
                syncSearchContext()
                val wlSymbols = wlState.allSavedSymbols
                if (wlSymbols.isNotEmpty() && _uiState.value.hasVicuSession && !_uiState.value.isDemoMode) {
                    realtimeCoordinator.subscribeQuoteSymbols(wlSymbols)
                }
            }
        }
        viewModelScope.launch {
            themesState.collect {
                syncSearchContext()
            }
        }
        viewModelScope.launch {
            realtimeCoordinator.tradeUpdateStatus.collect { status ->
                _uiState.update { it.copy(tradeUpdateStatus = status) }
            }
        }
        viewModelScope.launch {
            realtimeCoordinator.tradeUpdates.collect { event ->
                handleTradeUpdateEvent(event)
            }
        }
    }

    private fun createInitialUiState(): VicuAppUiState {
        val appearance = preferencesStore.appearanceMode
        val language = preferencesStore.appLanguage
        val env = preferencesStore.tradeEnvironment
        val demo = preferencesStore.isDemoPreviewEnabled
        val resolution = resolveContext(env)
        val signingKey = runCatching { deviceKeyStore.loadSigningKey() }.getOrNull()
        val backing = runCatching { deviceKeyStore.hardwareBacking() }.getOrDefault(DeviceKeyHardwareBacking.TEE)
        val directCreds = credentialStore.load(env)
        val session = sessionStore.load()

        val notificationPrefs = preferencesStore.notificationPreferencesJson?.let { raw ->
            runCatching { settingsJson.decodeFromString<AppNotificationPreferences>(raw) }.getOrNull()
        } ?: AppNotificationPreferences.DEFAULT
        val liveSettings = preferencesStore.liveActivitySettingsJson?.let { raw ->
            runCatching { settingsJson.decodeFromString<LiveActivitySettings>(raw) }.getOrNull()
        } ?: LiveActivitySettings.DEFAULT

        return VicuAppUiState(
            appearanceMode = appearance,
            appLanguage = language,
            environment = env,
            activeAccountContext = resolution.context,
            vicuSession = session,
            directCredentials = directCreds,
            isDemoMode = demo && resolution.context == null,
            hardwareBacking = backing,
            activeSigningKeyIdPrefix = signingKey?.keyId?.take(12),
            markets = MarketsUiState(
                segment = MarketsSegment.fromRaw(preferencesStore.marketsSegmentRaw),
            ),
            allowsFractionalShares = preferencesStore.allowsFractionalShares,
            hideAmounts = preferencesStore.hideAmounts,
            showsChartTradeMarkers = preferencesStore.showsChartTradeMarkers,
            marketDataSourcePreference = preferencesStore.marketDataSourcePreference,
            notificationPreferences = notificationPrefs,
            liveActivitySettings = liveSettings,
        )
    }

    private fun bootstrapInitialState() {
        val initial = _uiState.value
        val activeCtx = initial.activeAccountContext
        realtimeCoordinator.onAccountContextChanged(activeCtx)
        pollingController.updateState(foreground = false, liveEligible = activeCtx != null)
        if (activeCtx != null) {
            viewModelScope.launch {
                hydrateFromCacheThenRefresh(activeCtx)
                refreshMarketsInternal(activeCtx, isPullRefresh = false)
                watchlistsStore.load(activeCtx, isDemoMode = false)
                searchStore.loadCatalog(activeCtx, isDemoMode = false)
            }
        } else if (initial.isDemoMode) {
            loadDemoExperience()
        }
        syncSearchContext()
    }

    fun setForegroundActive(active: Boolean) {
        realtimeCoordinator.setForegroundActive(active)
        val st = _uiState.value
        pollingController.updateState(
            foreground = active,
            liveEligible = st.activeAccountContext != null && !st.isDemoMode,
        )
        if (active && st.hasVicuSession && !st.isDemoMode) {
            realtimeCoordinator.subscribeQuoteSymbols(MarketIndexQuote.DEFAULT_PROXIES.map { it.first })
            realtimeCoordinator.subscribeQuoteSymbols(watchlistsState.value.allSavedSymbols)
        }
    }

    private fun resolveContext(env: TradeEnvironment) = AccountContextResolver.resolve(
        environment = env,
        directCredentials = credentialStore.load(env),
        localAlpacaAccountId = preferencesStore.getLocalAlpacaAccountId(env),
        session = sessionStore.load(),
        preferredIdentityId = preferencesStore.getPreferredIdentityId(env),
        marketDataSourcePreference = preferencesStore.marketDataSourcePreference,
    )

    private suspend fun reconcileSessionState(shouldRefresh: Boolean) {
        val env = _uiState.value.environment
        val resolution = withContext(Dispatchers.IO) { resolveContext(env) }
        val resolvedCtx = resolution.context
        val signingKey = withContext(Dispatchers.IO) { runCatching { deviceKeyStore.loadSigningKey() }.getOrNull() }
        val directCreds = withContext(Dispatchers.IO) { credentialStore.load(env) }
        val session = withContext(Dispatchers.IO) { sessionStore.load() }

        realtimeCoordinator.onAccountContextChanged(resolvedCtx)
        _uiState.update {
            it.copy(
                activeAccountContext = resolvedCtx,
                vicuSession = session,
                directCredentials = directCreds,
                activeSigningKeyIdPrefix = signingKey?.keyId?.take(12),
            )
        }
        syncSearchContext()
        if (resolvedCtx != null && shouldRefresh) {
            hydrateFromCacheThenRefresh(resolvedCtx)
            refreshMarketsInternal(resolvedCtx, isPullRefresh = false)
            watchlistsStore.load(resolvedCtx, isDemoMode = false)
        }
    }

    fun setAppearanceMode(mode: AppAppearanceMode) {
        preferencesStore.appearanceMode = mode
        _uiState.update { it.copy(appearanceMode = mode) }
    }

    fun setAppLanguage(language: AppLanguage) {
        preferencesStore.appLanguage = language
        _uiState.update { it.copy(appLanguage = language) }
    }

    fun setAllowsFractionalShares(enabled: Boolean) {
        preferencesStore.allowsFractionalShares = enabled
        _uiState.update { it.copy(allowsFractionalShares = enabled) }
    }

    fun setHideAmounts(hidden: Boolean) {
        preferencesStore.hideAmounts = hidden
        _uiState.update { it.copy(hideAmounts = hidden) }
    }

    fun setShowsChartTradeMarkers(shows: Boolean) {
        preferencesStore.showsChartTradeMarkers = shows
        _uiState.update { it.copy(showsChartTradeMarkers = shows) }
    }

    fun setMarketDataSourcePreference(pref: MarketDataSourcePreference) {
        preferencesStore.marketDataSourcePreference = pref
        _uiState.update { it.copy(marketDataSourcePreference = pref) }
    }

    fun setNotificationPreferences(prefs: AppNotificationPreferences) {
        preferencesStore.notificationPreferencesJson = runCatching {
            settingsJson.encodeToString(prefs)
        }.getOrNull()
        _uiState.update { it.copy(notificationPreferences = prefs) }
        reconcileOngoingNotifications(_uiState.value.portfolio.recentOrders)
    }

    fun setLiveActivitySettings(settings: LiveActivitySettings) {
        preferencesStore.liveActivitySettingsJson = runCatching {
            settingsJson.encodeToString(settings)
        }.getOrNull()
        _uiState.update { it.copy(liveActivitySettings = settings) }
        reconcileOngoingNotifications(_uiState.value.portfolio.recentOrders)
    }

    fun hasNotificationPermission(): Boolean =
        orderNotificationManager?.hasNotificationPermission() ?: false

    fun sendTestNotification(): Boolean =
        orderNotificationManager?.postTestNotification() ?: false

    fun clearLocalCache(onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching { portfolioCacheStore.clearAll() }
                runCatching { marketCacheStore.clearAll() }
                runCatching { watchlistCacheStore.clearAll() }
                runCatching { optionCacheStore?.clearAll() }
                runCatching { clearShareCacheAction() }
            }
            onComplete()
        }
    }

    suspend fun refreshMarketDynamics() {
        val st = _uiState.value
        if (st.isDemoMode || !st.hasVicuSession) {
            refreshMarketPulseNow()
            refreshMarketTemperature()
            return
        }
        coroutineScope {
            val pulseJob = async { refreshMarketPulseNow() }
            val tempJob = async {
                val temp = withContext(Dispatchers.IO) {
                    runCatching { marketsGateway.fetchMarketTemperature(14) }.getOrNull()
                }
                if (temp != null) {
                    val scopeId = st.activeAccountContext?.cacheScopeId ?: "anonymous"
                    withContext(Dispatchers.IO) {
                        runCatching { marketCacheStore.saveMarketSnapshot(scopeId, temperature = temp) }
                    }
                    _uiState.update {
                        it.copy(
                            markets = it.markets.copy(
                                temperature = temp,
                                isLoadingTemperature = false,
                                temperatureErrorMessage = null,
                            ),
                        )
                    }
                }
            }
            pulseJob.await()
            tempJob.await()
        }
    }

    fun setEnvironment(environment: TradeEnvironment) {
        if (_uiState.value.environment == environment) return
        preferencesStore.tradeEnvironment = environment
        _uiState.update { it.copy(environment = environment, authErrorMessage = null) }
        viewModelScope.launch {
            val resolution = withContext(Dispatchers.IO) { resolveContext(environment) }
            val resolvedCtx = resolution.context
            val directCreds = withContext(Dispatchers.IO) { credentialStore.load(environment) }
            realtimeCoordinator.onAccountContextChanged(resolvedCtx)
            themesCoordinator.resetForContext(resolvedCtx?.cacheScopeId)
            _uiState.update {
                it.copy(
                    activeAccountContext = resolvedCtx,
                    directCredentials = directCreds,
                    portfolio = PortfolioUiState(),
                    accountActivity = AccountActivityUiState(),
                )
            }
            syncSearchContext()
            if (resolvedCtx != null) {
                hydrateFromCacheThenRefresh(resolvedCtx)
                refreshMarketsInternal(resolvedCtx, isPullRefresh = false)
                watchlistsStore.load(resolvedCtx, isDemoMode = false)
                searchStore.loadCatalog(resolvedCtx, isDemoMode = false)
            } else if (_uiState.value.isDemoMode) {
                loadDemoExperience()
            }
        }
    }

    fun setPositionCategoryFilter(category: PositionAssetCategory?) {
        _uiState.update {
            it.copy(portfolio = it.portfolio.copy(positionCategoryFilter = category))
        }
    }

    fun setPositionSortOrder(order: HomePositionSortOrder) {
        _uiState.update {
            it.copy(portfolio = it.portfolio.copy(positionSortOrder = order))
        }
    }

    fun setMarketsSegment(segment: MarketsSegment) {
        preferencesStore.marketsSegmentRaw = segment.rawValue
        _uiState.update { it.copy(markets = it.markets.copy(segment = segment)) }
    }

    fun setThemesSortOrder(order: InvestmentThemeSort) {
        themesCoordinator.setSortOrder(order)
    }

    fun setThemeMemberSortOrder(order: ThemeMemberSort) {
        themesCoordinator.setMemberSortOrder(order)
    }

    fun openThemeDetail(slug: String) {
        val st = _uiState.value
        val scopeId = st.activeAccountContext?.cacheScopeId ?: "demo"
        viewModelScope.launch {
            themesCoordinator.openThemeDetail(
                slug = slug,
                scopeId = scopeId,
                hasVicuSession = st.hasVicuSession,
                isDemoMode = st.isDemoMode,
            )
        }
    }

    fun closeThemeDetail(slug: String) {
        themesCoordinator.closeThemeDetail(slug)
    }

    fun refreshMarkets() {
        val st = _uiState.value
        if (st.isDemoMode || st.activeAccountContext == null) {
            loadDemoMarketsAndWatchlists()
            return
        }
        viewModelScope.launch {
            refreshMarketsInternal(st.activeAccountContext, isPullRefresh = true)
            watchlistsStore.load(st.activeAccountContext, isDemoMode = false)
        }
    }

    fun refreshMarketTemperature() {
        val st = _uiState.value
        if (st.isDemoMode || !st.hasVicuSession) {
            if (st.markets.temperature == null) {
                _uiState.update {
                    it.copy(markets = it.markets.copy(temperature = DemoMarketFixture.marketTemperature))
                }
            }
            return
        }
        val scopeId = st.activeAccountContext?.cacheScopeId ?: "anonymous"
        viewModelScope.launch {
            _uiState.update {
                it.copy(markets = it.markets.copy(isLoadingTemperature = true, temperatureErrorMessage = null))
            }
            try {
                val temp = withContext(Dispatchers.IO) { marketsGateway.fetchMarketTemperature(14) }
                withContext(Dispatchers.IO) {
                    runCatching { marketCacheStore.saveMarketSnapshot(scopeId, temperature = temp) }
                }
                _uiState.update {
                    it.copy(
                        markets = it.markets.copy(
                            temperature = temp,
                            isLoadingTemperature = false,
                            temperatureErrorMessage = null,
                        ),
                    )
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (err: Throwable) {
                _uiState.update {
                    it.copy(
                        markets = it.markets.copy(
                            isLoadingTemperature = false,
                            temperatureErrorMessage = err.message ?: "Market temperature unavailable.",
                        ),
                    )
                }
            }
        }
    }

    private suspend fun refreshMarketsInternal(
        context: ActiveAccountContext,
        isPullRefresh: Boolean,
    ) {
        val scopeId = context.cacheScopeId
        val hasVicu = _uiState.value.hasVicuSession

        if (!isPullRefresh) {
            val cached = withContext(Dispatchers.IO) {
                runCatching { marketCacheStore.loadMarketSnapshot(scopeId) }.getOrNull()
            }
            if (cached != null) {
                _uiState.update { current ->
                    current.copy(
                        markets = current.markets.copy(
                            overview = cached.overview ?: current.markets.overview,
                            temperature = cached.temperature ?: current.markets.temperature,
                            pulse = cached.pulse ?: current.markets.pulse,
                            isFromCache = true,
                        ),
                    )
                }
            }
        }

        _uiState.update {
            it.copy(
                markets = it.markets.copy(
                    isLoading = !isPullRefresh && it.markets.indexQuotes.isEmpty(),
                    isRefreshing = isPullRefresh,
                    errorMessage = null,
                ),
            )
        }

        val feed = AlpacaMarketDataFeed.IEX
        val scheduleDeferred = viewModelScope.async(Dispatchers.IO) {
            runCatching { marketsGateway.fetchMarketSchedule(context, null, null) }.getOrNull()
        }
        val indexDeferred = viewModelScope.async(Dispatchers.IO) {
            runCatching { marketsGateway.fetchIndexQuotes(context, feed, hasVicu) }.getOrNull()
        }
        val overviewDeferred = viewModelScope.async(Dispatchers.IO) {
            runCatching { marketsGateway.fetchMarketOverview(context, feed, hasVicu) }.getOrNull()
        }
        val temperatureDeferred = viewModelScope.async(Dispatchers.IO) {
            if (hasVicu) runCatching { marketsGateway.fetchMarketTemperature(14) }.getOrNull() else null
        }
        val pulseDeferred = viewModelScope.async(Dispatchers.IO) {
            runCatching { marketIntelligenceRepository.fetchMarketPulse() }.getOrNull()
        }
        val themesJob = viewModelScope.launch {
            themesCoordinator.hydrateAndRefreshCatalog(scopeId, hasVicuSession = hasVicu)
        }

        val schedule = scheduleDeferred.await()
        val indexes = indexDeferred.await()
        val overview = overviewDeferred.await()
        val temp = temperatureDeferred.await()
        val pulse = pulseDeferred.await()
        themesJob.join()

        val snap = schedule?.let { MarketSessionSchedule.resolveSnapshot(it) }
            ?: _uiState.value.markets.sessionSnapshot

        withContext(Dispatchers.IO) {
            runCatching {
                marketCacheStore.saveMarketSnapshot(
                    scopeId = scopeId,
                    overview = overview,
                    temperature = temp,
                    pulse = pulse,
                )
            }
        }

        if (hasVicu) {
            realtimeCoordinator.subscribeQuoteSymbols(MarketIndexQuote.DEFAULT_PROXIES.map { it.first })
        }

        _uiState.update { current ->
            val prev = current.markets
            val liveFromOverview = overview?.snapshotsBySymbol.orEmpty().mapValues { (sym, s) ->
                VicuLiveQuoteUpdate(
                    symbol = sym,
                    lastDone = s.effectivePrice,
                    effectivePrice = s.effectivePrice,
                    prevClose = s.referenceClose,
                    change = s.change,
                    changePercent = s.changePercent,
                    effectiveTimestampIso = s.updatedAtIso,
                )
            }
            val mergedQuotes = prev.liveQuotesBySymbol + liveFromOverview
            watchlistsStore.applyQuotes(mergedQuotes)

            current.copy(
                markets = prev.copy(
                    marketSchedule = schedule ?: prev.marketSchedule,
                    sessionSnapshot = snap,
                    indexQuotes = indexes ?: prev.indexQuotes,
                    overview = overview ?: prev.overview,
                    temperature = temp ?: prev.temperature,
                    pulse = pulse ?: prev.pulse,
                    liveQuotesBySymbol = mergedQuotes,
                    isLoading = false,
                    isRefreshing = false,
                    isFromCache = false,
                    errorMessage = if (indexes == null && overview == null && prev.indexQuotes.isEmpty()) {
                        "Unable to refresh market quotes."
                    } else {
                        null
                    },
                ),
            )
        }
    }

    fun loadAccountActivities(filterKind: AccountActivityKind = _uiState.value.accountActivity.filterKind) {
        val st = _uiState.value
        if (st.isDemoMode) {
            val filtered = filterActivities(DemoPortfolioFixture.accountActivities, filterKind)
            _uiState.update {
                it.copy(
                    accountActivity = AccountActivityUiState(
                        items = filtered,
                        filterKind = filterKind,
                        isUnsupported = false,
                    ),
                )
            }
            return
        }

        val ctx = st.activeAccountContext ?: return
        if (!brokerGateway.capabilities(ctx).supportsAccountActivities) {
            _uiState.update {
                it.copy(
                    accountActivity = AccountActivityUiState(
                        filterKind = filterKind,
                        isUnsupported = true,
                    ),
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                accountActivity = it.accountActivity.copy(
                    filterKind = filterKind,
                    isLoading = true,
                    isUnsupported = false,
                    errorMessage = null,
                ),
            )
        }
        viewModelScope.launch {
            try {
                val page = withContext(Dispatchers.IO) {
                    brokerGateway.fetchAccountActivities(
                        activityTypes = activityTypesForFilter(filterKind),
                        pageToken = null,
                        pageSize = 50,
                        context = ctx,
                    )
                }
                _uiState.update {
                    it.copy(
                        accountActivity = AccountActivityUiState(
                            items = filterActivities(page.items, filterKind),
                            filterKind = filterKind,
                            nextPageToken = page.nextPageToken,
                            isLoading = false,
                        ),
                    )
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (err: Throwable) {
                _uiState.update {
                    it.copy(
                        accountActivity = it.accountActivity.copy(
                            isLoading = false,
                            errorMessage = err.message ?: "Failed to load account activity.",
                        ),
                    )
                }
            }
        }
    }

    fun loadMoreAccountActivities() {
        val st = _uiState.value
        val act = st.accountActivity
        val token = act.nextPageToken ?: return
        if (act.isLoading || act.isLoadingMore || st.isDemoMode) return
        val ctx = st.activeAccountContext ?: return

        _uiState.update { it.copy(accountActivity = act.copy(isLoadingMore = true)) }
        viewModelScope.launch {
            try {
                val page = withContext(Dispatchers.IO) {
                    brokerGateway.fetchAccountActivities(
                        activityTypes = activityTypesForFilter(act.filterKind),
                        pageToken = token,
                        pageSize = 50,
                        context = ctx,
                    )
                }
                val combined = (act.items + filterActivities(page.items, act.filterKind))
                    .distinctBy { it.id }
                _uiState.update {
                    it.copy(
                        accountActivity = it.accountActivity.copy(
                            items = combined,
                            nextPageToken = page.nextPageToken,
                            isLoadingMore = false,
                        ),
                    )
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Throwable) {
                _uiState.update { it.copy(accountActivity = it.accountActivity.copy(isLoadingMore = false)) }
            }
        }
    }

    private fun activityTypesForFilter(kind: AccountActivityKind): List<String> = when (kind) {
        AccountActivityKind.ALL -> emptyList()
        AccountActivityKind.FILL -> listOf("FILL")
        AccountActivityKind.DIV -> listOf("DIV", "DIVCGL", "DIVCGS", "DIVNRA")
        AccountActivityKind.TRANS -> listOf("CSD", "CSW", "ACATC", "ACATS", "TRANS", "JNLC", "JNLS")
        AccountActivityKind.FEE -> listOf("FEE", "CFEE", "REG", "TAF")
        AccountActivityKind.OTHER -> emptyList()
    }

    private fun filterActivities(
        items: List<AlpacaAccountActivity>,
        kind: AccountActivityKind,
    ): List<AlpacaAccountActivity> =
        if (kind == AccountActivityKind.ALL) items else items.filter { it.kind == kind }

    // Search & Watchlists convenience facades
    fun setSearchQuery(query: String) = searchStore.setQuery(query)
    fun setSearchScope(scope: MarketSearchScope) = searchStore.setScope(scope)
    fun retryRemoteSearch() = searchStore.retryRemoteSearch()
    fun recordRecentSearch(symbol: String) = searchStore.recordRecentSymbol(symbol)
    fun clearRecentSearches() = searchStore.clearRecentSymbols()

    fun selectWatchlist(id: String) = watchlistsStore.selectWatchlist(id)
    fun setWatchlistSortOrder(order: WatchlistSortOrder) = watchlistsStore.setSortOrder(order)
    fun toggleWatchlistChangeDisplay() = watchlistsStore.toggleChangeDisplay()

    fun toggleFavoriteSymbol(symbol: String) {
        val st = _uiState.value
        viewModelScope.launch {
            watchlistsStore.toggleFavoriteSymbol(st.activeAccountContext, symbol, st.isDemoMode)
        }
    }

    fun createWatchlist(name: String, symbols: List<String>, onDone: (Boolean) -> Unit = {}) {
        val st = _uiState.value
        viewModelScope.launch {
            val ok = watchlistsStore.createWatchlist(st.activeAccountContext, name, symbols, st.isDemoMode)
            onDone(ok)
        }
    }

    fun renameWatchlist(watchlistId: String, newName: String, onDone: (Boolean) -> Unit = {}) {
        val st = _uiState.value
        viewModelScope.launch {
            val ok = watchlistsStore.renameWatchlist(st.activeAccountContext, watchlistId, newName, st.isDemoMode)
            onDone(ok)
        }
    }

    fun deleteWatchlist(watchlistId: String, onDone: (Boolean) -> Unit = {}) {
        val st = _uiState.value
        viewModelScope.launch {
            val ok = watchlistsStore.deleteWatchlist(st.activeAccountContext, watchlistId, st.isDemoMode)
            onDone(ok)
        }
    }

    fun addSymbolsToWatchlist(watchlistId: String, symbols: List<String>, onDone: (Boolean) -> Unit = {}) {
        val st = _uiState.value
        viewModelScope.launch {
            val ok = watchlistsStore.addSymbols(st.activeAccountContext, watchlistId, symbols, st.isDemoMode)
            onDone(ok)
        }
    }

    fun removeSymbolFromWatchlist(watchlistId: String, symbol: String) {
        val st = _uiState.value
        viewModelScope.launch {
            watchlistsStore.removeSymbol(st.activeAccountContext, watchlistId, symbol, st.isDemoMode)
        }
    }

    fun moveWatchlistSymbol(watchlistId: String, fromIndex: Int, toIndex: Int) {
        val st = _uiState.value
        watchlistsStore.moveSymbol(st.activeAccountContext, watchlistId, fromIndex, toIndex, st.isDemoMode)
    }

    fun refreshWatchlists() {
        val st = _uiState.value
        viewModelScope.launch {
            watchlistsStore.load(st.activeAccountContext, st.isDemoMode)
        }
    }

    private fun syncSearchContext() {
        val st = _uiState.value
        val scopeKey = st.activeAccountContext?.configurationAccountKey ?: if (st.isDemoMode) "demo" else "guest"
        val owned = st.portfolio.positions.mapTo(HashSet()) { it.symbol.uppercase() }
        val favs = watchlistsState.value.allSavedSymbols
        searchStore.configureContext(
            scopeKey = scopeKey,
            owned = owned,
            favorites = favs,
            themes = themesState.value.catalog,
            hasVicuSession = st.hasVicuSession && !st.isDemoMode,
        )
    }

    fun clearAuthError() {
        _uiState.update { it.copy(authErrorMessage = null) }
    }

    fun startOAuthLogin(launchBrowser: (String) -> Unit) {
        val env = _uiState.value.environment
        if (_uiState.value.isOAuthAuthorizing || _uiState.value.isConnectingDirect) return

        _uiState.update {
            it.copy(
                isOAuthAuthorizing = true,
                authErrorMessage = null,
                showOAuthRetryHint = false,
            )
        }

        viewModelScope.launch {
            try {
                val challenge = withContext(Dispatchers.IO) {
                    authService.startAlpacaOAuth(env)
                }
                _uiState.update {
                    it.copy(
                        pendingOAuthState = challenge.state,
                        isOAuthAuthorizing = true,
                    )
                }
                launchBrowser(challenge.authorizeUrl)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (err: Throwable) {
                _uiState.update {
                    it.copy(
                        isOAuthAuthorizing = false,
                        pendingOAuthState = null,
                        authErrorMessage = err.message ?: "Unable to start Alpaca OAuth.",
                    )
                }
            }
        }
    }

    fun onOAuthBrowserCancelled() {
        if (_uiState.value.isOAuthAuthorizing) {
            _uiState.update {
                it.copy(
                    isOAuthAuthorizing = false,
                    showOAuthRetryHint = true,
                )
            }
        }
    }

    fun handleDeepLinkUri(uriString: String) {
        _uiState.update { it.copy(lastDeepLinkUri = uriString) }
        if (!uriString.startsWith("vicu://", ignoreCase = true)) return

        val orderRoute = VicuDeepLink.parse(uriString)
        if (orderRoute is VicuDeepLinkDestination.OrderDetail) {
            viewModelScope.launch {
                _events.send(
                    VicuAppEvent.NavigateToOrderDetail(
                        orderId = orderRoute.orderId,
                        armsCancellation = orderRoute.armsCancellation,
                    ),
                )
            }
            return
        }

        val expectedState = _uiState.value.pendingOAuthState
        if (expectedState.isNullOrBlank()) {
            runCatching { AlpacaOAuthCallbackParser.parseCallbackUrl(uriString, expectedState = "") }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isOAuthAuthorizing = false,
                            authErrorMessage = err.message ?: "OAuth security state verification failed.",
                        )
                    }
                }
            return
        }

        val parsed = try {
            AlpacaOAuthCallbackParser.parseCallbackUrl(uriString, expectedState)
        } catch (err: Throwable) {
            _uiState.update {
                it.copy(
                    isOAuthAuthorizing = false,
                    pendingOAuthState = null,
                    authErrorMessage = err.message ?: "OAuth callback failed.",
                )
            }
            return
        }

        when (parsed) {
            AlpacaOAuthWebResult.Cancelled -> {
                _uiState.update {
                    it.copy(
                        isOAuthAuthorizing = false,
                        pendingOAuthState = null,
                        showOAuthRetryHint = true,
                    )
                }
            }
            is AlpacaOAuthWebResult.Authorized -> {
                completeOAuthLogin(code = parsed.code, state = parsed.state)
            }
        }
    }

    private fun completeOAuthLogin(code: String, state: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isOAuthAuthorizing = true, authErrorMessage = null) }
            try {
                val deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
                val session = withContext(Dispatchers.IO) {
                    authService.loginWithAlpacaOAuth(
                        code = code,
                        state = state,
                        deviceName = deviceName.ifEmpty { "Android Device" },
                    )
                }
                preferencesStore.isDemoPreviewEnabled = false
                val env = _uiState.value.environment
                val envIdentity = session.connectedAlpacaIdentities(env).firstOrNull()
                if (envIdentity != null) {
                    preferencesStore.setPreferredIdentityId(env, envIdentity.id)
                }
                val resolution = withContext(Dispatchers.IO) { resolveContext(env) }
                val signingKey = withContext(Dispatchers.IO) { runCatching { deviceKeyStore.loadSigningKey() }.getOrNull() }
                val backing = withContext(Dispatchers.IO) { deviceKeyStore.hardwareBacking() }

                realtimeCoordinator.onVicuSessionRefreshed()
                realtimeCoordinator.onAccountContextChanged(resolution.context)
                _uiState.update {
                    it.copy(
                        isOAuthAuthorizing = false,
                        pendingOAuthState = null,
                        showOAuthRetryHint = false,
                        isDemoMode = false,
                        vicuSession = session,
                        activeAccountContext = resolution.context,
                        hardwareBacking = backing,
                        activeSigningKeyIdPrefix = signingKey?.keyId?.take(12),
                    )
                }
                syncSearchContext()
                resolution.context?.let { ctx ->
                    hydrateFromCacheThenRefresh(ctx)
                    refreshMarketsInternal(ctx, isPullRefresh = false)
                    watchlistsStore.load(ctx, isDemoMode = false)
                    searchStore.loadCatalog(ctx, isDemoMode = false)
                }
                _events.send(VicuAppEvent.NavigateToHome)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (err: Throwable) {
                _uiState.update {
                    it.copy(
                        isOAuthAuthorizing = false,
                        pendingOAuthState = null,
                        authErrorMessage = err.message ?: "OAuth login failed.",
                    )
                }
            }
        }
    }

    fun connectDirectApiKey(rawKeyId: String, rawSecretKey: String) {
        val keyId = rawKeyId.trim()
        val secretKey = rawSecretKey.trim()
        if (keyId.length < 8 || keyId.any { it.isWhitespace() }) {
            _uiState.update { it.copy(authErrorMessage = "Invalid Alpaca API Key ID format.") }
            return
        }
        if (secretKey.length < 16 || secretKey.any { it.isWhitespace() }) {
            _uiState.update { it.copy(authErrorMessage = "Invalid Alpaca Secret Key format.") }
            return
        }
        if (_uiState.value.isConnectingDirect || _uiState.value.isOAuthAuthorizing) return

        val env = _uiState.value.environment
        val creds = AlpacaCredentials(keyId = keyId, secretKey = secretKey, environment = env)

        _uiState.update { it.copy(isConnectingDirect = true, authErrorMessage = null) }
        viewModelScope.launch {
            try {
                val (account, positions) = withContext(Dispatchers.IO) {
                    val accDeferred = async { alpacaService.fetchAccount(creds) }
                    val posDeferred = async { runCatching { alpacaService.fetchPositions(creds) }.getOrDefault(emptyList()) }
                    accDeferred.await() to posDeferred.await()
                }
                val orders = withContext(Dispatchers.IO) {
                    runCatching { alpacaService.fetchRecentOrders(creds) }.getOrDefault(emptyList())
                }

                withContext(Dispatchers.IO) {
                    credentialStore.save(creds)
                    preferencesStore.setLocalAlpacaAccountId(env, account.id)
                    preferencesStore.isDemoPreviewEnabled = false
                }

                val resolution = withContext(Dispatchers.IO) { resolveContext(env) }
                val ctx = resolution.context
                if (ctx != null) {
                    withContext(Dispatchers.IO) {
                        val now = System.currentTimeMillis()
                        portfolioCacheStore.saveAccount(ctx.cacheScopeId, env, account, now)
                        portfolioCacheStore.savePositions(ctx.cacheScopeId, positions, now)
                    }
                }

                realtimeCoordinator.onAccountContextChanged(ctx)
                _uiState.update {
                    it.copy(
                        isConnectingDirect = false,
                        isDemoMode = false,
                        directCredentials = creds,
                        activeAccountContext = ctx,
                        portfolio = PortfolioUiState(
                            account = account,
                            positions = positions,
                            recentOrders = orders,
                            isLoadingInitial = false,
                            isRefreshing = false,
                            isFromCache = false,
                            cachedAtEpochMs = System.currentTimeMillis(),
                            errorMessage = null,
                        ),
                    )
                }
                syncSearchContext()
                if (ctx != null) {
                    refreshMarketsInternal(ctx, isPullRefresh = false)
                    watchlistsStore.load(ctx, isDemoMode = false)
                    searchStore.loadCatalog(ctx, isDemoMode = false)
                }
                _events.send(VicuAppEvent.NavigateToHome)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (err: Throwable) {
                _uiState.update {
                    it.copy(
                        isConnectingDirect = false,
                        authErrorMessage = err.message ?: "Could not verify Alpaca API credentials.",
                    )
                }
            }
        }
    }

    fun enterDemoMode() {
        preferencesStore.isDemoPreviewEnabled = true
        _uiState.update {
            it.copy(
                isDemoMode = true,
                authErrorMessage = null,
            )
        }
        loadDemoExperience()
        viewModelScope.launch {
            _events.send(VicuAppEvent.NavigateToHome)
        }
    }

    private fun loadDemoExperience() {
        loadDemoPortfolio()
        loadDemoMarketsAndWatchlists()
        pollingController.stop()
        syncSearchContext()
    }

    private fun loadDemoPortfolio() {
        _uiState.update {
            it.copy(
                portfolio = it.portfolio.copy(
                    account = DemoPortfolioFixture.account,
                    positions = DemoPortfolioFixture.positions,
                    recentOrders = DemoPortfolioFixture.recentOrders,
                    isLoadingInitial = false,
                    isRefreshing = false,
                    isFromCache = false,
                    cachedAtEpochMs = System.currentTimeMillis(),
                    errorMessage = null,
                ),
                accountActivity = AccountActivityUiState(
                    items = DemoPortfolioFixture.accountActivities,
                ),
            )
        }
    }

    private fun loadDemoMarketsAndWatchlists() {
        themesCoordinator.loadDemo()
        watchlistsStore.loadDemo()
        val snap = MarketSessionSchedule.resolveSnapshot(DemoMarketFixture.marketSchedule)
        _uiState.update {
            it.copy(
                markets = it.markets.copy(
                    marketSchedule = DemoMarketFixture.marketSchedule,
                    sessionSnapshot = snap,
                    indexQuotes = DemoMarketFixture.indexQuotes,
                    overview = DemoMarketFixture.marketOverview,
                    temperature = DemoMarketFixture.marketTemperature,
                    pulse = DemoMarketFixture.marketPulse,
                    liveQuotesBySymbol = DemoMarketFixture.demoQuotesBySymbol,
                    isLoading = false,
                    isRefreshing = false,
                    isFromCache = false,
                    errorMessage = null,
                    temperatureErrorMessage = null,
                ),
            )
        }
        viewModelScope.launch {
            searchStore.loadCatalog(null, isDemoMode = true)
        }
        syncSearchContext()
    }

    fun refreshPortfolio() {
        val ctx = _uiState.value.activeAccountContext
        if (ctx != null) {
            viewModelScope.launch {
                fetchRemotePortfolio(ctx, isPullRefresh = true)
            }
        } else if (_uiState.value.isDemoMode) {
            // Preserve in-memory Demo orders/positions mutated during this session.
            if (_uiState.value.portfolio.account == null) {
                loadDemoPortfolio()
            } else {
                _uiState.update {
                    it.copy(
                        portfolio = it.portfolio.copy(
                            isRefreshing = false,
                            cachedAtEpochMs = System.currentTimeMillis(),
                            errorMessage = null,
                        ),
                    )
                }
            }
            loadDemoMarketsAndWatchlists()
            pollingController.stop()
            syncSearchContext()
        }
    }

    private suspend fun hydrateFromCacheThenRefresh(context: ActiveAccountContext) {
        val cached = withContext(Dispatchers.IO) {
            runCatching { portfolioCacheStore.loadPortfolio(context.cacheScopeId) }.getOrNull()
        }

        if (cached != null && cached.account != null) {
            _uiState.update {
                it.copy(
                    portfolio = it.portfolio.copy(
                        account = cached.account,
                        positions = cached.positions,
                        isLoadingInitial = false,
                        isRefreshing = true,
                        isFromCache = true,
                        cachedAtEpochMs = cached.updatedAtEpochMs,
                        errorMessage = null,
                    ),
                )
            }
        } else {
            _uiState.update {
                it.copy(
                    portfolio = it.portfolio.copy(
                        isLoadingInitial = true,
                        isRefreshing = false,
                    ),
                )
            }
        }

        fetchRemotePortfolio(context, isPullRefresh = false)
    }

    private suspend fun fetchRemotePortfolio(context: ActiveAccountContext, isPullRefresh: Boolean) {
        if (isPullRefresh) {
            _uiState.update { it.copy(portfolio = it.portfolio.copy(isRefreshing = true, errorMessage = null)) }
        }
        try {
            val (account, positions, orders) = withContext(Dispatchers.IO) {
                val acc = async { brokerGateway.fetchAccount(context) }
                val pos = async { brokerGateway.fetchPositions(context) }
                val ord = async { runCatching { brokerGateway.fetchRecentOrders(context) }.getOrDefault(emptyList()) }
                Triple(acc.await(), pos.await(), ord.await())
            }

            val now = System.currentTimeMillis()
            withContext(Dispatchers.IO) {
                portfolioCacheStore.saveAccount(context.cacheScopeId, context.environment, account, now)
                portfolioCacheStore.savePositions(context.cacheScopeId, positions, now)
            }

            pollingController.markRefreshCompleted()
            _uiState.update { current ->
                current.copy(
                    portfolio = current.portfolio.copy(
                        account = account,
                        positions = positions,
                        recentOrders = orders,
                        isLoadingInitial = false,
                        isRefreshing = false,
                        isFromCache = false,
                        cachedAtEpochMs = now,
                        errorMessage = null,
                    ),
                )
            }
            reconcileOngoingNotifications(orders)
            syncSearchContext()
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (err: Throwable) {
            _uiState.update { state ->
                val hasCachedAccount = state.portfolio.account != null
                state.copy(
                    portfolio = state.portfolio.copy(
                        isLoadingInitial = false,
                        isRefreshing = false,
                        isFromCache = hasCachedAccount,
                        errorMessage = err.message ?: "Failed to refresh portfolio.",
                    ),
                )
            }
        }
    }

    fun createAssetOptionsStore(
        symbol: String,
        displayName: String,
        underlyingSpot: BigDecimal?,
        scope: CoroutineScope,
    ): AssetOptionsStore {
        val state = _uiState.value
        val dataSource = if (state.isDemoMode || state.activeAccountContext == null) {
            DemoAssetOptionsDataSource(spotPriceProvider = { underlyingSpot })
        } else {
            LiveAssetOptionsDataSource(
                optionsGateway = optionsGateway,
                contextProvider = { _uiState.value.activeAccountContext },
            )
        }
        return AssetOptionsStore(
            underlyingSymbol = symbol,
            displayName = displayName,
            initialUnderlyingPrice = underlyingSpot,
            dataSource = dataSource,
            scope = scope,
        )
    }

    fun createOptionDetailStore(
        contractSymbol: String,
        underlyingSpot: BigDecimal?,
        initialSnapshot: AlpacaOptionSnapshot? = null,
        scope: CoroutineScope,
    ): OptionDetailStore {
        val normalized = contractSymbol.trim().uppercase()
        val state = _uiState.value
        val existingPosition = state.portfolio.positions.firstOrNull {
            it.symbol.equals(normalized, ignoreCase = true)
        }
        val dataSource = if (state.isDemoMode || state.activeAccountContext == null) {
            DemoOptionDetailDataSource(spotPriceProvider = { underlyingSpot })
        } else {
            LiveOptionDetailDataSource(
                optionsGateway = optionsGateway,
                contextProvider = { _uiState.value.activeAccountContext },
            )
        }
        return OptionDetailStore(
            contractSymbol = normalized,
            initialUnderlyingPrice = underlyingSpot,
            initialSnapshot = initialSnapshot,
            existingPosition = existingPosition,
            dataSource = dataSource,
            scope = scope,
        )
    }

    fun createOptionTradeStore(
        contractSymbol: String,
        initialSide: OrderSide,
        initialLimitPrice: BigDecimal?,
        underlyingSpot: BigDecimal?,
        initialSnapshot: AlpacaOptionSnapshot? = null,
        resources: Resources,
        scope: CoroutineScope,
    ): OptionTradeStore {
        val normalized = contractSymbol.trim().uppercase()
        val state = _uiState.value
        val descriptor = com.zhmushan.vicu.core.model.OptionContractDescriptor.parse(normalized)
        val existingOptionPosition = state.portfolio.positions.firstOrNull {
            it.symbol.equals(normalized, ignoreCase = true)
        }
        val existingUnderlyingPosition = state.portfolio.positions.firstOrNull {
            it.symbol.equals(descriptor.underlyingSymbol, ignoreCase = true)
        }
        val resolvedSnapshot = initialSnapshot ?: if (state.isDemoMode || state.activeAccountContext == null) {
            DemoOptionsFixture.snapshotForContract(normalized, underlyingSpot)
        } else {
            null
        }
        return OptionTradeStore(
            contractSymbol = normalized,
            initialSide = initialSide,
            initialLimitPrice = initialLimitPrice,
            initialUnderlyingPrice = underlyingSpot,
            initialSnapshot = resolvedSnapshot,
            initialAccount = state.portfolio.account,
            initialOptionPosition = existingOptionPosition,
            initialUnderlyingPosition = existingUnderlyingPosition,
            environment = state.environment,
            isDemoMode = state.isDemoMode || state.activeAccountContext == null,
            resources = resources,
            submitHandler = { wireDraft, clientOrderId, referencePrice, confirmedEnv ->
                submitOrder(
                    originalOrderType = OrderType.LIMIT,
                    wireDraft = wireDraft,
                    clientOrderId = clientOrderId,
                    referencePrice = referencePrice,
                    confirmedEnvironment = confirmedEnv,
                )
            },
            scope = scope,
        )
    }

    fun loadOrPollStockInsight(symbol: String, forceRefresh: Boolean = false) {
        val clean = symbol.trim().uppercase()
        if (clean.isEmpty()) return
        val state = _uiState.value
        if (state.isDemoMode || state.activeAccountContext == null) {
            val spot = DemoAssetDetailFixture.demoSnapshot(clean).effectivePrice
            val ready = DemoIntelligenceFixture.stockInsight(clean, spot)
            _uiState.update { cur ->
                cur.copy(
                    markets = cur.markets.copy(
                        stockInsightsBySymbol = cur.markets.stockInsightsBySymbol + (clean to ready),
                    ),
                )
            }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                marketIntelligenceRepository.pollStockInsight(
                    symbol = clean,
                    forceInitialRefresh = forceRefresh,
                    onUpdate = { fetch ->
                        _uiState.update { cur ->
                            cur.copy(
                                markets = cur.markets.copy(
                                    stockInsightsBySymbol = cur.markets.stockInsightsBySymbol + (clean to fetch),
                                ),
                            )
                        }
                    },
                )
            }
        }
    }

    suspend fun refreshStockInsightNow(symbol: String): StockInsightFetch {
        val clean = symbol.trim().uppercase()
        if (clean.isEmpty()) return StockInsightFetch.Unavailable
        val state = _uiState.value
        val fetch = if (state.isDemoMode || state.activeAccountContext == null) {
            val spot = DemoAssetDetailFixture.demoSnapshot(clean).effectivePrice
            DemoIntelligenceFixture.stockInsight(clean, spot)
        } else {
            withContext(Dispatchers.IO) {
                runCatching {
                    marketIntelligenceRepository.fetchStockInsight(clean, forceRefresh = true)
                }.getOrDefault(StockInsightFetch.Unavailable)
            }
        }
        _uiState.update { cur ->
            cur.copy(
                markets = cur.markets.copy(
                    stockInsightsBySymbol = cur.markets.stockInsightsBySymbol + (clean to fetch),
                ),
            )
        }
        return fetch
    }

    fun loadThemeBrief(slug: String) {
        val clean = slug.trim().lowercase()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            fetchOrRefreshThemeBrief(clean, forceRefresh = false)
        }
    }

    suspend fun fetchOrRefreshThemeBrief(slug: String, forceRefresh: Boolean = true): CloudThemeBrief? {
        val clean = slug.trim().lowercase()
        if (clean.isEmpty()) return null
        val state = _uiState.value
        val theme = themesState.value.catalog.firstOrNull { it.id == clean }
        val quotePct = (themesState.value.quotesBySlug[clean]?.quote ?: theme?.quote)?.changePercent
        val brief = if (state.isDemoMode || state.activeAccountContext == null) {
            DemoIntelligenceFixture.themeBrief(
                slug = clean,
                title = theme?.title ?: clean,
                changePercent = quotePct,
            )
        } else {
            withContext(Dispatchers.IO) {
                runCatching {
                    marketIntelligenceRepository.fetchThemeBrief(clean, forceRefresh = forceRefresh)
                }.getOrNull()
            }
        }
        if (brief != null) {
            _uiState.update { cur ->
                cur.copy(
                    markets = cur.markets.copy(
                        themeBriefsBySlug = cur.markets.themeBriefsBySlug + (clean to brief),
                    ),
                )
            }
        }
        return brief
    }

    suspend fun refreshMarketPulseNow() {
        val state = _uiState.value
        val fresh = if (state.isDemoMode || state.activeAccountContext == null) {
            DemoIntelligenceFixture.marketPulse()
        } else {
            withContext(Dispatchers.IO) {
                runCatching { marketIntelligenceRepository.fetchMarketPulse(forceRefresh = true) }.getOrNull()
            }
        }
        if (fresh != null) {
            _uiState.update { cur ->
                cur.copy(markets = cur.markets.copy(pulse = fresh))
            }
        }
    }

    fun buildPortfolioIntelligenceSnapshot(isChineseLocale: Boolean): PortfolioIntelligenceSnapshot {
        val p = _uiState.value.portfolio
        return LocalPortfolioIntelligenceEngine.analyzeSync(
            account = p.account,
            positions = p.positions,
            orders = p.recentOrders,
            isChineseLocale = isChineseLocale,
        )
    }

    fun fifoSummaryForSymbol(symbol: String, currentPrice: BigDecimal?): SymbolFifoSummary {
        val clean = symbol.trim().uppercase()
        val p = _uiState.value.portfolio
        val posQty = p.positions.firstOrNull { it.symbol.equals(clean, ignoreCase = true) }?.let { pos ->
            val raw = pos.quantityDecimal ?: BigDecimal.ZERO
            if (pos.side.equals("short", ignoreCase = true) && raw > BigDecimal.ZERO) raw.negate() else raw
        }
        val ordersForSym = p.recentOrders.filter { it.symbol.equals(clean, ignoreCase = true) }
        return FifoPerformanceEngine.summarizeSymbol(
            symbol = clean,
            orders = ordersForSym,
            currentPrice = currentPrice,
            currentPositionQuantity = posQty,
        )
    }

    fun createAssetDetailStore(
        symbol: String,
        scope: CoroutineScope,
        isChineseLocale: Boolean = false,
    ): AssetDetailStore {
        val normalized = symbol.trim().uppercase()
        val state = _uiState.value
        val initialQuote = state.markets.liveQuotesBySymbol[normalized]
            ?: watchlistsState.value.quotesBySymbol[normalized]
        val initialPosition = state.portfolio.positions.firstOrNull {
            it.symbol.equals(normalized, ignoreCase = true)
        }
        val ctx = state.activeAccountContext
        val dataSource = if (state.isDemoMode || ctx == null) {
            DemoAssetDetailDataSource(isChineseLocale = { isChineseLocale })
        } else {
            LiveAssetDetailDataSource(
                gateway = assetDetailGateway,
                context = ctx,
                isChineseLocale = { isChineseLocale },
            )
        }
        return AssetDetailStore(
            rawSymbol = normalized,
            dataSource = dataSource,
            scope = scope,
            initialQuote = initialQuote,
            initialPosition = initialPosition,
            alpacaStreamEvents = realtimeCoordinator.alpacaEvents,
            vicuStreamQuotes = realtimeCoordinator.quoteUpdates,
            initialShowsTradeMarkers = state.showsChartTradeMarkers,
        )
    }

    fun subscribeAssetDetailStream(symbol: String) {
        val state = _uiState.value
        if (state.isDemoMode) return
        val ctx = state.activeAccountContext ?: return
        val normalized = symbol.trim().uppercase()
        if (normalized.isEmpty()) return
        when (ctx.route) {
            is BrokerExecutionRoute.VicuManaged -> realtimeCoordinator.subscribeQuoteSymbols(listOf(normalized))
            is BrokerExecutionRoute.Direct -> realtimeCoordinator.subscribeDirectAsset(normalized)
        }
    }

    fun unsubscribeAssetDetailStream(symbol: String) {
        val state = _uiState.value
        if (state.isDemoMode) return
        val ctx = state.activeAccountContext ?: return
        val normalized = symbol.trim().uppercase()
        if (normalized.isEmpty()) return
        when (ctx.route) {
            is BrokerExecutionRoute.VicuManaged -> realtimeCoordinator.unsubscribeQuoteSymbols(listOf(normalized))
            is BrokerExecutionRoute.Direct -> realtimeCoordinator.unsubscribeDirectAsset(normalized)
        }
    }

    fun createTradeStore(
        symbol: String,
        initialSide: OrderSide,
        initialOrderType: OrderType = OrderType.MARKET,
        seedPrice: BigDecimal? = null,
        scope: CoroutineScope,
    ): TradeStore {
        val normalized = symbol.trim().uppercase().ifEmpty { "NVDA" }
        val state = _uiState.value
        val existingPosition = state.portfolio.positions.firstOrNull {
            it.symbol.equals(normalized, ignoreCase = true)
        }
        val liveQuote = state.markets.liveQuotesBySymbol[normalized]
            ?: watchlistsState.value.quotesBySymbol[normalized]
        val resolvedFeed = when (state.activeAccountContext?.route) {
            is BrokerExecutionRoute.VicuManaged -> AlpacaMarketDataFeed.VICU_SERVER
            else -> AlpacaMarketDataFeed.IEX
        }
        val seedAsset: AlpacaAsset? = if (state.isDemoMode || state.activeAccountContext == null) {
            DemoAssetDetailFixture.demoAsset(normalized)
        } else {
            AlpacaAsset(
                id = normalized,
                symbol = normalized,
                name = normalized,
                assetClass = "us_equity",
                status = "active",
                tradable = true,
                marginable = existingPosition?.assetMarginable ?: true,
                shortable = true,
                fractionable = true,
            )
        }
        val demoSnap = if (state.isDemoMode || state.activeAccountContext == null) {
            DemoAssetDetailFixture.demoSnapshot(normalized)
        } else {
            null
        }
        val seedReferencePrice = seedPrice?.takeIf { it > BigDecimal.ZERO }
            ?: liveQuote?.effectivePrice
            ?: liveQuote?.lastDone
            ?: existingPosition?.currentPriceDecimal
            ?: demoSnap?.effectivePrice

        val seedContext = TradeSeedContext(
            account = state.portfolio.account,
            asset = seedAsset,
            position = existingPosition,
            latestQuote = demoSnap?.latestQuote,
            latestTrade = demoSnap?.latestTrade,
            referencePrice = seedReferencePrice,
            feed = resolvedFeed,
            supportsBracketOrders = state.supportsBracketOrders,
            isDemoMode = state.isDemoMode || state.activeAccountContext == null,
        )

        val dataSource = object : TradeDataSource {
            override suspend fun loadTradeContext(symbol: String, feed: AlpacaMarketDataFeed): TradeContext {
                val targetSymbol = symbol.trim().uppercase()
                val snapshotState = _uiState.value
                val ctx = snapshotState.activeAccountContext
                if (snapshotState.isDemoMode || ctx == null) {
                    val demoAccount = snapshotState.portfolio.account ?: DemoPortfolioFixture.account
                    val demoPos = snapshotState.portfolio.positions.firstOrNull {
                        it.symbol.equals(targetSymbol, ignoreCase = true)
                    }
                    val asset = DemoAssetDetailFixture.demoAsset(targetSymbol)
                    val snap = DemoAssetDetailFixture.demoSnapshot(targetSymbol)
                    return TradeContext(
                        account = demoAccount,
                        asset = asset,
                        position = demoPos,
                        snapshot = snap,
                        feed = AlpacaMarketDataFeed.IEX,
                        activeSession = null,
                    )
                }

                return coroutineScope {
                    val accountDeferred = async {
                        runCatching { brokerGateway.fetchAccount(ctx) }.getOrNull()
                            ?: _uiState.value.portfolio.account
                    }
                    val positionsDeferred = async {
                        runCatching { brokerGateway.fetchPositions(ctx) }.getOrNull()
                            ?: _uiState.value.portfolio.positions
                    }
                    val assetDeferred = async { assetDetailGateway.fetchAsset(targetSymbol, ctx) }
                    val snapshotDeferred = async {
                        runCatching { assetDetailGateway.fetchResolvedSnapshot(targetSymbol, ctx) }.getOrNull()
                    }
                    val account = accountDeferred.await()
                        ?: throw IllegalStateException("Account unavailable.")
                    val positions = positionsDeferred.await()
                    val pos = positions.firstOrNull { it.symbol.equals(targetSymbol, ignoreCase = true) }
                    val asset = assetDeferred.await()
                    val resolved = snapshotDeferred.await()
                    TradeContext(
                        account = account,
                        asset = asset,
                        position = pos,
                        snapshot = resolved?.snapshot,
                        feed = resolved?.feed ?: feed,
                        activeSession = resolved?.activeSession,
                    )
                }
            }

            override suspend fun submitOrder(
                originalOrderType: OrderType,
                wireDraft: OrderDraft,
                clientOrderId: String,
                referencePrice: BigDecimal?,
                confirmedEnvironment: TradeEnvironment,
            ): AlpacaOrder = this@VicuAppViewModel.submitOrder(
                originalOrderType = originalOrderType,
                wireDraft = wireDraft,
                clientOrderId = clientOrderId,
                referencePrice = referencePrice,
                confirmedEnvironment = confirmedEnvironment,
            )
        }

        return TradeStore(
            symbol = normalized,
            initialSide = initialSide,
            initialOrderType = initialOrderType,
            allowsFractionalShares = state.allowsFractionalShares,
            environment = state.environment,
            canTrade = state.portfolio.account?.let {
                it.tradingBlocked != true && it.accountBlocked != true && it.tradeSuspendedByUser != true
            } ?: true,
            seed = seedContext,
            dataSource = dataSource,
            scope = scope,
            alpacaStreamEvents = realtimeCoordinator.alpacaEvents,
            vicuStreamQuotes = realtimeCoordinator.quoteUpdates,
            onFractionalAutoEnabled = { setAllowsFractionalShares(true) },
        )
    }

    suspend fun submitOrder(
        originalOrderType: OrderType,
        wireDraft: OrderDraft,
        clientOrderId: String,
        referencePrice: BigDecimal?,
        confirmedEnvironment: TradeEnvironment? = null,
    ): AlpacaOrder = submitMutex.withLock {
        val state = _uiState.value
        val activeEnv = state.environment
        if (confirmedEnvironment != null && confirmedEnvironment != activeEnv) {
            throw BrokerError.BrokerRejected(
                "Trade environment changed (${activeEnv.rawValue}). Please re-review your order.",
            )
        }

        val ctx = state.activeAccountContext
        if (state.isDemoMode || ctx == null) {
            val baseAccount = state.portfolio.account ?: DemoPortfolioFixture.account
            val mutation = DemoTradingEngine.submitOrder(
                originalOrderType = originalOrderType,
                wireDraft = wireDraft,
                clientOrderId = clientOrderId,
                referencePrice = referencePrice,
                account = baseAccount,
                positions = state.portfolio.positions,
                orders = state.portfolio.recentOrders,
                activities = state.accountActivity.items,
            )
            _uiState.update { cur ->
                cur.copy(
                    portfolio = cur.portfolio.copy(
                        account = mutation.account,
                        positions = mutation.positions,
                        recentOrders = sortOrdersNewestFirst(mutation.orders),
                        cachedAtEpochMs = System.currentTimeMillis(),
                    ),
                    accountActivity = cur.accountActivity.copy(
                        items = mutation.activities,
                    ),
                )
            }
            mutation.events.forEach { realtimeCoordinator.emitSimulatedTradeUpdate(it) }
            orderNotificationManager?.onOrderSubmitted(
                order = mutation.order,
                preferences = _uiState.value.notificationPreferences,
                isChinese = isChineseAppLocale(),
            )
            reconcileOngoingNotifications(_uiState.value.portfolio.recentOrders)
            return@withLock mutation.order
        }

        val submitted = brokerGateway.submitOrder(wireDraft, clientOrderId, ctx)
        _uiState.update { cur ->
            cur.copy(
                portfolio = cur.portfolio.copy(
                    recentOrders = upsertOrderList(cur.portfolio.recentOrders, submitted),
                ),
            )
        }
        orderNotificationManager?.onOrderSubmitted(
            order = submitted,
            preferences = _uiState.value.notificationPreferences,
            isChinese = isChineseAppLocale(),
        )
        reconcileOngoingNotifications(_uiState.value.portfolio.recentOrders)
        scheduleStreamPortfolioRefresh(ctx, delayMs = 250L)
        return@withLock submitted
    }

    suspend fun replaceOrder(
        order: AlpacaOrder,
        request: AlpacaReplaceOrderRequest,
    ): Result<AlpacaOrder> {
        if (!tryAcquireOrderMutationLock(order.id)) {
            return Result.failure(IllegalStateException("Order update is already in progress."))
        }
        try {
            val state = _uiState.value
            val ctx = state.activeAccountContext
            if (state.isDemoMode || ctx == null) {
                val baseAccount = state.portfolio.account ?: DemoPortfolioFixture.account
                val mutation = DemoTradingEngine.replaceOrder(
                    order = order,
                    request = request,
                    account = baseAccount,
                    positions = state.portfolio.positions,
                    orders = state.portfolio.recentOrders,
                    activities = state.accountActivity.items,
                )
                _uiState.update { cur ->
                    cur.copy(
                        portfolio = cur.portfolio.copy(
                            account = mutation.account,
                            positions = mutation.positions,
                            recentOrders = sortOrdersNewestFirst(mutation.orders),
                            cachedAtEpochMs = System.currentTimeMillis(),
                        ),
                    )
                }
                mutation.events.forEach { realtimeCoordinator.emitSimulatedTradeUpdate(it) }
                return Result.success(mutation.order)
            }

            val replacement = brokerGateway.replaceOrder(order.id, request, ctx)
            val nowIso = AlpacaDateParser.formatIsoUtc(System.currentTimeMillis())
            _uiState.update { cur ->
                val superseded = order.copy(
                    status = "replaced",
                    updatedAt = nowIso,
                    replacedAt = nowIso,
                    replacedBy = replacement.id,
                )
                var merged = upsertOrderList(cur.portfolio.recentOrders, superseded)
                merged = upsertOrderList(merged, replacement)
                cur.copy(
                    portfolio = cur.portfolio.copy(recentOrders = merged),
                )
            }
            scheduleStreamPortfolioRefresh(ctx, delayMs = 300L)
            return Result.success(replacement)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (err: Throwable) {
            return Result.failure(err)
        } finally {
            releaseOrderMutationLock(order.id)
        }
    }

    suspend fun cancelOrder(order: AlpacaOrder): Result<AlpacaOrder?> {
        if (!tryAcquireOrderMutationLock(order.id)) {
            return Result.failure(IllegalStateException("Order cancellation is already in progress."))
        }
        try {
            val state = _uiState.value
            val ctx = state.activeAccountContext
            if (state.isDemoMode || ctx == null) {
                val baseAccount = state.portfolio.account ?: DemoPortfolioFixture.account
                val mutation = DemoTradingEngine.cancelOrder(
                    order = order,
                    account = baseAccount,
                    positions = state.portfolio.positions,
                    orders = state.portfolio.recentOrders,
                    activities = state.accountActivity.items,
                )
                _uiState.update { cur ->
                    cur.copy(
                        portfolio = cur.portfolio.copy(
                            account = mutation.account,
                            positions = mutation.positions,
                            recentOrders = sortOrdersNewestFirst(mutation.orders),
                            cachedAtEpochMs = System.currentTimeMillis(),
                        ),
                    )
                }
                mutation.events.forEach { realtimeCoordinator.emitSimulatedTradeUpdate(it) }
                return Result.success(mutation.order)
            }

            brokerGateway.cancelOrder(order.id, ctx)
            val refreshed = runCatching { brokerGateway.fetchOrder(order.id, nested = true, context = ctx) }
                .getOrNull()
                ?: order.copy(
                    status = "pending_cancel",
                    updatedAt = AlpacaDateParser.formatIsoUtc(System.currentTimeMillis()),
                )
            _uiState.update { cur ->
                cur.copy(
                    portfolio = cur.portfolio.copy(
                        recentOrders = upsertOrderList(cur.portfolio.recentOrders, refreshed),
                    ),
                )
            }
            reconcileOngoingNotifications(_uiState.value.portfolio.recentOrders)
            scheduleStreamPortfolioRefresh(ctx, delayMs = 300L)
            return Result.success(refreshed)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (err: Throwable) {
            return Result.failure(err)
        } finally {
            releaseOrderMutationLock(order.id)
        }
    }

    suspend fun fetchOrderDetail(orderId: String): AlpacaOrder? {
        val state = _uiState.value
        val cached = state.portfolio.recentOrders.firstOrNull { it.id == orderId }
        val ctx = state.activeAccountContext
        if (state.isDemoMode || ctx == null) {
            return cached
        }
        val fetched = runCatching { brokerGateway.fetchOrder(orderId, nested = true, context = ctx) }.getOrNull()
        if (fetched != null) {
            _uiState.update { cur ->
                cur.copy(
                    portfolio = cur.portfolio.copy(
                        recentOrders = upsertOrderList(cur.portfolio.recentOrders, fetched),
                    ),
                )
            }
        }
        return fetched ?: cached
    }

    suspend fun fetchSymbolOrders(symbol: String): List<AlpacaOrder> {
        val normalized = symbol.trim().uppercase()
        val state = _uiState.value
        val localMatches = state.portfolio.recentOrders.filter {
            it.symbol.equals(normalized, ignoreCase = true)
        }
        val ctx = state.activeAccountContext
        if (state.isDemoMode || ctx == null) {
            return localMatches
        }
        val remote = runCatching {
            brokerGateway.fetchSymbolOrders(symbol = normalized, limit = 200, context = ctx)
        }.getOrNull() ?: return localMatches

        val combined = LinkedHashMap<String, AlpacaOrder>()
        remote.forEach { combined[it.id] = it }
        localMatches.forEach { if (!combined.containsKey(it.id)) combined[it.id] = it }
        return combined.values.toList()
    }

    private fun handleTradeUpdateEvent(event: AlpacaTradeUpdateEvent) {
        val order = event.order
        _uiState.update { cur ->
            var nextOrders = upsertOrderList(cur.portfolio.recentOrders, order)
            if (event.eventType == AlpacaTradeUpdateType.REPLACED && !order.replaces.isNullOrBlank()) {
                val oldIdx = nextOrders.indexOfFirst { it.id == order.replaces }
                if (oldIdx >= 0) {
                    val superseded = nextOrders[oldIdx].copy(
                        status = "replaced",
                        replacedBy = order.id,
                        replacedAt = event.timestamp ?: order.updatedAt,
                    )
                    nextOrders = nextOrders.toMutableList().apply { set(oldIdx, superseded) }
                }
            }
            cur.copy(
                portfolio = cur.portfolio.copy(
                    recentOrders = nextOrders,
                ),
            )
        }

        val state = _uiState.value
        val isZh = isChineseAppLocale()
        orderNotificationManager?.onTradeUpdate(
            event = event,
            preferences = state.notificationPreferences,
            isChinese = isZh,
        )
        reconcileOngoingNotifications(state.portfolio.recentOrders)

        val ctx = state.activeAccountContext
        if (!state.isDemoMode && ctx != null && shouldTriggerPortfolioRefresh(event.eventType)) {
            scheduleStreamPortfolioRefresh(ctx, delayMs = 500L)
        }
    }

    private fun reconcileOngoingNotifications(orders: List<AlpacaOrder>) {
        val st = _uiState.value
        orderNotificationManager?.reconcileOrders(
            orders = orders,
            preferences = st.notificationPreferences,
            liveSettings = st.liveActivitySettings,
            isChinese = isChineseAppLocale(),
        )
    }

    private fun isChineseAppLocale(): Boolean = when (_uiState.value.appLanguage) {
        AppLanguage.SIMPLIFIED_CHINESE -> true
        AppLanguage.ENGLISH -> false
        AppLanguage.SYSTEM -> Locale.getDefault().language.startsWith("zh", ignoreCase = true)
    }

    private fun shouldTriggerPortfolioRefresh(type: AlpacaTradeUpdateType): Boolean = when (type) {
        AlpacaTradeUpdateType.FILL,
        AlpacaTradeUpdateType.PARTIAL_FILL,
        AlpacaTradeUpdateType.CANCELED,
        AlpacaTradeUpdateType.EXPIRED,
        AlpacaTradeUpdateType.REPLACED,
        AlpacaTradeUpdateType.REJECTED,
        AlpacaTradeUpdateType.DONE_FOR_DAY,
        -> true
        else -> false
    }

    private fun scheduleStreamPortfolioRefresh(context: ActiveAccountContext, delayMs: Long) {
        streamPortfolioRefreshJob?.cancel()
        streamPortfolioRefreshJob = viewModelScope.launch {
            delay(delayMs)
            val active = _uiState.value.activeAccountContext ?: return@launch
            if (active.cacheScopeId == context.cacheScopeId) {
                fetchRemotePortfolio(active, isPullRefresh = false)
            }
        }
    }

    private fun tryAcquireOrderMutationLock(orderId: String): Boolean = synchronized(mutatingOrderLock) {
        mutatingOrderIds.add(orderId)
    }

    private fun releaseOrderMutationLock(orderId: String) {
        synchronized(mutatingOrderLock) {
            mutatingOrderIds.remove(orderId)
        }
    }

    private fun upsertOrderList(existing: List<AlpacaOrder>, order: AlpacaOrder): List<AlpacaOrder> {
        val merged = existing.filterNot { it.id == order.id } + order
        return sortOrdersNewestFirst(merged)
    }

    private fun sortOrdersNewestFirst(orders: List<AlpacaOrder>): List<AlpacaOrder> =
        orders.sortedWith(
            compareByDescending<AlpacaOrder> { order ->
                AlpacaDateParser.parseEpochMillis(order.submittedAt ?: order.createdAt ?: order.updatedAt) ?: Long.MIN_VALUE
            }.thenByDescending { it.id },
        )

    fun signOutAndClearKeys(onComplete: () -> Unit = {}) {
        if (_uiState.value.isSigningOut) return
        _uiState.update { it.copy(isSigningOut = true) }

        pollingController.stop()
        realtimeCoordinator.onAccountContextChanged(null)
        orderNotificationManager?.clearAll()

        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                if (sessionStore.load() != null) {
                    runCatching { authService.logout() }
                }
                runCatching { sessionStore.clear() }
                runCatching { credentialStore.clearAll() }
                runCatching { deviceKeyStore.clear() }
                runCatching { portfolioCacheStore.clearAll() }
                runCatching { marketCacheStore.clearAll() }
                runCatching { watchlistCacheStore.clearAll() }
                runCatching { optionCacheStore?.clearAll() }
                runCatching { clearShareCacheAction() }
                preferencesStore.clearAccountBindings()
            }

            themesCoordinator.resetForContext(null)
            watchlistsStore.reset()
            searchStore.reset()

            _uiState.update {
                it.copy(
                    isSigningOut = false,
                    activeAccountContext = null,
                    vicuSession = null,
                    directCredentials = null,
                    isDemoMode = false,
                    pendingOAuthState = null,
                    showOAuthRetryHint = false,
                    authErrorMessage = null,
                    activeSigningKeyIdPrefix = null,
                    portfolio = PortfolioUiState(),
                    accountActivity = AccountActivityUiState(),
                    markets = MarketsUiState(segment = MarketsSegment.fromRaw(preferencesStore.marketsSegmentRaw)),
                )
            }
            onComplete()
            _events.send(VicuAppEvent.NavigateToOnboarding)
        }
    }

    class Factory(private val container: VicuAppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return VicuAppViewModel(
                preferencesStore = container.preferencesStore,
                deviceKeyStore = container.deviceKeyStore,
                credentialStore = container.credentialStore,
                sessionStore = container.sessionStore,
                portfolioCacheStore = container.portfolioCacheStore,
                marketCacheStore = container.marketCacheStore,
                watchlistCacheStore = container.watchlistCacheStore,
                sessionCoordinator = container.sessionCoordinator,
                authService = container.authClient,
                alpacaService = container.alpacaClient,
                brokerGateway = container.brokerGateway,
                marketsGateway = container.marketsGateway,
                watchlistsGateway = container.watchlistsGateway,
                assetDetailGateway = container.assetDetailGateway,
                realtimeCoordinator = container.realtimeCoordinator,
                recentSearchPreferences = container.recentSearchPreferences,
                watchlistPreferences = container.watchlistPreferences,
                optionsGateway = container.optionsGateway,
                marketIntelligenceRepository = container.marketIntelligenceRepository,
                optionCacheStore = container.optionCacheStore,
                orderNotificationManager = container.orderNotificationManager,
                clearShareCacheAction = container::clearShareCache,
            ) as T
        }
    }
}
