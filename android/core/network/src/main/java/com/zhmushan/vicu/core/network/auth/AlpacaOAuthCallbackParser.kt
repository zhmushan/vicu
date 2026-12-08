package com.zhmushan.vicu.core.network.auth

import com.zhmushan.vicu.core.network.VicuEndpoints
import java.net.URI
import java.net.URLDecoder

sealed interface AlpacaOAuthWebResult {
    data class Authorized(val code: String, val state: String) : AlpacaOAuthWebResult
    data object Cancelled : AlpacaOAuthWebResult
}

sealed class AlpacaOAuthError(message: String) : Exception(message) {
    data object InvalidCallbackUrl : AlpacaOAuthError("Invalid OAuth callback URL returned from Alpaca.")
    data object StateMismatch : AlpacaOAuthError("OAuth security state verification failed. Please try again.")
    data object MissingAuthorizationCode : AlpacaOAuthError("Authorization code was missing from the Alpaca callback.")
    data object SessionStartFailed : AlpacaOAuthError("Unable to launch the Alpaca authorization browser session.")
    data class ProviderError(override val message: String) : AlpacaOAuthError(message)
}

/**
 * Pure JVM/Android OAuth callback parser matching iOS `Services/Auth/AlpacaOAuthCoordinator.swift`.
 */
object AlpacaOAuthCallbackParser {
    fun resolvedCallbackScheme(authorizeUrl: String): String {
        val uri = runCatching { URI(authorizeUrl) }.getOrNull() ?: return VicuEndpoints.OAUTH_CALLBACK_SCHEME
        val redirectUri = parseQueryMap(uri.rawQuery)["redirect_uri"] ?: return VicuEndpoints.OAUTH_CALLBACK_SCHEME
        val scheme = runCatching { URI(redirectUri).scheme?.trim() }.getOrNull().orEmpty()
        return if (scheme.isNotEmpty() && scheme != "http" && scheme != "https") {
            scheme
        } else {
            VicuEndpoints.OAUTH_CALLBACK_SCHEME
        }
    }

    fun parseCallbackUrl(callbackUrl: String, expectedState: String): AlpacaOAuthWebResult {
        val uri = runCatching { URI(callbackUrl) }.getOrNull() ?: throw AlpacaOAuthError.InvalidCallbackUrl
        if (uri.scheme.isNullOrBlank()) throw AlpacaOAuthError.InvalidCallbackUrl

        val query = parseQueryMap(uri.rawQuery)
        val oauthError = query["error"]?.trim().orEmpty()
        if (oauthError.isNotEmpty()) {
            if (oauthError == "access_denied") {
                return AlpacaOAuthWebResult.Cancelled
            }
            val desc = query["error_description"]?.trim().orEmpty()
            throw AlpacaOAuthError.ProviderError(desc.ifEmpty { oauthError })
        }

        val returnedState = query["state"]
        if (returnedState == null || returnedState != expectedState) {
            throw AlpacaOAuthError.StateMismatch
        }

        val code = query["code"]?.trim().orEmpty()
        if (code.isEmpty()) {
            throw AlpacaOAuthError.MissingAuthorizationCode
        }

        return AlpacaOAuthWebResult.Authorized(code = code, state = returnedState)
    }

    private fun parseQueryMap(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrEmpty()) return emptyMap()
        val result = linkedMapOf<String, String>()
        for (pair in rawQuery.split('&')) {
            if (pair.isEmpty()) continue
            val eqIdx = pair.indexOf('=')
            val rawKey = if (eqIdx >= 0) pair.substring(0, eqIdx) else pair
            val rawVal = if (eqIdx >= 0) pair.substring(eqIdx + 1) else ""
            val key = URLDecoder.decode(rawKey, Charsets.UTF_8.name())
            val value = URLDecoder.decode(rawVal, Charsets.UTF_8.name())
            result[key] = value
        }
        return result
    }
}
