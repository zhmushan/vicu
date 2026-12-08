package com.zhmushan.vicu.core.network

import com.zhmushan.vicu.core.model.ActiveAccountContext
import com.zhmushan.vicu.core.model.AlpacaCredentials
import com.zhmushan.vicu.core.model.AlpacaOptionContractType
import com.zhmushan.vicu.core.model.AlpacaOptionFeed
import com.zhmushan.vicu.core.model.AssetChartRange
import com.zhmushan.vicu.core.model.BrokerExecutionRoute
import com.zhmushan.vicu.core.model.BrokerProvider
import com.zhmushan.vicu.core.model.CloudMarketPulse
import com.zhmushan.vicu.core.model.CloudMarketTemperature
import com.zhmushan.vicu.core.model.CloudThemeBrief
import com.zhmushan.vicu.core.model.InvestmentTheme
import com.zhmushan.vicu.core.model.InvestmentThemeDetail
import com.zhmushan.vicu.core.model.MarketOverview
import com.zhmushan.vicu.core.model.StockInsightFetch
import com.zhmushan.vicu.core.model.StockInsightRefreshPolicy
import com.zhmushan.vicu.core.model.ThemeBriefMode
import com.zhmushan.vicu.core.model.ThemeBriefSlot
import com.zhmushan.vicu.core.model.TradeEnvironment
import com.zhmushan.vicu.core.model.VicuSession
import com.zhmushan.vicu.core.network.alpaca.AlpacaClient
import com.zhmushan.vicu.core.network.broker.BrokerGateway
import com.zhmushan.vicu.core.network.broker.DefaultMarketsGateway
import com.zhmushan.vicu.core.network.broker.DefaultOptionsGateway
import com.zhmushan.vicu.core.network.broker.MarketIntelligenceRepository
import com.zhmushan.vicu.core.network.broker.MarketsGateway
import com.zhmushan.vicu.core.network.signing.VicuRequestSigner
import com.zhmushan.vicu.core.network.signing.VicuSigningClock
import com.zhmushan.vicu.core.network.vicuserver.VicuCompanyService
import com.zhmushan.vicu.core.network.vicuserver.VicuMarketClient
import com.zhmushan.vicu.core.network.vicuserver.VicuMarketIntelligenceClient
import com.zhmushan.vicu.core.network.vicuserver.VicuMarketIntelligenceService
import com.zhmushan.vicu.core.network.vicuserver.VicuMarketService
import com.zhmushan.vicu.core.network.vicuserver.VicuServerClient
import com.zhmushan.vicu.core.network.vicuserver.VicuSessionCoordinator
import com.zhmushan.vicu.core.network.vicuserver.VicuThemeService
import com.zhmushan.vicu.core.storage.InMemoryDeviceKeyStore
import com.zhmushan.vicu.core.storage.InMemoryVicuSessionStore
import com.zhmushan.vicu.core.storage.SoftwareDeviceSigningKey
import com.zhmushan.vicu.core.storage.cache.InMemoryOptionDataCache
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class MarketIntelligenceServiceTest {

    private fun createVicuServerClient(baseUrl: String): VicuServerClient {
        val nowMs = 1_700_000_000_000L
        val keyStore = InMemoryDeviceKeyStore(SoftwareDeviceSigningKey())
        val signer = VicuRequestSigner(keyStore, VicuSigningClock { nowMs })
        val sessionStore = InMemoryVicuSessionStore(
            VicuSession(
                accessToken = "test-vicu-access",
                accessExpiresAtEpochMs = nowMs + 600_000L,
                refreshToken = "test-rt",
                refreshExpiresAtEpochMs = nowMs + 86_400_000L,
                userId = "u1",
                displayName = "Trader",
                identities = emptyList(),
            ),
        )
        val coordinator = VicuSessionCoordinator(sessionStore, signer, baseUrl = baseUrl)
        return VicuServerClient(baseUrl = baseUrl, signer = signer, sessionCoordinator = coordinator)
    }

    @Test
    fun `GetMarketPulse decodes full bilingual payload and sanitizes source URLs`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(
                MockResponse().setBody(
                    """
                    {
                      "pulse": {
                        "sessionDateIso": "2026-04-02",
                        "risingThemes": 11,
                        "totalThemes": 15,
                        "summaryEn": "Breadth improved as semis led inflows.",
                        "summaryZh": "半导体资金净流入带动市场广度回暖。",
                        "leadingSlug": "ai-infra",
                        "laggingSlug": "clean-energy",
                        "suggestedPromptsEn": ["Why is AI Infra leading?"],
                        "suggestedPromptsZh": ["为什么 AI 基础设施今日领涨？"],
                        "generatedAt": "2026-04-02T14:30:00Z",
                        "slot": "THEME_BRIEF_SLOT_INTRADAY",
                        "points": [
                          { "tag": "MARKET_PULSE_POINT_TAG_INDEX", "textEn": "SPY +1.1%", "textZh": "标普 +1.1%" },
                          { "tag": "UNKNOWN_TAG", "textEn": "Ignored", "textZh": "忽略" }
                        ],
                        "indices": [
                          { "symbol": "SPY", "changePercent": "1.12", "vsMa20Percent": "2.45", "netInflow": "125000000" }
                        ],
                        "inflows": [
                          { "slug": "ai-infra", "netInflow": "84000000" }
                        ],
                        "outflows": [
                          { "slug": "clean-energy", "netInflow": "-18000000" }
                        ],
                        "leaders": [
                          { "slug": "ai-infra", "changePercent": "2.85", "reasonEn": "GPU capex cycle", "reasonZh": "算力资本开支加速" }
                        ],
                        "laggards": [
                          { "slug": "clean-energy", "changePercent": "-1.40", "reasonEn": "Yield pressure", "reasonZh": "美债利率承压" }
                        ],
                        "news": [
                          {
                            "source": {
                              "headline": "Foundry orders beat",
                              "source": "Reuters",
                              "url": "https://reuters.com/tech/foundry",
                              "symbols": ["NVDA", "AVGO"],
                              "publishedAt": "2026-04-02T13:00:00Z"
                            },
                            "whyEn": "Confirms rack demand.",
                            "whyZh": "验证机柜需求旺盛。"
                          },
                          {
                            "source": {
                              "headline": "Unsafe URL link",
                              "source": "Sketchy",
                              "url": "javascript:alert(1)"
                            },
                            "whyEn": "Should drop unsafe URL but keep headline."
                          }
                        ],
                        "watchEn": ["Watch FOMC minutes"],
                        "watchZh": ["关注美联储纪要"]
                      }
                    }
                    """.trimIndent(),
                ),
            )

            val client = VicuMarketIntelligenceClient(createVicuServerClient(server.url("/").toString().trimEnd('/')))
            val pulse = client.getMarketPulse()

            assertEquals("2026-04-02", pulse.sessionDateIso)
            assertEquals(11, pulse.risingThemes)
            assertEquals(ThemeBriefSlot.INTRADAY, pulse.slot)
            assertEquals(1, pulse.points.size)
            assertEquals(BigDecimal("1.12"), pulse.indices.first().changePercent)
            assertEquals("https://reuters.com/tech/foundry", pulse.news[0].source.url)
            assertNull(pulse.news[1].source.url)
            assertEquals("关注美联储纪要", pulse.localizedWatch(isZh = true).single())
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `GetThemeBrief decodes move mode and filters javascript sources`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(
                MockResponse().setBody(
                    """
                    {
                      "brief": {
                        "slug": "ai-infra",
                        "sessionDateIso": "2026-04-02",
                        "mode": "THEME_BRIEF_MODE_MOVE",
                        "changePercent": "3.15",
                        "slot": "THEME_BRIEF_SLOT_POST_MARKET",
                        "driverEn": "Accelerator demand lifts semis.",
                        "driverZh": "加速卡需求拉动半导体走强。",
                        "breadthEn": "12 of 14 names gained.",
                        "riskEn": "Watch export controls.",
                        "pointsEn": ["NVDA +3.4%", "AVGO +2.9%"],
                        "sources": [
                          { "headline": "Valid report", "source": "Bloomberg", "url": "https://bloomberg.com/news/1" },
                          { "headline": "", "source": "Empty", "url": "https://example.com" },
                          { "headline": "Bad scheme", "source": "X", "url": "javascript:void(0)" }
                        ]
                      }
                    }
                    """.trimIndent(),
                ),
            )
            val client = VicuMarketIntelligenceClient(createVicuServerClient(server.url("/").toString().trimEnd('/')))
            val brief = client.getThemeBrief("AI-INFRA")

            assertEquals(ThemeBriefMode.MOVE, brief.mode)
            assertEquals(ThemeBriefSlot.POST_MARKET, brief.slot)
            assertEquals(BigDecimal("3.15"), brief.changePercent)
            assertEquals(2, brief.sources.size)
            assertEquals("https://bloomberg.com/news/1", brief.sources[0].url)
            assertNull(brief.sources[1].url)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `GetStockInsight handles READY PENDING and UNAVAILABLE states`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setBody("""{ "state": "STOCK_INSIGHT_STATE_PENDING" }"""))
            server.enqueue(
                MockResponse().setBody(
                    """
                    {
                      "state": "STOCK_INSIGHT_STATE_READY",
                      "refreshing": true,
                      "insight": {
                        "symbol": "NVDA",
                        "sessionDateIso": "2026-04-02",
                        "slot": "THEME_BRIEF_SLOT_INTRADAY",
                        "headlineEn": "Holding above 20-day support",
                        "headlineZh": "站稳20日均线支撑",
                        "driversEn": "AI cluster shipments remain tight.",
                        "valuationEn": "34x TTM P/E",
                        "levelsEn": "Support at 135, resistance near 145",
                        "metrics": {
                          "price": "142.50",
                          "changePercent": "2.44",
                          "ma20": "135.00",
                          "ma50": "129.00",
                          "high20d": "145.00",
                          "low20d": "126.00",
                          "peTtm": "34.5",
                          "netInflow": "45000000"
                        },
                        "sources": [
                          { "headline": "Channel check", "source": "WSJ", "url": "https://wsj.com/nvda" }
                        ]
                      }
                    }
                    """.trimIndent(),
                ),
            )
            server.enqueue(MockResponse().setBody("""{ "state": "STOCK_INSIGHT_STATE_UNAVAILABLE" }"""))

            val client = VicuMarketIntelligenceClient(createVicuServerClient(server.url("/").toString().trimEnd('/')))
            assertEquals(StockInsightFetch.Pending, client.getStockInsight("nvda"))

            val ready = client.getStockInsight("nvda") as StockInsightFetch.Ready
            assertTrue(ready.refreshing)
            assertEquals("NVDA", ready.insight.symbol)
            assertEquals(BigDecimal("142.50"), ready.insight.metrics.price)
            assertEquals(BigDecimal("34.5"), ready.insight.metrics.peTtm)
            assertEquals("https://wsj.com/nvda", ready.insight.sources.single().url)

            assertEquals(StockInsightFetch.Unavailable, client.getStockInsight("nvda"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `MarketIntelligenceRepository enforces 120s pulse TTL and polls pending stock insights`() = runTest {
        var pulseCalls = 0
        var stockCalls = 0
        var nowMs = 1_000_000L

        val fakeGateway = object : MarketsGateway {
            override suspend fun fetchIndexQuotes(
                context: ActiveAccountContext?,
                feed: com.zhmushan.vicu.core.model.AlpacaMarketDataFeed,
                hasVicuSession: Boolean,
            ) = emptyList<com.zhmushan.vicu.core.model.MarketIndexQuote>()

            override suspend fun fetchMarketSchedule(
                context: ActiveAccountContext,
                startDate: String?,
                endDate: String?,
            ) = error("unused")

            override suspend fun fetchMarketOverview(
                context: ActiveAccountContext?,
                feed: com.zhmushan.vicu.core.model.AlpacaMarketDataFeed,
                hasVicuSession: Boolean,
            ) = MarketOverview(feed = feed)

            override suspend fun fetchQuotes(symbols: List<String>) = emptyMap<String, com.zhmushan.vicu.core.model.VicuLiveQuoteUpdate>()
            override suspend fun fetchMarketTemperature(historyDays: Int) = error("unused")
            override suspend fun fetchThemes(): Pair<List<InvestmentTheme>, Long> = emptyList<InvestmentTheme>() to 0L
            override suspend fun fetchThemeDetail(slug: String): Pair<InvestmentThemeDetail, Long> = error("unused")
            override suspend fun searchCompanies(
                query: String,
                scope: com.zhmushan.vicu.core.model.CompanySearchScope,
                limit: Int,
            ) = emptyList<com.zhmushan.vicu.core.model.CompanySearchHit>()

            override suspend fun batchGetCompanyBriefs(symbols: List<String>) = emptyMap<String, com.zhmushan.vicu.core.model.CompanyBrief>()
            override suspend fun fetchCatalogAssets(context: ActiveAccountContext?) = emptyList<com.zhmushan.vicu.core.model.SearchableAssetRecord>()

            override suspend fun fetchMarketPulse(): CloudMarketPulse {
                pulseCalls++
                return CloudMarketPulse(summaryEn = "Pulse #$pulseCalls")
            }

            override suspend fun fetchStockInsight(symbol: String): StockInsightFetch {
                stockCalls++
                return when (stockCalls) {
                    1 -> StockInsightFetch.Pending
                    else -> StockInsightFetch.Ready(
                        insight = com.zhmushan.vicu.core.model.CloudStockInsight(
                            symbol = symbol,
                            headlineEn = "Ready after poll",
                        ),
                        refreshing = false,
                    )
                }
            }
        }

        val repo = MarketIntelligenceRepository(fakeGateway, nowEpochMs = { nowMs })
        val p1 = repo.fetchMarketPulse()
        nowMs += 60_000L
        val p2 = repo.fetchMarketPulse()
        nowMs += 61_000L
        val p3 = repo.fetchMarketPulse()

        assertEquals(2, pulseCalls) // p1==p2 (cached), p3 fetched
        assertEquals("Pulse #1", p1.summaryEn)
        assertEquals("Pulse #1", p2.summaryEn)
        assertEquals("Pulse #2", p3.summaryEn)

        val updates = mutableListOf<StockInsightFetch>()
        val finalFetch = repo.pollStockInsight(
            symbol = "NVDA",
            delayFn = {},
            onUpdate = { updates += it },
        )
        assertEquals(2, stockCalls)
        assertTrue(updates[0] is StockInsightFetch.Pending)
        assertTrue(finalFetch is StockInsightFetch.Ready)
        assertFalse((finalFetch as StockInsightFetch.Ready).refreshing)
    }

    @Test
    fun `AlpacaClient option endpoints decode chain, contracts, snapshots and omit feed on bars and trades`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(
                MockResponse().setBody(
                    """
                    {
                      "option_contracts": [
                        {
                          "id": "c-1",
                          "symbol": "NVDA260515C00150000",
                          "expiration_date": "2026-05-15",
                          "underlying_symbol": "NVDA",
                          "type": "call",
                          "strike_price": "150",
                          "open_interest": 4200
                        }
                      ],
                      "next_page_token": "tok-c"
                    }
                    """.trimIndent(),
                ),
            )
            server.enqueue(
                MockResponse().setBody(
                    """
                    {
                      "snapshots": {
                        "NVDA260515C00150000": {
                          "latestTrade": { "i": 98765, "x": "CBOE", "p": 4.25, "s": 10, "t": "2026-04-02T14:30:00Z" },
                          "latestQuote": { "ax": "AMEX", "ap": 4.30, "as": 20, "bx": "AMEX", "bp": 4.20, "bs": 15, "t": "2026-04-02T14:30:01Z" },
                          "greeks": { "delta": 0.4812, "gamma": 0.031, "theta": -0.092, "vega": 0.145, "rho": 0.021 },
                          "implied_volatility": 0.542
                        }
                      },
                      "next_page_token": "tok-s"
                    }
                    """.trimIndent(),
                ),
            )
            server.enqueue(
                MockResponse().setBody(
                    """
                    {
                      "bars": {
                        "NVDA260515C00150000": [
                          { "t": "2026-04-02T14:00:00Z", "o": 4.0, "h": 4.4, "l": 3.9, "c": 4.25, "v": 150 }
                        ]
                      }
                    }
                    """.trimIndent(),
                ),
            )
            server.enqueue(
                MockResponse().setBody(
                    """
                    {
                      "trades": {
                        "NVDA260515C00150000": [
                          { "i": "t-1", "x": "NSDQ", "p": 4.25, "s": 5, "t": "2026-04-02T14:30:00Z" }
                        ]
                      }
                    }
                    """.trimIndent(),
                ),
            )

            val base = server.url("/").toString().trimEnd('/')
            val alpaca = AlpacaClient(baseUrlProvider = { base }, dataBaseUrlProvider = { base })
            val creds = AlpacaCredentials("k", "s", TradeEnvironment.PAPER)

            val contracts = alpaca.fetchOptionContracts("nvda", credentials = creds)
            assertEquals(1, contracts.contracts.size)
            assertEquals("tok-c", contracts.nextPageToken)
            assertEquals(4200L, contracts.contracts.single().openInterest)

            val chain = alpaca.fetchOptionChain("nvda", type = AlpacaOptionContractType.CALL, credentials = creds)
            val snap = chain.snapshots.single()
            assertEquals("98765", snap.latestTrade?.tradeId)
            assertEquals(BigDecimal("4.20"), snap.bidPrice)
            assertEquals(BigDecimal("0.4812"), snap.greeks?.delta)
            assertEquals(BigDecimal("0.542"), snap.impliedVolatility)

            val bars = alpaca.fetchOptionBars("NVDA260515C00150000", AssetChartRange.ONE_DAY, credentials = creds)
            assertEquals(BigDecimal("4.25"), bars.bars.single().close)

            val trades = alpaca.fetchOptionTrades("NVDA260515C00150000", AssetChartRange.ONE_DAY, credentials = creds)
            assertEquals("t-1", trades.trades.single().tradeId)

            // Verify requests, including omitting `feed` on historical bars and trades
            val reqContracts = server.takeRequest()
            val reqChain = server.takeRequest()
            val reqBars = server.takeRequest()
            val reqTrades = server.takeRequest()
            assertTrue(reqContracts.path!!.contains("v2/options/contracts"))
            assertTrue(reqChain.path!!.contains("feed=indicative"))
            assertTrue(reqBars.path!!.contains("v1beta1/options/bars"))
            assertFalse(reqBars.path!!.contains("feed="))
            assertTrue(reqTrades.path!!.contains("v1beta1/options/trades"))
            assertFalse(reqTrades.path!!.contains("feed="))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `VicuMarketClient decodes option expiries and chain+quotes and OptionsGateway caches them`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setBody("""{ "expiryDates": ["2026-05-15", "2026-04-17"] }"""))
            server.enqueue(
                MockResponse().setBody(
                    """
                    {
                      "contracts": [
                        { "symbol": "NVDA260417C145000", "occSymbol": "NVDA260417C00145000", "direction": "OPTION_DIRECTION_CALL", "strikePrice": "145" }
                      ],
                      "nextOffset": 1
                    }
                    """.trimIndent(),
                ),
            )
            server.enqueue(
                MockResponse().setBody(
                    """
                    {
                      "quotes": [
                        { "symbol": "NVDA260417C145000", "occSymbol": "NVDA260417C00145000", "lastDone": "5.60", "impliedVolatility": "0.51", "timestamp": "2026-04-02T14:35:00Z" }
                      ]
                    }
                    """.trimIndent(),
                ),
            )

            val base = server.url("/").toString().trimEnd('/')
            val marketClient = VicuMarketClient(createVicuServerClient(base))
            val cache = InMemoryOptionDataCache()
            val gateway = DefaultOptionsGateway(
                alpacaService = AlpacaClient(baseUrlProvider = { base }, dataBaseUrlProvider = { base }),
                marketService = marketClient,
                optionCache = cache,
            )
            val context = ActiveAccountContext(
                environment = TradeEnvironment.PAPER,
                route = BrokerExecutionRoute.VicuManaged(
                    identityId = "id-1",
                    provider = BrokerProvider.ALPACA,
                    alpacaAccountId = "acc-1",
                ),
                serverOAuthIdentityId = "id-1",
                displayLabel = "Managed",
            )

            val expiries1 = gateway.fetchOptionExpirations("NVDA", context)
            val expiries2 = gateway.fetchOptionExpirations("NVDA", context)
            assertEquals(2, expiries1.size)
            assertEquals("2026-04-17", expiries1.first().id)
            assertEquals(expiries1, expiries2) // second call served from cache

            val page = gateway.fetchOptionChain("NVDA", expirationDate = "2026-04-17", context = context)
            assertNotNull(page.nextPageToken)
            assertEquals(BigDecimal("5.60"), page.snapshots.single().lastPrice)
            assertEquals(BigDecimal("0.51"), page.snapshots.single().impliedVolatility)
            assertEquals(3, server.requestCount)
        } finally {
            server.shutdown()
        }
    }
}
