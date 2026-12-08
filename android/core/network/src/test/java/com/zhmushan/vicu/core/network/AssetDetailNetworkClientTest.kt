package com.zhmushan.vicu.core.network

import com.zhmushan.vicu.core.model.AlpacaCredentials
import com.zhmushan.vicu.core.model.AlpacaMarketDataFeed
import com.zhmushan.vicu.core.model.AlpacaSortDirection
import com.zhmushan.vicu.core.model.AssetChartRange
import com.zhmushan.vicu.core.model.TradeEnvironment
import com.zhmushan.vicu.core.model.VicuSession
import com.zhmushan.vicu.core.network.alpaca.AlpacaClient
import com.zhmushan.vicu.core.network.signing.VicuRequestSigner
import com.zhmushan.vicu.core.network.signing.VicuSigningClock
import com.zhmushan.vicu.core.network.vicuserver.VicuApiPaths
import com.zhmushan.vicu.core.network.vicuserver.VicuCompanyClient
import com.zhmushan.vicu.core.network.vicuserver.VicuMarketClient
import com.zhmushan.vicu.core.network.vicuserver.VicuServerClient
import com.zhmushan.vicu.core.network.vicuserver.VicuSessionCoordinator
import com.zhmushan.vicu.core.storage.InMemoryDeviceKeyStore
import com.zhmushan.vicu.core.storage.InMemoryVicuSessionStore
import com.zhmushan.vicu.core.storage.SoftwareDeviceSigningKey
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class AssetDetailNetworkClientTest {

    private fun createVicuServerClient(baseUrl: String): VicuServerClient {
        val nowMs = 1_700_000_000_000L
        val keyStore = InMemoryDeviceKeyStore(SoftwareDeviceSigningKey())
        val signer = VicuRequestSigner(keyStore, VicuSigningClock { nowMs })
        val sessionStore = InMemoryVicuSessionStore(
            VicuSession(
                accessToken = "vicu-access",
                accessExpiresAtEpochMs = nowMs + 600_000L,
                refreshToken = "vicu-rt",
                refreshExpiresAtEpochMs = nowMs + 86_400_000L,
                userId = "u1",
                displayName = "Trader",
                identities = emptyList(),
            ),
        )
        val coordinator = VicuSessionCoordinator(sessionStore, signer, baseUrl = baseUrl)
        return VicuServerClient(baseUrl = baseUrl, signer = signer, sessionCoordinator = coordinator)
    }

    private fun testCredentials(): AlpacaCredentials = AlpacaCredentials(
        keyId = "AK123",
        secretKey = "SK456",
        environment = TradeEnvironment.PAPER,
    )

    @Test
    fun alpacaClientFetchesBarsQuotesTradesNewsAndSymbolOrders() = runTest {
        val server = MockWebServer()
        val seenPaths = mutableListOf<String>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.requestUrl?.encodedPath ?: ""
                seenPaths.add(path)
                val body = when {
                    path.endsWith("/v2/stocks/bars") && request.requestUrl?.queryParameter("page_token") == null -> """
                        {
                          "bars": {
                            "NVDA": [
                              {"t":"2026-06-15T13:30:00Z","o":130.0,"h":132.5,"l":129.8,"c":132.1,"v":120000,"n":900,"vw":131.4}
                            ]
                          },
                          "next_page_token": "page2"
                        }
                    """.trimIndent()
                    path.endsWith("/v2/stocks/bars") -> """
                        {
                          "bars": {
                            "NVDA": [
                              {"t":"2026-06-15T13:35:00Z","o":132.1,"h":133.0,"l":131.9,"c":132.9,"v":95000,"n":700,"vw":132.5}
                            ]
                          },
                          "next_page_token": null
                        }
                    """.trimIndent()
                    path.endsWith("/v2/stocks/quotes/latest") -> """
                        {
                          "quotes": {
                            "NVDA": {"t":"2026-06-15T13:35:10Z","ax":"Q","ap":132.95,"as":300,"bx":"Q","bp":132.90,"bs":500}
                          }
                        }
                    """.trimIndent()
                    path.endsWith("/v2/stocks/quotes") -> """
                        {
                          "quotes": [
                            {"t":"2026-06-15T13:35:09Z","ax":"Q","ap":132.94,"as":200,"bx":"Q","bp":132.89,"bs":400}
                          ],
                          "next_page_token": "q2"
                        }
                    """.trimIndent()
                    path.endsWith("/v2/stocks/trades/latest") -> """
                        {
                          "trades": {
                            "NVDA": {"t":"2026-06-15T13:35:11Z","p":132.92,"s":100,"x":"Q"}
                          }
                        }
                    """.trimIndent()
                    path.endsWith("/v1beta1/news") -> """
                        {
                          "news": [
                            {"id": 9901, "headline":"NVIDIA announces &amp; ships Blackwell Ultra","summary":"&lt;p&gt;Strong demand&lt;/p&gt;","author":"Wire","created_at":"2026-06-15T12:00:00Z","symbols":["NVDA"],"source":"Benzinga"}
                          ],
                          "next_page_token": "n2"
                        }
                    """.trimIndent()
                    path.endsWith("/v2/orders") -> """
                        [
                          {"id":"ord-1","symbol":"NVDA","side":"buy","type":"limit","status":"filled","qty":"10","filled_qty":"10","filled_avg_price":"131.25","filled_at":"2026-06-15T13:31:00Z"}
                        ]
                    """.trimIndent()
                    else -> "{}"
                }
                return MockResponse().setResponseCode(200).setBody(body)
            }
        }
        server.start()
        try {
            val baseUrl = server.url("/").toString().trimEnd('/')
            val client = AlpacaClient(
                baseUrlProvider = { baseUrl },
                dataBaseUrlProvider = { baseUrl },
            )
            val creds = testCredentials()

            val bars = client.fetchStockBars(
                symbol = "NVDA",
                timeframe = "5Min",
                startIso = "2026-06-15T08:00:00Z",
                feed = AlpacaMarketDataFeed.SIP,
                sort = AlpacaSortDirection.ASC,
                credentials = creds,
            )
            assertEquals(2, bars.size)
            assertEquals(BigDecimal("132.9"), bars[1].close)

            val latestQuotes = client.fetchLatestStockQuotes(listOf("NVDA"), AlpacaMarketDataFeed.SIP, creds)
            assertEquals(BigDecimal("0.05"), latestQuotes["NVDA"]?.spread)

            val quotesPage = client.fetchHistoricalStockQuotes(
                symbol = "NVDA",
                startIso = "2026-06-15T13:00:00Z",
                endIso = "2026-06-15T13:36:00Z",
                credentials = creds,
            )
            assertEquals(1, quotesPage.quotes.size)
            assertEquals("q2", quotesPage.nextPageToken)

            val latestTrade = client.fetchLatestStockTrade("NVDA", AlpacaMarketDataFeed.SIP, creds)
            assertEquals(BigDecimal("132.92"), latestTrade?.price)

            val newsPage = client.fetchNews(listOf("NVDA"), credentials = creds)
            assertEquals(1, newsPage.articles.size)
            assertEquals("9901", newsPage.articles[0].id)
            assertEquals("n2", newsPage.nextPageToken)

            val orders = client.fetchSymbolOrders("NVDA", afterIso = "2026-06-14T00:00:00Z", credentials = creds)
            assertEquals(1, orders.size)
            assertEquals("ord-1", orders[0].id)
            assertTrue(seenPaths.any { it.endsWith("/v2/stocks/bars") })
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun vicuCompanyAndMarketClientsDecodeBriefsArrayCandlesticksAndSnapshot() = runTest {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.requestUrl?.encodedPath ?: ""
                val body = when {
                    path.endsWith(VicuApiPaths.Companies.BATCH_GET_COMPANY_BRIEFS) -> """
                        {
                          "briefs": [
                            {
                              "symbol": "AAPL",
                              "nameEn": "Apple Inc.",
                              "nameZh": "苹果",
                              "exchange": "NASDAQ",
                              "sector": "Technology",
                              "industry": "Consumer Electronics",
                              "description": "Consumer hardware and services ecosystem.",
                              "marketCap": "3450000000000",
                              "peRatio": "32.5",
                              "pbRatio": "45.1",
                              "dividendYield": "0.45",
                              "week52High": "240.00",
                              "week52Low": "164.08",
                              "employees": 161000,
                              "headquarters": "Cupertino, CA"
                            }
                          ]
                        }
                    """.trimIndent()
                    path.endsWith(VicuApiPaths.Market.GET_CANDLESTICKS) -> """
                        {
                          "candlesticks": [
                            {"timestamp":"2026-06-15T13:30:00Z","open":"210.00","high":"212.00","low":"209.50","close":"211.75","volume":"45000"}
                          ]
                        }
                    """.trimIndent()
                    path.endsWith(VicuApiPaths.Market.GET_QUOTES) -> """
                        {
                          "quotes": [
                            {"symbol":"AAPL","lastDone":"211.75","effectivePrice":"211.80","prevClose":"209.00","session":"PRE_MARKET","timestamp":"2026-06-15T13:31:00Z"}
                          ]
                        }
                    """.trimIndent()
                    path.endsWith(VicuApiPaths.Market.GET_DEPTH) -> """
                        {
                          "symbol":"AAPL",
                          "bids":[{"price":"211.74","size":"200"}],
                          "asks":[{"price":"211.82","size":"150"}],
                          "timestamp":"2026-06-15T13:31:00Z"
                        }
                    """.trimIndent()
                    else -> "{}"
                }
                return MockResponse().setResponseCode(200).setBody(body)
            }
        }
        server.start()
        try {
            val baseUrl = server.url("/").toString().trimEnd('/')
            val vicuClient = createVicuServerClient(baseUrl)
            val companyClient = VicuCompanyClient(vicuClient)
            val marketClient = VicuMarketClient(vicuClient)

            val brief = companyClient.getCompanyBrief("aapl", locale = "zh-Hans")
            assertNotNull(brief)
            assertEquals("AAPL", brief?.symbol)
            assertEquals("苹果", brief?.resolvedDisplayName(isChineseLocale = true))
            assertEquals(BigDecimal("32.5"), brief?.peRatio)
            assertEquals(161000L, brief?.employees)

            val bars = marketClient.getCandlesticks("AAPL", AssetChartRange.ONE_DAY)
            assertEquals(1, bars.size)
            assertEquals(BigDecimal("211.75"), bars[0].close)

            val snapshot = marketClient.getStockSnapshot("AAPL")
            assertNotNull(snapshot)
            assertEquals(BigDecimal("211.80"), snapshot?.effectivePrice)
            assertEquals(BigDecimal("0.08"), snapshot?.latestQuote?.spread)
        } finally {
            server.shutdown()
        }
    }
}
