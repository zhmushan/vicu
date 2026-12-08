package com.zhmushan.vicu

import com.zhmushan.vicu.core.charts.OptionPayoffSide
import com.zhmushan.vicu.core.model.AlpacaAccount
import com.zhmushan.vicu.core.model.AlpacaOptionContractType
import com.zhmushan.vicu.core.model.AlpacaOptionGreeks
import com.zhmushan.vicu.core.model.AlpacaOptionQuote
import com.zhmushan.vicu.core.model.AlpacaOptionSnapshot
import com.zhmushan.vicu.core.model.AlpacaOptionTrade
import com.zhmushan.vicu.core.model.AlpacaOrder
import com.zhmushan.vicu.core.model.AlpacaPosition
import com.zhmushan.vicu.core.model.AssetChartRange
import com.zhmushan.vicu.core.model.CloudThemeBrief
import com.zhmushan.vicu.core.model.LocalMarketIntelligenceEngine
import com.zhmushan.vicu.core.model.LocalPortfolioIntelligenceEngine
import com.zhmushan.vicu.core.model.MarketCopilotRole
import com.zhmushan.vicu.core.model.OrderPositionIntent
import com.zhmushan.vicu.core.model.OrderSide
import com.zhmushan.vicu.core.model.OrderType
import com.zhmushan.vicu.core.model.PortfolioCopilotRole
import com.zhmushan.vicu.core.model.ThemeBriefMode
import com.zhmushan.vicu.core.model.TradeEnvironment
import com.zhmushan.vicu.feature.options.AssetOptionTypeFilter
import com.zhmushan.vicu.feature.options.AssetOptionsStore
import com.zhmushan.vicu.feature.options.DemoAssetOptionsDataSource
import com.zhmushan.vicu.feature.options.DemoOptionDetailDataSource
import com.zhmushan.vicu.feature.options.OptionDetailStore
import com.zhmushan.vicu.feature.options.OptionTradeInputField
import com.zhmushan.vicu.feature.options.OptionTradeStore
import com.zhmushan.vicu.feature.trade.TradeNumberPadKey
import com.zhmushan.vicu.feature.trade.TradeSubmitOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
class AssetOptionsAndTradeStoreTest {
    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `AssetOptionsStore loads expirations, filters Calls and Puts, and highlights ITM contracts`() = runTest {
        val store = AssetOptionsStore(
            underlyingSymbol = "nvda",
            displayName = "NVIDIA Corp",
            initialUnderlyingPrice = BigDecimal("142.50"),
            dataSource = DemoAssetOptionsDataSource { BigDecimal("142.50") },
            scope = this,
        )
        store.start()
        advanceUntilIdle()

        val initial = store.state.value
        assertEquals("NVDA", initial.underlyingSymbol)
        assertTrue(initial.expirations.isNotEmpty())
        assertTrue(initial.rows.any { it.descriptor.type == AlpacaOptionContractType.CALL })
        assertTrue(initial.rows.any { it.descriptor.type == AlpacaOptionContractType.PUT })

        // ITM checks: Call strike < 142.50 -> ITM; Call strike > 142.50 -> OTM
        val calls = initial.rows.filter { it.descriptor.type == AlpacaOptionContractType.CALL }
        assertTrue(calls.any { (it.descriptor.strike ?: BigDecimal.ZERO) < BigDecimal("142.50") && it.isInTheMoney == true })
        assertTrue(calls.any { (it.descriptor.strike ?: BigDecimal.ZERO) > BigDecimal("142.50") && it.isInTheMoney == false })

        store.selectTypeFilter(AssetOptionTypeFilter.CALLS)
        advanceUntilIdle()
        assertTrue(store.state.value.rows.all { it.descriptor.type == AlpacaOptionContractType.CALL })

        store.selectTypeFilter(AssetOptionTypeFilter.PUTS)
        advanceUntilIdle()
        assertTrue(store.state.value.rows.all { it.descriptor.type == AlpacaOptionContractType.PUT })

        val chosenExpiry = store.state.value.expirations.first().id
        store.selectExpiration(chosenExpiry)
        advanceUntilIdle()
        assertTrue(store.state.value.rows.all { it.descriptor.expiration?.id == chosenExpiry })
    }

    @Test
    fun `OptionDetailStore loads delayed snapshot, chart bars, trades, and payoff preview`() = runTest {
        val store = OptionDetailStore(
            contractSymbol = "NVDA260515C00140000",
            initialUnderlyingPrice = BigDecimal("142.50"),
            dataSource = DemoOptionDetailDataSource { BigDecimal("142.50") },
            scope = this,
        )
        store.start()
        advanceUntilIdle()

        val st = store.state.value
        assertNotNull(st.snapshot)
        assertTrue(st.bars.isNotEmpty())
        assertTrue(st.trades.isNotEmpty())
        assertEquals(OptionPayoffSide.LONG, st.payoffPreviewSide)
        assertNotNull(st.previewPayoffSpec)
        assertEquals(0, BigDecimal("100").compareTo(st.previewPayoffSpec!!.multiplier))

        store.selectPayoffPreviewSide(OptionPayoffSide.SHORT)
        assertEquals(OptionPayoffSide.SHORT, store.state.value.payoffPreviewSide)

        store.selectRange(AssetChartRange.ONE_WEEK)
        advanceUntilIdle()
        assertEquals(AssetChartRange.ONE_WEEK, store.state.value.selectedRange)
    }

    @Test
    fun `OptionTradeStore enforces integer contracts, options levels, CSP, Covered Call, and 100x Demo submit`() = runTest {
        val callSymbol = "NVDA260515C00150000"
        val putSymbol = "NVDA260515P00140000"
        val snapCall = sampleSnapshot(callSymbol, bid = "4.40", ask = "4.60")
        val snapPut = sampleSnapshot(putSymbol, bid = "3.20", ask = "3.40")

        var demoAccount = DemoPortfolioFixture.account
        var demoPositions = DemoPortfolioFixture.positions
        var demoOrders = DemoPortfolioFixture.recentOrders
        var demoActivities = DemoPortfolioFixture.accountActivities

        // 1. Level 0 blocks all options
        val disabledStore = OptionTradeStore(
            contractSymbol = callSymbol,
            initialSide = OrderSide.BUY,
            initialSnapshot = snapCall,
            initialAccount = demoAccount.copy(optionsTradingLevel = 0),
            submitHandler = { _, _, _, _ -> error("unused") },
            scope = this,
        )
        disabledStore.pressKeypad(TradeNumberPadKey.Digit("1"))
        assertFalse(disabledStore.validation().canSubmit)

        // 2. Level 1 blocks Buy to Open, allows Cash-Secured Put if BP sufficient
        val level1PutStore = OptionTradeStore(
            contractSymbol = putSymbol,
            initialSide = OrderSide.SELL,
            initialSnapshot = snapPut,
            initialAccount = demoAccount.copy(optionsTradingLevel = 1, optionsBuyingPower = "20000.00"),
            submitHandler = { _, _, _, _ -> error("unused") },
            scope = this,
        )
        // 1 put * $140 * 100 = $14,000 <= $20,000 -> OK
        level1PutStore.pressKeypad(TradeNumberPadKey.Digit("1"))
        assertTrue(level1PutStore.validation().canSubmit)
        // 2 puts * $140 * 100 = $28,000 > $20,000 -> blocked (CSP exceeds options BP)
        level1PutStore.pressKeypad(TradeNumberPadKey.Clear)
        level1PutStore.pressKeypad(TradeNumberPadKey.Digit("2"))
        assertFalse(level1PutStore.validation().canSubmit)

        // 3. Covered call requires 100 shares per contract (NVDA demo position has 210 shares -> max 2 contracts)
        val coveredCallStore = OptionTradeStore(
            contractSymbol = callSymbol,
            initialSide = OrderSide.SELL,
            initialSnapshot = snapCall,
            initialAccount = demoAccount,
            initialUnderlyingPosition = demoPositions.first { it.symbol == "NVDA" },
            submitHandler = { _, _, _, _ -> error("unused") },
            scope = this,
        )
        assertEquals(2, coveredCallStore.state.value.maxContractsAvailable)
        coveredCallStore.pressKeypad(TradeNumberPadKey.Digit("3"))
        assertFalse(coveredCallStore.validation().canSubmit)

        // 4. Buy-to-Open Call integer-only + 100x notional + Demo fill into Orders/Positions
        val submittedOrders = mutableListOf<AlpacaOrder>()
        val buyCallStore = OptionTradeStore(
            contractSymbol = callSymbol,
            initialSide = OrderSide.BUY,
            initialLimitPrice = BigDecimal("4.60"),
            initialUnderlyingPrice = BigDecimal("142.50"),
            initialSnapshot = snapCall,
            initialAccount = demoAccount,
            environment = TradeEnvironment.PAPER,
            isDemoMode = true,
            submitHandler = { wireDraft, clientOrderId, refPrice, _ ->
                val result = DemoTradingEngine.submitOrder(
                    originalOrderType = OrderType.LIMIT,
                    wireDraft = wireDraft,
                    clientOrderId = clientOrderId,
                    referencePrice = refPrice,
                    account = demoAccount,
                    positions = demoPositions,
                    orders = demoOrders,
                    activities = demoActivities,
                )
                demoAccount = result.account
                demoPositions = result.positions
                demoOrders = result.orders
                demoActivities = result.activities
                submittedOrders += result.order
                result.order
            },
            scope = this,
        )
        // Decimal key ignored for contracts
        buyCallStore.pressKeypad(TradeNumberPadKey.Digit("2"))
        buyCallStore.pressKeypad(TradeNumberPadKey.Decimal)
        assertEquals("2", buyCallStore.state.value.draft.quantityText)
        assertEquals(0, BigDecimal("920.00").compareTo(buyCallStore.state.value.estimatedNotional))
        assertTrue(buyCallStore.validation().canSubmit)

        buyCallStore.openReviewSheet()
        assertNotNull(buyCallStore.state.value.reviewSnapshot)
        val outcome = buyCallStore.confirmAndSubmitAwait()
        assertTrue(outcome is TradeSubmitOutcome.Success)
        val created = submittedOrders.single()
        assertEquals("us_option", created.assetClass)
        assertEquals(OrderPositionIntent.BUY_TO_OPEN.rawValue, created.positionIntent)
        // 2 contracts * $4.60 * 100 = $920.00 deducted from $25,000.00 -> $24,080.00
        assertEquals("24080.00", demoAccount.optionsBuyingPower)
        assertTrue(demoPositions.any { it.symbol == callSymbol && it.assetClass == "us_option" })

        // 5. Sell to Close respects longContractsAvailable
        val sellCloseStore = OptionTradeStore(
            contractSymbol = callSymbol,
            initialSide = OrderSide.SELL,
            initialSnapshot = snapCall,
            initialAccount = demoAccount,
            initialOptionPosition = demoPositions.first { it.symbol == callSymbol },
            submitHandler = { _, _, _, _ -> error("unused") },
            scope = this,
        )
        assertEquals(OrderPositionIntent.SELL_TO_CLOSE, sellCloseStore.state.value.intent)
        assertEquals(2, sellCloseStore.state.value.maxContractsAvailable)
        sellCloseStore.pressKeypad(TradeNumberPadKey.Digit("3"))
        assertFalse(sellCloseStore.validation().canSubmit)
    }

    @Test
    fun `Home and Market Copilot engines produce grounded responses and action links`() {
        val snapshot = LocalPortfolioIntelligenceEngine.analyzeSync(
            account = DemoPortfolioFixture.account,
            positions = DemoPortfolioFixture.positions,
            orders = DemoPortfolioFixture.recentOrders,
            isChineseLocale = false,
        )
        assertTrue(snapshot.health.score in 1..100)
        assertTrue(snapshot.suggestedPrompts.isNotEmpty())

        val homeReply = LocalPortfolioIntelligenceEngine.respond(
            query = "Should I rebalance concentration in NVDA?",
            account = DemoPortfolioFixture.account,
            positions = DemoPortfolioFixture.positions,
            orders = DemoPortfolioFixture.recentOrders,
            snapshot = snapshot,
            isChineseLocale = false,
        )
        assertEquals(PortfolioCopilotRole.ASSISTANT, homeReply.role)
        assertTrue(homeReply.text.contains("NVDA"))

        val aiTheme = DemoMarketFixture.themes.first { it.id == "ai-infrastructure" }
        val brief = CloudThemeBrief(
            slug = "ai-infrastructure",
            mode = ThemeBriefMode.MOVE,
            driverEn = "GPU capex cycle lifts accelerator leaders.",
            breadthEn = "11 of 14 names traded higher.",
            riskEn = "Watch tariff headlines.",
        )
        val marketReply = LocalMarketIntelligenceEngine.respond(
            query = "Why is AI Infrastructure leading today?",
            themes = DemoMarketFixture.themes,
            quotesBySlug = emptyMap(),
            indexQuotes = DemoMarketFixture.indexQuotes,
            positions = DemoPortfolioFixture.positions,
            detailsBySlug = emptyMap(),
            themeBriefsBySlug = mapOf(aiTheme.id to brief),
            focusedTheme = null,
            isChineseLocale = false,
        )
        assertEquals(MarketCopilotRole.ASSISTANT, marketReply.role)
        assertTrue(marketReply.text.contains("AI Infrastructure"))
        assertTrue(marketReply.text.contains("11 of 14"))
    }

    private fun sampleSnapshot(symbol: String, bid: String, ask: String): AlpacaOptionSnapshot =
        AlpacaOptionSnapshot(
            contractSymbol = symbol,
            latestTrade = AlpacaOptionTrade(price = BigDecimal(ask)),
            latestQuote = AlpacaOptionQuote(
                bidPrice = BigDecimal(bid),
                askPrice = BigDecimal(ask),
                bidSize = BigDecimal("10"),
                askSize = BigDecimal("10"),
            ),
            greeks = AlpacaOptionGreeks(delta = BigDecimal("0.45")),
            impliedVolatility = BigDecimal("0.50"),
        )
}
