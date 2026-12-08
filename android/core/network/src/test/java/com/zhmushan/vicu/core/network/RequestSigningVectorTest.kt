package com.zhmushan.vicu.core.network

import com.zhmushan.vicu.core.network.signing.VicuAuthErrorInfo
import com.zhmushan.vicu.core.network.signing.VicuAuthErrorParser
import com.zhmushan.vicu.core.network.signing.VicuAuthErrorReason
import com.zhmushan.vicu.core.network.signing.VicuCanonicalRequestInput
import com.zhmushan.vicu.core.network.signing.VicuRequestSigner
import com.zhmushan.vicu.core.network.signing.VicuSigningAuthMode
import com.zhmushan.vicu.core.network.signing.VicuSigningClock
import com.zhmushan.vicu.core.network.signing.VicuSigningErrorCoordinator
import com.zhmushan.vicu.core.network.signing.VicuSigningOkHttpInterceptor
import com.zhmushan.vicu.core.network.signing.VicuSigningPolicyTag
import com.zhmushan.vicu.core.network.signing.VicuSigningRecoveryAction
import com.zhmushan.vicu.core.storage.DeviceKeyException
import com.zhmushan.vicu.core.storage.DeviceKeyStoreContract
import com.zhmushan.vicu.core.storage.DeviceSigningKeyContract
import com.zhmushan.vicu.core.storage.EcP256Codec
import com.zhmushan.vicu.core.storage.InMemoryDeviceKeyStore
import com.zhmushan.vicu.core.storage.PendingDeviceKey
import com.zhmushan.vicu.core.storage.SoftwareDeviceSigningKey
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

class RequestSigningVectorTest {

    @Serializable
    private data class VectorBundle(
        @SerialName("empty_body_digest") val emptyBodyDigest: String,
        @SerialName("canonical_vectors") val canonicalVectors: List<CanonicalVector>,
        @SerialName("target_extraction_vectors") val targetExtractionVectors: List<TargetVector>,
        @SerialName("bearer_extraction_vectors") val bearerExtractionVectors: List<BearerVector>,
        @SerialName("nonce_validation_vectors") val nonceValidationVectors: List<NonceVector>,
        @SerialName("error_info_vectors") val errorInfoVectors: List<ErrorInfoVector>,
    )

    @Serializable
    private data class CanonicalVector(
        val name: String,
        val method: String,
        val target: String,
        @SerialName("body_utf8") val bodyUtf8: String,
        @SerialName("access_token") val accessToken: String? = null,
        val timestamp: String,
        val nonce: String,
        @SerialName("expected_body_digest") val expectedBodyDigest: String,
        @SerialName("expected_token_digest") val expectedTokenDigest: String,
        @SerialName("expected_canonical") val expectedCanonical: String,
        @SerialName("expected_canonical_digest") val expectedCanonicalDigest: String? = null,
    )

    @Serializable
    private data class TargetVector(
        val url: String,
        @SerialName("expected_target") val expectedTarget: String,
    )

    @Serializable
    private data class BearerVector(
        val header: String? = null,
        @SerialName("expected_token") val expectedToken: String? = null,
    )

    @Serializable
    private data class NonceVector(
        val nonce: String,
        val valid: Boolean,
    )

    @Serializable
    private data class ErrorInfoVector(
        val reason: String,
        val domain: String,
        val metadata: Map<String, String> = emptyMap(),
        @SerialName("expected_can_retry") val expectedCanRetry: Boolean,
        @SerialName("expected_requires_reauth") val expectedRequiresReauth: Boolean,
    )

    private val vectorJson = Json { ignoreUnknownKeys = true }

    private fun loadVectors(): VectorBundle {
        val candidates = listOf(
            File("upstream/vectors/request_signing_vectors.json"),
            File("../upstream/vectors/request_signing_vectors.json"),
            File("android/upstream/vectors/request_signing_vectors.json"),
            File("../../upstream/vectors/request_signing_vectors.json"),
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: error("Could not locate request_signing_vectors.json from ${File(".").absolutePath}")
        return vectorJson.decodeFromString(file.readText())
    }

    @Test
    fun `golden vectors from upstream RequestSigningTests pass 100 percent`() {
        val bundle = loadVectors()
        assertEquals(bundle.emptyBodyDigest, VicuSignatureSpec.sha256Base64Url(ByteArray(0)))

        for (vec in bundle.canonicalVectors) {
            val bodyBytes = vec.bodyUtf8.toByteArray(Charsets.UTF_8)
            assertEquals("bodyDigest for ${vec.name}", vec.expectedBodyDigest, VicuSignatureSpec.sha256Base64Url(bodyBytes))

            val input = VicuCanonicalRequestInput(
                method = vec.method,
                target = vec.target,
                body = bodyBytes,
                accessToken = vec.accessToken,
            )
            val canonical = VicuRequestSigner.canonicalRequest(input, vec.timestamp, vec.nonce)
            assertEquals("canonical for ${vec.name}", vec.expectedCanonical, canonical)
            val lines = canonical.split('\n')
            assertEquals(7, lines.size)
            assertEquals("tokenDigest for ${vec.name}", vec.expectedTokenDigest, lines[6])

            vec.expectedCanonicalDigest?.let { expectedDigest ->
                assertEquals(
                    "canonicalDigest for ${vec.name}",
                    expectedDigest,
                    VicuRequestSigner.canonicalRequestDigest(input, vec.timestamp, vec.nonce),
                )
            }
        }

        for (t in bundle.targetExtractionVectors) {
            val normalizedUrl = t.url.replaceFirst("wss://", "https://").toHttpUrl()
            assertEquals(t.expectedTarget, VicuRequestSigner.requestTarget(normalizedUrl))
        }

        for (b in bundle.bearerExtractionVectors) {
            assertEquals(b.expectedToken, VicuRequestSigner.extractBearerToken(b.header))
        }

        for (n in bundle.nonceValidationVectors) {
            assertEquals("nonce ${n.nonce}", n.valid, VicuRequestSigner.isValidNonce(n.nonce))
        }

        for (e in bundle.errorInfoVectors) {
            val protobuf = encodeErrorInfo(e.reason, e.domain, e.metadata)
            val parsed = VicuAuthErrorParser.decodeProtobufErrorInfo(protobuf)
            assertNotNull("Failed to decode ${e.reason}", parsed)
            assertEquals(e.reason, parsed!!.reason.rawValue)
            assertEquals(e.expectedCanRetry, parsed.canRetryWithFreshSignature)
            assertEquals(e.expectedRequiresReauth, parsed.requiresReauthentication)
        }
    }

    @Test
    fun `signed OkHttp request verifies with X963 key and raw 64-byte signature`() {
        val keyStore = InMemoryDeviceKeyStore()
        val pending = keyStore.generatePendingKey()
        assertEquals(65, pending.publicKeyX963.size)
        assertEquals(0x04.toByte(), pending.publicKeyX963[0])
        assertTrue(pending.keyId.isNotEmpty())
        pending.commit()

        val clock = VicuSigningClock(nowMillisProvider = { 1_764_403_200_000L })
        val signer = VicuRequestSigner(keyStore = keyStore, clock = clock)

        val bodyBytes = """{"symbols":["AAPL.US"]}""".toByteArray(Charsets.UTF_8)
        val request = Request.Builder()
            .url("https://api.vicu.trading/vicu.app.v1.MarketService/GetQuotes?feed=sip")
            .post(bodyBytes.toRequestBody("application/json".toMediaType()))
            .header("Authorization", "Bearer test-access-token")
            .build()

        val signed = signer.sign(request)
        val ts = signed.header(VicuSignatureSpec.Header.TIMESTAMP)!!
        val nonce = signed.header(VicuSignatureSpec.Header.NONCE)!!
        val sigB64 = signed.header(VicuSignatureSpec.Header.SIGNATURE)!!

        assertEquals("1764403200", ts)
        assertTrue(VicuRequestSigner.isValidNonce(nonce))
        assertEquals(24, nonce.length)

        val rawSig = decodeBase64Url(sigB64)
        assertEquals(64, rawSig.size)

        val canonical = VicuRequestSigner.canonicalRequest(
            input = VicuCanonicalRequestInput(
                method = "POST",
                target = "/vicu.app.v1.MarketService/GetQuotes?feed=sip",
                body = bodyBytes,
                accessToken = "test-access-token",
            ),
            timestamp = ts,
            nonce = nonce,
        )
        assertTrue(EcP256Codec.verifyRawP1363Signature(pending.publicKeyX963, canonical.toByteArray(), rawSig))

        val tamperedCanonical = VicuRequestSigner.canonicalRequest(
            input = VicuCanonicalRequestInput(
                method = "POST",
                target = "/vicu.app.v1.MarketService/GetQuotes?feed=sip",
                body = """{"symbols":["TSLA.US"]}""".toByteArray(),
                accessToken = "test-access-token",
            ),
            timestamp = ts,
            nonce = nonce,
        )
        assertFalse(EcP256Codec.verifyRawP1363Signature(pending.publicKeyX963, tamperedCanonical.toByteArray(), rawSig))
    }

    @Test
    fun `OkHttp interceptor signs wire bytes and automatically retries once after CLOCK_SKEW`() {
        val keyStore = InMemoryDeviceKeyStore(SoftwareDeviceSigningKey())
        val localClockMs = AtomicLong(1_764_400_000_000L) // 3,200 seconds behind server
        val clock = VicuSigningClock(nowMillisProvider = { localClockMs.get() })
        val signer = VicuRequestSigner(keyStore = keyStore, clock = clock)

        val server = MockWebServer()
        server.start()
        try {
            val protobuf = encodeErrorInfo(
                reason = "CLOCK_SKEW",
                domain = "vicu.trading",
                metadata = mapOf("server_time" to "1764403200"),
            )
            val clockSkewJson = """
                {
                  "code": "unauthenticated",
                  "message": "request signature timestamp is out of range",
                  "details": [
                    {
                      "type": "google.rpc.ErrorInfo",
                      "value": "${Base64.getEncoder().encodeToString(protobuf)}"
                    }
                  ]
                }
            """.trimIndent()

            server.enqueue(MockResponse().setResponseCode(401).setBody(clockSkewJson))
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true}"""))

            val client = OkHttpClient.Builder()
                .addInterceptor(VicuSigningOkHttpInterceptor(signer = signer))
                .build()

            val request = Request.Builder()
                .url(server.url("/vicu.app.v1.TradingService/GetAccount?env=paper"))
                .post("""{"target":{"provider":"BROKER_PROVIDER_ALPACA"}}""".toRequestBody("application/json".toMediaType()))
                .header("Authorization", "Bearer jwt-access-token")
                .tag(VicuSigningPolicyTag::class.java, VicuSigningPolicyTag(VicuSigningAuthMode.REQUIRED_APP_SESSION))
                .build()

            val response = client.newCall(request).execute()
            assertEquals(200, response.code)
            assertEquals("""{"ok":true}""", response.body.string())
            assertEquals(2, server.requestCount)

            val firstReq = server.takeRequest()
            val secondReq = server.takeRequest()

            assertEquals("1764400000", firstReq.getHeader(VicuSignatureSpec.Header.TIMESTAMP))
            assertEquals("1764403200", secondReq.getHeader(VicuSignatureSpec.Header.TIMESTAMP))
            assertNotEquals(
                firstReq.getHeader(VicuSignatureSpec.Header.NONCE),
                secondReq.getHeader(VicuSignatureSpec.Header.NONCE),
            )

            // Verify second wire request signature against exact wire target & raw body bytes
            val wireBody = secondReq.body.readByteArray()
            val wireSig = decodeBase64Url(secondReq.getHeader(VicuSignatureSpec.Header.SIGNATURE)!!)
            val wireCanonical = VicuRequestSigner.canonicalRequest(
                input = VicuCanonicalRequestInput(
                    method = "POST",
                    target = "/vicu.app.v1.TradingService/GetAccount?env=paper",
                    body = wireBody,
                    accessToken = "jwt-access-token",
                ),
                timestamp = "1764403200",
                nonce = secondReq.getHeader(VicuSignatureSpec.Header.NONCE)!!,
            )
            assertTrue(
                EcP256Codec.verifyRawP1363Signature(
                    keyStore.loadSigningKey()!!.publicKeyX963,
                    wireCanonical.toByteArray(),
                    wireSig,
                ),
            )
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `coordinator clears corrupt key on optional mode and clears key on SESSION_ENDED`() {
        val corruptFlag = AtomicBoolean(false)
        val corruptStore = object : DeviceKeyStoreContract {
            private var cleared = false
            override fun generatePendingKey() = PendingDeviceKey(SoftwareDeviceSigningKey(), {})
            override fun loadSigningKey(): DeviceSigningKeyContract? {
                if (cleared) return null
                throw DeviceKeyException.InvalidStoredKey()
            }
            override fun clear() {
                cleared = true
                corruptFlag.set(true)
            }
        }
        val signer = VicuRequestSigner(corruptStore)
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
            val client = OkHttpClient.Builder()
                .addInterceptor(VicuSigningOkHttpInterceptor(signer = signer))
                .build()
            val req = Request.Builder()
                .url(server.url("/vicu.auth.v1.AuthService/StartAlpacaOAuth"))
                .post("{}".toRequestBody("application/json".toMediaType()))
                .build()
            val res = client.newCall(req).execute()
            assertEquals(200, res.code)
            assertTrue(corruptFlag.get())
            val recorded = server.takeRequest()
            assertNull(recorded.getHeader(VicuSignatureSpec.Header.SIGNATURE))
        } finally {
            server.shutdown()
        }

        // SESSION_ENDED WebSocket JSON error clears key
        val validStore = InMemoryDeviceKeyStore(SoftwareDeviceSigningKey())
        val coordinator = VicuSigningErrorCoordinator(VicuRequestSigner(validStore))
        val wsJson = """{"error":"session ended","reason":"SESSION_ENDED"}""".toByteArray()
        val action = coordinator.handleErrorResponse(401, wsJson)
        assertEquals(
            VicuSigningRecoveryAction.Reauthenticate(VicuAuthErrorInfo(VicuAuthErrorReason.SESSION_ENDED)),
            action,
        )
        assertNull(validStore.loadSigningKey())

        // Foreign domain ErrorInfo is ignored
        val foreignProto = encodeErrorInfo("CLOCK_SKEW", "other.example.com", mapOf("server_time" to "1764403200"))
        assertNull(VicuAuthErrorParser.decodeProtobufErrorInfo(foreignProto))
    }

    private fun decodeBase64Url(encoded: String): ByteArray {
        var b64 = encoded.replace('-', '+').replace('_', '/')
        while (b64.length % 4 != 0) b64 += "="
        return Base64.getDecoder().decode(b64)
    }

    private fun encodeErrorInfo(reason: String, domain: String, metadata: Map<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        writeLenDelimited(out, 1, reason.toByteArray())
        writeLenDelimited(out, 2, domain.toByteArray())
        for ((k, v) in metadata) {
            val entry = ByteArrayOutputStream()
            writeLenDelimited(entry, 1, k.toByteArray())
            writeLenDelimited(entry, 2, v.toByteArray())
            writeLenDelimited(out, 3, entry.toByteArray())
        }
        return out.toByteArray()
    }

    private fun writeLenDelimited(out: ByteArrayOutputStream, field: Int, data: ByteArray) {
        writeVarint(out, ((field.toLong() shl 3) or 2L))
        writeVarint(out, data.size.toLong())
        out.write(data)
    }

    private fun writeVarint(out: ByteArrayOutputStream, value: Long) {
        var rem = value
        while (rem >= 0x80L) {
            out.write(((rem and 0x7FL) or 0x80L).toInt())
            rem = rem ushr 7
        }
        out.write(rem.toInt())
    }
}
