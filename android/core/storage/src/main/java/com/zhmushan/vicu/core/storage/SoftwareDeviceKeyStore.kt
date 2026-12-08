package com.zhmushan.vicu.core.storage

import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.util.concurrent.atomic.AtomicReference

/**
 * Pure JVM software P-256 signing key for unit tests and host-side verification.
 */
class SoftwareDeviceSigningKey(
    private val keyPair: KeyPair = generateEcP256KeyPair(),
) : DeviceSigningKeyContract {

    override val publicKeyX963: ByteArray =
        EcP256Codec.ecPublicKeyToX963(keyPair.public as ECPublicKey)

    override val keyId: String = EcP256Codec.jwkThumbprint(publicKeyX963)

    val privateKey: PrivateKey
        get() = keyPair.private

    override fun signRawP1363(payload: ByteArray): ByteArray {
        val signature = Signature.getInstance("SHA256withECDSA")
        signature.initSign(keyPair.private)
        signature.update(payload)
        val der = signature.sign()
        return EcP256Codec.derToRawP1363(der)
    }

    companion object {
        fun generateEcP256KeyPair(): KeyPair {
            val generator = KeyPairGenerator.getInstance("EC")
            generator.initialize(ECGenParameterSpec("secp256r1"))
            return generator.generateKeyPair()
        }
    }
}

/**
 * Thread-safe in-memory [DeviceKeyStoreContract] for JVM unit tests.
 */
class InMemoryDeviceKeyStore(
    initialKey: DeviceSigningKeyContract? = null,
    private val backing: DeviceKeyHardwareBacking = DeviceKeyHardwareBacking.SOFTWARE,
) : DeviceKeyStoreContract {
    private val storedKey = AtomicReference<DeviceSigningKeyContract?>(initialKey)

    override fun generatePendingKey(): PendingDeviceKey {
        val key = SoftwareDeviceSigningKey()
        return PendingDeviceKey(
            key = key,
            onCommit = { storedKey.set(key) },
        )
    }

    override fun loadSigningKey(): DeviceSigningKeyContract? = storedKey.get()

    override fun clear() {
        storedKey.set(null)
    }

    override fun hardwareBacking(): DeviceKeyHardwareBacking = backing
}
