package com.zhmushan.vicu

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import com.zhmushan.vicu.core.model.WatchlistChangeDisplay
import com.zhmushan.vicu.core.model.WatchlistSortOrder
import com.zhmushan.vicu.core.network.VicuEndpoints
import com.zhmushan.vicu.core.network.alpaca.AlpacaActivityStreamClient
import com.zhmushan.vicu.core.network.alpaca.AlpacaClient
import com.zhmushan.vicu.core.network.alpaca.AlpacaService
import com.zhmushan.vicu.core.network.alpaca.AlpacaStockStreamClient
import com.zhmushan.vicu.core.network.broker.AssetDetailGateway
import com.zhmushan.vicu.core.network.broker.BrokerGateway
import com.zhmushan.vicu.core.network.broker.DefaultAssetDetailGateway
import com.zhmushan.vicu.core.network.broker.DefaultMarketsGateway
import com.zhmushan.vicu.core.network.broker.DefaultOptionsGateway
import com.zhmushan.vicu.core.network.broker.MarketIntelligenceRepository
import com.zhmushan.vicu.core.network.broker.MarketsGateway
import com.zhmushan.vicu.core.network.broker.OptionsGateway
import com.zhmushan.vicu.core.network.broker.RealtimeEventCoordinator
import com.zhmushan.vicu.core.network.broker.RoutingBrokerGateway
import com.zhmushan.vicu.core.network.broker.RoutingWatchlistsGateway
import com.zhmushan.vicu.core.network.broker.WatchlistsGateway
import com.zhmushan.vicu.core.network.signing.VicuRequestSigner
import com.zhmushan.vicu.core.network.signing.VicuSigningClock
import com.zhmushan.vicu.core.network.vicuserver.VicuAuthClient
import com.zhmushan.vicu.core.network.vicuserver.VicuAuthService
import com.zhmushan.vicu.core.network.vicuserver.VicuCompanyClient
import com.zhmushan.vicu.core.network.vicuserver.VicuCompanyService
import com.zhmushan.vicu.core.network.vicuserver.VicuMarketClient
import com.zhmushan.vicu.core.network.vicuserver.VicuMarketIntelligenceClient
import com.zhmushan.vicu.core.network.vicuserver.VicuMarketIntelligenceService
import com.zhmushan.vicu.core.network.vicuserver.VicuMarketService
import com.zhmushan.vicu.core.network.vicuserver.VicuMarketStreamClient
import com.zhmushan.vicu.core.network.vicuserver.VicuServerClient
import com.zhmushan.vicu.core.network.vicuserver.VicuSessionCoordinator
import com.zhmushan.vicu.core.network.vicuserver.VicuThemeClient
import com.zhmushan.vicu.core.network.vicuserver.VicuThemeService
import com.zhmushan.vicu.core.network.vicuserver.VicuTradingClient
import com.zhmushan.vicu.core.network.vicuserver.VicuTradingService
import com.zhmushan.vicu.core.storage.AndroidKeystoreDeviceKeyStore
import com.zhmushan.vicu.core.storage.AppPreferencesStore
import com.zhmushan.vicu.core.storage.CredentialStore
import com.zhmushan.vicu.core.storage.DeviceKeyStoreContract
import com.zhmushan.vicu.core.storage.EncryptedCredentialStore
import com.zhmushan.vicu.core.storage.EncryptedVicuSessionStore
import com.zhmushan.vicu.core.storage.KeystoreAesGcmCipher
import com.zhmushan.vicu.core.storage.VicuSessionStore
import com.zhmushan.vicu.core.storage.cache.MarketCacheStore
import com.zhmushan.vicu.core.storage.cache.OptionDataCacheStore
import com.zhmushan.vicu.core.storage.cache.PortfolioCacheStore
import com.zhmushan.vicu.core.storage.cache.VicuCacheStores
import com.zhmushan.vicu.core.storage.cache.WatchlistCacheStore
import com.zhmushan.vicu.feature.notifications.AndroidOrderNotificationManager
import com.zhmushan.vicu.feature.share.SharePosterExporter

class VicuAppContainer(context: Context) {
    private val appContext = context.applicationContext

    val preferencesStore: AppPreferencesStore = AppPreferencesStore(appContext)
    val deviceKeyStore: DeviceKeyStoreContract = AndroidKeystoreDeviceKeyStore(
        context = appContext,
        preferStrongBox = false, // TEE hardware priority matching OEM compatibility rule
    )
    private val aesCipher = KeystoreAesGcmCipher()
    val credentialStore: CredentialStore = EncryptedCredentialStore(appContext, aesCipher)
    val sessionStore: VicuSessionStore = EncryptedVicuSessionStore(appContext, aesCipher)

    // Single shared Room WAL database instance across portfolio, market, theme, and watchlist caches.
    private val cacheStores: VicuCacheStores = VicuCacheStores.create(appContext)
    val portfolioCacheStore: PortfolioCacheStore = cacheStores.portfolio
    val marketCacheStore: MarketCacheStore = cacheStores.market
    val watchlistCacheStore: WatchlistCacheStore = cacheStores.watchlists
    val optionCacheStore: OptionDataCacheStore = cacheStores.options

    val signingClock: VicuSigningClock = VicuSigningClock()
    val requestSigner: VicuRequestSigner = VicuRequestSigner(
        keyStore = deviceKeyStore,
        clock = signingClock,
    )

    private fun currentAcceptLanguage(): String =
        preferencesStore.appLanguage.languageTag ?: "en-US"

    val sessionCoordinator: VicuSessionCoordinator = VicuSessionCoordinator(
        sessionStore = sessionStore,
        signer = requestSigner,
        baseUrl = VicuEndpoints.VICU_SERVER_BASE_URL,
        acceptLanguageProvider = ::currentAcceptLanguage,
    )

    val serverClient: VicuServerClient = VicuServerClient(
        baseUrl = VicuEndpoints.VICU_SERVER_BASE_URL,
        signer = requestSigner,
        sessionCoordinator = sessionCoordinator,
        acceptLanguageProvider = ::currentAcceptLanguage,
    )

    val authClient: VicuAuthService = VicuAuthClient(
        serverClient = serverClient,
        keyStore = deviceKeyStore,
        sessionCoordinator = sessionCoordinator,
    )

    val tradingClient: VicuTradingService = VicuTradingClient(
        serverClient = serverClient,
        sessionCoordinator = sessionCoordinator,
    )

    val marketClient: VicuMarketService = VicuMarketClient(serverClient)
    val companyClient: VicuCompanyService = VicuCompanyClient(serverClient)
    val marketIntelligenceClient: VicuMarketIntelligenceService = VicuMarketIntelligenceClient(serverClient)
    val themeClient: VicuThemeService = VicuThemeClient(serverClient)

    val alpacaClient: AlpacaService = AlpacaClient()

    val vicuMarketStreamClient: VicuMarketStreamClient = VicuMarketStreamClient(serverClient)
    val alpacaStockStreamClient: AlpacaStockStreamClient = AlpacaStockStreamClient()
    val alpacaActivityStreamClient: AlpacaActivityStreamClient = AlpacaActivityStreamClient()

    val realtimeCoordinator: RealtimeEventCoordinator = RealtimeEventCoordinator(
        vicuMarketStream = vicuMarketStreamClient,
        alpacaStockStream = alpacaStockStreamClient,
        alpacaActivityStream = alpacaActivityStreamClient,
    )

    val brokerGateway: BrokerGateway = RoutingBrokerGateway(
        alpaca = alpacaClient,
        vicuTrading = tradingClient,
    )

    val marketsGateway: MarketsGateway = DefaultMarketsGateway(
        alpacaService = alpacaClient,
        brokerGateway = brokerGateway,
        marketService = marketClient,
        companyService = companyClient,
        intelligenceService = marketIntelligenceClient,
        themeService = themeClient,
    )

    val watchlistsGateway: WatchlistsGateway = RoutingWatchlistsGateway(
        alpacaService = alpacaClient,
        vicuTradingService = tradingClient,
        cacheStore = watchlistCacheStore,
    )

    val assetDetailGateway: AssetDetailGateway = DefaultAssetDetailGateway(
        alpacaService = alpacaClient,
        brokerGateway = brokerGateway,
        vicuMarketService = marketClient,
        vicuCompanyService = companyClient,
    )

    val optionsGateway: OptionsGateway = DefaultOptionsGateway(
        alpacaService = alpacaClient,
        marketService = marketClient,
        optionCache = optionCacheStore,
    )

    val marketIntelligenceRepository: MarketIntelligenceRepository = MarketIntelligenceRepository(
        marketsGateway = marketsGateway,
    )

    val orderNotificationManager: AndroidOrderNotificationManager = AndroidOrderNotificationManager(appContext)

    fun clearShareCache() {
        SharePosterExporter.clearCachedPosters(appContext)
    }

    val recentSearchPreferences: RecentSearchPreferences = object : RecentSearchPreferences {
        override fun getRecentSearchSymbols(scopeKey: String): List<String> =
            preferencesStore.getRecentSearchSymbols(scopeKey)

        override fun addRecentSearchSymbol(scopeKey: String, symbol: String): List<String> =
            preferencesStore.addRecentSearchSymbol(scopeKey, symbol)

        override fun clearRecentSearchSymbols(scopeKey: String) {
            preferencesStore.clearRecentSearchSymbols(scopeKey)
        }
    }

    val watchlistPreferences: WatchlistPreferences = object : WatchlistPreferences {
        override var watchlistSortOrder: WatchlistSortOrder
            get() = preferencesStore.watchlistSortOrder
            set(value) {
                preferencesStore.watchlistSortOrder = value
            }

        override var watchlistChangeDisplay: WatchlistChangeDisplay
            get() = preferencesStore.watchlistChangeDisplay
            set(value) {
                preferencesStore.watchlistChangeDisplay = value
            }
    }
}

object AlpacaOAuthLauncher {
    fun launch(context: Context, authorizeUrl: String) {
        val uri = Uri.parse(authorizeUrl)
        val customTabsIntent = CustomTabsIntent.Builder()
            .setShowTitle(true)
            .build()
        runCatching {
            customTabsIntent.launchUrl(context, uri)
        }.onFailure {
            val fallbackIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallbackIntent)
        }
    }
}
