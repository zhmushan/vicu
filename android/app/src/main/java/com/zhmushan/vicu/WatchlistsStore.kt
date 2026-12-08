package com.zhmushan.vicu

import com.zhmushan.vicu.core.model.ActiveAccountContext
import com.zhmushan.vicu.core.model.AlpacaWatchlist
import com.zhmushan.vicu.core.model.AlpacaWatchlistAsset
import com.zhmushan.vicu.core.model.BigDecimalMath
import com.zhmushan.vicu.core.model.VicuLiveQuoteUpdate
import com.zhmushan.vicu.core.model.WatchlistChangeDisplay
import com.zhmushan.vicu.core.model.WatchlistSortOrder
import com.zhmushan.vicu.core.network.broker.WatchlistsGateway
import com.zhmushan.vicu.core.storage.cache.WatchlistCacheStore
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
import java.math.BigDecimal

interface WatchlistPreferences {
    var watchlistSortOrder: WatchlistSortOrder
    var watchlistChangeDisplay: WatchlistChangeDisplay
}

class InMemoryWatchlistPreferences : WatchlistPreferences {
    override var watchlistSortOrder: WatchlistSortOrder = WatchlistSortOrder.CUSTOM
    override var watchlistChangeDisplay: WatchlistChangeDisplay = WatchlistChangeDisplay.PERCENT
}

data class WatchlistsUiState(
    val watchlists: List<AlpacaWatchlist> = emptyList(),
    val selectedWatchlistId: String? = null,
    val sortOrder: WatchlistSortOrder = WatchlistSortOrder.CUSTOM,
    val changeDisplay: WatchlistChangeDisplay = WatchlistChangeDisplay.PERCENT,
    val quotesBySymbol: Map<String, VicuLiveQuoteUpdate> = emptyMap(),
    val isLoading: Boolean = false,
    val isMutating: Boolean = false,
    val isLocalFallback: Boolean = false,
    val errorMessage: String? = null,
) {
    val selectedWatchlist: AlpacaWatchlist?
        get() = watchlists.firstOrNull { it.id == selectedWatchlistId } ?: watchlists.firstOrNull()

    val favoriteSymbols: Set<String>
        get() {
            val primary = watchlists.firstOrNull { it.isDefaultFavorites } ?: watchlists.firstOrNull()
            return primary?.symbols?.toSet().orEmpty()
        }

    val allSavedSymbols: Set<String>
        get() = watchlists.flatMap { it.symbols }.toSet()

    fun orderedSymbolsForSelected(): List<String> {
        val current = selectedWatchlist?.symbols.orEmpty()
        return when (sortOrder) {
            WatchlistSortOrder.CUSTOM -> current
            WatchlistSortOrder.SYMBOL_ASC -> current.sorted()
            WatchlistSortOrder.CHANGE_DESC -> current.sortedByDescending { sym ->
                quotesBySymbol[sym]?.changePercent ?: BigDecimal.ZERO
            }
            WatchlistSortOrder.CHANGE_ASC -> current.sortedBy { sym ->
                quotesBySymbol[sym]?.changePercent ?: BigDecimal.ZERO
            }
        }
    }
}

/**
 * Multi-watchlist state machine & optimistic reorder store aligned with upstream `8a1e3a8` & `6cc1949`.
 */
class WatchlistsStore(
    private val gateway: WatchlistsGateway,
    private val cacheStore: WatchlistCacheStore,
    private val preferences: WatchlistPreferences,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val _state = MutableStateFlow(
        WatchlistsUiState(
            sortOrder = preferences.watchlistSortOrder,
            changeDisplay = preferences.watchlistChangeDisplay,
        ),
    )
    val state: StateFlow<WatchlistsUiState> = _state.asStateFlow()

    private var reorderJob: kotlinx.coroutines.Job? = null
    private var isDemoState: Boolean = false
    private var demoLists: MutableList<AlpacaWatchlist> = mutableListOf()

    fun selectWatchlist(id: String) {
        _state.update { it.copy(selectedWatchlistId = id, errorMessage = null) }
    }

    fun setSortOrder(order: WatchlistSortOrder) {
        preferences.watchlistSortOrder = order
        _state.update { it.copy(sortOrder = order) }
    }

    fun toggleChangeDisplay() {
        val next = _state.value.changeDisplay.toggled()
        preferences.watchlistChangeDisplay = next
        _state.update { it.copy(changeDisplay = next) }
    }

    fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }

    fun applyLiveQuote(quote: VicuLiveQuoteUpdate) {
        _state.update { current ->
            current.copy(quotesBySymbol = current.quotesBySymbol + (quote.symbol.uppercase() to quote))
        }
    }

    fun applyQuotes(quotes: Map<String, VicuLiveQuoteUpdate>) {
        if (quotes.isEmpty()) return
        _state.update { current ->
            current.copy(quotesBySymbol = current.quotesBySymbol + quotes.mapKeys { it.key.uppercase() })
        }
    }

    fun loadDemo() {
        isDemoState = true
        demoLists = DemoMarketFixture.defaultWatchlists.toMutableList()
        _state.update { current ->
            val targetId = current.selectedWatchlistId?.takeIf { id -> demoLists.any { it.id == id } }
                ?: demoLists.firstOrNull()?.id
            current.copy(
                watchlists = demoLists.toList(),
                selectedWatchlistId = targetId,
                quotesBySymbol = DemoMarketFixture.demoQuotesBySymbol + current.quotesBySymbol,
                isLoading = false,
                isMutating = false,
                isLocalFallback = false,
                errorMessage = null,
            )
        }
    }

    fun reset() {
        reorderJob?.cancel()
        isDemoState = false
        demoLists.clear()
        _state.value = WatchlistsUiState(
            sortOrder = preferences.watchlistSortOrder,
            changeDisplay = preferences.watchlistChangeDisplay,
        )
    }

    suspend fun load(context: ActiveAccountContext?, isDemoMode: Boolean) {
        if (isDemoMode) {
            loadDemo()
            return
        }
        if (context == null) {
            reset()
            return
        }
        isDemoState = false

        val cached = withContext(ioDispatcher) {
            runCatching { cacheStore.loadWatchlists(context.cacheScopeId, isLocalFallback = false) }.getOrNull()
                ?: runCatching { cacheStore.loadWatchlists(context.cacheScopeId, isLocalFallback = true) }.getOrNull()
        }
        if (cached != null && cached.watchlists.isNotEmpty()) {
            _state.update { current ->
                val sel = reconcileSelection(current.selectedWatchlistId, cached.watchlists)
                current.copy(
                    watchlists = cached.watchlists,
                    selectedWatchlistId = sel,
                    isLocalFallback = cached.isLocalFallback,
                    isLoading = false,
                )
            }
        } else {
            _state.update { it.copy(isLoading = true, errorMessage = null) }
        }

        try {
            val result = withContext(ioDispatcher) {
                gateway.fetchWatchlists(context)
            }
            _state.update { current ->
                val sel = reconcileSelection(current.selectedWatchlistId, result.watchlists)
                current.copy(
                    watchlists = result.watchlists,
                    selectedWatchlistId = sel,
                    isLocalFallback = result.isLocalFallback,
                    isLoading = false,
                    errorMessage = null,
                )
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (err: Throwable) {
            _state.update {
                it.copy(
                    isLoading = false,
                    errorMessage = err.message ?: "Failed to load watchlists.",
                )
            }
        }
    }

    suspend fun createWatchlist(
        context: ActiveAccountContext?,
        name: String,
        symbols: List<String>,
        isDemoMode: Boolean,
    ): Boolean {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return false
        val cleanSymbols = symbols.map { it.trim().uppercase() }.filter { it.isNotEmpty() }.distinct()

        if (isDemoMode || isDemoState || context == null) {
            val created = AlpacaWatchlist(
                id = "demo-wl-${System.currentTimeMillis()}",
                name = cleanName,
                assets = cleanSymbols.map { AlpacaWatchlistAsset(symbol = it) },
            )
            demoLists.add(created)
            _state.update {
                it.copy(watchlists = demoLists.toList(), selectedWatchlistId = created.id, errorMessage = null)
            }
            return true
        }

        _state.update { it.copy(isMutating = true, errorMessage = null) }
        return try {
            val result = withContext(ioDispatcher) {
                gateway.createWatchlist(context, cleanName, cleanSymbols)
            }
            val createdId = result.watchlists.lastOrNull { it.name == cleanName }?.id
                ?: reconcileSelection(_state.value.selectedWatchlistId, result.watchlists)
            _state.update {
                it.copy(
                    watchlists = result.watchlists,
                    selectedWatchlistId = createdId,
                    isLocalFallback = result.isLocalFallback,
                    isMutating = false,
                )
            }
            true
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (err: Throwable) {
            _state.update { it.copy(isMutating = false, errorMessage = err.message ?: "Failed to create watchlist.") }
            false
        }
    }

    suspend fun renameWatchlist(
        context: ActiveAccountContext?,
        watchlistId: String,
        newName: String,
        isDemoMode: Boolean,
    ): Boolean {
        val cleanName = newName.trim()
        if (cleanName.isEmpty()) return false
        val target = _state.value.watchlists.firstOrNull { it.id == watchlistId } ?: return false

        if (isDemoMode || isDemoState || context == null) {
            val idx = demoLists.indexOfFirst { it.id == watchlistId }
            if (idx >= 0) demoLists[idx] = demoLists[idx].copy(name = cleanName)
            _state.update { it.copy(watchlists = demoLists.toList(), errorMessage = null) }
            return true
        }

        _state.update { it.copy(isMutating = true, errorMessage = null) }
        return try {
            val result = withContext(ioDispatcher) {
                gateway.updateWatchlist(context, watchlistId, cleanName, target.symbols)
            }
            _state.update {
                it.copy(
                    watchlists = result.watchlists,
                    isLocalFallback = result.isLocalFallback,
                    isMutating = false,
                )
            }
            true
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (err: Throwable) {
            _state.update { it.copy(isMutating = false, errorMessage = err.message ?: "Failed to rename watchlist.") }
            false
        }
    }

    suspend fun deleteWatchlist(
        context: ActiveAccountContext?,
        watchlistId: String,
        isDemoMode: Boolean,
    ): Boolean {
        if (isDemoMode || isDemoState || context == null) {
            demoLists.removeAll { it.id == watchlistId }
            _state.update { current ->
                current.copy(
                    watchlists = demoLists.toList(),
                    selectedWatchlistId = reconcileSelection(null, demoLists),
                    errorMessage = null,
                )
            }
            return true
        }

        _state.update { it.copy(isMutating = true, errorMessage = null) }
        return try {
            val result = withContext(ioDispatcher) {
                gateway.deleteWatchlist(context, watchlistId)
            }
            _state.update { current ->
                val nextSel = reconcileSelection(
                    if (current.selectedWatchlistId == watchlistId) null else current.selectedWatchlistId,
                    result.watchlists,
                )
                current.copy(
                    watchlists = result.watchlists,
                    selectedWatchlistId = nextSel,
                    isLocalFallback = result.isLocalFallback,
                    isMutating = false,
                )
            }
            true
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (err: Throwable) {
            _state.update { it.copy(isMutating = false, errorMessage = err.message ?: "Failed to delete watchlist.") }
            false
        }
    }

    /**
     * Adds one or more symbols to [watchlistId] matching upstream `8a1e3a8`:
     * - Returns `false` with zero network traffic when no new symbols are present.
     * - Uses single atomic `addSymbol` when exactly 1 new symbol is added.
     * - Uses full `updateWatchlist` when adding multiple new symbols.
     */
    suspend fun addSymbols(
        context: ActiveAccountContext?,
        watchlistId: String,
        symbols: List<String>,
        isDemoMode: Boolean,
    ): Boolean {
        val target = _state.value.watchlists.firstOrNull { it.id == watchlistId } ?: return false
        val existingSet = target.symbols.mapTo(HashSet()) { it.uppercase() }
        val newSymbols = symbols
            .map { it.trim().uppercase() }
            .filter { it.isNotEmpty() && existingSet.add(it) }
            .distinct()
        if (newSymbols.isEmpty()) return false

        if (isDemoMode || isDemoState || context == null) {
            val idx = demoLists.indexOfFirst { it.id == watchlistId }
            if (idx >= 0) {
                val addedAssets = newSymbols.map { AlpacaWatchlistAsset(symbol = it) }
                demoLists[idx] = demoLists[idx].copy(assets = demoLists[idx].assets.orEmpty() + addedAssets)
            }
            _state.update { it.copy(watchlists = demoLists.toList(), errorMessage = null) }
            return true
        }

        _state.update { it.copy(isMutating = true, errorMessage = null) }
        return try {
            val result = withContext(ioDispatcher) {
                if (newSymbols.size == 1) {
                    gateway.addSymbol(context, watchlistId, newSymbols.first())
                } else {
                    gateway.updateWatchlist(
                        context = context,
                        watchlistId = watchlistId,
                        name = target.name,
                        symbols = target.symbols + newSymbols,
                    )
                }
            }
            _state.update {
                it.copy(
                    watchlists = result.watchlists,
                    isLocalFallback = result.isLocalFallback,
                    isMutating = false,
                )
            }
            true
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (err: Throwable) {
            _state.update { it.copy(isMutating = false, errorMessage = err.message ?: "Failed to add symbols.") }
            false
        }
    }

    suspend fun removeSymbol(
        context: ActiveAccountContext?,
        watchlistId: String,
        symbol: String,
        isDemoMode: Boolean,
    ): Boolean {
        val clean = symbol.trim().uppercase()
        if (clean.isEmpty()) return false

        if (isDemoMode || isDemoState || context == null) {
            val idx = demoLists.indexOfFirst { it.id == watchlistId }
            if (idx >= 0) {
                demoLists[idx] = demoLists[idx].copy(
                    assets = demoLists[idx].assets.orEmpty().filterNot { it.symbol.equals(clean, ignoreCase = true) },
                )
            }
            _state.update { it.copy(watchlists = demoLists.toList(), errorMessage = null) }
            return true
        }

        _state.update { it.copy(isMutating = true, errorMessage = null) }
        return try {
            val result = withContext(ioDispatcher) {
                gateway.removeSymbol(context, watchlistId, clean)
            }
            _state.update {
                it.copy(
                    watchlists = result.watchlists,
                    isLocalFallback = result.isLocalFallback,
                    isMutating = false,
                )
            }
            true
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (err: Throwable) {
            _state.update { it.copy(isMutating = false, errorMessage = err.message ?: "Failed to remove $clean.") }
            false
        }
    }

    suspend fun toggleFavoriteSymbol(
        context: ActiveAccountContext?,
        symbol: String,
        isDemoMode: Boolean,
    ): Boolean {
        val clean = symbol.trim().uppercase()
        if (clean.isEmpty()) return false
        val primary = _state.value.watchlists.firstOrNull { it.isDefaultFavorites }
            ?: _state.value.watchlists.firstOrNull()

        if (primary == null) {
            return createWatchlist(context, "Favorites", listOf(clean), isDemoMode)
        }
        return if (clean in primary.symbols) {
            removeSymbol(context, primary.id, clean, isDemoMode)
        } else {
            addSymbols(context, primary.id, listOf(clean), isDemoMode)
        }
    }

    /**
     * Optimistic symbol reordering with guarded rollback: if remote persistence fails AND no newer
     * local edit happened in the meantime (`currentSymbols == reorderedSymbols`), rolls back to [previousAssets].
     */
    fun moveSymbol(
        context: ActiveAccountContext?,
        watchlistId: String,
        fromIndex: Int,
        toIndex: Int,
        isDemoMode: Boolean,
    ) {
        val currentList = _state.value.watchlists.firstOrNull { it.id == watchlistId } ?: return
        val assets = currentList.assets.orEmpty().toMutableList()
        if (fromIndex !in assets.indices || toIndex !in assets.indices || fromIndex == toIndex) return

        val previousAssets = assets.toList()
        val moved = assets.removeAt(fromIndex)
        assets.add(toIndex, moved)
        val reorderedSymbols = assets.map { it.symbol.uppercase() }

        _state.update { current ->
            current.copy(
                watchlists = current.watchlists.map { wl ->
                    if (wl.id == watchlistId) wl.copy(assets = assets) else wl
                },
                errorMessage = null,
            )
        }

        if (isDemoMode || isDemoState || context == null) {
            val idx = demoLists.indexOfFirst { it.id == watchlistId }
            if (idx >= 0) demoLists[idx] = demoLists[idx].copy(assets = assets)
            return
        }

        reorderJob?.cancel()
        reorderJob = scope.launch {
            try {
                val result = withContext(ioDispatcher) {
                    gateway.updateWatchlist(
                        context = context,
                        watchlistId = watchlistId,
                        name = currentList.name,
                        symbols = reorderedSymbols,
                    )
                }
                _state.update { current ->
                    // Apply server result unless the user reordered further while in-flight.
                    val latestSymbols = current.watchlists.firstOrNull { it.id == watchlistId }?.symbols
                    if (latestSymbols == reorderedSymbols) {
                        current.copy(watchlists = result.watchlists, isLocalFallback = result.isLocalFallback)
                    } else {
                        current
                    }
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (err: Throwable) {
                _state.update { current ->
                    val latestSymbols = current.watchlists.firstOrNull { it.id == watchlistId }?.symbols
                    if (latestSymbols == reorderedSymbols) {
                        current.copy(
                            watchlists = current.watchlists.map { wl ->
                                if (wl.id == watchlistId) wl.copy(assets = previousAssets) else wl
                            },
                            errorMessage = err.message ?: "Could not save watchlist order.",
                        )
                    } else {
                        current
                    }
                }
            }
        }
    }

    private fun reconcileSelection(
        preferredId: String?,
        lists: List<AlpacaWatchlist>,
    ): String? {
        if (lists.isEmpty()) return null
        if (preferredId != null && lists.any { it.id == preferredId }) return preferredId
        return (lists.firstOrNull { it.isDefaultFavorites } ?: lists.first()).id
    }
}
