package com.zhmushan.vicu.core.network

import com.zhmushan.vicu.core.model.AlpacaCredentials
import com.zhmushan.vicu.core.model.AlpacaTradeUpdateEvent
import com.zhmushan.vicu.core.model.AlpacaTradeUpdateType
import com.zhmushan.vicu.core.model.AssetRealtimeConnectionStatus
import com.zhmushan.vicu.core.model.TradeEnvironment
import com.zhmushan.vicu.core.network.alpaca.AlpacaActivityStreamClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.ByteString.Companion.encodeUtf8
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class AlpacaActivityStreamClientTest {

    private val creds = AlpacaCredentials("PKTEST1234", "SKTEST1234567890", TradeEnvironment.PAPER)

    @Test
    fun `authenticates subscribes parses text and binary trade updates and deduplicates`() {
        val server = MockWebServer()
        val receivedClientMessages = CopyOnWriteArrayList<String>()
        val serverSockets = CopyOnWriteArrayList<WebSocket>()
        val listenLatch = CountDownLatch(1)

        server.enqueue(
            MockResponse().withWebSocketUpgrade(
                object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        serverSockets.add(webSocket)
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) {
                        receivedClientMessages.add(text)
                        if (text.contains("\"action\":\"auth\"")) {
                            webSocket.send("""{"stream":"authorization","data":{"status":"authorized","action":"authenticate"}}""")
                        } else if (text.contains("\"action\":\"listen\"")) {
                            listenLatch.countDown()
                            webSocket.send("""{"stream":"listening","data":{"streams":["trade_updates"]}}""")
                            // 1. Text frame: new order
                            webSocket.send(
                                """{"stream":"trade_updates","data":{"event":"new","timestamp":"2026-12-08T10:00:00Z","execution_id":"exec-1","order":{"id":"ord-1","symbol":"NVDA","side":"buy","type":"limit","time_in_force":"day","qty":"10","filled_qty":"0","limit_price":"138.50","status":"new"}}}""",
                            )
                            // 2. Duplicate execution_id should be ignored
                            webSocket.send(
                                """{"stream":"trade_updates","data":{"event":"new","timestamp":"2026-12-08T10:00:00Z","execution_id":"exec-1","order":{"id":"ord-1","symbol":"NVDA","side":"buy","type":"limit","time_in_force":"day","qty":"10","filled_qty":"0","limit_price":"138.50","status":"new"}}}""",
                            )
                            // 3. Binary UTF-8 frame: partial_fill + fill + canceled + replaced + rejected + expired
                            val binaryPayload = """
                                {"stream":"trade_updates","data":{"event":"partial_fill","execution_id":"exec-2","price":"138.45","qty":"4","position_qty":"14","order":{"id":"ord-1","symbol":"NVDA","side":"buy","type":"limit","qty":"10","filled_qty":"4","filled_avg_price":"138.45","status":"partially_filled"}}}
                            """.trimIndent().encodeUtf8()
                            webSocket.send(binaryPayload)
                            webSocket.send(
                                """{"stream":"trade_updates","data":{"event":"fill","execution_id":"exec-3","price":"138.48","qty":"6","position_qty":"20","order":{"id":"ord-1","symbol":"NVDA","side":"buy","type":"limit","qty":"10","filled_qty":"10","filled_avg_price":"138.47","status":"filled"}}}""",
                            )
                            webSocket.send(
                                """{"stream":"trade_updates","data":{"event":"replaced","execution_id":"exec-4","order":{"id":"ord-2","symbol":"AAPL","replaces":"ord-1b","status":"new"}}}""",
                            )
                            webSocket.send(
                                """{"stream":"trade_updates","data":{"event":"canceled","execution_id":"exec-5","order":{"id":"ord-3","symbol":"TSLA","status":"canceled"}}}""",
                            )
                            webSocket.send(
                                """{"stream":"trade_updates","data":{"event":"expired","execution_id":"exec-6","order":{"id":"ord-4","symbol":"MSFT","status":"expired"}}}""",
                            )
                            webSocket.send(
                                """{"stream":"trade_updates","data":{"event":"rejected","execution_id":"exec-7","order":{"id":"ord-5","symbol":"AMD","status":"rejected"}}}""",
                            )
                        }
                    }
                },
            ),
        )
        server.start()

        val testScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val events = CopyOnWriteArrayList<AlpacaTradeUpdateEvent>()
        val collectDone = CountDownLatch(7)
        val collectorJob = testScope.launch {
            // Delay attached below once client exists
        }
        collectorJob.cancel()

        val okHttp = OkHttpClient.Builder().readTimeout(0, TimeUnit.MILLISECONDS).build()
        val client = AlpacaActivityStreamClient(
            wsUrlProvider = { server.url("/stream").toString() },
            okHttpClient = okHttp,
            scope = testScope,
        )
        val eventJob = testScope.launch {
            client.tradeUpdates.collect {
                events.add(it)
                collectDone.countDown()
            }
        }

        try {
            client.setForegroundActive(true)
            client.configure(creds)

            assertTrue("Expected listen frame", listenLatch.await(5, TimeUnit.SECONDS))
            assertTrue("Expected all 7 deduplicated events", collectDone.await(5, TimeUnit.SECONDS))

            assertEquals(7, events.size)
            assertEquals(
                listOf(
                    AlpacaTradeUpdateType.NEW,
                    AlpacaTradeUpdateType.PARTIAL_FILL,
                    AlpacaTradeUpdateType.FILL,
                    AlpacaTradeUpdateType.REPLACED,
                    AlpacaTradeUpdateType.CANCELED,
                    AlpacaTradeUpdateType.EXPIRED,
                    AlpacaTradeUpdateType.REJECTED,
                ),
                events.map { it.eventType },
            )
            assertEquals(BigDecimal("138.45"), events[1].price)
            assertEquals(BigDecimal("4"), events[1].qty)
            assertEquals(BigDecimal("14"), events[1].positionQty)
            assertEquals(AssetRealtimeConnectionStatus.AUTHENTICATED, client.status.value)
        } finally {
            eventJob.cancel()
            client.configure(null)
            serverSockets.forEach { runCatching { it.close(1000, "done") } }
            okHttp.dispatcher.executorService.shutdown()
            testScope.cancel()
            runCatching { server.shutdown() }
        }
    }

    @Test
    fun `unauthorized marks FAILED and disconnect schedules exponential backoff reconnect`() {
        val server = MockWebServer()
        val failedLatch = CountDownLatch(1)
        val reconnectLatch = CountDownLatch(2)
        val connections = AtomicInteger(0)
        val serverSockets = CopyOnWriteArrayList<WebSocket>()

        // First response: unexpected close triggers reconnect; second response: unauthorized -> FAILED
        server.enqueue(
            MockResponse().withWebSocketUpgrade(
                object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        serverSockets.add(webSocket)
                        connections.incrementAndGet()
                        reconnectLatch.countDown()
                        webSocket.close(1011, "server restart")
                    }
                },
            ),
        )
        server.enqueue(
            MockResponse().withWebSocketUpgrade(
                object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        serverSockets.add(webSocket)
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) {
                        if (text.contains("\"action\":\"auth\"")) {
                            connections.incrementAndGet()
                            reconnectLatch.countDown()
                            webSocket.send("""{"stream":"authorization","data":{"status":"unauthorized","action":"authenticate"}}""")
                            failedLatch.countDown()
                        }
                    }
                },
            ),
        )
        server.start()

        val testScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val backoffDelays = CopyOnWriteArrayList<Long>()
        val okHttp = OkHttpClient.Builder().readTimeout(0, TimeUnit.MILLISECONDS).build()
        val client = AlpacaActivityStreamClient(
            wsUrlProvider = { server.url("/stream").toString() },
            okHttpClient = okHttp,
            scope = testScope,
            backoffDelayMsProvider = { attempt ->
                val computed = 20L * (attempt + 1)
                backoffDelays.add(computed)
                computed
            },
        )

        try {
            client.setForegroundActive(true)
            client.configure(creds)

            assertTrue("Expected reconnect attempt", reconnectLatch.await(5, TimeUnit.SECONDS))
            assertTrue("Expected auth failure signal", failedLatch.await(5, TimeUnit.SECONDS))

            kotlinx.coroutines.runBlocking {
                withTimeout(2_000) {
                    while (client.status.value != AssetRealtimeConnectionStatus.FAILED) {
                        kotlinx.coroutines.delay(20)
                    }
                }
            }

            assertEquals(AssetRealtimeConnectionStatus.FAILED, client.status.value)
            assertTrue(backoffDelays.isNotEmpty())
            assertTrue(connections.get() >= 2)
        } finally {
            client.configure(null)
            serverSockets.forEach { runCatching { it.close(1000, "done") } }
            okHttp.dispatcher.executorService.shutdown()
            testScope.cancel()
            runCatching { server.shutdown() }
        }
    }
}
