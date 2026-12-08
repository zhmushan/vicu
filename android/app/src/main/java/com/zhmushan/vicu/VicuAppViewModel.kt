package com.zhmushan.vicu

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
import com.zhmushan.vicu.core.model.AlpacaCredentials
import com.zhmushan.vicu.core.model.AlpacaMarketDataFeed
import com.zhmushan.vicu.core.model.AlpacaOrder
import com.zhmushan.vicu.core.model.AlpacaPosition
import com.zhmushan.vicu.core.model.AppAppearanceMode
import com.zhmushan.vicu.core.model.AppLanguage
import com.zhmushan.vicu.core.model.BrokerExecutionRoute
import com.zhmushan.vicu.core.model.BrokerMarketSchedule
import com.zhmushan.vicu.core.model.CloudMarketPulse
import com.zhmushan.vicu.core.model.CloudMarketTemperature
import com.zhmushan.vicu.core.model.HomePositionSortOrder
import com.zhmushan.vicu.core.model.InvestmentThemeSort
import com.zhmushan.vicu.core.model.MarketIndexQuote
import com.zhmushan.vicu.core.model.MarketOverview
import com.zhmushan.vicu.core.model.MarketSearchScope
import com.zhmushan.vicu.core.model.MarketSessionSchedule
import com.zhmushan.vicu.core.model.MarketSessionSnapshot
import com.zhmushan.vicu.core.model.PositionAssetCategory
import com.zhmushan.vicu.core.model.ThemeMemberSort
import com.zhmushan.vicu.core.model.TradeEnvironment
import com.zhmushan.vicu.core.model.VicuLiveQuoteUpdate
import com.zhmushan.vicu.core.model.VicuSession
import com.zhmushan.vicu.core.model.WatchlistSortOrder
import com.zhmushan.vicu.core.network.alpaca.AlpacaService
import com.zhmushan.vicu.core.network.auth.AlpacaOAuthCallbackParser
import com.zhmushan.vicu.core.network.auth.AlpacaOAuthWebResult
import com.zhmushan.vicu.core.network.broker.AssetDetailGateway
import com.zhmushan.vicu.core.network.broker.BrokerGateway
import com.zhmushan.vicu.core.network.broker.MarketsGateway
import com.zhmushan.vicu.core.network.broker.RealtimeEventCoordinator
import com.zhmushan.vicu.core.network.broker.WatchlistsGateway
import com.zhmushan.vicu.core.network.vicuserver.VicuAuthService
import com.zhmushan.vicu.core.network.vicuserver.VicuMarketStreamState
import com.zhmushan.vicu.core.network.vicuserver.VicuSessionCoordinator
import com.zhmushan.vicu.core.storage.AppPreferencesStore
import com.zhmushan.vicu.core.storage.CredentialStore
import com.zhmushan.vicu.core.storage.DeviceKeyHardwareBacking
import com.zhmushan.vicu.core.storage.DeviceKeyStoreContract
import com.zhmushan.vicu.core.storage.VicuSessionStore
import com.zhmushan.vicu.core.storage.cache.MarketCacheStore
import com.zhmushan.vicu.core.storage.cache.PortfolioCacheStore
import com.zhmushan.vicu.core.storage.cache.WatchlistCacheStore
import com.zhmushan.vicu.feature.asset.store.AssetDetailStore
import com.zhmushan.vicu.feature.asset.store.DemoAssetDetailDataSource
import com.zhmushan.vicu.feature.asset.store.LiveAssetDetailDataSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
) {
    val isConnectedOrDemo: Boolean
        get() = activeAccountContext != null || isDemoMode

    val connectionModeKind: AccountConnectionModeKind?
        get() = activeAccountContext?.modeKind

    val hasVicuSession: Boolean
        get() = vicuSession != null
}

sealed interface VicuAppEvent {
    data object NavigateToHome : VicuAppEvent
    data object NavigateToOnboarding : VicuAppEvent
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
) : ViewModel() {

    private val _uiState = MutableStateFlow(createInitialUiState())
    val uiState: StateFlow<VicuAppUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<VicuAppEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<VicuAppEvent> = _events.asSharedFlow()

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
            if (hasVicu) runCatching { marketsGateway.fetchMarketPulse() }.getOrNull() else null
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
                _events.emit(VicuAppEvent.NavigateToHome)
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
                _events.emit(VicuAppEvent.NavigateToHome)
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
            _events.emit(VicuAppEvent.NavigateToHome)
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
            loadDemoExperience()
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

    fun signOutAndClearKeys(onComplete: () -> Unit = {}) {
        if (_uiState.value.isSigningOut) return
        _uiState.update { it.copy(isSigningOut = true) }

        pollingController.stop()
        realtimeCoordinator.onAccountContextChanged(null)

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
            _events.emit(VicuAppEvent.NavigateToOnboarding)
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
            ) as T
        }
    }
}
