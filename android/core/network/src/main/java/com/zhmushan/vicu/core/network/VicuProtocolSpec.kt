package com.zhmushan.vicu.core.network

import java.security.MessageDigest
import java.util.Base64

/**
 * Wire-format constants matching iOS `Services/Signing/RequestSigner.swift` (`VICU-SIG-V1`).
 */
object VicuSignatureSpec {
    const val SCHEME = "VICU-SIG-V1"

    object Header {
        const val TIMESTAMP = "Vicu-Timestamp"
        const val NONCE = "Vicu-Nonce"
        const val SIGNATURE = "Vicu-Signature"
    }

    const val ALLOWED_CLOCK_SKEW_SECONDS = 5L * 60L
    const val NONCE_BYTE_LENGTH = 18
    const val EMPTY_BODY_DIGEST = "47DEQpj8HBSa-_TImW-5JCeuQeRkm5NMpJWZG3hSuFU"

    fun sha256Base64Url(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
    }
}

/**
 * Canonical endpoints and OAuth callback scheme matching iOS `Services/API/APIPaths.swift`.
 */
object VicuEndpoints {
    const val VICU_SERVER_BASE_URL = "https://api.vicu.trading"
    const val OAUTH_CALLBACK_SCHEME = "vicu"
    const val ALPACA_PAPER_BASE_URL = "https://paper-api.alpaca.markets"
    const val ALPACA_LIVE_BASE_URL = "https://api.alpaca.markets"
    const val ALPACA_DATA_BASE_URL = "https://data.alpaca.markets"
}
