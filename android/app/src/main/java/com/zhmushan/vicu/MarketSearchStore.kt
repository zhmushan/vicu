package com.zhmushan.vicu

import com.zhmushan.vicu.core.model.ActiveAccountContext
import com.zhmushan.vicu.core.model.CompanySearchHit
import com.zhmushan.vicu.core.model.CompanySearchScope
import com.zhmushan.vicu.core.model.InvestmentTheme
import com.zhmushan.vicu.core.model.MarketSearchIndex
import com.zhmushan.vicu.core.model.MarketSearchScope
import com.zhmushan.vicu.core.model.MarketSearchThemeMatcher
import com.zhmushan.vicu.core.model.SearchableAssetRecord
import com.zhmushan.vicu.core.network.broker.MarketsGateway
import com.zhmushan.vicu.core.network.vicuserver.ApiClientError
import com.zhmushan.vicu.core.network.vicuserver.VicuServerError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

interface RecentSearchPreferences {
    fun getRecentSearchSymbols(scopeKey: String): List<String>
    fun addRecentSearchSymbol(scopeKey: String, symbol: String): List<String>
    fun clearRecentSearchSymbols(scopeKey: String)
}

class InMemoryRecentSearchPreferences : RecentSearchPreferences {
    private val byScope = mutableMapOf<String, List<String>>()

    override fun getRecentSearchSymbols(scopeKey: String): List<String> =
        byScope[scopeKey].orEmpty()

    override fun addRecentSearchSymbol(scopeKey: String, symbol: String): List<String> {
        val clean = symbol.trim().uppercase()
        if (clean.isEmpty()) return getRecentSearchSymbols(scopeKey)
        val updated = (listOf(clean) + getRecentSearchSymbols(scopeKey).filterNot { it == clean }).take(10)
        byScope[scopeKey] = updated
        return updated
    }

    override fun clearRecentSearchSymbols(scopeKey: String) {
        byScope.remove(scopeKey)
    }
}

data class MarketSearchUiState(
    val query: String = "",
    val scope: MarketSearchScope = MarketSearchScope.ALL,
    val results: List<SearchableAssetRecord> = emptyList(),
    val serverHitsBySymbol: Map<String, CompanySearchHit> = emptyMap(),
    val matchingThemes: List<InvestmentTheme> = emptyList(),
    val recentSymbols: List<String> = emptyList(),
    val isLoadingCatalog: Boolean = false,
    val isSearchingRemote: Boolean = false,
    val catalogLoadFailed: Boolean = false,
    val remoteCooldownActive: Boolean = false,
    val remoteErrorMessage: String? = null,
) {
    val showDirectTickerJump: Boolean
        get() {
            val clean = query.trim().uppercase()
            if (!MarketSearchIndex.looksLikeTicker(clean)) return false
            return results.none { it.symbol.equals(clean, ignoreCase = true) }
        }
}

/**
 * Hybrid local + remote company search engine aligning with `Features/Search/MarketSearchEngine.swift`.
 * - Frame-0 instant local search via [MarketSearchIndex].
 * - 220ms debounced `VicuCompanyClient.searchCompanies` remote enrichment when online & eligible.
 * - Replaces local results when remote returns non-empty matching hits; preserves local results on empty response.
 * - Enters 10-minute quiet cooldown on unauthenticated/404/501/unimplemented responses; clears on `retry = true`.
 */
class MarketSearchStore(
    private val marketsGateway: MarketsGateway,
    private val preferences: RecentSearchPreferences,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    private val _state = MutableStateFlow(MarketSearchUiState())
    val state: StateFlow<MarketSearchUiState> = _state.asStateFlow()

    private var index = MarketSearchIndex(DemoMarketFixture.searchableAssets)
    private var ownedSymbols: Set<String> = emptySet()
    private var favoriteSymbols: Set<String> = emptySet()
    private var catalogThemes: List<InvestmentTheme> = emptyList()
    private var activeScopeKey: String = "demo"
    private var canQueryRemoteCompanySearch: Boolean = false
    private var quietCooldownUntilMs: Long = 0L
    private var debounceJob: Job? = null

    fun configureContext(
        scopeKey: String,
        owned: Set<String>,
        favorites: Set<String>,
        themes: List<InvestmentTheme>,
        hasVicuSession: Boolean,
    ) {
        activeScopeKey = scopeKey
        ownedSymbols = owned.mapTo(HashSet()) { it.uppercase() }
        favoriteSymbols = favorites.mapTo(HashSet()) { it.uppercase() }
        catalogThemes = themes
        canQueryRemoteCompanySearch = hasVicuSession
        val recents = preferences.getRecentSearchSymbols(scopeKey)
        _state.update { it.copy(recentSymbols = recents) }
        recomputeLocalResults()
    }

    fun updateUserSymbols(owned: Set<String>, favorites: Set<String>, themes: List<InvestmentTheme>) {
        ownedSymbols = owned.mapTo(HashSet()) { it.uppercase() }
        favoriteSymbols = favorites.mapTo(HashSet()) { it.uppercase() }
        catalogThemes = themes
        recomputeLocalResults()
    }

    suspend fun loadCatalog(context: ActiveAccountContext?, isDemoMode: Boolean) {
        if (isDemoMode || context == null) {
            index = MarketSearchIndex(DemoMarketFixture.searchableAssets)
            _state.update { it.copy(isLoadingCatalog = false, catalogLoadFailed = false) }
            recomputeLocalResults()
            return
        }

        if (index.size <= DemoMarketFixture.searchableAssets.size) {
            _state.update { it.copy(isLoadingCatalog = true, catalogLoadFailed = false) }
        }
        try {
            val remoteAssets = withContext(ioDispatcher) {
                marketsGateway.fetchCatalogAssets(context)
            }
            if (remoteAssets.isNotEmpty()) {
                index = MarketSearchIndex(remoteAssets)
            }
            _state.update { it.copy(isLoadingCatalog = false, catalogLoadFailed = false) }
            recomputeLocalResults()
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Throwable) {
            _state.update {
                it.copy(
                    isLoadingCatalog = false,
                    catalogLoadFailed = index.size == 0,
                )
            }
            recomputeLocalResults()
        }
    }

    fun setQuery(rawQuery: String, retryRemote: Boolean = false) {
        if (retryRemote) {
            quietCooldownUntilMs = 0L
        }
        _state.update {
            it.copy(
                query = rawQuery,
                remoteErrorMessage = null,
                remoteCooldownActive = clockMs() < quietCooldownUntilMs,
            )
        }
        val localHits = recomputeLocalResults()
        scheduleRemoteSearch(rawQuery = rawQuery, localBaseline = localHits, retry = retryRemote)
    }

    fun setScope(searchScope: MarketSearchScope) {
        _state.update { it.copy(scope = searchScope) }
        val q = _state.value.query
        val localHits = recomputeLocalResults()
        scheduleRemoteSearch(rawQuery = q, localBaseline = localHits, retry = false)
    }

    fun retryRemoteSearch() {
        setQuery(_state.value.query, retryRemote = true)
    }

    fun recordRecentSymbol(symbol: String) {
        val updated = preferences.addRecentSearchSymbol(activeScopeKey, symbol)
        _state.update { it.copy(recentSymbols = updated) }
    }

    fun clearRecentSymbols() {
        preferences.clearRecentSearchSymbols(activeScopeKey)
        _state.update { it.copy(recentSymbols = emptyList()) }
    }

    fun reset() {
        debounceJob?.cancel()
        quietCooldownUntilMs = 0L
        _state.value = MarketSearchUiState()
    }

    private fun recomputeLocalResults(): List<SearchableAssetRecord> {
        val current = _state.value
        val local = index.search(
            query = current.query,
            scope = current.scope,
            ownedSymbols = ownedSymbols,
            favoriteSymbols = favoriteSymbols,
        )
        val themes = MarketSearchThemeMatcher.matchThemes(current.query, catalogThemes, limit = 3)
        _state.update {
            it.copy(
                results = local,
                matchingThemes = themes,
            )
        }
        return local
    }

    private fun scheduleRemoteSearch(
        rawQuery: String,
        localBaseline: List<SearchableAssetRecord>,
        retry: Boolean,
    ) {
        debounceJob?.cancel()
        val trimmed = rawQuery.trim()
        if (trimmed.length < 2 || !canQueryRemoteCompanySearch) {
            _state.update { it.copy(isSearchingRemote = false) }
            return
        }
        val now = clockMs()
        if (!retry && now < quietCooldownUntilMs) {
            _state.update { it.copy(isSearchingRemote = false, remoteCooldownActive = true) }
            return
        }

        val currentScope = _state.value.scope
        val companyScope = when (currentScope) {
            MarketSearchScope.ETF -> CompanySearchScope.ETF
            else -> CompanySearchScope.ALL
        }

        debounceJob = scope.launch {
            if (!retry) {
                delay(DEBOUNCE_MS)
            }
            _state.update { it.copy(isSearchingRemote = true, remoteErrorMessage = null) }
            try {
                val hits = withContext(ioDispatcher) {
                    marketsGateway.searchCompanies(query = trimmed, scope = companyScope, limit = 30)
                }
                if (_state.value.query.trim() != trimmed) return@launch

                val hitRecords = hits
                    .map { it.toSearchableRecord() }
                    .filter { rec -> rec.matchesScope(currentScope, ownedSymbols, favoriteSymbols) }

                val hitsBySymbol = hits.associateBy { it.symbol.uppercase() }
                // Non-empty server hits replace local search results; empty response preserves local results.
                val mergedResults = if (hitRecords.isNotEmpty()) {
                    hitRecords
                } else {
                    localBaseline
                }
                _state.update {
                    it.copy(
                        results = mergedResults,
                        serverHitsBySymbol = it.serverHitsBySymbol + hitsBySymbol,
                        isSearchingRemote = false,
                        remoteCooldownActive = false,
                        remoteErrorMessage = null,
                    )
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (err: Throwable) {
                if (_state.value.query.trim() != trimmed) return@launch
                val entersCooldown = when (err) {
                    is VicuServerError.UnauthenticatedSession -> true
                    is VicuServerError.ConnectError -> err.isUnimplemented || err.statusCode == 401
                    is ApiClientError.RequestFailed -> err.statusCode == 404 || err.statusCode == 501 || err.statusCode == 401
                    else -> false
                }
                if (entersCooldown) {
                    quietCooldownUntilMs = clockMs() + QUIET_COOLDOWN_MS
                }
                _state.update {
                    it.copy(
                        results = localBaseline,
                        isSearchingRemote = false,
                        remoteCooldownActive = entersCooldown,
                        remoteErrorMessage = if (entersCooldown) null else (err.message ?: "Company search unavailable"),
                    )
                }
            }
        }
    }

    companion object {
        private const val DEBOUNCE_MS: Long = 220L
        const val QUIET_COOLDOWN_MS: Long = 10L * 60L * 1000L
    }
}
