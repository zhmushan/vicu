package com.zhmushan.vicu.core.storage

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.ProviderException
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.util.UUID

/**
 * Production Android Keystore ECDSA P-256 signing key lifecycle manager (`VICU-SIG-V1` §3).
 *
 * - Prefers TEE hardware Keystore by default to avoid OEM StrongBox fragmentation (`preferStrongBox = false`),
 *   while supporting StrongBox as an optional enhancement (`preferStrongBox = true`) with automatic TEE fallback.
 * - Pending keys use distinct aliases (`vicu_sig_p256_<uuid>`) so failed logins never overwrite an active key.
 * - Normalizes Android Keystore ASN.1 DER signatures to exact 64-byte raw `r || s`.
 */
class AndroidKeystoreDeviceKeyStore(
    context: Context,
    private val preferStrongBox: Boolean = false,
) : DeviceKeyStoreContract {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    override fun generatePendingKey(): PendingDeviceKey {
        val alias = "$KEY_ALIAS_PREFIX${UUID.randomUUID()}"
        val (keyPair, backing) = generateKeyPairInAndroidKeystore(alias)
        val signingKey = AndroidKeystoreSigningKey(
            alias = alias,
            privateKey = keyPair.private,
            publicKey = keyPair.public as ECPublicKey,
            backing = backing,
        )

        return PendingDeviceKey(
            key = signingKey,
            onCommit = {
                synchronized(lock) {
                    val previousAlias = prefs.getString(KEY_ACTIVE_ALIAS, null)
                    prefs.edit()
                        .putString(KEY_ACTIVE_ALIAS, alias)
                        .putString(KEY_ACTIVE_BACKING, backing.name)
                        .apply()
                    if (previousAlias != null && previousAlias != alias) {
                        deleteKeystoreAliasQuietly(previousAlias)
                    }
                    cleanupOrphanAliases(activeAlias = alias)
                }
            },
            onDiscard = {
                deleteKeystoreAliasQuietly(alias)
            },
        )
    }

    override fun loadSigningKey(): DeviceSigningKeyContract? = synchronized(lock) {
        val activeAlias = prefs.getString(KEY_ACTIVE_ALIAS, null)?.takeIf { it.isNotBlank() }
            ?: return@synchronized null

        try {
            val ks = loadKeyStore()
            val entry = ks.getEntry(activeAlias, null) as? KeyStore.PrivateKeyEntry
                ?: throw DeviceKeyException.InvalidStoredKey("Key entry missing for alias $activeAlias")
            val ecPub = entry.certificate.publicKey as? ECPublicKey
                ?: throw DeviceKeyException.InvalidStoredKey("Public key is not EC P-256")
            val backing = resolveKeyBacking(entry.privateKey)
            AndroidKeystoreSigningKey(
                alias = activeAlias,
                privateKey = entry.privateKey,
                publicKey = ecPub,
                backing = backing,
            )
        } catch (err: DeviceKeyException) {
            throw err
        } catch (err: Throwable) {
            throw DeviceKeyException.InvalidStoredKey("Failed to load Android Keystore signing key.", err)
        }
    }

    override fun clear() = synchronized(lock) {
        val activeAlias = prefs.getString(KEY_ACTIVE_ALIAS, null)
        prefs.edit()
            .remove(KEY_ACTIVE_ALIAS)
            .remove(KEY_ACTIVE_BACKING)
            .apply()
        if (!activeAlias.isNullOrBlank()) {
            deleteKeystoreAliasQuietly(activeAlias)
        }
        cleanupOrphanAliases(activeAlias = null)
    }

    override fun hardwareBacking(): DeviceKeyHardwareBacking = synchronized(lock) {
        val active = runCatching { loadSigningKey() as? AndroidKeystoreSigningKey }.getOrNull()
        if (active != null) return@synchronized active.backing
        val saved = prefs.getString(KEY_ACTIVE_BACKING, null)
        saved?.let { raw -> runCatching { DeviceKeyHardwareBacking.valueOf(raw) }.getOrNull() }
            ?: if (hasStrongBoxFeature() && preferStrongBox) {
                DeviceKeyHardwareBacking.STRONGBOX
            } else {
                DeviceKeyHardwareBacking.TEE
            }
    }

    private fun generateKeyPairInAndroidKeystore(alias: String): Pair<KeyPair, DeviceKeyHardwareBacking> {
        if (preferStrongBox && hasStrongBoxFeature() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                val strongBoxPair = generateKeyPairInternal(alias = alias, useStrongBox = true)
                return strongBoxPair to resolveKeyBacking(strongBoxPair.private)
            } catch (err: StrongBoxUnavailableException) {
                deleteKeystoreAliasQuietly(alias)
            } catch (err: ProviderException) {
                deleteKeystoreAliasQuietly(alias)
            } catch (err: GeneralSecurityException) {
                deleteKeystoreAliasQuietly(alias)
            }
        }

        return try {
            val teePair = generateKeyPairInternal(alias = alias, useStrongBox = false)
            teePair to resolveKeyBacking(teePair.private)
        } catch (err: Throwable) {
            deleteKeystoreAliasQuietly(alias)
            throw DeviceKeyException.KeyGenerationFailed("Unable to generate P-256 key in Android Keystore.", err)
        }
    }

    private fun generateKeyPairInternal(alias: String, useStrongBox: Boolean): KeyPair {
        val specBuilder = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_SIGN,
        )
            .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
            .setDigests(KeyProperties.DIGEST_SHA256)

        if (useStrongBox && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            specBuilder.setIsStrongBoxBacked(true)
        }

        val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, ANDROID_KEYSTORE)
        generator.initialize(specBuilder.build())
        return generator.generateKeyPair()
    }

    private fun hasStrongBoxFeature(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE)

    private fun resolveKeyBacking(privateKey: PrivateKey): DeviceKeyHardwareBacking = runCatching {
        val factory = KeyFactory.getInstance(privateKey.algorithm, ANDROID_KEYSTORE)
        val info = factory.getKeySpec(privateKey, KeyInfo::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            when (info.securityLevel) {
                KeyProperties.SECURITY_LEVEL_STRONGBOX -> DeviceKeyHardwareBacking.STRONGBOX
                KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT -> DeviceKeyHardwareBacking.TEE
                else -> DeviceKeyHardwareBacking.SOFTWARE
            }
        } else {
            @Suppress("DEPRECATION")
            if (info.isInsideSecureHardware) DeviceKeyHardwareBacking.TEE else DeviceKeyHardwareBacking.SOFTWARE
        }
    }.getOrDefault(DeviceKeyHardwareBacking.TEE)

    private fun loadKeyStore(): KeyStore =
        KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    private fun deleteKeystoreAliasQuietly(alias: String) {
        runCatching {
            val ks = loadKeyStore()
            if (ks.containsAlias(alias)) {
                ks.deleteEntry(alias)
            }
        }
    }

    private fun cleanupOrphanAliases(activeAlias: String?) {
        runCatching {
            val ks = loadKeyStore()
            val aliases = ks.aliases()
            while (aliases.hasMoreElements()) {
                val candidate = aliases.nextElement()
                if (candidate.startsWith(KEY_ALIAS_PREFIX) && candidate != activeAlias) {
                    ks.deleteEntry(candidate)
                }
            }
        }
    }

    private class AndroidKeystoreSigningKey(
        @Suppress("unused") val alias: String,
        private val privateKey: PrivateKey,
        publicKey: ECPublicKey,
        val backing: DeviceKeyHardwareBacking,
    ) : DeviceSigningKeyContract {
        override val publicKeyX963: ByteArray = EcP256Codec.ecPublicKeyToX963(publicKey)
        override val keyId: String = EcP256Codec.jwkThumbprint(publicKeyX963)

        override fun signRawP1363(payload: ByteArray): ByteArray {
            val signature = Signature.getInstance("SHA256withECDSA")
            signature.initSign(privateKey)
            signature.update(payload)
            val der = signature.sign()
            return EcP256Codec.derToRawP1363(der)
        }
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val PREFS_NAME = "vicu_device_key_meta"
        private const val KEY_ACTIVE_ALIAS = "active_alias"
        private const val KEY_ACTIVE_BACKING = "active_backing"
        private const val KEY_ALIAS_PREFIX = "vicu_sig_p256_"
    }
}
