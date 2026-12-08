package com.zhmushan.vicu.core.network.vicuserver

import com.zhmushan.vicu.core.model.TradeEnvironment
import com.zhmushan.vicu.core.model.VicuLinkedIdentity
import com.zhmushan.vicu.core.model.VicuSession
import com.zhmushan.vicu.core.network.VicuEndpoints
import com.zhmushan.vicu.core.network.signing.VicuAuthErrorParser
import com.zhmushan.vicu.core.network.signing.VicuRequestSigner
import com.zhmushan.vicu.core.network.signing.VicuSigningAuthMode
import com.zhmushan.vicu.core.network.signing.VicuSigningOkHttpInterceptor
import com.zhmushan.vicu.core.storage.VicuSessionStore
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import java.math.BigDecimal
import java.time.Instant
import java.util.concurrent.TimeUnit

@Serializable
data class VicuTokenPairDto(
    val accessToken: String = "",
    val accessExpiresAt: String? = null,
    val refreshToken: String = "",
    val refreshExpiresAt: String? = null,
) {
    fun resolvedAccessExpiresAtEpochMs(fallbackNowMs: Long): Long =
        VicuProtoJson.parseTimestampEpochMs(accessExpiresAt) ?: (fallbackNowMs + 9L * 60_000L)

    fun resolvedRefreshExpiresAtEpochMs(fallbackNowMs: Long): Long =
        VicuProtoJson.parseTimestampEpochMs(refreshExpiresAt) ?: (fallbackNowMs + 30L * 24L * 3_600_000L)
}

@Serializable
data class VicuIdentityDto(
    val id: String = "",
    val provider: String = "alpaca",
    val subject: String = "",
    val env: String = "",
    val label: String = "",
    val createdAt: String? = null,
    val lastLoginAt: String? = null,
    val oauthConnected: Boolean = false,
) {
    fun toLinkedIdentity(fallbackMs: Long): VicuLinkedIdentity {
        val created = VicuProtoJson.parseTimestampEpochMs(createdAt) ?: fallbackMs
        val lastLogin = VicuProtoJson.parseTimestampEpochMs(lastLoginAt) ?: created
        return VicuLinkedIdentity(
            id = id,
            provider = provider,
            subject = subject,
            env = env,
            label = label,
            createdAtEpochMs = created,
            lastLoginAtEpochMs = lastLogin,
            oauthConnected = oauthConnected,
        )
    }
}

@Serializable
data class VicuUserDto(
    val id: String = "",
    val displayName: String = "",
    val status: String = "active",
    val identities: List<VicuIdentityDto> = emptyList(),
) {
    fun toLinkedIdentities(fallbackMs: Long = System.currentTimeMillis()): List<VicuLinkedIdentity> =
        identities.map { it.toLinkedIdentity(fallbackMs) }
}

/**
 * Coordinates single-flight token refresh (`Refresh` RPC) and synchronized lifecycle cleanup
 * of [VicuSessionStore] + [com.zhmushan.vicu.core.storage.DeviceKeyStoreContract].
 */
class VicuSessionCoordinator(
    private val sessionStore: VicuSessionStore,
    val signer: VicuRequestSigner,
    private val baseUrl: String = VicuEndpoints.VICU_SERVER_BASE_URL,
    okHttpClient: OkHttpClient? = null,
    private val acceptLanguageProvider: () -> String = { "en-US" },
) {
    @Serializable
    private data class RefreshRequestDto(val refreshToken: String)

    @Serializable
    private data class RefreshResponseDto(val tokens: VicuTokenPairDto? = null)

    private val mutex = Mutex()
    private var inFlightRefresh: CompletableDeferred<VicuSession>? = null

    @Volatile
    private var sessionInvalidationHandler: (() -> Unit)? = null

    @Volatile
    private var oauthReconnectHandler: ((TradeEnvironment, String?) -> Unit)? = null

    private val httpClient: HttpClient = HttpClient(OkHttp) {
        engine {
            preconfigured = okHttpClient ?: defaultSignedOkHttpClient(signer) {
                clearSessionAndDeviceKey(notifyInvalidation = true)
            }
        }
    }

    fun setSessionInvalidationHandler(handler: (() -> Unit)?) {
        sessionInvalidationHandler = handler
    }

    fun setOAuthReconnectHandler(handler: ((TradeEnvironment, String?) -> Unit)?) {
        oauthReconnectHandler = handler
    }

    fun currentSession(): VicuSession? = runCatching { sessionStore.load() }.getOrNull()

    fun saveSession(session: VicuSession) {
        sessionStore.save(session)
    }

    fun updateSessionUser(user: VicuUserDto): VicuSession? {
        val current = runCatching { sessionStore.load() }.getOrNull() ?: return null
        val updated = current.copy(
            userId = user.id,
            displayName = user.displayName,
            identities = user.toLinkedIdentities(signer.clock.serverNowEpochMs()),
        )
        sessionStore.save(updated)
        return updated
    }

    fun markIdentityOAuthDisconnected(environment: TradeEnvironment, identityId: String?): VicuSession? {
        val current = runCatching { sessionStore.load() }.getOrNull() ?: return null
        var changed = false
        val updatedIdentities = current.identities.map { item ->
            val matches = item.isAlpaca && item.tradeEnvironment == environment &&
                (identityId.isNullOrBlank() || item.id == identityId)
            if (matches && item.oauthConnected) {
                changed = true
                item.copy(oauthConnected = false)
            } else {
                item
            }
        }
        val nextSession = if (changed) {
            current.copy(identities = updatedIdentities).also { sessionStore.save(it) }
        } else {
            current
        }
        oauthReconnectHandler?.invoke(environment, identityId)
        return nextSession
    }

    fun clearSessionAndDeviceKey(notifyInvalidation: Boolean = false) {
        inFlightRefresh?.cancel()
        inFlightRefresh = null
        runCatching { sessionStore.clear() }
        runCatching { signer.keyStore.clear() }
        if (notifyInvalidation) {
            sessionInvalidationHandler?.invoke()
        }
    }

    suspend fun validAccessToken(forceRefresh: Boolean = false): String {
        val session = runCatching { sessionStore.load() }.getOrNull()
            ?: throw VicuServerError.UnauthenticatedSession
        val remainingMs = session.accessExpiresAtEpochMs - signer.clock.serverNowEpochMs()
        if (!forceRefresh && remainingMs >= 60_000L) {
            return session.accessToken
        }
        return refreshSessionSingleFlight().accessToken
    }

    suspend fun refreshSessionSingleFlight(): VicuSession {
        val existing: CompletableDeferred<VicuSession>?
        val created: CompletableDeferred<VicuSession>?
        mutex.withLock {
            val current = inFlightRefresh
            if (current != null && !current.isCompleted) {
                existing = current
                created = null
            } else {
                val fresh = CompletableDeferred<VicuSession>()
                inFlightRefresh = fresh
                existing = null
                created = fresh
            }
        }

        if (existing != null) {
            return existing.await()
        }

        val deferred = created!!
        try {
            val session = performRefresh()
            deferred.complete(session)
            return session
        } catch (err: Throwable) {
            deferred.completeExceptionally(err)
            throw err
        } finally {
            mutex.withLock {
                if (inFlightRefresh === deferred) {
                    inFlightRefresh = null
                }
            }
        }
    }

    private suspend fun performRefresh(): VicuSession {
        val current = runCatching { sessionStore.load() }.getOrNull()
        if (current == null || current.refreshToken.isEmpty()) {
            clearSessionAndDeviceKey(notifyInvalidation = true)
            throw VicuServerError.UnauthenticatedSession
        }

        val payloadJson = VicuProtoJson.json.encodeToString(RefreshRequestDto(refreshToken = current.refreshToken))
        val url = "${baseUrl.trimEnd('/')}/${VicuApiPaths.Auth.REFRESH}"

        val response = try {
            httpClient.post(url) {
                contentType(ContentType.Application.Json)
                header("Accept", "application/json")
                header("Connect-Protocol-Version", "1")
                header("Accept-Language", acceptLanguageProvider())
                header(VicuSigningOkHttpInterceptor.INTERNAL_AUTH_MODE_HEADER, VicuSigningAuthMode.REQUIRED_APP_SESSION.name)
                setBody(payloadJson)
            }
        } catch (err: Throwable) {
            if (VicuRequestSigner.isPermanentSigningKeyLoss(err)) {
                clearSessionAndDeviceKey(notifyInvalidation = true)
                throw VicuServerError.UnauthenticatedSession
            }
            throw err
        }

        val status = response.status.value
        val bodyBytes = response.bodyAsBytes()

        if (status in 200..299) {
            val decoded = VicuProtoJson.json.decodeFromString<RefreshResponseDto>(bodyBytes.toString(Charsets.UTF_8))
            val tokens = decoded.tokens?.takeIf { it.accessToken.isNotEmpty() }
                ?: throw ApiClientError.InvalidResponse

            val latest = runCatching { sessionStore.load() }.getOrNull() ?: current
            val nowMs = signer.clock.serverNowEpochMs()
            val updated = latest.copy(
                accessToken = tokens.accessToken,
                accessExpiresAtEpochMs = tokens.resolvedAccessExpiresAtEpochMs(nowMs),
                refreshToken = tokens.refreshToken.ifEmpty { latest.refreshToken },
                refreshExpiresAtEpochMs = tokens.resolvedRefreshExpiresAtEpochMs(nowMs),
            )
            sessionStore.save(updated)
            return updated
        }

        val info = VicuAuthErrorParser.parseHttpResponseBody(bodyBytes)
        if (info != null && info.requiresReauthentication) {
            clearSessionAndDeviceKey(notifyInvalidation = true)
            throw VicuServerError.UnauthenticatedSession
        }
        if (info == null && status == 401) {
            clearSessionAndDeviceKey(notifyInvalidation = true)
            throw VicuServerError.UnauthenticatedSession
        }
        throw VicuServerClient.makeConnectError(status, bodyBytes)
    }

    companion object {
        fun defaultSignedOkHttpClient(
            signer: VicuRequestSigner,
            onReauthenticateRequired: (() -> Unit)? = null,
        ): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .addInterceptor(
                VicuSigningOkHttpInterceptor(
                    signer = signer,
                    defaultRequireSigningKey = false,
                    onReauthenticateRequired = onReauthenticateRequired,
                ),
            )
            .build()
    }
}

object VicuProtoJson {
    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
        explicitNulls = false
    }

    private val requestDecimalRegex = Regex("""^-?[0-9]+(\.[0-9]+)?$""")

    fun parseTimestampEpochMs(text: String?): Long? {
        val trimmed = nonEmptyString(text) ?: return null
        return runCatching { Instant.parse(trimmed).toEpochMilli() }.getOrNull()
    }

    fun formatTimestamp(epochSeconds: Long): String =
        Instant.ofEpochSecond(epochSeconds).toString()

    fun canonicalDecimalString(raw: String?): String? {
        val trimmed = nonEmptyString(raw) ?: return null
        return if (trimmed.toBigDecimalOrNull() != null) trimmed else null
    }

    fun requestDecimalString(raw: String?): String? {
        val trimmed = nonEmptyString(raw) ?: return null
        if (!requestDecimalRegex.matches(trimmed)) {
            throw ApiClientError.InvalidResponse
        }
        return trimmed
    }

    fun nonEmptyString(raw: String?): String? {
        val trimmed = raw?.trim() ?: return null
        return trimmed.ifEmpty { null }
    }

    fun decodeProtoBigDecimal(element: JsonElement?): BigDecimal? {
        val primitive = element as? JsonPrimitive ?: return null
        return com.zhmushan.vicu.core.model.BigDecimalMath.parseFinite(primitive.content)
    }

    fun decodeProtoLong(element: JsonElement?): Long? {
        val primitive = element as? JsonPrimitive ?: return null
        val content = primitive.content.trim()
        if (content.isEmpty()) return null
        return content.toLongOrNull() ?: decodeProtoBigDecimal(primitive)?.toLong()
    }

    fun decodeProtoInt(element: JsonElement?): Int? {
        val primitive = element as? JsonPrimitive ?: return null
        val content = primitive.content.trim()
        if (content.isEmpty()) return null
        return content.toIntOrNull() ?: decodeProtoBigDecimal(primitive)?.toInt()
    }
}
