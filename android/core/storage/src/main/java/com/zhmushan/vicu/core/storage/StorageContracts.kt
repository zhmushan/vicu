package com.zhmushan.vicu.core.storage

/**
 * Contract for the P-256 hardware-backed device signing key required by `VICU-SIG-V1`.
 * Concrete Android Keystore implementation lands in Phase 1.
 */
interface DeviceSigningKeyContract {
    /** 65-byte uncompressed X9.63 point (`0x04 || X || Y`). */
    val publicKeyX963: ByteArray

    /** RFC 7638 JWK thumbprint (Base64URL without padding). */
    val keyId: String

    /** Signs payload using ECDSA P-256 / SHA-256 and returns 64-byte raw `r || s`. */
    fun signRawP1363(payload: ByteArray): ByteArray
}

/**
 * Lifecycle manager for session-bound device signing keys.
 */
interface DeviceKeyStoreContract {
    fun loadSigningKey(): DeviceSigningKeyContract?
    fun clear()
}
