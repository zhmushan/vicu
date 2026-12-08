package com.zhmushan.vicu.core.network.vicuserver

import com.zhmushan.vicu.core.network.VicuEndpoints
import com.zhmushan.vicu.core.network.signing.VicuAuthErrorParser
import com.zhmushan.vicu.core.network.signing.VicuRequestSigner
import com.zhmushan.vicu.core.network.signing.VicuSigningAuthMode
import com.zhmushan.vicu.core.network.signing.VicuSigningOkHttpInterceptor
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationStrategy
import kotlinx.serialization.serializer
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Unary ConnectRPC-JSON client enforcing interceptor ordering:
 * 1. Connect headers (`Content-Type: application/json`, `Connect-Protocol-Version: 1`)
 * 2. `Authorization: Bearer <accessToken>` (via [VicuSessionCoordinator] single-flight refresh)
 * 3. `VICU-SIG-V1` signature LAST inside [VicuSigningOkHttpInterceptor] on final wire `target` + `body`.
 */
class VicuServerClient(
    val baseUrl: String = VicuEndpoints.VICU_SERVER_BASE_URL,
    val signer: VicuRequestSigner,
    val sessionCoordinator: VicuSessionCoordinator,
    okHttpClient: OkHttpClient? = null,
    private val acceptLanguageProvider: () -> String = { "en-US" },
) {
    val httpClient: HttpClient = HttpClient(OkHttp) {
        engine {
            preconfigured = okHttpClient ?: VicuSessionCoordinator.defaultSignedOkHttpClient(signer) {
                sessionCoordinator.clearSessionAndDeviceKey(notifyInvalidation = true)
            }
        }
    }

    suspend inline fun <reified Req, reified Res> post(
        path: String,
        body: Req,
        auth: VicuSigningAuthMode,
    ): Res = postSerialized(
        path = path,
        body = body,
        reqSerializer = serializer(),
        resDeserializer = serializer(),
        auth = auth,
    )

    suspend fun <Req, Res> postSerialized(
        path: String,
        body: Req,
        reqSerializer: SerializationStrategy<Req>,
        resDeserializer: DeserializationStrategy<Res>,
        auth: VicuSigningAuthMode,
    ): Res {
        val bodyText = VicuProtoJson.json.encodeToString(reqSerializer, body)
        var didAttemptTokenRefreshAfter401 = false

        while (true) {
            val accessToken: String? = when (auth) {
                VicuSigningAuthMode.PUBLIC_UNSIGNED -> null
                VicuSigningAuthMode.OPTIONAL_SESSION -> {
                    val session = sessionCoordinator.currentSession()
                    val hasKey = runCatching { signer.keyStore.loadSigningKey() != null }.getOrDefault(false)
                    if (session != null && session.accessExpiresAtEpochMs > signer.clock.serverNowEpochMs() && hasKey) {
                        session.accessToken
                    } else {
                        null
                    }
                }
                VicuSigningAuthMode.REQUIRED_APP_SESSION -> sessionCoordinator.validAccessToken(forceRefresh = false)
            }

            val effectiveAuthMode = when (auth) {
                VicuSigningAuthMode.OPTIONAL_SESSION ->
                    if (accessToken != null) VicuSigningAuthMode.REQUIRED_APP_SESSION else VicuSigningAuthMode.PUBLIC_UNSIGNED
                else -> auth
            }

            val url = "${baseUrl.trimEnd('/')}/${path.trimStart('/')}"
            val response = try {
                httpClient.post(url) {
                    contentType(ContentType.Application.Json)
                    header("Accept", "application/json")
                    header("Connect-Protocol-Version", "1")
                    header("Accept-Language", acceptLanguageProvider())
                    if (accessToken != null) {
                        header("Authorization", "Bearer $accessToken")
                    }
                    header(VicuSigningOkHttpInterceptor.INTERNAL_AUTH_MODE_HEADER, effectiveAuthMode.name)
                    setBody(bodyText)
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (err: Throwable) {
                if (VicuRequestSigner.isPermanentSigningKeyLoss(err)) {
                    sessionCoordinator.clearSessionAndDeviceKey(notifyInvalidation = true)
                    throw VicuServerError.UnauthenticatedSession
                }
                throw ApiClientError.Transport(err.message ?: "Network request failed", err)
            }

            val status = response.status.value
            val responseBytes = response.bodyAsBytes()

            if (status in 200..299) {
                val payload = if (responseBytes.isEmpty()) "{}" else responseBytes.toString(Charsets.UTF_8)
                return try {
                    VicuProtoJson.json.decodeFromString(resDeserializer, payload)
                } catch (err: Throwable) {
                    throw ApiClientError.DecodingFailed(resDeserializer.descriptor.serialName, err.message ?: "decode error")
                }
            }

            val authInfo = VicuAuthErrorParser.parseHttpResponseBody(responseBytes)
            if (authInfo != null && authInfo.requiresReauthentication) {
                sessionCoordinator.clearSessionAndDeviceKey(notifyInvalidation = true)
                throw VicuServerError.UnauthenticatedSession
            }

            if (auth == VicuSigningAuthMode.REQUIRED_APP_SESSION &&
                status == 401 &&
                !didAttemptTokenRefreshAfter401
            ) {
                didAttemptTokenRefreshAfter401 = true
                sessionCoordinator.refreshSessionSingleFlight()
                continue
            }

            throw makeConnectError(status, responseBytes)
        }
    }

    suspend fun signedWebSocketUpgradeRequest(path: String): Request {
        val token = sessionCoordinator.validAccessToken(forceRefresh = false)
        val normalizedBase = baseUrl.trimEnd('/')
            .replaceFirst("wss://", "https://")
            .replaceFirst("ws://", "http://")
        val targetUrl = "$normalizedBase/${path.trimStart('/')}"
        val unsigned = Request.Builder()
            .url(targetUrl)
            .get()
            .header("Accept-Language", acceptLanguageProvider())
            .header("Authorization", "Bearer $token")
            .build()
        return signer.sign(unsigned)
    }

    fun webSocketOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .pingInterval(0, TimeUnit.MILLISECONDS)
        .build()

    companion object {
        fun makeConnectError(statusCode: Int, data: ByteArray): VicuServerError {
            val envelope = VicuAuthErrorParser.parseConnectErrorEnvelope(data)
            if (envelope != null) {
                val cleanMessage = envelope.message?.takeIf { it.isNotBlank() }
                    ?: data.toString(Charsets.UTF_8).ifBlank { "HTTP $statusCode" }
                return VicuServerError.ConnectError(
                    statusCode = statusCode,
                    code = envelope.code,
                    message = cleanMessage,
                    reason = envelope.errorInfo?.reason,
                    metadata = envelope.errorInfo?.metadata.orEmpty(),
                )
            }
            return VicuServerError.ConnectError(
                statusCode = statusCode,
                code = null,
                message = data.toString(Charsets.UTF_8).ifBlank { "HTTP $statusCode" },
            )
        }
    }
}
