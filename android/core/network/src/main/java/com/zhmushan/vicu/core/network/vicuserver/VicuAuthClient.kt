package com.zhmushan.vicu.core.network.vicuserver

import com.zhmushan.vicu.core.model.TradeEnvironment
import com.zhmushan.vicu.core.model.VicuSession
import com.zhmushan.vicu.core.network.signing.VicuSigningAuthMode
import com.zhmushan.vicu.core.storage.DeviceKeyStoreContract
import kotlinx.serialization.Serializable
import java.util.Base64

data class AlpacaOAuthStartChallenge(
    val authorizeUrl: String,
    val state: String,
)

interface VicuAuthService {
    suspend fun startAlpacaOAuth(environment: TradeEnvironment): AlpacaOAuthStartChallenge
    suspend fun loginWithAlpacaOAuth(code: String, state: String, deviceName: String): VicuSession
    suspend fun fetchCurrentUser(): VicuSession
    suspend fun unlinkIdentity(identityId: String): VicuSession
    suspend fun logout()
}

class VicuAuthClient(
    private val serverClient: VicuServerClient,
    private val keyStore: DeviceKeyStoreContract,
    private val sessionCoordinator: VicuSessionCoordinator,
) : VicuAuthService {

    @Serializable
    private data class StartOAuthRequest(val env: String)

    @Serializable
    private data class StartOAuthResponse(
        val authorizeUrl: String? = null,
        val state: String? = null,
    )

    @Serializable
    private data class LoginWithAlpacaOAuthRequest(
        val code: String,
        val state: String,
        val deviceName: String,
        val devicePublicKey: String,
    )

    @Serializable
    private data class LoginWithAlpacaOAuthResponse(
        val tokens: VicuTokenPairDto? = null,
        val user: VicuUserDto? = null,
    )

    @Serializable
    private data class UserEnvelopeResponse(val user: VicuUserDto? = null)

    @Serializable
    private data class UnlinkIdentityRequest(val identityId: String)

    @Serializable
    private data class LogoutRequest(val refreshToken: String? = null)

    @Serializable
    private class EmptyRequest

    @Serializable
    private class EmptyResponse

    override suspend fun startAlpacaOAuth(environment: TradeEnvironment): AlpacaOAuthStartChallenge {
        val response: StartOAuthResponse = serverClient.post(
            path = VicuApiPaths.Auth.START_ALPACA_OAUTH,
            body = StartOAuthRequest(env = environment.protoAlpacaEnv),
            auth = VicuSigningAuthMode.PUBLIC_UNSIGNED,
        )
        val url = VicuProtoJson.nonEmptyString(response.authorizeUrl) ?: throw ApiClientError.InvalidResponse
        val state = VicuProtoJson.nonEmptyString(response.state) ?: throw ApiClientError.InvalidResponse
        return AlpacaOAuthStartChallenge(authorizeUrl = url, state = state)
    }

    override suspend fun loginWithAlpacaOAuth(
        code: String,
        state: String,
        deviceName: String,
    ): VicuSession {
        val pendingKey = keyStore.generatePendingKey()
        return try {
            val request = LoginWithAlpacaOAuthRequest(
                code = code,
                state = state,
                deviceName = deviceName,
                devicePublicKey = Base64.getEncoder().encodeToString(pendingKey.publicKeyX963),
            )
            val response: LoginWithAlpacaOAuthResponse = serverClient.post(
                path = VicuApiPaths.Auth.LOGIN_WITH_ALPACA_OAUTH,
                body = request,
                auth = VicuSigningAuthMode.PUBLIC_UNSIGNED,
            )

            val tokens = response.tokens?.takeIf { it.accessToken.isNotEmpty() }
                ?: throw ApiClientError.InvalidResponse
            val user = response.user ?: throw ApiClientError.InvalidResponse

            pendingKey.commit()
            val nowMs = serverClient.signer.clock.serverNowEpochMs()
            val session = VicuSession(
                accessToken = tokens.accessToken,
                accessExpiresAtEpochMs = tokens.resolvedAccessExpiresAtEpochMs(nowMs),
                refreshToken = tokens.refreshToken,
                refreshExpiresAtEpochMs = tokens.resolvedRefreshExpiresAtEpochMs(nowMs),
                userId = user.id,
                displayName = user.displayName,
                identities = user.toLinkedIdentities(nowMs),
            )
            sessionCoordinator.saveSession(session)
            session
        } catch (err: Throwable) {
            runCatching { pendingKey.discard() }
            throw err
        }
    }

    override suspend fun fetchCurrentUser(): VicuSession {
        val response: UserEnvelopeResponse = serverClient.post(
            path = VicuApiPaths.Auth.GET_ME,
            body = EmptyRequest(),
            auth = VicuSigningAuthMode.REQUIRED_APP_SESSION,
        )
        val user = response.user ?: throw ApiClientError.InvalidResponse
        return sessionCoordinator.updateSessionUser(user) ?: throw ApiClientError.InvalidResponse
    }

    override suspend fun unlinkIdentity(identityId: String): VicuSession {
        val response: UserEnvelopeResponse = serverClient.post(
            path = VicuApiPaths.Auth.UNLINK_IDENTITY,
            body = UnlinkIdentityRequest(identityId = identityId),
            auth = VicuSigningAuthMode.REQUIRED_APP_SESSION,
        )
        val user = response.user ?: throw ApiClientError.InvalidResponse
        return sessionCoordinator.updateSessionUser(user) ?: throw ApiClientError.InvalidResponse
    }

    override suspend fun logout() {
        val refreshToken = sessionCoordinator.currentSession()?.refreshToken
        runCatching {
            serverClient.post<LogoutRequest, EmptyResponse>(
                path = VicuApiPaths.Auth.LOGOUT,
                body = LogoutRequest(refreshToken = VicuProtoJson.nonEmptyString(refreshToken)),
                auth = VicuSigningAuthMode.OPTIONAL_SESSION,
            )
        }
        sessionCoordinator.clearSessionAndDeviceKey(notifyInvalidation = false)
    }
}
