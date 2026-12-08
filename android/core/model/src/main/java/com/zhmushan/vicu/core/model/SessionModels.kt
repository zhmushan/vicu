package com.zhmushan.vicu.core.model

import kotlinx.serialization.Serializable
import java.security.MessageDigest

enum class BrokerProvider(val rawValue: String) {
    ALPACA("alpaca"),
}

@Serializable
data class AlpacaCredentials(
    val keyId: String,
    val secretKey: String,
    val environment: TradeEnvironment,
) {
    val maskedKeyId: String
        get() = "••••${keyId.takeLast(4)}"
}

sealed interface BrokerExecutionRoute {
    data class Direct(val credentials: AlpacaCredentials) : BrokerExecutionRoute

    data class VicuManaged(
        val provider: BrokerProvider,
        val identityId: String,
        val alpacaAccountId: String,
    ) : BrokerExecutionRoute
}

@Serializable
data class VicuLinkedIdentity(
    val id: String,
    val provider: String,
    val subject: String,
    val env: String,
    val label: String,
    val createdAtEpochMs: Long,
    val lastLoginAtEpochMs: Long,
    val oauthConnected: Boolean,
) {
    val tradeEnvironment: TradeEnvironment?
        get() = TradeEnvironment.fromRaw(env)

    val isAlpaca: Boolean
        get() = provider.trim().lowercase() == BrokerProvider.ALPACA.rawValue

    val shortAccountSuffix: String
        get() {
            val trimmed = label.trim()
            if (trimmed.isNotEmpty()) return trimmed
            return "••••${subject.takeLast(4)}"
        }

    val accountIdLabel: String
        get() {
            val trimmed = label.trim()
            if (trimmed.isNotEmpty()) {
                val stripped = trimmed.replace(ACCOUNT_PREFIX_REGEX, "").trim()
                if (stripped.isNotEmpty()) return stripped
                return trimmed
            }
            return "••••${subject.takeLast(4)}"
        }

    private companion object {
        val ACCOUNT_PREFIX_REGEX = Regex("""^alpaca\s+(?:paper|live)\s+""", RegexOption.IGNORE_CASE)
    }
}

@Serializable
data class VicuSession(
    val accessToken: String,
    val accessExpiresAtEpochMs: Long,
    val refreshToken: String,
    val refreshExpiresAtEpochMs: Long,
    val userId: String,
    val displayName: String,
    val identities: List<VicuLinkedIdentity>,
) {
    fun alpacaIdentities(environment: TradeEnvironment): List<VicuLinkedIdentity> =
        identities
            .filter { it.isAlpaca && it.tradeEnvironment == environment }
            .sortedWith(
                compareByDescending<VicuLinkedIdentity> { it.lastLoginAtEpochMs }
                    .thenByDescending { it.createdAtEpochMs },
            )

    fun connectedAlpacaIdentities(environment: TradeEnvironment): List<VicuLinkedIdentity> =
        alpacaIdentities(environment).filter { it.oauthConnected }
}

enum class AccountConnectionModeKind {
    DIRECT_ONLY,
    HYBRID,
    VICU_MANAGED,
}

enum class MarketDataSourcePreference(val rawValue: String) {
    AUTO("auto"),
    VICU_SERVER("vicuServer"),
    ALPACA_DIRECT("alpacaDirect"),
    ;

    fun resolvesToVicuServer(
        route: BrokerExecutionRoute,
        hasVicuSession: Boolean,
    ): Boolean = when (route) {
        is BrokerExecutionRoute.VicuManaged -> true
        is BrokerExecutionRoute.Direct -> when (this) {
            AUTO, VICU_SERVER -> hasVicuSession
            ALPACA_DIRECT -> false
        }
    }
}

data class ActiveAccountContext(
    val environment: TradeEnvironment,
    val route: BrokerExecutionRoute,
    val serverOAuthIdentityId: String?,
    val displayLabel: String,
    val prefersVicuMarketData: Boolean = false,
) {
    val isOAuthAuthorizedOnServer: Boolean
        get() = serverOAuthIdentityId != null

    val isVicuManaged: Boolean
        get() = route is BrokerExecutionRoute.VicuManaged

    val usesVicuMarketData: Boolean
        get() = when (route) {
            is BrokerExecutionRoute.VicuManaged -> true
            is BrokerExecutionRoute.Direct -> prefersVicuMarketData
        }

    val modeKind: AccountConnectionModeKind
        get() = when (route) {
            is BrokerExecutionRoute.Direct ->
                if (isOAuthAuthorizedOnServer) AccountConnectionModeKind.HYBRID else AccountConnectionModeKind.DIRECT_ONLY
            is BrokerExecutionRoute.VicuManaged -> AccountConnectionModeKind.VICU_MANAGED
        }

    val directCredentials: AlpacaCredentials?
        get() = (route as? BrokerExecutionRoute.Direct)?.credentials

    /**
     * Deterministic cache & watchlist isolation fingerprint matching iOS `ActiveAccountContext.cacheScopeID`.
     */
    val cacheScopeId: String
        get() {
            val rawValue = when (route) {
                is BrokerExecutionRoute.Direct ->
                    "${route.credentials.environment.rawValue}:${route.credentials.keyId}"
                is BrokerExecutionRoute.VicuManaged -> {
                    val accountKey = route.alpacaAccountId.ifEmpty { route.identityId }
                    "${environment.rawValue}:${route.provider.rawValue}:oauth:$accountKey"
                }
            }
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(rawValue.toByteArray(Charsets.UTF_8))
            val hex = digest.joinToString(separator = "") { "%02x".format(it) }
            return "${environment.rawValue}.$hex"
        }

    val configurationAccountKey: String
        get() = when (route) {
            is BrokerExecutionRoute.Direct ->
                "${route.credentials.environment.rawValue}.${route.credentials.keyId}"
            is BrokerExecutionRoute.VicuManaged -> {
                val accountKey = route.alpacaAccountId.ifEmpty { route.identityId }
                "${environment.rawValue}.${route.provider.rawValue}.$accountKey"
            }
        }
}

data class AccountContextResolution(
    val context: ActiveAccountContext?,
    val mismatchedServerIdentity: VicuLinkedIdentity?,
    val expiredServerIdentity: VicuLinkedIdentity?,
)

/**
 * Pure, deterministic route & anti-cross-account resolver ported 1:1 from `VicuSessionModels.swift`.
 */
object AccountContextResolver {
    fun resolve(
        environment: TradeEnvironment,
        directCredentials: AlpacaCredentials?,
        localAlpacaAccountId: String?,
        session: VicuSession?,
        preferredIdentityId: String?,
        allowsImplicitIdentityFallback: Boolean = true,
        marketDataSourcePreference: MarketDataSourcePreference = MarketDataSourcePreference.AUTO,
    ): AccountContextResolution {
        val normalizedLocalId = localAlpacaAccountId?.trim()
        val envIdentities = session?.alpacaIdentities(environment).orEmpty()
        val connectedIdentities = envIdentities.filter { it.oauthConnected }

        if (directCredentials != null && directCredentials.environment == environment) {
            var matchedIdentity: VicuLinkedIdentity? = null
            var mismatchedIdentity: VicuLinkedIdentity? = null
            var expiredIdentity: VicuLinkedIdentity? = null

            if (!normalizedLocalId.isNullOrEmpty()) {
                matchedIdentity = connectedIdentities.firstOrNull {
                    it.subject.equals(normalizedLocalId, ignoreCase = true)
                }
                if (matchedIdentity == null) {
                    expiredIdentity = envIdentities.firstOrNull {
                        !it.oauthConnected && it.subject.equals(normalizedLocalId, ignoreCase = true)
                    }
                    mismatchedIdentity = connectedIdentities.firstOrNull {
                        !it.subject.equals(normalizedLocalId, ignoreCase = true)
                    }
                }
            }

            val route = BrokerExecutionRoute.Direct(directCredentials)
            val context = ActiveAccountContext(
                environment = environment,
                route = route,
                serverOAuthIdentityId = matchedIdentity?.id,
                displayLabel = directCredentials.maskedKeyId,
                prefersVicuMarketData = marketDataSourcePreference.resolvesToVicuServer(
                    route = route,
                    hasVicuSession = session != null,
                ),
            )
            return AccountContextResolution(
                context = context,
                mismatchedServerIdentity = mismatchedIdentity,
                expiredServerIdentity = expiredIdentity,
            )
        }

        val preferredConnected = preferredIdentityId?.let { id ->
            connectedIdentities.firstOrNull { it.id == id }
        }
        val fallbackIdentity = if (allowsImplicitIdentityFallback) connectedIdentities.firstOrNull() else null
        val selectedIdentity = preferredConnected ?: fallbackIdentity

        if (selectedIdentity != null) {
            val context = ActiveAccountContext(
                environment = environment,
                route = BrokerExecutionRoute.VicuManaged(
                    provider = BrokerProvider.ALPACA,
                    identityId = selectedIdentity.id,
                    alpacaAccountId = selectedIdentity.subject,
                ),
                serverOAuthIdentityId = selectedIdentity.id,
                displayLabel = selectedIdentity.shortAccountSuffix,
            )
            return AccountContextResolution(
                context = context,
                mismatchedServerIdentity = null,
                expiredServerIdentity = null,
            )
        }

        val expired = envIdentities.firstOrNull { !it.oauthConnected }
        return AccountContextResolution(
            context = null,
            mismatchedServerIdentity = null,
            expiredServerIdentity = expired,
        )
    }
}

enum class AppAppearanceMode(val rawValue: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark"),
    ;

    companion object {
        fun fromRaw(raw: String?): AppAppearanceMode =
            entries.firstOrNull { it.rawValue == raw } ?: SYSTEM
    }
}

enum class AppLanguage(val rawValue: String, val languageTag: String?) {
    SYSTEM("system", null),
    ENGLISH("en", "en"),
    SIMPLIFIED_CHINESE("zh-Hans", "zh-CN"),
    ;

    companion object {
        fun fromRaw(raw: String?): AppLanguage =
            entries.firstOrNull { it.rawValue == raw } ?: SYSTEM
    }
}
