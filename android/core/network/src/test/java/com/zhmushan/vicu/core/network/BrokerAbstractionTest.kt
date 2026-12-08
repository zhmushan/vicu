package com.zhmushan.vicu.core.network

import com.zhmushan.vicu.core.model.ActiveAccountContext
import com.zhmushan.vicu.core.model.AlpacaCredentials
import com.zhmushan.vicu.core.model.AlpacaOrderRequest
import com.zhmushan.vicu.core.model.AlpacaTakeProfitRequest
import com.zhmushan.vicu.core.model.BrokerExecutionRoute
import com.zhmushan.vicu.core.model.BrokerProvider
import com.zhmushan.vicu.core.model.OrderDraft
import com.zhmushan.vicu.core.model.OrderSide
import com.zhmushan.vicu.core.model.OrderType
import com.zhmushan.vicu.core.model.TradeEnvironment
import com.zhmushan.vicu.core.model.VicuLinkedIdentity
import com.zhmushan.vicu.core.model.VicuSession
import com.zhmushan.vicu.core.network.alpaca.AlpacaClient
import com.zhmushan.vicu.core.network.auth.AlpacaOAuthCallbackParser
import com.zhmushan.vicu.core.network.auth.AlpacaOAuthError
import com.zhmushan.vicu.core.network.auth.AlpacaOAuthWebResult
import com.zhmushan.vicu.core.network.broker.BrokerCapabilities
import com.zhmushan.vicu.core.network.broker.RoutingBrokerGateway
import com.zhmushan.vicu.core.network.signing.VicuRequestSigner
import com.zhmushan.vicu.core.network.signing.VicuSigningAuthMode
import com.zhmushan.vicu.core.network.signing.VicuSigningClock
import com.zhmushan.vicu.core.network.signing.VicuTradingErrorReason
import com.zhmushan.vicu.core.network.vicuserver.ApiClientError
import com.zhmushan.vicu.core.network.vicuserver.BrokerError
import com.zhmushan.vicu.core.network.vicuserver.GetAccountResponseDto
import com.zhmushan.vicu.core.network.vicuserver.PlaceOrderRequestDto
import com.zhmushan.vicu.core.network.vicuserver.VicuAccountTargetDto
import com.zhmushan.vicu.core.network.vicuserver.VicuApiPaths
import com.zhmushan.vicu.core.network.vicuserver.VicuProtoJson
import com.zhmushan.vicu.core.network.vicuserver.VicuServerClient
import com.zhmushan.vicu.core.network.vicuserver.VicuServerError
import com.zhmushan.vicu.core.network.vicuserver.VicuSessionCoordinator
import com.zhmushan.vicu.core.network.vicuserver.VicuTradingClient
import com.zhmushan.vicu.core.storage.InMemoryDeviceKeyStore
import com.zhmushan.vicu.core.storage.InMemoryVicuSessionStore
import com.zhmushan.vicu.core.storage.SoftwareDeviceSigningKey
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class BrokerAbstractionTest {

    @Test
    fun `PlaceOrderRequestDto enforces protobuf oneof size and rejects malformed prices or brackets`() {
        val target = VicuAccountTargetDto(BrokerProvider.ALPACA, TradeEnvironment.PAPER, "id-1")

        val qtyDraft = OrderDraft(symbol = "AAPL", side = OrderSide.BUY, orderType = OrderType.MARKET, quantityText = "12.345678")
        val qtyDto = PlaceOrderRequestDto.fromPayload(target, qtyDraft.requestPayload("cid-1"))
        val qtyObj = Json.parseToJsonElement(VicuProtoJson.json.encodeToString(qtyDto)).jsonObject
        assertEquals("12.345678", qtyObj["qty"]?.toString()?.trim('"'))
        assertFalse(qtyObj.containsKey("notional"))

        val notionalDraft = OrderDraft(symbol = "NVDA", side = OrderSide.BUY, orderType = OrderType.MARKET, notionalText = "250.55")
        val notionalDto = PlaceOrderRequestDto.fromPayload(target, notionalDraft.requestPayload())
        val notionalObj = Json.parseToJsonElement(VicuProtoJson.json.encodeToString(notionalDto)).jsonObject
        assertEquals("250.55", notionalObj["notional"]?.toString()?.trim('"'))
        assertFalse(notionalObj.containsKey("qty"))

        assertFailsWith<BrokerError.UnsupportedCapability> {
            PlaceOrderRequestDto.fromPayload(
                target,
                AlpacaOrderRequest(
                    symbol = "AAPL",
                    qty = "1",
                    side = "buy",
                    type = "limit",
                    timeInForce = "day",
                    limitPrice = "100.50",
                    orderClass = "bracket",
                    takeProfit = AlpacaTakeProfitRequest("120"),
                ),
            )
        }
        assertFailsWith<ApiClientError> {
            PlaceOrderRequestDto.fromPayload(
                target,
                AlpacaOrderRequest(symbol = "AAPL", qty = "1", side = "buy", type = "limit", timeInForce = "day", limitPrice = "1,23"),
            )
        }
        assertFailsWith<ApiClientError> {
            PlaceOrderRequestDto.fromPayload(
                target,
                AlpacaOrderRequest(symbol = "AAPL", qty = "1", side = "buy", type = "limit", timeInForce = "day", limitPrice = "12abc"),
            )
        }
    }

    @Test
    fun `VicuTradingAccountDto preserves exact decimals and sanitizes invalid strings`() {
        val rawJson = """
            {
              "account": {
                "id": "acct-uuid-1",
                "accountNumber": "PA123456",
                "status": "ACTIVE",
                "cryptoStatus": "ACTIVE",
                "currency": "USD",
                "cash": "98765.432109",
                "buyingPower": "197530.864218",
                "equity": "100000.000001",
                "portfolioValue": "not-a-decimal",
                "shortingEnabled": true,
                "multiplier": "2",
                "nonMarginableBuyingPower": "98765.43",
                "tradeSuspendedByUser": true,
                "optionsBuyingPower": "50000.25",
                "optionsApprovedLevel": 2,
                "optionsTradingLevel": 2
              }
            }
        """.trimIndent()
        val decoded = VicuProtoJson.json.decodeFromString<GetAccountResponseDto>(rawJson).account!!.toAlpacaAccount()
        assertEquals("98765.432109", decoded.cash)
        assertEquals("197530.864218", decoded.buyingPower)
        assertEquals("100000.000001", decoded.equity)
        assertNull(decoded.portfolioValue)
        assertEquals(true, decoded.shortingEnabled)
        assertEquals("2", decoded.multiplier)

        val omittedJson = """{"account":{"id":"acct-uuid-3"}}"""
        val omitted = VicuProtoJson.json.decodeFromString<GetAccountResponseDto>(omittedJson).account!!.toAlpacaAccount()
        assertEquals(false, omitted.shortingEnabled)
        assertEquals(false, omitted.tradeSuspendedByUser)
        assertNull(omitted.cryptoStatus)
    }

    @Test
    fun `single-flight refresh coalesces concurrent callers and SESSION_ENDED wipes keys and session`() = runTest {
        val nowMs = 1_700_000_000_000L
        val keyStore = InMemoryDeviceKeyStore(SoftwareDeviceSigningKey())
        val clock = VicuSigningClock(nowMillisProvider = { nowMs })
        val signer = VicuRequestSigner(keyStore, clock)
        val sessionStore = InMemoryVicuSessionStore(
            VicuSession(
                accessToken = "expiring-access",
                accessExpiresAtEpochMs = nowMs + 15_000L, // < 60s threshold
                refreshToken = "initial-refresh",
                refreshExpiresAtEpochMs = nowMs + 86_400_000L,
                userId = "u-1",
                displayName = "Trader",
                identities = listOf(
                    VicuLinkedIdentity(
                        id = "id-paper-1",
                        provider = "alpaca",
                        subject = "sub-1",
                        env = "paper",
                        label = "Paper ••0001",
                        createdAtEpochMs = nowMs,
                        lastLoginAtEpochMs = nowMs,
                        oauthConnected = true,
                    ),
                ),
            ),
        )

        val refreshCount = AtomicInteger(0)
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.endsWith(VicuApiPaths.Auth.REFRESH) -> {
                        refreshCount.incrementAndGet()
                        Thread.sleep(60)
                        MockResponse().setResponseCode(200).setBody(
                            """
                            {
                              "tokens": {
                                "accessToken": "fresh-access-token",
                                "accessExpiresAt": "2023-11-14T22:25:00Z",
                                "refreshToken": "rotated-refresh-token",
                                "refreshExpiresAt": "2023-12-14T22:13:20Z"
                              }
                            }
                            """.trimIndent(),
                        )
                    }
                    path.endsWith(VicuApiPaths.Auth.GET_ME) -> {
                        MockResponse().setResponseCode(401).setBody(
                            """
                            {
                              "code": "unauthenticated",
                              "message": "session revoked",
                              "details": [
                                {
                                  "type": "google.rpc.ErrorInfo",
                                  "debug": {
                                    "reason": "SESSION_ENDED",
                                    "domain": "vicu.trading"
                                  }
                                }
                              ]
                            }
                            """.trimIndent(),
                        )
                    }
                    path.endsWith(VicuApiPaths.Trading.GET_ACCOUNT) -> {
                        MockResponse().setResponseCode(400).setBody(
                            """
                            {
                              "code": "failed_precondition",
                              "message": "oauth expired",
                              "details": [
                                {
                                  "type": "google.rpc.ErrorInfo",
                                  "debug": {
                                    "reason": "BROKER_OAUTH_EXPIRED",
                                    "domain": "vicu.trading"
                                  }
                                }
                              ]
                            }
                            """.trimIndent(),
                        )
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()

        try {
            val baseUrl = server.url("/").toString().trimEnd('/')
            val coordinator = VicuSessionCoordinator(sessionStore, signer, baseUrl = baseUrl)
            val serverClient = VicuServerClient(baseUrl = baseUrl, signer = signer, sessionCoordinator = coordinator)
            val tradingClient = VicuTradingClient(serverClient, coordinator)

            // 3 concurrent validAccessToken() callers share 1 Refresh RPC
            val tokens = listOf(
                async { coordinator.validAccessToken() },
                async { coordinator.validAccessToken() },
                async { coordinator.validAccessToken() },
            ).awaitAll()

            assertEquals(listOf("fresh-access-token", "fresh-access-token", "fresh-access-token"), tokens)
            assertEquals(1, refreshCount.get())
            assertEquals("rotated-refresh-token", sessionStore.load()?.refreshToken)

            // BROKER_OAUTH_EXPIRED disconnects identity & throws OAuthReconnectRequired
            try {
                tradingClient.getAccount(VicuAccountTargetDto(BrokerProvider.ALPACA, TradeEnvironment.PAPER, "id-paper-1"))
                fail("Expected OAuthReconnectRequired")
            } catch (err: BrokerError.OAuthReconnectRequired) {
                assertEquals(VicuTradingErrorReason.BROKER_OAUTH_EXPIRED, err.reason)
                assertEquals("id-paper-1", err.identityId)
            }
            assertEquals(false, sessionStore.load()?.identities?.firstOrNull()?.oauthConnected)

            // SESSION_ENDED wipes BOTH VicuSessionStore and DeviceKeyStoreContract
            @Serializable
            class EmptyBody
            try {
                serverClient.post<EmptyBody, EmptyBody>(
                    path = VicuApiPaths.Auth.GET_ME,
                    body = EmptyBody(),
                    auth = VicuSigningAuthMode.REQUIRED_APP_SESSION,
                )
                fail("Expected UnauthenticatedSession")
            } catch (_: VicuServerError.UnauthenticatedSession) {
                // expected
            }

            assertNull(sessionStore.load())
            assertNull(keyStore.loadSigningKey())
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `RoutingBrokerGateway routes direct Alpaca and vicu-managed calls cleanly`() = runTest {
        val alpacaServer = MockWebServer()
        val vicuServer = MockWebServer()
        alpacaServer.start()
        vicuServer.start()

        try {
            alpacaServer.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"id":"direct-acct","account_number":"PA0001","status":"ACTIVE","equity":"50000.00","cash":"25000.00","buying_power":"25000.00"}""",
                ),
            )
            alpacaServer.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """[{"asset_id":"a1","symbol":"AAPL","qty":"10","market_value":"2200.00","unrealized_pl":"120.00"}]""",
                ),
            )

            vicuServer.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"account":{"id":"managed-acct","accountNumber":"PA9999","status":"ACTIVE","equity":"75000.00","cash":"15000.00","buyingPower":"30000.00"}}""",
                ),
            )

            val nowMs = 1_700_000_000_000L
            val keyStore = InMemoryDeviceKeyStore(SoftwareDeviceSigningKey())
            val signer = VicuRequestSigner(keyStore, VicuSigningClock { nowMs })
            val sessionStore = InMemoryVicuSessionStore(
                VicuSession(
                    accessToken = "valid-access-token",
                    accessExpiresAtEpochMs = nowMs + 600_000L,
                    refreshToken = "rt",
                    refreshExpiresAtEpochMs = nowMs + 86_400_000L,
                    userId = "u1",
                    displayName = "Trader",
                    identities = emptyList(),
                ),
            )
            val vicuBaseUrl = vicuServer.url("/").toString().trimEnd('/')
            val coordinator = VicuSessionCoordinator(sessionStore, signer, baseUrl = vicuBaseUrl)
            val serverClient = VicuServerClient(vicuBaseUrl, signer, coordinator)
            val tradingClient = VicuTradingClient(serverClient, coordinator)
            val alpacaClient = AlpacaClient(baseUrlProvider = { alpacaServer.url("/").toString().trimEnd('/') })

            val gateway = RoutingBrokerGateway(alpaca = alpacaClient, vicuTrading = tradingClient)

            val directCreds = AlpacaCredentials("PKTEST1234", "SKTEST5678", TradeEnvironment.PAPER)
            val directCtx = ActiveAccountContext(
                environment = TradeEnvironment.PAPER,
                route = BrokerExecutionRoute.Direct(directCreds),
                serverOAuthIdentityId = null,
                displayLabel = directCreds.maskedKeyId,
            )
            assertEquals(BrokerCapabilities.DIRECT_ALPACA, gateway.capabilities(directCtx))
            val directAccount = gateway.fetchAccount(directCtx)
            assertEquals("direct-acct", directAccount.id)
            val directPositions = gateway.fetchPositions(directCtx)
            assertEquals(1, directPositions.size)
            assertEquals("AAPL", directPositions.first().symbol)

            val alpacaReq = alpacaServer.takeRequest()
            assertEquals("PKTEST1234", alpacaReq.getHeader("APCA-API-KEY-ID"))
            assertEquals("SKTEST5678", alpacaReq.getHeader("APCA-API-SECRET-KEY"))

            val managedCtx = ActiveAccountContext(
                environment = TradeEnvironment.PAPER,
                route = BrokerExecutionRoute.VicuManaged(BrokerProvider.ALPACA, "id-1", "managed-acct"),
                serverOAuthIdentityId = "id-1",
                displayLabel = "••9999",
            )
            assertEquals(BrokerCapabilities.VICU_MANAGED, gateway.capabilities(managedCtx))
            val managedAccount = gateway.fetchAccount(managedCtx)
            assertEquals("managed-acct", managedAccount.id)
            val vicuReq = vicuServer.takeRequest()
            assertNotNull(vicuReq.getHeader(VicuSignatureSpec.Header.SIGNATURE))
            assertEquals("Bearer valid-access-token", vicuReq.getHeader("Authorization"))
        } finally {
            alpacaServer.shutdown()
            vicuServer.shutdown()
        }
    }

    @Test
    fun `AlpacaOAuthCallbackParser validates state, access_denied, and missing code`() {
        assertEquals(
            AlpacaOAuthWebResult.Cancelled,
            AlpacaOAuthCallbackParser.parseCallbackUrl("vicu://oauth/alpaca/callback?error=access_denied&state=s1", "s1"),
        )
        assertFailsWith<AlpacaOAuthError.StateMismatch> {
            AlpacaOAuthCallbackParser.parseCallbackUrl("vicu://oauth/alpaca/callback?code=abc&state=wrong", "s1")
        }
        assertFailsWith<AlpacaOAuthError.MissingAuthorizationCode> {
            AlpacaOAuthCallbackParser.parseCallbackUrl("vicu://oauth/alpaca/callback?state=s1", "s1")
        }
        assertEquals(
            AlpacaOAuthWebResult.Authorized("auth-code-99", "s1"),
            AlpacaOAuthCallbackParser.parseCallbackUrl("vicu://oauth/alpaca/callback?code=auth-code-99&state=s1", "s1"),
        )
    }

    private inline fun <reified T : Throwable> assertFailsWith(block: () -> Unit) {
        try {
            block()
            fail("Expected ${T::class.simpleName} to be thrown")
        } catch (err: Throwable) {
            if (err !is T) {
                fail("Expected ${T::class.simpleName}, got ${err::class.simpleName}: ${err.message}")
            }
        }
    }
}
