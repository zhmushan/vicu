package com.zhmushan.vicu.core.network

import com.zhmushan.vicu.core.model.ActiveAccountContext
import com.zhmushan.vicu.core.model.AlpacaCredentials
import com.zhmushan.vicu.core.model.AlpacaReplaceOrderRequest
import com.zhmushan.vicu.core.model.BrokerExecutionRoute
import com.zhmushan.vicu.core.model.BrokerProvider
import com.zhmushan.vicu.core.model.OrderDraft
import com.zhmushan.vicu.core.model.OrderSide
import com.zhmushan.vicu.core.model.OrderType
import com.zhmushan.vicu.core.model.TimeInForce
import com.zhmushan.vicu.core.model.TradeEnvironment
import com.zhmushan.vicu.core.model.VicuSession
import com.zhmushan.vicu.core.network.alpaca.AlpacaClient
import com.zhmushan.vicu.core.network.broker.DirectAlpacaBrokerAdapter
import com.zhmushan.vicu.core.network.broker.RoutingBrokerGateway
import com.zhmushan.vicu.core.network.broker.VicuTradingBrokerAdapter
import com.zhmushan.vicu.core.network.signing.VicuRequestSigner
import com.zhmushan.vicu.core.network.signing.VicuSigningClock
import com.zhmushan.vicu.core.network.vicuserver.ApiClientError
import com.zhmushan.vicu.core.network.vicuserver.BrokerError
import com.zhmushan.vicu.core.network.vicuserver.ReplaceOrderRequestDto
import com.zhmushan.vicu.core.network.vicuserver.VicuAccountTargetDto
import com.zhmushan.vicu.core.network.vicuserver.VicuApiPaths
import com.zhmushan.vicu.core.network.vicuserver.VicuServerClient
import com.zhmushan.vicu.core.network.vicuserver.VicuSessionCoordinator
import com.zhmushan.vicu.core.network.vicuserver.VicuTradingClient
import com.zhmushan.vicu.core.storage.InMemoryDeviceKeyStore
import com.zhmushan.vicu.core.storage.InMemoryVicuSessionStore
import com.zhmushan.vicu.core.storage.SoftwareDeviceSigningKey
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class OrderTradingRpcTest {

    private val directCreds = AlpacaCredentials("PKTEST1234", "SKTEST1234567890", TradeEnvironment.PAPER)
    private val directCtx = ActiveAccountContext(
        environment = TradeEnvironment.PAPER,
        route = BrokerExecutionRoute.Direct(directCreds),
        serverOAuthIdentityId = null,
        displayLabel = "PK••1234",
    )
    private val managedCtx = ActiveAccountContext(
        environment = TradeEnvironment.PAPER,
        route = BrokerExecutionRoute.VicuManaged(BrokerProvider.ALPACA, "id-1", "acct-1"),
        serverOAuthIdentityId = "id-1",
        displayLabel = "••acct",
    )

    private fun createVicuTradingClient(baseUrl: String): VicuTradingClient {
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
        val serverClient = VicuServerClient(
            baseUrl = baseUrl,
            signer = signer,
            sessionCoordinator = coordinator,
        )
        return VicuTradingClient(serverClient = serverClient, sessionCoordinator = coordinator)
    }

    @Test
    fun `AlpacaClient direct submit fetch replace cancel and unified BrokerError mapping`() = runTest {
        val alpacaServer = MockWebServer()
        val vicuServer = MockWebServer()
        alpacaServer.start()
        vicuServer.start()

        try {
            val alpacaClient = AlpacaClient(
                baseUrlProvider = { alpacaServer.url("/").toString().trimEnd('/') },
            )
            val vicuClient = createVicuTradingClient(vicuServer.url("/").toString().trimEnd('/'))
            val gateway = RoutingBrokerGateway(
                direct = DirectAlpacaBrokerAdapter(alpacaClient),
                managed = VicuTradingBrokerAdapter(vicuClient),
            )

            // 1. Submit Limit Order
            alpacaServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"id":"ord-100","client_order_id":"cid-1","symbol":"NVDA","side":"buy","type":"limit","time_in_force":"day","qty":"5","limit_price":"140.00","status":"accepted"}"""),
            )
            val submitReq = OrderDraft(
                symbol = "NVDA",
                side = OrderSide.BUY,
                orderType = OrderType.LIMIT,
                timeInForce = TimeInForce.DAY,
                quantityText = "5",
                limitPriceText = "140.00",
            )
            val placed = gateway.submitOrder(submitReq, "cid-1", directCtx)
            assertEquals("ord-100", placed.id)
            assertEquals("140.00", placed.limitPrice)

            val recordedPlace = alpacaServer.takeRequest()
            assertEquals("POST", recordedPlace.method)
            assertEquals("/v2/orders", recordedPlace.path)
            val placeJson = Json.parseToJsonElement(recordedPlace.body.readUtf8()).jsonObject
            assertEquals("cid-1", placeJson["client_order_id"]?.jsonPrimitive?.content)

            // 2. Fetch Order with nested=true
            alpacaServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"id":"ord-100","symbol":"NVDA","side":"buy","type":"limit","qty":"5","limit_price":"140.00","status":"accepted","legs":[]}"""),
            )
            val fetched = gateway.fetchOrder("ord-100", nested = true, context = directCtx)
            assertEquals("ord-100", fetched.id)
            assertEquals("/v2/orders/ord-100?nested=true", alpacaServer.takeRequest().path)

            // 3. Replace Order via PATCH
            alpacaServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"id":"ord-101","replaces":"ord-100","symbol":"NVDA","side":"buy","type":"limit","time_in_force":"gtc","qty":"6","limit_price":"139.25","status":"accepted"}"""),
            )
            val replaced = gateway.replaceOrder(
                orderId = "ord-100",
                request = AlpacaReplaceOrderRequest.modify(
                    limitPrice = "139.25",
                    quantity = "6",
                    timeInForce = TimeInForce.GTC,
                ),
                context = directCtx,
            )
            assertEquals("ord-101", replaced.id)
            val recordedPatch = alpacaServer.takeRequest()
            assertEquals("PATCH", recordedPatch.method)
            assertEquals("/v2/orders/ord-100", recordedPatch.path)
            val patchJson = Json.parseToJsonElement(recordedPatch.body.readUtf8()).jsonObject
            assertEquals("139.25", patchJson["limit_price"]?.jsonPrimitive?.content)
            assertEquals("6", patchJson["qty"]?.jsonPrimitive?.content)
            assertEquals("gtc", patchJson["time_in_force"]?.jsonPrimitive?.content)

            // 4. Cancel Order via DELETE
            alpacaServer.enqueue(MockResponse().setResponseCode(204))
            gateway.cancelOrder("ord-101", directCtx)
            val recordedDelete = alpacaServer.takeRequest()
            assertEquals("DELETE", recordedDelete.method)
            assertEquals("/v2/orders/ord-101", recordedDelete.path)

            // 5. HTTP 422 maps to BrokerError.BrokerRejected
            alpacaServer.enqueue(
                MockResponse().setResponseCode(422).setBody("""{"message":"insufficient buying power"}"""),
            )
            try {
                gateway.submitOrder(submitReq, "cid-2", directCtx)
                fail("Expected BrokerRejected")
            } catch (err: BrokerError.BrokerRejected) {
                assertTrue(err.message.contains("insufficient buying power", ignoreCase = true))
            }

            // 6. HTTP 500 maps to BrokerError.OutcomeUnknown
            alpacaServer.enqueue(MockResponse().setResponseCode(500).setBody("internal error"))
            try {
                gateway.replaceOrder("ord-101", AlpacaReplaceOrderRequest.modify(limitPrice = "138"), directCtx)
                fail("Expected OutcomeUnknown")
            } catch (_: BrokerError.OutcomeUnknown) {
                // expected
            }
        } finally {
            alpacaServer.shutdown()
            vicuServer.shutdown()
        }
    }

    @Test
    fun `VicuTradingClient getOrder replaceOrder and ReplaceOrderRequestDto validation`() = runTest {
        val alpacaServer = MockWebServer()
        val vicuServer = MockWebServer()
        alpacaServer.start()
        vicuServer.start()

        try {
            val target = VicuAccountTargetDto(BrokerProvider.ALPACA, TradeEnvironment.PAPER, "id-1")
            // ReplaceOrderRequestDto rejects notional
            try {
                ReplaceOrderRequestDto.fromPayload(
                    target = target,
                    orderId = "ord-1",
                    payload = AlpacaReplaceOrderRequest(notional = "100"),
                )
                fail("Expected InvalidResponse when notional is set on ReplaceOrderRequestDto")
            } catch (_: ApiClientError.InvalidResponse) {
                // expected
            }

            val dto = ReplaceOrderRequestDto.fromPayload(
                target = target,
                orderId = "ord-1",
                payload = AlpacaReplaceOrderRequest.modify(
                    limitPrice = "145.50",
                    stopPrice = "144.00",
                    quantity = "10",
                    timeInForce = TimeInForce.GTC,
                    clientOrderId = "cid-rep",
                ),
            )
            assertEquals("TIME_IN_FORCE_GTC", dto.timeInForce)
            assertEquals("145.50", dto.limitPrice)
            assertEquals("144.00", dto.stopPrice)
            assertEquals("10", dto.qty)

            val vicuClient = createVicuTradingClient(vicuServer.url("/").toString().trimEnd('/'))
            val gateway = RoutingBrokerGateway(
                alpaca = AlpacaClient(baseUrlProvider = { alpacaServer.url("/").toString().trimEnd('/') }),
                vicuTrading = vicuClient,
            )

            // GetOrder via VicuManaged
            vicuServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"order":{"id":"v-ord-1","symbol":"AAPL","side":"ORDER_SIDE_BUY","orderType":"ORDER_TYPE_LIMIT","timeInForce":"TIME_IN_FORCE_DAY","qty":"3","limitPrice":"240.00","status":"ORDER_STATUS_NEW"}}"""),
            )
            val fetched = gateway.fetchOrder("v-ord-1", nested = true, context = managedCtx)
            assertEquals("v-ord-1", fetched.id)
            assertEquals("buy", fetched.side)
            assertEquals("limit", fetched.type)
            val reqGet = vicuServer.takeRequest()
            assertEquals("/${VicuApiPaths.Trading.GET_ORDER}", reqGet.path)

            // ReplaceOrder via VicuManaged
            vicuServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"order":{"id":"v-ord-2","replaces":"v-ord-1","symbol":"AAPL","side":"ORDER_SIDE_BUY","orderType":"ORDER_TYPE_LIMIT","timeInForce":"TIME_IN_FORCE_GTC","qty":"3","limitPrice":"238.50","status":"ORDER_STATUS_ACCEPTED"}}"""),
            )
            val replaced = gateway.replaceOrder(
                "v-ord-1",
                AlpacaReplaceOrderRequest.modify(limitPrice = "238.50", timeInForce = TimeInForce.GTC),
                managedCtx,
            )
            assertEquals("v-ord-2", replaced.id)
            assertEquals(java.math.BigDecimal("238.50"), java.math.BigDecimal(replaced.limitPrice!!))
            assertEquals("/${VicuApiPaths.Trading.REPLACE_ORDER}", vicuServer.takeRequest().path)

            // 503 Connect error with BROKER_OUTCOME_UNKNOWN detail maps to OutcomeUnknown
            vicuServer.enqueue(
                MockResponse().setResponseCode(503).setBody(
                    """
                    {
                      "code": "unavailable",
                      "message": "upstream timeout",
                      "details": [
                        {
                          "type": "google.rpc.ErrorInfo",
                          "debug": {
                            "reason": "BROKER_OUTCOME_UNKNOWN",
                            "domain": "vicu.trading"
                          }
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
            )
            try {
                gateway.replaceOrder("v-ord-2", AlpacaReplaceOrderRequest.modify(limitPrice = "237"), managedCtx)
                fail("Expected OutcomeUnknown")
            } catch (_: BrokerError.OutcomeUnknown) {
                // expected
            }
        } finally {
            alpacaServer.shutdown()
            vicuServer.shutdown()
        }
    }
}
