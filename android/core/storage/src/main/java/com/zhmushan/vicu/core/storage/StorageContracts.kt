package com.zhmushan.vicu.core.storage

/**
 * Hardware or software backing level reported for the active device signing key.
 */
enum class DeviceKeyHardwareBacking {
    STRONGBOX,
    TEE,
    SOFTWARE,
}

sealed class DeviceKeyException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class InvalidStoredKey(message: String = "Stored device signing key is unreadable or corrupted.", cause: Throwable? = null) :
        DeviceKeyException(message, cause)

    class MissingSigningKey(message: String = "No active device signing key is available.") :
        DeviceKeyException(message)

    class KeyGenerationFailed(message: String, cause: Throwable? = null) :
        DeviceKeyException(message, cause)
}

/**
 * Contract for the P-256 hardware-backed device signing key required by `VICU-SIG-V1`.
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
 * Freshly generated P-256 key that does not replace the active session key until [commit] is called.
 */
class PendingDeviceKey(
    val key: DeviceSigningKeyContract,
    private val onCommit: () -> Unit,
    private val onDiscard: () -> Unit = {},
) {
    val publicKeyX963: ByteArray
        get() = key.publicKeyX963

    val keyId: String
        get() = key.keyId

    fun commit() {
        onCommit()
    }

    fun discard() {
        onDiscard()
    }
}

/**
 * Lifecycle manager for session-bound device signing keys (`VICU-SIG-V1` section 3).
 */
interface DeviceKeyStoreContract {
    fun generatePendingKey(): PendingDeviceKey
    fun loadSigningKey(): DeviceSigningKeyContract?
    fun clear()
    fun hardwareBacking(): DeviceKeyHardwareBacking = DeviceKeyHardwareBacking.SOFTWARE
}
