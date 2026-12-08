package com.zhmushan.vicu

import com.zhmushan.vicu.core.model.InvestmentTheme
import com.zhmushan.vicu.core.model.InvestmentThemeDetail
import com.zhmushan.vicu.core.model.InvestmentThemeList
import com.zhmushan.vicu.core.model.InvestmentThemeSort
import com.zhmushan.vicu.core.model.ThemeDetailRecord
import com.zhmushan.vicu.core.model.ThemeMemberSort
import com.zhmushan.vicu.core.model.ThemeQuoteSummary
import com.zhmushan.vicu.core.model.VersionedThemeQuote
import com.zhmushan.vicu.core.network.broker.MarketsGateway
import com.zhmushan.vicu.core.network.broker.RealtimeEventCoordinator
import com.zhmushan.vicu.core.storage.cache.MarketCacheStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ThemesUiState(
    val catalog: List<InvestmentTheme> = emptyList(),
    val quotesBySlug: Map<String, VersionedThemeQuote> = emptyMap(),
    val detailsBySlug: Map<String, ThemeDetailRecord> = emptyMap(),
    val sortOrder: InvestmentThemeSort = InvestmentThemeSort.HOT,
    val memberSortOrder: ThemeMemberSort = ThemeMemberSort.CHANGE_DESC,
    val isLoadingCatalog: Boolean = false,
    val isLoadingDetail: Boolean = false,
    val isFromCache: Boolean = false,
    val catalogErrorMessage: String? = null,
    val detailErrorMessage: String? = null,
) {
    val sortedThemes: List<InvestmentTheme>
        get() = InvestmentThemeList.sort(catalog, sortOrder, quotesBySlug)

    fun quoteFor(theme: InvestmentTheme): ThemeQuoteSummary? =
        if (quotesBySlug.containsKey(theme.id)) quotesBySlug[theme.id]?.quote else theme.quote
}

/**
 * Coordinates investment theme catalogs, per-theme details, Room WAL caches (`version = 0`),
 * and WebSocket topic feeds (`themes` and `theme:<slug>`) using monotonic `quotesVersion`
 * protection matching `AppModel+Themes.swift`.
 */
class ThemesCoordinator(
    private val marketsGateway: MarketsGateway,
    private val cacheStore: MarketCacheStore,
    private val realtimeCoordinator: RealtimeEventCoordinator? = null,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val _state = MutableStateFlow(ThemesUiState())
    val state: StateFlow<ThemesUiState> = _state.asStateFlow()

    private var activeCacheScopeId: String = "anonymous"
    private var activeDetailSlug: String? = null

    init {
        if (realtimeCoordinator != null) {
            scope.launch {
                realtimeCoordinator.themeQuotesFrames.collect { frame ->
                    _state.update { current ->
                        current.copy(
                            quotesBySlug = InvestmentThemeList.applyQuotesFrame(frame, current.quotesBySlug),
                        )
                    }
                }
            }
            scope.launch {
                realtimeCoordinator.themeDetailFrames.collect { frame ->
                    _state.update { current ->
                        val (details, quotes) = InvestmentThemeList.applyDetailFrame(
                            frame = frame,
                            existingDetails = current.detailsBySlug,
                            existingQuotes = current.quotesBySlug,
                        )
                        current.copy(
                            detailsBySlug = details,
                            quotesBySlug = quotes,
                        )
                    }
                }
            }
        }
    }

    fun setSortOrder(order: InvestmentThemeSort) {
        _state.update { it.copy(sortOrder = order) }
    }

    fun setMemberSortOrder(order: ThemeMemberSort) {
        _state.update { it.copy(memberSortOrder = order) }
    }

    fun loadDemo() {
        val quotes = DemoMarketFixture.themes.associate { it.id to VersionedThemeQuote(0L, it.quote) }
        val details = DemoMarketFixture.themeDetailsBySlug.mapValues { (_, d) -> ThemeDetailRecord(0L, d) }
        val catalogOnly = DemoMarketFixture.themes.map { it.copy(quote = null) }
        _state.value = ThemesUiState(
            catalog = catalogOnly,
            quotesBySlug = quotes,
            detailsBySlug = details,
            isLoadingCatalog = false,
            isFromCache = false,
        )
    }

    fun resetForContext(cacheScopeId: String?) {
        activeDetailSlug?.let { realtimeCoordinator?.unsubscribeThemeDetail(it) }
        activeDetailSlug = null
        activeCacheScopeId = cacheScopeId ?: "anonymous"
        _state.value = ThemesUiState()
    }

    suspend fun hydrateAndRefreshCatalog(scopeId: String, hasVicuSession: Boolean) {
        activeCacheScopeId = scopeId
        val cached = withContext(ioDispatcher) {
            runCatching { cacheStore.loadThemeCatalog(scopeId) }.getOrNull()
        }
        if (cached != null && cached.themes.isNotEmpty()) {
            val strippedCatalog = cached.themes.map { it.copy(quote = null) }
            _state.update { current ->
                current.copy(
                    catalog = strippedCatalog,
                    quotesBySlug = InvestmentThemeList.applyCachedQuotesIfAbsent(
                        themes = cached.themes,
                        existing = current.quotesBySlug,
                    ),
                    isFromCache = true,
                    catalogErrorMessage = null,
                )
            }
        }

        if (!hasVicuSession) {
            if (_state.value.catalog.isEmpty()) {
                // Non-Vicu Direct sessions without Vicu server session keep static demo theme preview available if needed.
                _state.update { it.copy(isLoadingCatalog = false) }
            }
            return
        }

        realtimeCoordinator?.subscribeThemesCatalog()
        _state.update { it.copy(isLoadingCatalog = it.catalog.isEmpty(), catalogErrorMessage = null) }

        try {
            val (remoteThemes, quotesVersion) = withContext(ioDispatcher) {
                marketsGateway.fetchThemes()
            }
            val strippedCatalog = remoteThemes.map { it.copy(quote = null) }
            _state.update { current ->
                val mergedQuotes = current.quotesBySlug.toMutableMap()
                for (t in remoteThemes) {
                    val held = mergedQuotes[t.id]
                    if (held == null || quotesVersion >= held.version) {
                        mergedQuotes[t.id] = VersionedThemeQuote(version = quotesVersion, quote = t.quote)
                    }
                }
                current.copy(
                    catalog = strippedCatalog,
                    quotesBySlug = mergedQuotes,
                    isLoadingCatalog = false,
                    isFromCache = false,
                    catalogErrorMessage = null,
                )
            }
            withContext(ioDispatcher) {
                runCatching { cacheStore.saveThemeCatalog(scopeId, remoteThemes, quotesVersion) }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (err: Throwable) {
            _state.update { current ->
                current.copy(
                    isLoadingCatalog = false,
                    catalogErrorMessage = err.message ?: "Failed to load investment themes.",
                )
            }
        }
    }

    suspend fun openThemeDetail(
        slug: String,
        scopeId: String,
        hasVicuSession: Boolean,
        isDemoMode: Boolean,
    ) {
        val cleanSlug = slug.trim()
        if (cleanSlug.isEmpty()) return

        if (activeDetailSlug != null && activeDetailSlug != cleanSlug) {
            realtimeCoordinator?.unsubscribeThemeDetail(activeDetailSlug!!)
        }
        activeDetailSlug = cleanSlug

        if (isDemoMode) {
            if (_state.value.detailsBySlug[cleanSlug] == null) {
                DemoMarketFixture.themeDetailsBySlug[cleanSlug]?.let { demoDetail ->
                    _state.update { current ->
                        current.copy(
                            detailsBySlug = current.detailsBySlug + (cleanSlug to ThemeDetailRecord(0L, demoDetail)),
                            detailErrorMessage = null,
                            isLoadingDetail = false,
                        )
                    }
                }
            }
            return
        }

        val cached = withContext(ioDispatcher) {
            runCatching { cacheStore.loadThemeDetail(scopeId, cleanSlug) }.getOrNull()
        }
        if (cached != null) {
            _state.update { current ->
                val (details, quotes) = InvestmentThemeList.mergeDetailFromRest(
                    slug = cleanSlug,
                    incoming = cached.detail,
                    restQuotesVersion = 0L,
                    existingDetails = current.detailsBySlug,
                    existingQuotes = current.quotesBySlug,
                )
                current.copy(detailsBySlug = details, quotesBySlug = quotes, detailErrorMessage = null)
            }
        }

        if (!hasVicuSession) {
            DemoMarketFixture.themeDetailsBySlug[cleanSlug]?.let { fallbackDetail ->
                if (_state.value.detailsBySlug[cleanSlug] == null) {
                    _state.update { current ->
                        current.copy(
                            detailsBySlug = current.detailsBySlug + (cleanSlug to ThemeDetailRecord(0L, fallbackDetail)),
                        )
                    }
                }
            }
            return
        }

        realtimeCoordinator?.subscribeThemeDetail(cleanSlug)
        _state.update { it.copy(isLoadingDetail = it.detailsBySlug[cleanSlug] == null, detailErrorMessage = null) }

        try {
            val (detail, quotesVersion) = withContext(ioDispatcher) {
                marketsGateway.fetchThemeDetail(cleanSlug)
            }
            _state.update { current ->
                val (details, quotes) = InvestmentThemeList.mergeDetailFromRest(
                    slug = cleanSlug,
                    incoming = detail,
                    restQuotesVersion = quotesVersion,
                    existingDetails = current.detailsBySlug,
                    existingQuotes = current.quotesBySlug,
                )
                current.copy(
                    detailsBySlug = details,
                    quotesBySlug = quotes,
                    isLoadingDetail = false,
                    detailErrorMessage = null,
                )
            }
            withContext(ioDispatcher) {
                runCatching { cacheStore.saveThemeDetail(scopeId, cleanSlug, detail, quotesVersion) }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (err: Throwable) {
            _state.update { current ->
                current.copy(
                    isLoadingDetail = false,
                    detailErrorMessage = err.message ?: "Failed to load theme details.",
                )
            }
        }
    }

    fun closeThemeDetail(slug: String) {
        val cleanSlug = slug.trim()
        realtimeCoordinator?.unsubscribeThemeDetail(cleanSlug)
        if (activeDetailSlug == cleanSlug) {
            activeDetailSlug = null
        }
    }
}
