package com.zhmushan.vicu.core.network.signing

import okhttp3.Interceptor
import okhttp3.MediaType
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody

enum class VicuSigningAuthMode {
    PUBLIC_UNSIGNED,
    OPTIONAL_SESSION,
    REQUIRED_APP_SESSION,
}

data class VicuSigningPolicyTag(
    val authMode: VicuSigningAuthMode = VicuSigningAuthMode.OPTIONAL_SESSION,
)

sealed interface VicuSigningRecoveryAction {
    data class RetryWithFreshSignature(val info: VicuAuthErrorInfo) : VicuSigningRecoveryAction
    data class Reauthenticate(val info: VicuAuthErrorInfo) : VicuSigningRecoveryAction
    data class RetryLater(val info: VicuAuthErrorInfo) : VicuSigningRecoveryAction
    data class Fail(val info: VicuAuthErrorInfo) : VicuSigningRecoveryAction
    data object None : VicuSigningRecoveryAction
}

class VicuSigningErrorCoordinator(
    private val signer: VicuRequestSigner,
) {
    fun handleErrorResponse(statusCode: Int, body: ByteArray): VicuSigningRecoveryAction {
        if (statusCode != 401 && statusCode != 503) return VicuSigningRecoveryAction.None
        val info = VicuAuthErrorParser.parseHttpResponseBody(body) ?: return VicuSigningRecoveryAction.None
        return handle(info)
    }

    fun handle(info: VicuAuthErrorInfo): VicuSigningRecoveryAction = when (info.reason) {
        VicuAuthErrorReason.CLOCK_SKEW -> {
            info.serverTime?.let { signer.clock.correctClock(it) }
            VicuSigningRecoveryAction.RetryWithFreshSignature(info)
        }
        VicuAuthErrorReason.NONCE_REPLAYED -> {
            VicuSigningRecoveryAction.RetryWithFreshSignature(info)
        }
        VicuAuthErrorReason.DEVICE_BINDING_REQUIRED,
        VicuAuthErrorReason.SESSION_ENDED -> {
            runCatching { signer.keyStore.clear() }
            VicuSigningRecoveryAction.Reauthenticate(info)
        }
        VicuAuthErrorReason.SIGNATURE_CHECK_UNAVAILABLE -> {
            VicuSigningRecoveryAction.RetryLater(info)
        }
        VicuAuthErrorReason.SIGNATURE_MISSING,
        VicuAuthErrorReason.SIGNATURE_INVALID -> {
            VicuSigningRecoveryAction.Fail(info)
        }
    }
}

/**
 * OkHttp Interceptor placed LAST on the VicuServer pipeline so it hashes the final wire
 * `target`, `Authorization` header, and raw `body` bytes, and automatically retries once
 * on `CLOCK_SKEW` / `NONCE_REPLAYED` after updating [VicuSigningClock].
 */
class VicuSigningOkHttpInterceptor(
    private val signer: VicuRequestSigner,
    private val defaultRequireSigningKey: Boolean = false,
    private val onReauthenticateRequired: (() -> Unit)? = null,
) : Interceptor {

    private val coordinator = VicuSigningErrorCoordinator(signer)

    override fun intercept(chain: Interceptor.Chain): Response {
        val rawRequest = chain.request()
        val headerAuthMode = rawRequest.header(INTERNAL_AUTH_MODE_HEADER)
            ?.let { raw -> runCatching { VicuSigningAuthMode.valueOf(raw) }.getOrNull() }
        val tagAuthMode = rawRequest.tag(VicuSigningPolicyTag::class.java)?.authMode
        val authMode = tagAuthMode ?: headerAuthMode ?: if (defaultRequireSigningKey) {
            VicuSigningAuthMode.REQUIRED_APP_SESSION
        } else {
            VicuSigningAuthMode.OPTIONAL_SESSION
        }

        val cleanRequest = if (rawRequest.header(INTERNAL_AUTH_MODE_HEADER) != null) {
            rawRequest.newBuilder().removeHeader(INTERNAL_AUTH_MODE_HEADER).build()
        } else {
            rawRequest
        }

        val signedFirst = applySignature(cleanRequest, authMode)
        val firstResponse = chain.proceed(signedFirst)
        if (firstResponse.isSuccessful) {
            return firstResponse
        }

        val statusCode = firstResponse.code
        if (statusCode != 401 && statusCode != 503) {
            return firstResponse
        }

        val contentType: MediaType? = firstResponse.body.contentType()
        val errorBytes = firstResponse.body.bytes()

        return when (coordinator.handleErrorResponse(statusCode, errorBytes)) {
            is VicuSigningRecoveryAction.RetryWithFreshSignature -> {
                firstResponse.close()
                // Re-sign from the clean original request so timestamp & nonce are recomputed after clock fix.
                val resigned = applySignature(cleanRequest, authMode)
                chain.proceed(resigned)
            }
            is VicuSigningRecoveryAction.Reauthenticate -> {
                onReauthenticateRequired?.invoke()
                firstResponse.newBuilder()
                    .body(errorBytes.toResponseBody(contentType))
                    .build()
            }
            else -> {
                firstResponse.newBuilder()
                    .body(errorBytes.toResponseBody(contentType))
                    .build()
            }
        }
    }

    private fun applySignature(request: Request, authMode: VicuSigningAuthMode): Request =
        when (authMode) {
            VicuSigningAuthMode.PUBLIC_UNSIGNED -> request
            VicuSigningAuthMode.REQUIRED_APP_SESSION -> signer.sign(request)
            VicuSigningAuthMode.OPTIONAL_SESSION -> {
                try {
                    signer.signIfKeyAvailable(request)
                } catch (err: Throwable) {
                    if (VicuRequestSigner.isPermanentSigningKeyLoss(err)) {
                        runCatching { signer.keyStore.clear() }
                        request
                    } else {
                        throw err
                    }
                }
            }
        }

    companion object {
        const val INTERNAL_AUTH_MODE_HEADER = "X-Vicu-Internal-Auth-Mode"
    }
}
