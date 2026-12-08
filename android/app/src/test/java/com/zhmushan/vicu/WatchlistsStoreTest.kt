package com.zhmushan.vicu

import com.zhmushan.vicu.core.model.ActiveAccountContext
import com.zhmushan.vicu.core.model.AlpacaAccount
import com.zhmushan.vicu.core.model.AlpacaAsset
import com.zhmushan.vicu.core.model.AlpacaCalendarDay
import com.zhmushan.vicu.core.model.AlpacaClock
import com.zhmushan.vicu.core.model.AlpacaCredentials
import com.zhmushan.vicu.core.model.AlpacaOrder
import com.zhmushan.vicu.core.model.AlpacaPosition
import com.zhmushan.vicu.core.model.AlpacaWatchlist
import com.zhmushan.vicu.core.model.AlpacaWatchlistAsset
import com.zhmushan.vicu.core.model.BrokerExecutionRoute
import com.zhmushan.vicu.core.model.BrokerMarketSchedule
import com.zhmushan.vicu.core.model.BrokerProvider
import com.zhmushan.vicu.core.model.OrderDraft
import com.zhmushan.vicu.core.model.PortfolioHistoryPoint
import com.zhmushan.vicu.core.model.PortfolioHistoryRange
import com.zhmushan.vicu.core.model.TradeEnvironment
import com.zhmushan.vicu.core.network.broker.RoutingWatchlistsGateway
import com.zhmushan.vicu.core.network.broker.WatchlistsGateway
import com.zhmushan.vicu.core.network.broker.WatchlistsSyncResult
import com.zhmushan.vicu.core.network.vicuserver.VicuAccountTargetDto
import com.zhmushan.vicu.core.network.vicuserver.VicuServerError
import com.zhmushan.vicu.core.network.vicuserver.VicuTradingService
import com.zhmushan.vicu.core.network.alpaca.AlpacaClient
import com.zhmushan.vicu.core.storage.cache.InMemoryWatchlistCacheStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WatchlistsStoreTest {
    private val directContext = ActiveAccountContext(
        environment = TradeEnvironment.PAPER,
        route = BrokerExecutionRoute.Direct(AlpacaCredentials("PK12345678", "SK1234567890123456", TradeEnvironment.PAPER)),
        serverOAuthIdentityId = null,
        displayLabel = "PK••5678",
    )

    private val managedContext = ActiveAccountContext(
        environment = TradeEnvironment.PAPER,
        route = BrokerExecutionRoute.VicuManaged(BrokerProvider.ALPACA, "id-1", "acct-1"),
        serverOAuthIdentityId = "id-1",
        displayLabel = "••acct",
    )

    private class RecordingWatchlistsGateway : WatchlistsGateway {
        val calls = mutableListOf<String>()
        var current = mutableListOf(
            AlpacaWatchlist(
                id = "wl-1",
                name = "Favorites",
                assets = listOf("NVDA", "AAPL", "MSFT").map { AlpacaWatchlistAsset(symbol = it) },
            ),
        )
        var updateGate: CompletableDeferred<Unit>? = null
        var updateFailure: Throwable? = null

        override suspend fun fetchWatchlists(context: ActiveAccountContext): WatchlistsSyncResult {
            calls += "fetch"
            return WatchlistsSyncResult(current.toList(), isLocalFallback = false)
        }

        override suspend fun createWatchlist(context: ActiveAccountContext, name: String, symbols: List<String>): WatchlistsSyncResult {
            calls += "create:$name"
            current += AlpacaWatchlist(id = "wl-${current.size + 1}", name = name, assets = symbols.map { AlpacaWatchlistAsset(symbol = it) })
            return WatchlistsSyncResult(current.toList(), isLocalFallback = false)
        }

        override suspend fun updateWatchlist(
            context: ActiveAccountContext,
            watchlistId: String,
            name: String,
            symbols: List<String>,
        ): WatchlistsSyncResult {
            calls += "update:$watchlistId:${symbols.joinToString(",")}"
            updateGate?.await()
            updateFailure?.let { throw it }
            current = current.map {
                if (it.id == watchlistId) it.copy(name = name, assets = symbols.map { s -> AlpacaWatchlistAsset(symbol = s) }) else it
            }.toMutableList()
            return WatchlistsSyncResult(current.toList(), isLocalFallback = false)
        }

        override suspend fun deleteWatchlist(context: ActiveAccountContext, watchlistId: String): WatchlistsSyncResult {
            calls += "delete:$watchlistId"
            current.removeAll { it.id == watchlistId }
            return WatchlistsSyncResult(current.toList(), isLocalFallback = false)
        }

        override suspend fun addSymbol(context: ActiveAccountContext, watchlistId: String, symbol: String): WatchlistsSyncResult {
            calls += "add:$watchlistId:$symbol"
            current = current.map {
                if (it.id == watchlistId) it.copy(assets = it.assets.orEmpty() + AlpacaWatchlistAsset(symbol = symbol)) else it
            }.toMutableList()
            return WatchlistsSyncResult(current.toList(), isLocalFallback = false)
        }

        override suspend fun removeSymbol(context: ActiveAccountContext, watchlistId: String, symbol: String): WatchlistsSyncResult {
            calls += "remove:$watchlistId:$symbol"
            current = current.map {
                if (it.id == watchlistId) it.copy(assets = it.assets.orEmpty().filterNot { a -> a.symbol == symbol }) else it
            }.toMutableList()
            return WatchlistsSyncResult(current.toList(), isLocalFallback = false)
        }
    }

    @Test
    fun `addSymbols skips empty delta, atomic-adds single symbol, and full-updates multi symbols`() = runTest {
        val gateway = RecordingWatchlistsGateway()
        val store = WatchlistsStore(gateway, InMemoryWatchlistCacheStore(), InMemoryWatchlistPreferences(), this, ioDispatcher = StandardTestDispatcher(testScheduler))
        store.load(directContext, isDemoMode = false)
        gateway.calls.clear()

        // Existing symbol only -> zero network traffic, returns false.
        assertFalse(store.addSymbols(directContext, "wl-1", listOf("NVDA", "nvda"), isDemoMode = false))
        assertTrue(gateway.calls.isEmpty())

        // Single new symbol -> atomic addSymbol RPC/REST.
        assertTrue(store.addSymbols(directContext, "wl-1", listOf("NVDA", "AMD"), isDemoMode = false))
        assertEquals(listOf("add:wl-1:AMD"), gateway.calls)
        gateway.calls.clear()

        // Multiple new symbols -> full updateWatchlist with preserved order + new symbols.
        assertTrue(store.addSymbols(directContext, "wl-1", listOf("PLTR", "QQQ"), isDemoMode = false))
        assertEquals(listOf("update:wl-1:NVDA,AAPL,MSFT,AMD,PLTR,QQQ"), gateway.calls)
    }

    @Test
    fun `optimistic reorder rolls back on failure only if symbols still match in-flight reorder`() = runTest {
        val gateway = RecordingWatchlistsGateway()
        val store = WatchlistsStore(gateway, InMemoryWatchlistCacheStore(), InMemoryWatchlistPreferences(), this, ioDispatcher = StandardTestDispatcher(testScheduler))
        store.load(directContext, isDemoMode = false)

        gateway.updateGate = CompletableDeferred()
        gateway.updateFailure = IllegalStateException("Network error")

        // Move NVDA (0) -> index 2 -> [AAPL, MSFT, NVDA]
        store.moveSymbol(directContext, "wl-1", fromIndex = 0, toIndex = 2, isDemoMode = false)
        assertEquals(listOf("AAPL", "MSFT", "NVDA"), store.state.value.selectedWatchlist!!.symbols)

        gateway.updateGate!!.complete(Unit)
        advanceUntilIdle()
        // Failure with unchanged symbols rolls cleanly back to [NVDA, AAPL, MSFT].
        assertEquals(listOf("NVDA", "AAPL", "MSFT"), store.state.value.selectedWatchlist!!.symbols)
        assertNotNull(store.state.value.errorMessage)
    }

    @Test
    fun `VicuManaged unimplemented watchlists fall back to local Room store while 500 error throws`() = runTest {
        val unimplementedTrading = object : VicuTradingService {
            var errorToThrow: Throwable = VicuServerError.ConnectError(501, "unimplemented", "Not implemented")
            override suspend fun getAccount(target: VicuAccountTargetDto): AlpacaAccount = DemoPortfolioFixture.account
            override suspend fun listPositions(target: VicuAccountTargetDto): List<AlpacaPosition> = emptyList()
            override suspend fun getAsset(target: VicuAccountTargetDto, symbolOrAssetId: String): AlpacaAsset =
                throw UnsupportedOperationException()
            override suspend fun getMarketSchedule(target: VicuAccountTargetDto, startDate: String?, endDate: String?): BrokerMarketSchedule =
                DemoMarketFixture.marketSchedule
            override suspend fun getPortfolioHistory(target: VicuAccountTargetDto, range: PortfolioHistoryRange): List<PortfolioHistoryPoint> =
                emptyList()
            override suspend fun listOrders(
                target: VicuAccountTargetDto,
                status: String,
                limit: Int,
                symbols: List<String>?,
                afterIso: String?,
            ): List<AlpacaOrder> = emptyList()
            override suspend fun getOrder(target: VicuAccountTargetDto, orderId: String, nested: Boolean): AlpacaOrder =
                throw UnsupportedOperationException()
            override suspend fun placeOrder(target: VicuAccountTargetDto, draft: OrderDraft, clientOrderId: String?): AlpacaOrder =
                throw UnsupportedOperationException()
            override suspend fun replaceOrder(
                target: VicuAccountTargetDto,
                orderId: String,
                request: com.zhmushan.vicu.core.model.AlpacaReplaceOrderRequest,
            ): AlpacaOrder = throw UnsupportedOperationException()
            override suspend fun cancelOrder(target: VicuAccountTargetDto, orderId: String) = Unit
            override suspend fun listWatchlists(target: VicuAccountTargetDto): List<AlpacaWatchlist> = throw errorToThrow
            override suspend fun getWatchlist(target: VicuAccountTargetDto, watchlistId: String): AlpacaWatchlist = throw errorToThrow
            override suspend fun createWatchlist(target: VicuAccountTargetDto, name: String, symbols: List<String>): AlpacaWatchlist = throw errorToThrow
            override suspend fun updateWatchlist(target: VicuAccountTargetDto, watchlistId: String, name: String, symbols: List<String>): AlpacaWatchlist = throw errorToThrow
            override suspend fun deleteWatchlist(target: VicuAccountTargetDto, watchlistId: String) = throw errorToThrow
            override suspend fun addWatchlistSymbol(target: VicuAccountTargetDto, watchlistId: String, symbol: String): AlpacaWatchlist = throw errorToThrow
            override suspend fun removeWatchlistSymbol(target: VicuAccountTargetDto, watchlistId: String, symbol: String): AlpacaWatchlist = throw errorToThrow
        }

        val cache = InMemoryWatchlistCacheStore()
        val gateway = RoutingWatchlistsGateway(AlpacaClient(), unimplementedTrading, cache)

        val fallback = gateway.fetchWatchlists(managedContext)
        assertTrue(fallback.isLocalFallback)
        assertFalse(fallback.watchlists.isEmpty())

        // Genuine 500 internal error must NOT silently fall back.
        unimplementedTrading.errorToThrow = VicuServerError.ConnectError(500, "internal", "Database failure")
        var thrown: Throwable? = null
        try {
            gateway.fetchWatchlists(managedContext)
        } catch (err: Throwable) {
            thrown = err
        }
        assertTrue(thrown is VicuServerError.ConnectError)
    }
}
