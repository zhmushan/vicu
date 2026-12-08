package com.zhmushan.vicu.core.network

import com.zhmushan.vicu.core.model.VicuSession
import com.zhmushan.vicu.core.network.signing.VicuRequestSigner
import com.zhmushan.vicu.core.network.signing.VicuSigningClock
import com.zhmushan.vicu.core.network.vicuserver.VicuMarketStreamClient
import com.zhmushan.vicu.core.network.vicuserver.VicuMarketStreamState
import com.zhmushan.vicu.core.network.vicuserver.VicuProtoJson
import com.zhmushan.vicu.core.network.vicuserver.VicuServerClient
import com.zhmushan.vicu.core.network.vicuserver.VicuSessionCoordinator
import com.zhmushan.vicu.core.network.vicuserver.VicuThemeClient
import com.zhmushan.vicu.core.storage.InMemoryDeviceKeyStore
import com.zhmushan.vicu.core.storage.InMemoryVicuSessionStore
import com.zhmushan.vicu.core.storage.SoftwareDeviceSigningKey
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.util.concurrent.CopyOnWriteArrayList

class InvestmentThemesProtocolTest {
    private fun createServerClient(baseUrl: String): VicuServerClient {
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
    fun `listThemes decodes ThemeHeat and handles missing or invalid pre-heat payloads`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(
                MockResponse().setBody(
                    """
                    {
                      "quotesVersion": "42",
                      "themes": [
                        {
                          "slug": "ai-infra",
                          "title": "AI Infrastructure",
                          "memberCount": 14,
                          "sampleTickers": ["NVDA", "AVGO"],
                          "quote": { "changePercent": "2.45", "advancers": 11, "decliners": 3, "total": 14 },
                          "heat": { "rank": 1, "score": "94.2", "sessionDate": "2026-04-02", "change5dPercent": "6.8", "change20dPercent": "18.4" }
                        },
                        {
                          "slug": "legacy-theme",
                          "title": "Pre-Heat Legacy",
                          "sampleTickers": ["XOM"]
                        },
                        {
                          "slug": "invalid-heat",
                          "title": "Rank Zero Invalid Heat",
                          "heat": { "rank": 0, "score": "NaN" }
                        },
                        {
                          "slug": "nan-metrics",
                          "title": "Non Finite Heat Metrics",
                          "heat": { "rank": 4, "score": "NaN", "change5dPercent": "Infinity", "change20dPercent": "-Infinity" }
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
            )

            val client = VicuThemeClient(createServerClient(server.url("/").toString().trimEnd('/')))
            val (themes, version) = client.listThemes()

            assertEquals(42L, version)
            assertEquals(4, themes.size)
            assertEquals(1, themes[0].heat!!.rank)
            assertEquals(0, BigDecimal("94.2").compareTo(themes[0].heat!!.score))
            assertEquals("2026-04-02", themes[0].heat!!.sessionDateIso)
            assertEquals(0, BigDecimal("6.8").compareTo(themes[0].heat!!.change5dPercent))
            assertEquals(0, BigDecimal("18.4").compareTo(themes[0].heat!!.change20dPercent))

            assertNull(themes[1].heat)
            assertNull(themes[2].heat)
            assertEquals(4, themes[3].heat!!.rank)
            assertEquals(0, BigDecimal.ZERO.compareTo(themes[3].heat!!.score))
            assertEquals(0, BigDecimal.ZERO.compareTo(themes[3].heat!!.change5dPercent))
            assertEquals(0, BigDecimal.ZERO.compareTo(themes[3].heat!!.change20dPercent))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `VicuMarketStreamClient sends VICU-SIG-V1 headers and emits live theme frames`() = runBlocking {
        val server = MockWebServer()
        server.start()
        val receivedCommands = CopyOnWriteArrayList<String>()
        try {
            server.enqueue(
                MockResponse().withWebSocketUpgrade(
                    object : WebSocketListener() {
                        override fun onOpen(webSocket: WebSocket, response: Response) {
                            webSocket.send(
                                """
                                {
                                  "type": "topic",
                                  "topic": "themes",
                                  "data": {
                                    "version": 88,
                                    "session": "regular",
                                    "quotes": {
                                      "ai-infra": { "changePercent": "3.12", "advancers": 12, "decliners": 2, "total": 14 }
                                    }
                                  }
                                }
                                """.trimIndent(),
                            )
                            webSocket.send(
                                """
                                {
                                  "type": "topic",
                                  "topic": "theme:ai-infra",
                                  "data": {
                                    "slug": "ai-infra",
                                    "version": 89,
                                    "members": {
                                      "NVDA": { "lastPrice": "142.50", "changePercent": "4.20" }
                                    }
                                  }
                                }
                                """.trimIndent(),
                            )
                        }

                        override fun onMessage(webSocket: WebSocket, text: String) {
                            receivedCommands.add(text)
                        }

                        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                            webSocket.close(code, reason)
                        }
                    },
                ),
            )

            val serverClient = createServerClient(server.url("/").toString().trimEnd('/'))
            val streamClient = VicuMarketStreamClient(serverClient)
            val quotesDeferred = CompletableDeferred<com.zhmushan.vicu.core.model.ThemeQuotesFrame>()
            val detailDeferred = CompletableDeferred<com.zhmushan.vicu.core.model.ThemeDetailFrame>()
            val quotesJob = launch(Dispatchers.Default) {
                quotesDeferred.complete(streamClient.themeQuotesFrames.first())
            }
            val detailJob = launch(Dispatchers.Default) {
                detailDeferred.complete(streamClient.themeDetailFrames.first())
            }
            // Yield so collectors register on SharedFlow before socket opens.
            kotlinx.coroutines.yield()

            streamClient.setForegroundActive(true)
            streamClient.subscribeTopic(VicuMarketStreamClient.TOPIC_THEMES)
            streamClient.subscribeTopic("${VicuMarketStreamClient.TOPIC_THEME_PREFIX}ai-infra")

            val quotesFrame = withTimeout(5_000L) { quotesDeferred.await() }
            assertEquals(88L, quotesFrame.version)
            assertEquals(0, BigDecimal("3.12").compareTo(quotesFrame.quotesBySlug["ai-infra"]!!.changePercent))

            val detailFrame = withTimeout(5_000L) { detailDeferred.await() }
            assertEquals("ai-infra", detailFrame.slug)
            assertEquals(89L, detailFrame.version)
            assertEquals(0, BigDecimal("142.50").compareTo(detailFrame.membersBySymbol["NVDA"]!!.lastPrice!!))

            val upgradeReq = server.takeRequest()
            assertEquals("/ws/v1/market/quotes", upgradeReq.path)
            assertEquals("Bearer test-vicu-access", upgradeReq.getHeader("Authorization"))
            assertNotNull(upgradeReq.getHeader(VicuSignatureSpec.Header.TIMESTAMP))
            assertNotNull(upgradeReq.getHeader(VicuSignatureSpec.Header.NONCE))
            assertNotNull(upgradeReq.getHeader(VicuSignatureSpec.Header.SIGNATURE))
            assertEquals(VicuMarketStreamState.CONNECTED, streamClient.connectionState.value)

            quotesJob.cancel()
            detailJob.cancel()
            streamClient.disconnectAll()
            assertTrue(VicuProtoJson.nonEmptyString("themes") != null)
        } finally {
            server.shutdown()
        }
    }
}
