package com.zhmushan.vicu

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import com.zhmushan.vicu.core.network.VicuEndpoints
import com.zhmushan.vicu.core.network.alpaca.AlpacaClient
import com.zhmushan.vicu.core.network.alpaca.AlpacaService
import com.zhmushan.vicu.core.network.broker.BrokerGateway
import com.zhmushan.vicu.core.network.broker.RoutingBrokerGateway
import com.zhmushan.vicu.core.network.signing.VicuRequestSigner
import com.zhmushan.vicu.core.network.signing.VicuSigningClock
import com.zhmushan.vicu.core.network.vicuserver.VicuAuthClient
import com.zhmushan.vicu.core.network.vicuserver.VicuAuthService
import com.zhmushan.vicu.core.network.vicuserver.VicuServerClient
import com.zhmushan.vicu.core.network.vicuserver.VicuSessionCoordinator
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
import com.zhmushan.vicu.core.storage.cache.PortfolioCacheStore
import com.zhmushan.vicu.core.storage.cache.RoomPortfolioCacheStore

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

    val portfolioCacheStore: PortfolioCacheStore = RoomPortfolioCacheStore.create(appContext)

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

    val alpacaClient: AlpacaService = AlpacaClient()

    val brokerGateway: BrokerGateway = RoutingBrokerGateway(
        alpaca = alpacaClient,
        vicuTrading = tradingClient,
    )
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
