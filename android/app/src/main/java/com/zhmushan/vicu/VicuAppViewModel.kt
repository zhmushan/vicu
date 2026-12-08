package com.zhmushan.vicu

import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.zhmushan.vicu.core.model.AccountConnectionModeKind
import com.zhmushan.vicu.core.model.AccountContextResolver
import com.zhmushan.vicu.core.model.ActiveAccountContext
import com.zhmushan.vicu.core.model.AlpacaAccount
import com.zhmushan.vicu.core.model.AlpacaCredentials
import com.zhmushan.vicu.core.model.AlpacaPosition
import com.zhmushan.vicu.core.model.AppAppearanceMode
import com.zhmushan.vicu.core.model.AppLanguage
import com.zhmushan.vicu.core.model.TradeEnvironment
import com.zhmushan.vicu.core.model.VicuSession
import com.zhmushan.vicu.core.network.alpaca.AlpacaService
import com.zhmushan.vicu.core.network.auth.AlpacaOAuthCallbackParser
import com.zhmushan.vicu.core.network.auth.AlpacaOAuthWebResult
import com.zhmushan.vicu.core.network.broker.BrokerGateway
import com.zhmushan.vicu.core.network.vicuserver.VicuAuthService
import com.zhmushan.vicu.core.network.vicuserver.VicuSessionCoordinator
import com.zhmushan.vicu.core.storage.AppPreferencesStore
import com.zhmushan.vicu.core.storage.CredentialStore
import com.zhmushan.vicu.core.storage.DeviceKeyHardwareBacking
import com.zhmushan.vicu.core.storage.DeviceKeyStoreContract
import com.zhmushan.vicu.core.storage.VicuSessionStore
import com.zhmushan.vicu.core.storage.cache.PortfolioCacheStore
import kotlinx.coroutines.CancellationException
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

data class PortfolioUiState(
    val account: AlpacaAccount? = null,
    val positions: List<AlpacaPosition> = emptyList(),
    val isLoadingInitial: Boolean = false,
    val isRefreshing: Boolean = false,
    val isFromCache: Boolean = false,
    val cachedAtEpochMs: Long? = null,
    val errorMessage: String? = null,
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
) {
    val isConnectedOrDemo: Boolean
        get() = activeAccountContext != null || isDemoMode

    val connectionModeKind: AccountConnectionModeKind?
        get() = activeAccountContext?.modeKind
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
    private val sessionCoordinator: VicuSessionCoordinator,
    private val authService: VicuAuthService,
    private val alpacaService: AlpacaService,
    private val brokerGateway: BrokerGateway,
) : ViewModel() {

    private val _uiState = MutableStateFlow(createInitialUiState())
    val uiState: StateFlow<VicuAppUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<VicuAppEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<VicuAppEvent> = _events.asSharedFlow()

    init {
        sessionCoordinator.setSessionInvalidationHandler {
            viewModelScope.launch {
                reconcileSessionState(shouldRefresh = false)
            }
        }
        bootstrapPortfolio()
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
        )
    }

    private fun bootstrapPortfolio() {
        val initial = _uiState.value
        val activeCtx = initial.activeAccountContext
        if (activeCtx != null) {
            viewModelScope.launch {
                hydrateFromCacheThenRefresh(activeCtx)
            }
        } else if (initial.isDemoMode) {
            loadDemoPortfolio()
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

        _uiState.update {
            it.copy(
                activeAccountContext = resolvedCtx,
                vicuSession = session,
                directCredentials = directCreds,
                activeSigningKeyIdPrefix = signingKey?.keyId?.take(12),
            )
        }
        if (resolvedCtx != null && shouldRefresh) {
            hydrateFromCacheThenRefresh(resolvedCtx)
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
            _uiState.update {
                it.copy(
                    activeAccountContext = resolvedCtx,
                    directCredentials = directCreds,
                    portfolio = PortfolioUiState(),
                )
            }
            if (resolvedCtx != null) {
                hydrateFromCacheThenRefresh(resolvedCtx)
            } else if (_uiState.value.isDemoMode) {
                loadDemoPortfolio()
            }
        }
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
            // Still parse callback to verify security error feedback if invoked externally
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
                resolution.context?.let { hydrateFromCacheThenRefresh(it) }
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

                _uiState.update {
                    it.copy(
                        isConnectingDirect = false,
                        isDemoMode = false,
                        directCredentials = creds,
                        activeAccountContext = ctx,
                        portfolio = PortfolioUiState(
                            account = account,
                            positions = positions,
                            isLoadingInitial = false,
                            isRefreshing = false,
                            isFromCache = false,
                            cachedAtEpochMs = System.currentTimeMillis(),
                            errorMessage = null,
                        ),
                    )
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
        loadDemoPortfolio()
        viewModelScope.launch {
            _events.emit(VicuAppEvent.NavigateToHome)
        }
    }

    private fun loadDemoPortfolio() {
        _uiState.update {
            it.copy(
                portfolio = PortfolioUiState(
                    account = DemoPortfolioFixture.account,
                    positions = DemoPortfolioFixture.positions,
                    isLoadingInitial = false,
                    isRefreshing = false,
                    isFromCache = false,
                    cachedAtEpochMs = System.currentTimeMillis(),
                    errorMessage = null,
                ),
            )
        }
    }

    fun refreshPortfolio() {
        val ctx = _uiState.value.activeAccountContext
        if (ctx != null) {
            viewModelScope.launch {
                fetchRemotePortfolio(ctx, isPullRefresh = true)
            }
        } else if (_uiState.value.isDemoMode) {
            loadDemoPortfolio()
        }
    }

    private suspend fun hydrateFromCacheThenRefresh(context: ActiveAccountContext) {
        val cached = withContext(Dispatchers.IO) {
            runCatching { portfolioCacheStore.loadPortfolio(context.cacheScopeId) }.getOrNull()
        }

        if (cached != null && cached.account != null) {
            // Instant frame-0 render from Room WAL cache with zero full-screen spinner.
            _uiState.update {
                it.copy(
                    portfolio = PortfolioUiState(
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
                    portfolio = PortfolioUiState(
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
            val (account, positions) = withContext(Dispatchers.IO) {
                val acc = async { brokerGateway.fetchAccount(context) }
                val pos = async { brokerGateway.fetchPositions(context) }
                acc.await() to pos.await()
            }

            val now = System.currentTimeMillis()
            withContext(Dispatchers.IO) {
                portfolioCacheStore.saveAccount(context.cacheScopeId, context.environment, account, now)
                portfolioCacheStore.savePositions(context.cacheScopeId, positions, now)
            }

            _uiState.update {
                it.copy(
                    portfolio = PortfolioUiState(
                        account = account,
                        positions = positions,
                        isLoadingInitial = false,
                        isRefreshing = false,
                        isFromCache = false,
                        cachedAtEpochMs = now,
                        errorMessage = null,
                    ),
                )
            }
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

    fun signOutAndClearKeys(onComplete: () -> Unit = {}) {
        if (_uiState.value.isSigningOut) return
        _uiState.update { it.copy(isSigningOut = true) }

        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                if (sessionStore.load() != null) {
                    runCatching { authService.logout() }
                }
                runCatching { sessionStore.clear() }
                runCatching { credentialStore.clearAll() }
                runCatching { deviceKeyStore.clear() }
                runCatching { portfolioCacheStore.clearAll() }
                preferencesStore.clearAccountBindings()
            }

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
                sessionCoordinator = container.sessionCoordinator,
                authService = container.authClient,
                alpacaService = container.alpacaClient,
                brokerGateway = container.brokerGateway,
            ) as T
        }
    }
}
