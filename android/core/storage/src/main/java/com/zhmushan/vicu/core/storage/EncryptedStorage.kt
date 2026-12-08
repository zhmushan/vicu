package com.zhmushan.vicu.core.storage

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.zhmushan.vicu.core.model.AlpacaCredentials
import com.zhmushan.vicu.core.model.AppAppearanceMode
import com.zhmushan.vicu.core.model.AppLanguage
import com.zhmushan.vicu.core.model.MarketDataSourcePreference
import com.zhmushan.vicu.core.model.TradeEnvironment
import com.zhmushan.vicu.core.model.VicuSession
import com.zhmushan.vicu.core.model.WatchlistChangeDisplay
import com.zhmushan.vicu.core.model.WatchlistSortOrder
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

interface BlobCipher {
    fun encrypt(plaintext: ByteArray): ByteArray
    fun decrypt(ciphertext: ByteArray): ByteArray
}

/**
 * Hardware-backed AES-256-GCM cipher using an Android Keystore master key.
 * Envelope format: `[0x01, ivLength(12)] + iv + ciphertext_with_128bit_gcm_tag`.
 */
class KeystoreAesGcmCipher(
    private val keyAlias: String = DEFAULT_KEY_ALIAS,
) : BlobCipher {
    private val lock = Any()

    override fun encrypt(plaintext: ByteArray): ByteArray = synchronized(lock) {
        val secretKey = getOrCreateSecretKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plaintext)
        encodeEnvelope(iv, encrypted)
    }

    override fun decrypt(ciphertext: ByteArray): ByteArray = synchronized(lock) {
        val (iv, payload) = decodeEnvelope(ciphertext)
        val secretKey = getOrCreateSecretKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.doFinal(payload)
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getEntry(keyAlias, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return existing.secretKey

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val DEFAULT_KEY_ALIAS = "vicu_aes256_gcm_master_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val ENVELOPE_VERSION: Byte = 0x01

        internal fun encodeEnvelope(iv: ByteArray, encrypted: ByteArray): ByteArray {
            require(iv.size in 1..64) { "Invalid GCM IV length: ${iv.size}" }
            val out = ByteArray(2 + iv.size + encrypted.size)
            out[0] = ENVELOPE_VERSION
            out[1] = iv.size.toByte()
            System.arraycopy(iv, 0, out, 2, iv.size)
            System.arraycopy(encrypted, 0, out, 2 + iv.size, encrypted.size)
            return out
        }

        internal fun decodeEnvelope(envelope: ByteArray): Pair<ByteArray, ByteArray> {
            require(envelope.size > 3 && envelope[0] == ENVELOPE_VERSION) {
                "Corrupted encrypted blob envelope."
            }
            val ivLen = envelope[1].toInt() and 0xFF
            require(ivLen in 1..64 && envelope.size > 2 + ivLen) {
                "Corrupted encrypted blob IV length."
            }
            val iv = envelope.copyOfRange(2, 2 + ivLen)
            val payload = envelope.copyOfRange(2 + ivLen, envelope.size)
            return iv to payload
        }
    }
}

/**
 * Pure JVM AES-256-GCM cipher for unit testing encrypted stores without Android Keystore.
 */
class SoftwareAesGcmCipher(
    keyBytes: ByteArray = ByteArray(32).also { SecureRandom().nextBytes(it) },
) : BlobCipher {
    private val secretKey = SecretKeySpec(keyBytes, "AES")
    private val random = SecureRandom()

    override fun encrypt(plaintext: ByteArray): ByteArray {
        val iv = ByteArray(12).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
        val encrypted = cipher.doFinal(plaintext)
        return KeystoreAesGcmCipher.encodeEnvelope(iv, encrypted)
    }

    override fun decrypt(ciphertext: ByteArray): ByteArray {
        val (iv, payload) = KeystoreAesGcmCipher.decodeEnvelope(ciphertext)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
        return cipher.doFinal(payload)
    }
}

interface EncryptedBlobStorage {
    fun putString(key: String, value: String)
    fun getString(key: String): String?
    fun remove(key: String)
    fun clearAll()
}

class SharedPrefsEncryptedBlobStorage(
    context: Context,
    prefsName: String,
    private val cipher: BlobCipher = KeystoreAesGcmCipher(),
) : EncryptedBlobStorage {
    private val prefs = context.applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    override fun putString(key: String, value: String) {
        val encrypted = cipher.encrypt(value.toByteArray(Charsets.UTF_8))
        val encoded = Base64.getEncoder().encodeToString(encrypted)
        prefs.edit().putString(key, encoded).apply()
    }

    override fun getString(key: String): String? {
        val encoded = prefs.getString(key, null) ?: return null
        return runCatching {
            val bytes = Base64.getDecoder().decode(encoded)
            String(cipher.decrypt(bytes), Charsets.UTF_8)
        }.getOrNull()
    }

    override fun remove(key: String) {
        prefs.edit().remove(key).apply()
    }

    override fun clearAll() {
        prefs.edit().clear().apply()
    }
}

class InMemoryEncryptedBlobStorage(
    private val cipher: BlobCipher = SoftwareAesGcmCipher(),
) : EncryptedBlobStorage {
    private val map = ConcurrentHashMap<String, ByteArray>()

    override fun putString(key: String, value: String) {
        map[key] = cipher.encrypt(value.toByteArray(Charsets.UTF_8))
    }

    override fun getString(key: String): String? {
        val bytes = map[key] ?: return null
        return runCatching {
            String(cipher.decrypt(bytes), Charsets.UTF_8)
        }.getOrNull()
    }

    override fun remove(key: String) {
        map.remove(key)
    }

    override fun clearAll() {
        map.clear()
    }
}

interface CredentialStore {
    fun save(credentials: AlpacaCredentials)
    fun load(environment: TradeEnvironment): AlpacaCredentials?
    fun delete(environment: TradeEnvironment)
    fun clearAll()
    fun hasCredentials(environment: TradeEnvironment): Boolean = load(environment) != null
}

class EncryptedCredentialStore(
    private val storage: EncryptedBlobStorage,
    private val json: Json = DefaultStorageJson,
) : CredentialStore {

    constructor(context: Context, cipher: BlobCipher = KeystoreAesGcmCipher()) : this(
        storage = SharedPrefsEncryptedBlobStorage(
            context = context,
            prefsName = "vicu_encrypted_credentials",
            cipher = cipher,
        ),
    )

    override fun save(credentials: AlpacaCredentials) {
        val normalized = credentials.copy(
            keyId = credentials.keyId.trim(),
            secretKey = credentials.secretKey.trim(),
        )
        storage.putString(keyFor(normalized.environment), json.encodeToString(normalized))
    }

    override fun load(environment: TradeEnvironment): AlpacaCredentials? {
        val raw = storage.getString(keyFor(environment)) ?: return null
        return runCatching { json.decodeFromString<AlpacaCredentials>(raw) }.getOrNull()
    }

    override fun delete(environment: TradeEnvironment) {
        storage.remove(keyFor(environment))
    }

    override fun clearAll() {
        TradeEnvironment.entries.forEach { delete(it) }
    }

    private fun keyFor(env: TradeEnvironment): String = "alpaca_credentials_${env.rawValue}"
}

class InMemoryCredentialStore(
    initial: List<AlpacaCredentials> = emptyList(),
) : CredentialStore {
    private val map = ConcurrentHashMap<TradeEnvironment, AlpacaCredentials>().apply {
        initial.forEach { put(it.environment, it) }
    }

    override fun save(credentials: AlpacaCredentials) {
        map[credentials.environment] = credentials
    }

    override fun load(environment: TradeEnvironment): AlpacaCredentials? = map[environment]

    override fun delete(environment: TradeEnvironment) {
        map.remove(environment)
    }

    override fun clearAll() {
        map.clear()
    }
}

interface VicuSessionStore {
    fun save(session: VicuSession)
    fun load(): VicuSession?
    fun clear()
}

class EncryptedVicuSessionStore(
    private val storage: EncryptedBlobStorage,
    private val json: Json = DefaultStorageJson,
) : VicuSessionStore {

    constructor(context: Context, cipher: BlobCipher = KeystoreAesGcmCipher()) : this(
        storage = SharedPrefsEncryptedBlobStorage(
            context = context,
            prefsName = "vicu_encrypted_session",
            cipher = cipher,
        ),
    )

    override fun save(session: VicuSession) {
        storage.putString(SESSION_KEY, json.encodeToString(session))
    }

    override fun load(): VicuSession? {
        val raw = storage.getString(SESSION_KEY) ?: return null
        return runCatching { json.decodeFromString<VicuSession>(raw) }.getOrNull()
    }

    override fun clear() {
        storage.remove(SESSION_KEY)
    }

    private companion object {
        const val SESSION_KEY = "vicu_session_v1"
    }
}

class InMemoryVicuSessionStore(
    initialSession: VicuSession? = null,
) : VicuSessionStore {
    private val ref = AtomicReference<VicuSession?>(initialSession)

    override fun save(session: VicuSession) {
        ref.set(session)
    }

    override fun load(): VicuSession? = ref.get()

    override fun clear() {
        ref.set(null)
    }
}

class AppPreferencesStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("vicu_app_prefs", Context.MODE_PRIVATE)

    var appearanceMode: AppAppearanceMode
        get() = AppAppearanceMode.fromRaw(prefs.getString(KEY_APPEARANCE, null))
        set(value) = prefs.edit().putString(KEY_APPEARANCE, value.rawValue).apply()

    var appLanguage: AppLanguage
        get() = AppLanguage.fromRaw(prefs.getString(KEY_LANGUAGE, null))
        set(value) = prefs.edit().putString(KEY_LANGUAGE, value.rawValue).apply()

    var tradeEnvironment: TradeEnvironment
        get() = TradeEnvironment.fromRaw(prefs.getString(KEY_ENV, null)) ?: TradeEnvironment.PAPER
        set(value) = prefs.edit().putString(KEY_ENV, value.rawValue).apply()

    var marketDataSourcePreference: MarketDataSourcePreference
        get() {
            val raw = prefs.getString(KEY_MARKET_DATA_SOURCE, null)
            return MarketDataSourcePreference.entries.firstOrNull { it.rawValue == raw }
                ?: MarketDataSourcePreference.AUTO
        }
        set(value) = prefs.edit().putString(KEY_MARKET_DATA_SOURCE, value.rawValue).apply()

    var isDemoPreviewEnabled: Boolean
        get() = prefs.getBoolean(KEY_DEMO_MODE, false)
        set(value) = prefs.edit().putBoolean(KEY_DEMO_MODE, value).apply()

    var allowsFractionalShares: Boolean
        get() = prefs.getBoolean(KEY_ALLOWS_FRACTIONAL_SHARES, true)
        set(value) = prefs.edit().putBoolean(KEY_ALLOWS_FRACTIONAL_SHARES, value).apply()

    var hideAmounts: Boolean
        get() = prefs.getBoolean(KEY_HIDE_AMOUNTS, false)
        set(value) = prefs.edit().putBoolean(KEY_HIDE_AMOUNTS, value).apply()

    var showsChartTradeMarkers: Boolean
        get() = prefs.getBoolean(KEY_SHOWS_CHART_TRADE_MARKERS, true)
        set(value) = prefs.edit().putBoolean(KEY_SHOWS_CHART_TRADE_MARKERS, value).apply()

    var notificationPreferencesJson: String?
        get() = prefs.getString(KEY_NOTIFICATION_PREFS_JSON, null)?.takeIf { it.isNotBlank() }
        set(value) = prefs.edit().putString(KEY_NOTIFICATION_PREFS_JSON, value).apply()

    var liveActivitySettingsJson: String?
        get() = prefs.getString(KEY_LIVE_ACTIVITY_SETTINGS_JSON, null)?.takeIf { it.isNotBlank() }
        set(value) = prefs.edit().putString(KEY_LIVE_ACTIVITY_SETTINGS_JSON, value).apply()

    fun getPreferredIdentityId(env: TradeEnvironment): String? =
        prefs.getString("preferred_identity_${env.rawValue}", null)?.takeIf { it.isNotBlank() }

    fun setPreferredIdentityId(env: TradeEnvironment, identityId: String?) {
        prefs.edit().putString("preferred_identity_${env.rawValue}", identityId).apply()
    }

    fun getLocalAlpacaAccountId(env: TradeEnvironment): String? =
        prefs.getString("local_alpaca_account_id_${env.rawValue}", null)?.takeIf { it.isNotBlank() }

    fun setLocalAlpacaAccountId(env: TradeEnvironment, accountId: String?) {
        prefs.edit().putString("local_alpaca_account_id_${env.rawValue}", accountId).apply()
    }

    fun clearAccountBindings() {
        prefs.edit()
            .remove("preferred_identity_${TradeEnvironment.PAPER.rawValue}")
            .remove("preferred_identity_${TradeEnvironment.LIVE.rawValue}")
            .remove("local_alpaca_account_id_${TradeEnvironment.PAPER.rawValue}")
            .remove("local_alpaca_account_id_${TradeEnvironment.LIVE.rawValue}")
            .putBoolean(KEY_DEMO_MODE, false)
            .apply()
    }

    var watchlistSortOrder: WatchlistSortOrder
        get() {
            val raw = prefs.getString(KEY_WATCHLIST_SORT, null)
            return WatchlistSortOrder.entries.firstOrNull { it.name == raw } ?: WatchlistSortOrder.CUSTOM
        }
        set(value) = prefs.edit().putString(KEY_WATCHLIST_SORT, value.name).apply()

    var watchlistChangeDisplay: WatchlistChangeDisplay
        get() {
            val raw = prefs.getString(KEY_WATCHLIST_CHANGE_DISPLAY, null)
            return WatchlistChangeDisplay.entries.firstOrNull { it.name == raw }
                ?: WatchlistChangeDisplay.PERCENT
        }
        set(value) = prefs.edit().putString(KEY_WATCHLIST_CHANGE_DISPLAY, value.name).apply()

    var marketsSegmentRaw: String
        get() = prefs.getString(KEY_MARKETS_SEGMENT, "discover") ?: "discover"
        set(value) = prefs.edit().putString(KEY_MARKETS_SEGMENT, value).apply()

    fun getRecentSearchSymbols(scopeKey: String): List<String> {
        val raw = prefs.getString(recentSearchKey(scopeKey), null) ?: return emptyList()
        return raw.split(',')
            .map { it.trim().uppercase() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(MAX_RECENT_SEARCHES)
    }

    fun addRecentSearchSymbol(scopeKey: String, symbol: String): List<String> {
        val normalized = symbol.trim().uppercase()
        if (normalized.isEmpty()) return getRecentSearchSymbols(scopeKey)
        val updated = (listOf(normalized) + getRecentSearchSymbols(scopeKey).filterNot { it == normalized })
            .take(MAX_RECENT_SEARCHES)
        prefs.edit().putString(recentSearchKey(scopeKey), updated.joinToString(",")).apply()
        return updated
    }

    fun clearRecentSearchSymbols(scopeKey: String) {
        prefs.edit().remove(recentSearchKey(scopeKey)).apply()
    }

    private fun recentSearchKey(scopeKey: String): String = "recent_search_${scopeKey.trim().lowercase()}"

    private companion object {
        const val KEY_APPEARANCE = "appearance_mode"
        const val KEY_LANGUAGE = "app_language"
        const val KEY_ENV = "trade_environment"
        const val KEY_MARKET_DATA_SOURCE = "market_data_source"
        const val KEY_DEMO_MODE = "demo_mode"
        const val KEY_ALLOWS_FRACTIONAL_SHARES = "allows_fractional_shares"
        const val KEY_HIDE_AMOUNTS = "hide_amounts"
        const val KEY_SHOWS_CHART_TRADE_MARKERS = "shows_chart_trade_markers"
        const val KEY_NOTIFICATION_PREFS_JSON = "notification_preferences_json"
        const val KEY_LIVE_ACTIVITY_SETTINGS_JSON = "live_activity_settings_json"
        const val KEY_WATCHLIST_SORT = "watchlist_sort_order"
        const val KEY_WATCHLIST_CHANGE_DISPLAY = "watchlist_change_display"
        const val KEY_MARKETS_SEGMENT = "markets_segment"
        const val MAX_RECENT_SEARCHES = 10
    }
}

internal val DefaultStorageJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}
