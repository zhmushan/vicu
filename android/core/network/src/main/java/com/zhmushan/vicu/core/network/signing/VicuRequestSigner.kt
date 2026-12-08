package com.zhmushan.vicu.core.network.signing

import com.zhmushan.vicu.core.network.VicuSignatureSpec
import com.zhmushan.vicu.core.storage.DeviceKeyException
import com.zhmushan.vicu.core.storage.DeviceKeyStoreContract
import com.zhmushan.vicu.core.storage.DeviceSigningKeyContract
import okhttp3.HttpUrl
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.Buffer
import java.security.SecureRandom
import java.util.Base64

data class VicuCanonicalRequestInput(
    val method: String,
    val target: String,
    val body: ByteArray = ByteArray(0),
    val accessToken: String? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is VicuCanonicalRequestInput) return false
        return method == other.method &&
            target == other.target &&
            body.contentEquals(other.body) &&
            accessToken == other.accessToken
    }

    override fun hashCode(): Int {
        var result = method.hashCode()
        result = 31 * result + target.hashCode()
        result = 31 * result + body.contentHashCode()
        result = 31 * result + (accessToken?.hashCode() ?: 0)
        return result
    }
}

data class VicuSignatureHeaders(
    val timestamp: String,
    val nonce: String,
    val signature: String,
) {
    fun apply(builder: Request.Builder): Request.Builder = builder
        .header(VicuSignatureSpec.Header.TIMESTAMP, timestamp)
        .header(VicuSignatureSpec.Header.NONCE, nonce)
        .header(VicuSignatureSpec.Header.SIGNATURE, signature)
}

sealed class VicuRequestSigningException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class InvalidUrl : VicuRequestSigningException("Cannot sign request without a valid URL.")
    class MissingSigningKey : VicuRequestSigningException("Cannot sign request because no device signing key is available.")
}

/**
 * 1:1 port of iOS `Services/Signing/RequestSigner.swift` (`VICU-SIG-V1`).
 */
class VicuRequestSigner(
    val keyStore: DeviceKeyStoreContract,
    val clock: VicuSigningClock = VicuSigningClock(),
    private val nonceGenerator: () -> String = { generateNonce() },
) {
    fun signatureHeaders(input: VicuCanonicalRequestInput): VicuSignatureHeaders {
        val key = keyStore.loadSigningKey() ?: throw VicuRequestSigningException.MissingSigningKey()
        return signatureHeaders(input, key)
    }

    fun signatureHeaders(
        input: VicuCanonicalRequestInput,
        key: DeviceSigningKeyContract,
    ): VicuSignatureHeaders {
        val timestamp = clock.signingTimestampSeconds().toString()
        val nonce = nonceGenerator()
        val canonical = canonicalRequest(input, timestamp = timestamp, nonce = nonce)
        val rawSignature = key.signRawP1363(canonical.toByteArray(Charsets.UTF_8))
        val signatureB64Url = Base64.getUrlEncoder().withoutPadding().encodeToString(rawSignature)
        return VicuSignatureHeaders(
            timestamp = timestamp,
            nonce = nonce,
            signature = signatureB64Url,
        )
    }

    fun sign(request: Request): Request {
        val key = keyStore.loadSigningKey() ?: throw VicuRequestSigningException.MissingSigningKey()
        return sign(request, key)
    }

    fun signIfKeyAvailable(request: Request): Request {
        val key = keyStore.loadSigningKey() ?: return request
        return sign(request, key)
    }

    fun sign(request: Request, key: DeviceSigningKeyContract): Request {
        val target = requestTarget(request.url)
        val originalBody = request.body
        val bodyBytes = if (originalBody != null) {
            val buffer = Buffer()
            originalBody.writeTo(buffer)
            buffer.readByteArray()
        } else {
            ByteArray(0)
        }

        val input = VicuCanonicalRequestInput(
            method = request.method,
            target = target,
            body = bodyBytes,
            accessToken = extractBearerToken(request.header("Authorization")),
        )
        val headers = signatureHeaders(input, key)

        val rebuiltBuilder = request.newBuilder()
        if (originalBody != null) {
            // Re-materialize exact signed bytes so wire payload and digest are guaranteed byte-identical.
            rebuiltBuilder.method(request.method, bodyBytes.toRequestBody(originalBody.contentType()))
        }
        headers.apply(rebuiltBuilder)
        return rebuiltBuilder.build()
    }

    companion object {
        private const val MIN_NONCE_LENGTH = 16
        private const val MAX_NONCE_LENGTH = 64
        private val secureRandom = SecureRandom()

        fun canonicalRequest(
            input: VicuCanonicalRequestInput,
            timestamp: String,
            nonce: String,
        ): String {
            val bodyDigest = VicuSignatureSpec.sha256Base64Url(input.body)
            val tokenDigest = if (!input.accessToken.isNullOrEmpty()) {
                VicuSignatureSpec.sha256Base64Url(input.accessToken.toByteArray(Charsets.UTF_8))
            } else {
                ""
            }
            return listOf(
                VicuSignatureSpec.SCHEME,
                input.method.uppercase(),
                input.target,
                timestamp,
                nonce,
                bodyDigest,
                tokenDigest,
            ).joinToString(separator = "\n")
        }

        fun canonicalRequestDigest(
            input: VicuCanonicalRequestInput,
            timestamp: String,
            nonce: String,
        ): String {
            val message = canonicalRequest(input, timestamp, nonce)
            return VicuSignatureSpec.sha256Base64Url(message.toByteArray(Charsets.UTF_8))
        }

        fun requestTarget(url: HttpUrl): String {
            val path = url.encodedPath.ifEmpty { "/" }
            val query = url.encodedQuery
            return if (!query.isNullOrEmpty()) "$path?$query" else path
        }

        fun extractBearerToken(authorizationHeader: String?): String? {
            if (authorizationHeader == null || !authorizationHeader.startsWith("Bearer ")) {
                return null
            }
            val token = authorizationHeader.removePrefix("Bearer ")
            return token.ifEmpty { null }
        }

        fun generateNonce(): String {
            val bytes = ByteArray(VicuSignatureSpec.NONCE_BYTE_LENGTH)
            secureRandom.nextBytes(bytes)
            return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        }

        fun isValidNonce(nonce: String): Boolean {
            if (nonce.length !in MIN_NONCE_LENGTH..MAX_NONCE_LENGTH) return false
            return nonce.all { ch ->
                ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' || ch == '-' || ch == '_'
            }
        }

        fun isPermanentSigningKeyLoss(err: Throwable): Boolean =
            err is VicuRequestSigningException.MissingSigningKey ||
                err is DeviceKeyException.MissingSigningKey ||
                err is DeviceKeyException.InvalidStoredKey
    }
}
