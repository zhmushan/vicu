package com.zhmushan.vicu.core.network.broker

import com.zhmushan.vicu.core.model.ActiveAccountContext
import com.zhmushan.vicu.core.model.AlpacaWatchlist
import com.zhmushan.vicu.core.model.AlpacaWatchlistAsset
import com.zhmushan.vicu.core.model.BrokerExecutionRoute
import com.zhmushan.vicu.core.model.BrokerProvider
import com.zhmushan.vicu.core.network.alpaca.AlpacaService
import com.zhmushan.vicu.core.network.vicuserver.VicuAccountTargetDto
import com.zhmushan.vicu.core.network.vicuserver.VicuServerError
import com.zhmushan.vicu.core.network.vicuserver.VicuTradingService
import com.zhmushan.vicu.core.storage.cache.WatchlistCacheStore
import java.util.UUID

data class WatchlistsSyncResult(
    val watchlists: List<AlpacaWatchlist>,
    val isLocalFallback: Boolean,
)

interface WatchlistsGateway {
    suspend fun fetchWatchlists(context: ActiveAccountContext): WatchlistsSyncResult
    suspend fun createWatchlist(context: ActiveAccountContext, name: String, symbols: List<String>): WatchlistsSyncResult
    suspend fun updateWatchlist(
        context: ActiveAccountContext,
        watchlistId: String,
        name: String,
        symbols: List<String>,
    ): WatchlistsSyncResult

    suspend fun deleteWatchlist(context: ActiveAccountContext, watchlistId: String): WatchlistsSyncResult
    suspend fun addSymbol(context: ActiveAccountContext, watchlistId: String, symbol: String): WatchlistsSyncResult
    suspend fun removeSymbol(context: ActiveAccountContext, watchlistId: String, symbol: String): WatchlistsSyncResult
}

/**
 * Watchlists remote gateway aligning with upstream `WatchlistsService.swift` & `8a1e3a8`:
 * - Direct Alpaca routes call `/v2/watchlists*`.
 * - VicuManaged routes call `TradingService` Watchlist RPCs and fall back to Room WAL local storage
 *   ONLY when `VicuServerError.ConnectError.isUnimplemented` is returned.
 */
class RoutingWatchlistsGateway(
    private val alpacaService: AlpacaService,
    private val vicuTradingService: VicuTradingService,
    private val cacheStore: WatchlistCacheStore,
) : WatchlistsGateway {

    override suspend fun fetchWatchlists(context: ActiveAccountContext): WatchlistsSyncResult {
        val scopeId = context.cacheScopeId
        return when (val route = context.route) {
            is BrokerExecutionRoute.Direct -> {
                val lists = alpacaService.fetchWatchlists(route.credentials)
                cacheStore.saveWatchlists(scopeId, lists, isLocalFallback = false)
                WatchlistsSyncResult(watchlists = lists, isLocalFallback = false)
            }
            is BrokerExecutionRoute.VicuManaged -> {
                val target = VicuAccountTargetDto(route.provider, context.environment, route.identityId)
                try {
                    val lists = vicuTradingService.listWatchlists(target)
                    cacheStore.saveWatchlists(scopeId, lists, isLocalFallback = false)
                    WatchlistsSyncResult(watchlists = lists, isLocalFallback = false)
                } catch (err: VicuServerError.ConnectError) {
                    if (!err.isUnimplemented) throw err
                    val local = loadOrCreateDefaultLocalFallback(scopeId)
                    WatchlistsSyncResult(watchlists = local, isLocalFallback = true)
                }
            }
        }
    }

    override suspend fun createWatchlist(
        context: ActiveAccountContext,
        name: String,
        symbols: List<String>,
    ): WatchlistsSyncResult {
        val scopeId = context.cacheScopeId
        val cleanName = name.trim()
        val cleanSymbols = symbols.map { it.trim().uppercase() }.filter { it.isNotEmpty() }.distinct()
        return when (val route = context.route) {
            is BrokerExecutionRoute.Direct -> {
                alpacaService.createWatchlist(cleanName, cleanSymbols, route.credentials)
                fetchWatchlists(context)
            }
            is BrokerExecutionRoute.VicuManaged -> {
                val target = VicuAccountTargetDto(route.provider, context.environment, route.identityId)
                try {
                    vicuTradingService.createWatchlist(target, cleanName, cleanSymbols)
                    val refreshed = vicuTradingService.listWatchlists(target)
                    cacheStore.saveWatchlists(scopeId, refreshed, isLocalFallback = false)
                    WatchlistsSyncResult(refreshed, isLocalFallback = false)
                } catch (err: VicuServerError.ConnectError) {
                    if (!err.isUnimplemented) throw err
                    val existing = loadOrCreateDefaultLocalFallback(scopeId).toMutableList()
                    val created = AlpacaWatchlist(
                        id = "local-${UUID.randomUUID()}",
                        name = cleanName,
                        assets = cleanSymbols.map { AlpacaWatchlistAsset(symbol = it) },
                    )
                    existing.add(created)
                    cacheStore.saveWatchlists(scopeId, existing, isLocalFallback = true)
                    WatchlistsSyncResult(existing, isLocalFallback = true)
                }
            }
        }
    }

    override suspend fun updateWatchlist(
        context: ActiveAccountContext,
        watchlistId: String,
        name: String,
        symbols: List<String>,
    ): WatchlistsSyncResult {
        val scopeId = context.cacheScopeId
        val cleanName = name.trim()
        val cleanSymbols = symbols.map { it.trim().uppercase() }.filter { it.isNotEmpty() }.distinct()
        return when (val route = context.route) {
            is BrokerExecutionRoute.Direct -> {
                val updated = alpacaService.updateWatchlist(watchlistId, cleanName, cleanSymbols, route.credentials)
                mergeUpdatedAndCache(context, scopeId, updated)
            }
            is BrokerExecutionRoute.VicuManaged -> {
                val target = VicuAccountTargetDto(route.provider, context.environment, route.identityId)
                try {
                    val updated = vicuTradingService.updateWatchlist(target, watchlistId, cleanName, cleanSymbols)
                    val all = vicuTradingService.listWatchlists(target).let { list ->
                        if (list.any { it.id == updated.id }) list.map { if (it.id == updated.id) updated else it } else list + updated
                    }
                    cacheStore.saveWatchlists(scopeId, all, isLocalFallback = false)
                    WatchlistsSyncResult(all, isLocalFallback = false)
                } catch (err: VicuServerError.ConnectError) {
                    if (!err.isUnimplemented) throw err
                    val existing = loadOrCreateDefaultLocalFallback(scopeId).map { list ->
                        if (list.id == watchlistId) {
                            list.copy(
                                name = cleanName,
                                assets = cleanSymbols.map { AlpacaWatchlistAsset(symbol = it) },
                            )
                        } else {
                            list
                        }
                    }
                    cacheStore.saveWatchlists(scopeId, existing, isLocalFallback = true)
                    WatchlistsSyncResult(existing, isLocalFallback = true)
                }
            }
        }
    }

    override suspend fun deleteWatchlist(
        context: ActiveAccountContext,
        watchlistId: String,
    ): WatchlistsSyncResult {
        val scopeId = context.cacheScopeId
        return when (val route = context.route) {
            is BrokerExecutionRoute.Direct -> {
                alpacaService.deleteWatchlist(watchlistId, route.credentials)
                fetchWatchlists(context)
            }
            is BrokerExecutionRoute.VicuManaged -> {
                val target = VicuAccountTargetDto(route.provider, context.environment, route.identityId)
                try {
                    vicuTradingService.deleteWatchlist(target, watchlistId)
                    val remaining = vicuTradingService.listWatchlists(target)
                    cacheStore.saveWatchlists(scopeId, remaining, isLocalFallback = false)
                    WatchlistsSyncResult(remaining, isLocalFallback = false)
                } catch (err: VicuServerError.ConnectError) {
                    if (!err.isUnimplemented) throw err
                    val remaining = loadOrCreateDefaultLocalFallback(scopeId).filterNot { it.id == watchlistId }
                    cacheStore.saveWatchlists(scopeId, remaining, isLocalFallback = true)
                    WatchlistsSyncResult(remaining, isLocalFallback = true)
                }
            }
        }
    }

    override suspend fun addSymbol(
        context: ActiveAccountContext,
        watchlistId: String,
        symbol: String,
    ): WatchlistsSyncResult {
        val scopeId = context.cacheScopeId
        val cleanSymbol = symbol.trim().uppercase()
        return when (val route = context.route) {
            is BrokerExecutionRoute.Direct -> {
                val updated = alpacaService.addWatchlistSymbol(watchlistId, cleanSymbol, route.credentials)
                mergeUpdatedAndCache(context, scopeId, updated)
            }
            is BrokerExecutionRoute.VicuManaged -> {
                val target = VicuAccountTargetDto(route.provider, context.environment, route.identityId)
                try {
                    val updated = vicuTradingService.addWatchlistSymbol(target, watchlistId, cleanSymbol)
                    val list = cacheStore.loadWatchlists(scopeId, isLocalFallback = false)?.watchlists.orEmpty()
                    val merged = if (list.any { it.id == updated.id }) {
                        list.map { if (it.id == updated.id) updated else it }
                    } else {
                        vicuTradingService.listWatchlists(target)
                    }
                    cacheStore.saveWatchlists(scopeId, merged, isLocalFallback = false)
                    WatchlistsSyncResult(merged, isLocalFallback = false)
                } catch (err: VicuServerError.ConnectError) {
                    if (!err.isUnimplemented) throw err
                    val existing = loadOrCreateDefaultLocalFallback(scopeId).map { list ->
                        if (list.id == watchlistId && list.symbols.none { it == cleanSymbol }) {
                            list.copy(assets = list.assets.orEmpty() + AlpacaWatchlistAsset(symbol = cleanSymbol))
                        } else {
                            list
                        }
                    }
                    cacheStore.saveWatchlists(scopeId, existing, isLocalFallback = true)
                    WatchlistsSyncResult(existing, isLocalFallback = true)
                }
            }
        }
    }

    override suspend fun removeSymbol(
        context: ActiveAccountContext,
        watchlistId: String,
        symbol: String,
    ): WatchlistsSyncResult {
        val scopeId = context.cacheScopeId
        val cleanSymbol = symbol.trim().uppercase()
        return when (val route = context.route) {
            is BrokerExecutionRoute.Direct -> {
                val updated = alpacaService.removeWatchlistSymbol(watchlistId, cleanSymbol, route.credentials)
                mergeUpdatedAndCache(context, scopeId, updated)
            }
            is BrokerExecutionRoute.VicuManaged -> {
                val target = VicuAccountTargetDto(route.provider, context.environment, route.identityId)
                try {
                    val updated = vicuTradingService.removeWatchlistSymbol(target, watchlistId, cleanSymbol)
                    val list = cacheStore.loadWatchlists(scopeId, isLocalFallback = false)?.watchlists.orEmpty()
                    val merged = if (list.any { it.id == updated.id }) {
                        list.map { if (it.id == updated.id) updated else it }
                    } else {
                        vicuTradingService.listWatchlists(target)
                    }
                    cacheStore.saveWatchlists(scopeId, merged, isLocalFallback = false)
                    WatchlistsSyncResult(merged, isLocalFallback = false)
                } catch (err: VicuServerError.ConnectError) {
                    if (!err.isUnimplemented) throw err
                    val existing = loadOrCreateDefaultLocalFallback(scopeId).map { list ->
                        if (list.id == watchlistId) {
                            list.copy(assets = list.assets.orEmpty().filterNot { it.symbol.equals(cleanSymbol, ignoreCase = true) })
                        } else {
                            list
                        }
                    }
                    cacheStore.saveWatchlists(scopeId, existing, isLocalFallback = true)
                    WatchlistsSyncResult(existing, isLocalFallback = true)
                }
            }
        }
    }

    private suspend fun mergeUpdatedAndCache(
        context: ActiveAccountContext,
        scopeId: String,
        updated: AlpacaWatchlist,
    ): WatchlistsSyncResult {
        val cached = cacheStore.loadWatchlists(scopeId, isLocalFallback = false)?.watchlists
        val merged = if (!cached.isNullOrEmpty() && cached.any { it.id == updated.id }) {
            cached.map { if (it.id == updated.id) updated else it }
        } else {
            return fetchWatchlists(context)
        }
        cacheStore.saveWatchlists(scopeId, merged, isLocalFallback = false)
        return WatchlistsSyncResult(merged, isLocalFallback = false)
    }

    private suspend fun loadOrCreateDefaultLocalFallback(scopeId: String): List<AlpacaWatchlist> {
        val existing = cacheStore.loadWatchlists(scopeId, isLocalFallback = true)?.watchlists
        if (!existing.isNullOrEmpty()) return existing
        val defaultList = listOf(
            AlpacaWatchlist(
                id = "local-favorites",
                name = "Favorites",
                assets = listOf("SPY", "QQQ", "NVDA", "AAPL").map { AlpacaWatchlistAsset(symbol = it) },
            ),
        )
        cacheStore.saveWatchlists(scopeId, defaultList, isLocalFallback = true)
        return defaultList
    }
}
