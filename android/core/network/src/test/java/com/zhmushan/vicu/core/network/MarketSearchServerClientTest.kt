package com.zhmushan.vicu.core.network

import com.zhmushan.vicu.core.model.AlpacaCredentials
import com.zhmushan.vicu.core.model.AlpacaMarketDataFeed
import com.zhmushan.vicu.core.model.AlpacaRealtimeChannel
import com.zhmushan.vicu.core.model.AssetRealtimeConnectionStatus
import com.zhmushan.vicu.core.model.AssetRealtimeEvent
import com.zhmushan.vicu.core.model.CompanySearchScope
import com.zhmushan.vicu.core.model.TradeEnvironment
import com.zhmushan.vicu.core.model.VicuSession
import com.zhmushan.vicu.core.network.alpaca.AlpacaClient
import com.zhmushan.vicu.core.network.alpaca.AlpacaStockStreamClient
import com.zhmushan.vicu.core.network.signing.VicuRequestSigner
import com.zhmushan.vicu.core.network.signing.VicuSigningClock
import com.zhmushan.vicu.core.network.vicuserver.VicuCompanyClient
import com.zhmushan.vicu.core.network.vicuserver.VicuMarketIntelligenceClient
import com.zhmushan.vicu.core.network.vicuserver.VicuServerClient
import com.zhmushan.vicu.core.network.vicuserver.VicuSessionCoordinator
import com.zhmushan.vicu.core.storage.InMemoryDeviceKeyStore
import com.zhmushan.vicu.core.storage.InMemoryVicuSessionStore
import com.zhmushan.vicu.core.storage.SoftwareDeviceSigningKey
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class MarketSearchServerClientTest {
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

    @Test
    fun `VicuCompanyClient clamps query to 64 chars and batches briefs in chunks of 100`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(
                MockResponse().setBody(
                    """
                    {
                      "hits": [
                        { "symbol": "NVDA", "name": "NVIDIA Corporation", "exchange": "NASDAQ", "lastPrice": "140.25", "changePercent": "2.1" }
                      ]
                    }
                    """.trimIndent(),
                ),
            )
            server.enqueue(MockResponse().setBody("""{"items":[{"symbol":"SYM0","name":"Corp 0"}]}"""))
            server.enqueue(MockResponse().setBody("""{"items":[{"symbol":"SYM100","name":"Corp 100"}]}"""))

            val client = VicuCompanyClient(createVicuServerClient(server.url("/").toString().trimEnd('/')))
            val overlongQuery = "a".repeat(80)
            val hits = client.searchCompanies(overlongQuery, scope = CompanySearchScope.ALL, limit = 10)
            assertEquals(1, hits.size)
            assertEquals("NVDA", hits.first().symbol)

            val searchReq = server.takeRequest()
            val body = searchReq.body.readUtf8()
            assertTrue(body.contains("\"query\":\"${"a".repeat(64)}\""))

            // Empty input makes 0 network calls.
            assertTrue(client.batchGetCompanyBriefs(emptyList()).isEmpty())
            assertEquals(1, server.requestCount)

            val manySymbols = (0..104).map { "SYM$it" }
            val briefs = client.batchGetCompanyBriefs(manySymbols)
            assertEquals(2, briefs.size)
            assertEquals(3, server.requestCount)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `VicuMarketIntelligenceClient decodes temperature components and filters invalid history dates`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(
                MockResponse().setBody(
                    """
                    {
                      "temperature": {
                        "score": "64.5",
                        "previousScore": "61.0",
                        "components": [
                          { "kind": "fear", "label": "VIX", "value": "16.8", "score": "72.0" },
                          { "kind": "trend", "label": "Trend", "value": "-0.002", "score": "65.0" }
                        ],
                        "history": [
                          { "dateIso": "2026-04-02", "score": "64.5" },
                          { "dateIso": "not-a-date", "score": "10.0" },
                          { "dateIso": "2026-04-01", "score": "61.0" }
                        ]
                      }
                    }
                    """.trimIndent(),
                ),
            )
            val client = VicuMarketIntelligenceClient(createVicuServerClient(server.url("/").toString().trimEnd('/')))
            val temp = client.getMarketTemperature(14)
            assertEquals(0, BigDecimal("64.5").compareTo(temp.score))
            assertEquals(2, temp.components.size)
            assertEquals(listOf("2026-04-01", "2026-04-02"), temp.validHistory.map { it.dateIso })
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `AlpacaClient fetchWatchlists fans out details and preserves summary order`() = runTest {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/v2/watchlists" -> MockResponse().setBody(
                    """
                    [
                      { "id": "wl-1", "name": "Core" },
                      { "id": "wl-2", "name": "AI" }
                    ]
                    """.trimIndent(),
                )
                "/v2/watchlists/wl-1" -> MockResponse().setBody(
                    """{ "id": "wl-1", "name": "Core", "assets": [ { "symbol": "SPY" }, { "symbol": "QQQ" } ] }""",
                )
                "/v2/watchlists/wl-2" -> MockResponse().setBody(
                    """{ "id": "wl-2", "name": "AI", "assets": [ { "symbol": "NVDA" } ] }""",
                )
                else -> MockResponse().setResponseCode(404)
            }
        }
        server.start()
        try {
            val base = server.url("/").toString().trimEnd('/')
            val alpaca = AlpacaClient(baseUrlProvider = { base }, dataBaseUrlProvider = { base })
            val lists = alpaca.fetchWatchlists(AlpacaCredentials("PK12345678", "SK1234567890123456", TradeEnvironment.PAPER))
            assertEquals(listOf("wl-1", "wl-2"), lists.map { it.id })
            assertEquals(listOf("SPY", "QQQ"), lists[0].symbols)
            assertEquals(listOf("NVDA"), lists[1].symbols)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `AlpacaStockStreamClient authenticates subscribes and emits trades before handling 406 cooldown`() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(
                MockResponse().withWebSocketUpgrade(
                    object : WebSocketListener() {
                        override fun onMessage(webSocket: WebSocket, text: String) {
                            if (text.contains("\"action\":\"auth\"")) {
                                webSocket.send("""[{"T":"success","msg":"authenticated"}]""")
                            } else if (text.contains("\"action\":\"subscribe\"")) {
                                webSocket.send("""[{"T":"t","S":"NVDA","p":141.75,"s":10,"t":"2026-04-02T14:30:00Z"}]""")
                                webSocket.send("""[{"T":"error","code":406,"msg":"connection limit exceeded"}]""")
                            }
                        }

                        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                            webSocket.close(code, reason)
                        }
                    },
                ),
            )

            val stream = AlpacaStockStreamClient(streamBaseUrl = server.url("/").toString().trimEnd('/'))
            val tradeDeferred = CompletableDeferred<AssetRealtimeEvent.Trade>()
            val collectJob = launch(Dispatchers.Default) {
                tradeDeferred.complete(stream.events.filterIsInstance<AssetRealtimeEvent.Trade>().first())
            }
            kotlinx.coroutines.yield()

            stream.configure(
                AlpacaCredentials("PK12345678", "SK1234567890123456", TradeEnvironment.PAPER),
                AlpacaMarketDataFeed.IEX,
            )
            stream.setForegroundActive(true)
            stream.subscribe("NVDA", setOf(AlpacaRealtimeChannel.Trades))

            val tradeEvent = withTimeout(5_000L) { tradeDeferred.await() }
            assertEquals("NVDA", tradeEvent.symbol)
            assertEquals(0, BigDecimal("141.75").compareTo(tradeEvent.trade.price))

            val cooldownStatus = withTimeout(5_000L) {
                stream.status.first { it == AssetRealtimeConnectionStatus.COOLDOWN }
            }
            assertEquals(AssetRealtimeConnectionStatus.COOLDOWN, cooldownStatus)
            collectJob.cancel()
            stream.disconnect()
        } finally {
            server.shutdown()
        }
    }
}
