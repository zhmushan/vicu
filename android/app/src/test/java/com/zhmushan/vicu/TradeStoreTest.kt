package com.zhmushan.vicu

import com.zhmushan.vicu.core.model.AlpacaAccount
import com.zhmushan.vicu.core.model.AlpacaAsset
import com.zhmushan.vicu.core.model.AlpacaMarketDataFeed
import com.zhmushan.vicu.core.model.AlpacaOrder
import com.zhmushan.vicu.core.model.AlpacaPosition
import com.zhmushan.vicu.core.model.AlpacaStockQuote
import com.zhmushan.vicu.core.model.AlpacaStockSnapshot
import com.zhmushan.vicu.core.model.AlpacaStockTrade
import com.zhmushan.vicu.core.model.OrderDraft
import com.zhmushan.vicu.core.model.OrderSide
import com.zhmushan.vicu.core.model.OrderType
import com.zhmushan.vicu.core.model.TimeInForce
import com.zhmushan.vicu.core.model.TradeEnvironment
import com.zhmushan.vicu.core.model.TradeSizingMode
import com.zhmushan.vicu.feature.trade.TradeContext
import com.zhmushan.vicu.feature.trade.TradeDataSource
import com.zhmushan.vicu.feature.trade.TradeInputField
import com.zhmushan.vicu.feature.trade.TradeNumberPadKey
import com.zhmushan.vicu.feature.trade.TradeQuickFillChip
import com.zhmushan.vicu.feature.trade.TradeSeedContext
import com.zhmushan.vicu.feature.trade.TradeStore
import com.zhmushan.vicu.feature.trade.TradeSubmitOutcome
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
class TradeStoreTest {

    private fun testAccount(
        cash: String = "10000.00",
        buyingPower: String = "20000.00",
        multiplier: String = "2",
        shortingEnabled: Boolean = true,
    ): AlpacaAccount = AlpacaAccount(
        id = "acct-1",
        status = "ACTIVE",
        currency = "USD",
        cash = cash,
        buyingPower = buyingPower,
        effectiveBuyingPower = buyingPower,
        nonMarginableBuyingPower = cash,
        multiplier = multiplier,
        shortingEnabled = shortingEnabled,
        tradingBlocked = false,
        accountBlocked = false,
    )

    private fun testAsset(
        symbol: String = "NVDA",
        fractionable: Boolean = true,
        marginable: Boolean = true,
        shortable: Boolean = true,
    ): AlpacaAsset = AlpacaAsset(
        id = "asset-$symbol",
        symbol = symbol,
        name = "$symbol Inc.",
        assetClass = "us_equity",
        status = "active",
        tradable = true,
        marginable = marginable,
        shortable = shortable,
        fractionable = fractionable,
    )

    private fun testSnapshot(
        symbol: String = "NVDA",
        last: String = "100.00",
        bid: String = "99.95",
        ask: String = "100.05",
    ): AlpacaStockSnapshot = AlpacaStockSnapshot(
        symbol = symbol,
        latestTrade = AlpacaStockTrade(price = BigDecimal(last)),
        latestQuote = AlpacaStockQuote(bidPrice = BigDecimal(bid), askPrice = BigDecimal(ask)),
    )

    private class FakeTradeDataSource(
        var account: AlpacaAccount,
        var asset: AlpacaAsset,
        var position: AlpacaPosition? = null,
        var snapshot: AlpacaStockSnapshot? = null,
    ) : TradeDataSource {
        var submitGate: CompletableDeferred<Unit>? = null
        var submitCalls: Int = 0
        var lastSubmittedClientOrderId: String? = null
        var lastWireDraft: OrderDraft? = null

        override suspend fun loadTradeContext(symbol: String, feed: AlpacaMarketDataFeed): TradeContext =
            TradeContext(
                account = account,
                asset = asset,
                position = position,
                snapshot = snapshot,
                feed = feed,
            )

        override suspend fun submitOrder(
            originalOrderType: OrderType,
            wireDraft: OrderDraft,
            clientOrderId: String,
            referencePrice: BigDecimal?,
            confirmedEnvironment: TradeEnvironment,
        ): AlpacaOrder {
            submitCalls++
            lastSubmittedClientOrderId = clientOrderId
            lastWireDraft = wireDraft
            submitGate?.await()
            val payload = wireDraft.requestPayload(clientOrderId)
            return AlpacaOrder(
                id = "ord-submitted-$submitCalls",
                clientOrderId = clientOrderId,
                symbol = payload.symbol,
                side = payload.side,
                type = payload.type,
                timeInForce = payload.timeInForce,
                quantity = payload.qty,
                notional = payload.notional,
                limitPrice = payload.limitPrice,
                stopPrice = payload.stopPrice,
                extendedHours = payload.extendedHours,
                status = "accepted",
            )
        }
    }

    @Test
    fun `keypad decimal input auto-enables fractional shares and forces DAY TIF on GTC Limit`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var callbackCount = 0
        val dataSource = FakeTradeDataSource(
            account = testAccount(),
            asset = testAsset(fractionable = true),
            snapshot = testSnapshot(),
        )
        val store = TradeStore(
            symbol = "NVDA",
            allowsFractionalShares = false,
            seed = TradeSeedContext(
                account = dataSource.account,
                asset = dataSource.asset,
                latestQuote = dataSource.snapshot?.latestQuote,
                latestTrade = dataSource.snapshot?.latestTrade,
            ),
            dataSource = dataSource,
            scope = kotlinx.coroutines.CoroutineScope(dispatcher),
            onFractionalAutoEnabled = { callbackCount++ },
        )

        store.setOrderType(OrderType.LIMIT)
        store.setTimeInForce(TimeInForce.GTC)
        store.selectActiveField(TradeInputField.SIZE)

        store.onKeypadKey(TradeNumberPadKey.Digit("2"))
        store.onKeypadKey(TradeNumberPadKey.Decimal)
        store.onKeypadKey(TradeNumberPadKey.Digit("5"))

        val state = store.state.value
        assertTrue("Decimal input should auto-enable allowsFractionalShares", state.allowsFractionalShares)
        assertEquals(1, callbackCount)
        assertEquals(1L, state.fractionalAutoEnabledEventId)
        assertEquals(TimeInForce.DAY, state.draft.timeInForce)
        assertEquals(1L, state.fractionalDayForcedEventId)
        assertEquals("2.5", state.draft.quantityText)
        assertTrue(state.validation.canSubmit)
    }

    @Test
    fun `extended hours market order applies +-3 percent protective collar and supports Dollars conversion`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dataSource = FakeTradeDataSource(
            account = testAccount(cash = "5000.00", buyingPower = "10000.00"),
            asset = testAsset(),
            snapshot = testSnapshot(last = "100.00", bid = "99.90", ask = "100.00"),
        )
        val store = TradeStore(
            symbol = "NVDA",
            seed = TradeSeedContext(
                account = dataSource.account,
                asset = dataSource.asset,
                latestQuote = dataSource.snapshot?.latestQuote,
                latestTrade = dataSource.snapshot?.latestTrade,
            ),
            dataSource = dataSource,
            scope = kotlinx.coroutines.CoroutineScope(dispatcher),
        )

        // Dollars sizing $500 at $100 with extended hours -> converts to Limit @ $103 BUY
        store.toggleSizingMode()
        assertEquals(TradeSizingMode.NOTIONAL, store.state.value.sizingMode)
        store.onKeypadKey(TradeNumberPadKey.Digit("5"))
        store.onKeypadKey(TradeNumberPadKey.Digit("0"))
        store.onKeypadKey(TradeNumberPadKey.Digit("0"))
        store.setExtendedHours(true)

        val confirmSnap = store.buildConfirmationSnapshot()!!
        assertEquals(OrderType.MARKET, confirmSnap.originalOrderType)
        assertEquals(OrderType.LIMIT, confirmSnap.submissionOrder.orderType)
        assertEquals(TimeInForce.DAY, confirmSnap.submissionOrder.timeInForce)
        assertEquals(BigDecimal("103.00"), confirmSnap.protectiveLimitPrice)
        // floor(500 / 103) at 6 decimals = 4.854368
        assertEquals("4.854368", confirmSnap.submissionOrder.quantityText)
        assertTrue(confirmSnap.submissionOrder.notionalText.isEmpty())

        // Sell Market Extended Hours -> -3% protective collar based on $99.90 bid = $96.90
        dataSource.position = AlpacaPosition(symbol = "NVDA", quantity = "10", quantityAvailable = "10")
        store.loadContext(force = true)
        advanceUntilIdle()
        store.setSide(OrderSide.SELL)
        store.setSizingMode(TradeSizingMode.SHARES)
        store.onKeypadKey(TradeNumberPadKey.Clear)
        store.onKeypadKey(TradeNumberPadKey.Digit("3"))
        val sellSnap = store.buildConfirmationSnapshot()!!
        assertEquals(BigDecimal("96.90"), sellSnap.protectiveLimitPrice)
    }

    @Test
    fun `cash-first default blocks margin buy until opted in and quick-fill respects BigDecimal buying power`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dataSource = FakeTradeDataSource(
            account = testAccount(cash = "500.00", buyingPower = "1500.00", multiplier = "2"),
            asset = testAsset(),
            snapshot = testSnapshot(last = "100.00", bid = "99.90", ask = "100.00"),
        )
        val store = TradeStore(
            symbol = "NVDA",
            seed = TradeSeedContext(
                account = dataSource.account,
                asset = dataSource.asset,
                latestQuote = dataSource.snapshot?.latestQuote,
                latestTrade = dataSource.snapshot?.latestTrade,
            ),
            dataSource = dataSource,
            scope = kotlinx.coroutines.CoroutineScope(dispatcher),
        )

        store.setOrderType(OrderType.LIMIT)
        store.applyBookLimitPriceForTest("100.00")
        store.applyQuickFill(TradeQuickFillChip.Percent(BigDecimal("1.0"), isMax = true))
        // Cash only: max qty = 500 / 100 = 5 shares
        assertEquals("5", store.state.value.draft.quantityText)

        // Enable margin: max qty = 1500 / 100 = 15 shares
        store.setMarginEnabled(true)
        assertTrue(store.state.value.isMarginEnabled)
        store.applyQuickFill(TradeQuickFillChip.Percent(BigDecimal("1.0"), isMax = true))
        assertEquals("15", store.state.value.draft.quantityText)
        val marginSnap = store.buildConfirmationSnapshot()!!
        assertTrue(marginSnap.usesMarginBuyingPower)
    }

    @Test
    fun `double submit lock prevents duplicate network order submission`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dataSource = FakeTradeDataSource(
            account = testAccount(),
            asset = testAsset(),
            snapshot = testSnapshot(),
        )
        val gate = CompletableDeferred<Unit>()
        dataSource.submitGate = gate

        val store = TradeStore(
            symbol = "NVDA",
            seed = TradeSeedContext(
                account = dataSource.account,
                asset = dataSource.asset,
                latestQuote = dataSource.snapshot?.latestQuote,
                latestTrade = dataSource.snapshot?.latestTrade,
            ),
            dataSource = dataSource,
            scope = kotlinx.coroutines.CoroutineScope(dispatcher),
        )
        store.onKeypadKey(TradeNumberPadKey.Digit("2"))
        val snap = store.buildConfirmationSnapshot()!!

        val first = async { store.submit(snap) }
        advanceUntilIdle()
        val second = store.submit(snap)
        assertTrue(second is TradeSubmitOutcome.Failure)

        gate.complete(Unit)
        val firstResult = first.await()
        assertTrue(firstResult is TradeSubmitOutcome.Success)
        assertEquals(1, dataSource.submitCalls)
        assertEquals(snap.clientOrderId, dataSource.lastSubmittedClientOrderId)
    }

    private fun TradeStore.applyBookLimitPriceForTest(price: String) {
        selectActiveField(TradeInputField.LIMIT_PRICE)
        onKeypadKey(TradeNumberPadKey.Clear)
        for (ch in price) {
            if (ch == '.') {
                onKeypadKey(TradeNumberPadKey.Decimal)
            } else if (ch in '0'..'9') {
                onKeypadKey(TradeNumberPadKey.Digit(ch.toString()))
            }
        }
        selectActiveField(TradeInputField.SIZE)
    }
}
