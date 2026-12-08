package com.zhmushan.vicu.core.network.broker

import com.zhmushan.vicu.core.model.ActiveAccountContext
import com.zhmushan.vicu.core.model.AlpacaAccount
import com.zhmushan.vicu.core.model.AlpacaAccountActivitiesPage
import com.zhmushan.vicu.core.model.AlpacaAsset
import com.zhmushan.vicu.core.model.AlpacaCredentials
import com.zhmushan.vicu.core.model.AlpacaOrder
import com.zhmushan.vicu.core.model.AlpacaPosition
import com.zhmushan.vicu.core.model.AlpacaReplaceOrderRequest
import com.zhmushan.vicu.core.model.BrokerExecutionRoute
import com.zhmushan.vicu.core.model.BrokerMarketSchedule
import com.zhmushan.vicu.core.model.BrokerProvider
import com.zhmushan.vicu.core.model.OrderDraft
import com.zhmushan.vicu.core.model.PortfolioHistoryPoint
import com.zhmushan.vicu.core.model.PortfolioHistoryRange
import com.zhmushan.vicu.core.network.alpaca.AlpacaService
import com.zhmushan.vicu.core.network.signing.VicuTradingErrorReason
import com.zhmushan.vicu.core.network.vicuserver.ApiClientError
import com.zhmushan.vicu.core.network.vicuserver.BrokerError
import com.zhmushan.vicu.core.network.vicuserver.VicuAccountTargetDto
import com.zhmushan.vicu.core.network.vicuserver.VicuTradingService

data class BrokerCapabilities(
    val supportsAccountActivities: Boolean,
    val supportsRemoteWatchlists: Boolean,
    val supportsMarketNews: Boolean,
    val supportsBracketOrders: Boolean,
) {
    companion object {
        val DIRECT_ALPACA = BrokerCapabilities(
            supportsAccountActivities = true,
            supportsRemoteWatchlists = true,
            supportsMarketNews = true,
            supportsBracketOrders = true,
        )

        val VICU_MANAGED = BrokerCapabilities(
            supportsAccountActivities = false,
            supportsRemoteWatchlists = true,
            supportsMarketNews = false,
            supportsBracketOrders = false,
        )
    }
}

/**
 * Unified brokerage execution gateway abstracting Direct Alpaca API Key access
 * and `vicu-server` OAuth-managed access (`Services/Broker/BrokerGateway.swift`).
 */
interface BrokerGateway {
    fun capabilities(context: ActiveAccountContext): BrokerCapabilities
    suspend fun fetchAccount(context: ActiveAccountContext): AlpacaAccount
    suspend fun fetchPositions(context: ActiveAccountContext): List<AlpacaPosition>
    suspend fun fetchAsset(symbolOrAssetId: String, context: ActiveAccountContext): AlpacaAsset
    suspend fun fetchMarketSchedule(startDate: String?, endDate: String?, context: ActiveAccountContext): BrokerMarketSchedule
    suspend fun fetchPortfolioHistory(
        range: PortfolioHistoryRange,
        accountCreatedAt: String?,
        context: ActiveAccountContext,
    ): List<PortfolioHistoryPoint>
    suspend fun fetchRecentOrders(context: ActiveAccountContext): List<AlpacaOrder>
    suspend fun fetchSymbolOrders(symbol: String, limit: Int = 200, context: ActiveAccountContext): List<AlpacaOrder>
    suspend fun fetchOrder(orderId: String, nested: Boolean = true, context: ActiveAccountContext): AlpacaOrder
    suspend fun submitOrder(draft: OrderDraft, clientOrderId: String?, context: ActiveAccountContext): AlpacaOrder
    suspend fun replaceOrder(
        orderId: String,
        request: AlpacaReplaceOrderRequest,
        context: ActiveAccountContext,
    ): AlpacaOrder
    suspend fun cancelOrder(orderId: String, context: ActiveAccountContext)
    suspend fun fetchAccountActivities(
        activityTypes: List<String> = emptyList(),
        pageToken: String? = null,
        pageSize: Int = 50,
        context: ActiveAccountContext,
    ): AlpacaAccountActivitiesPage
}

class DirectAlpacaBrokerAdapter(
    private val alpaca: AlpacaService,
) : BrokerGateway {
    override fun capabilities(context: ActiveAccountContext): BrokerCapabilities =
        BrokerCapabilities.DIRECT_ALPACA

    override suspend fun fetchAccount(context: ActiveAccountContext): AlpacaAccount =
        alpaca.fetchAccount(requireCredentials(context))

    override suspend fun fetchPositions(context: ActiveAccountContext): List<AlpacaPosition> =
        alpaca.fetchPositions(requireCredentials(context))

    override suspend fun fetchAsset(symbolOrAssetId: String, context: ActiveAccountContext): AlpacaAsset =
        alpaca.fetchAsset(symbolOrAssetId, requireCredentials(context))

    override suspend fun fetchMarketSchedule(
        startDate: String?,
        endDate: String?,
        context: ActiveAccountContext,
    ): BrokerMarketSchedule = alpaca.fetchMarketSchedule(startDate, endDate, requireCredentials(context))

    override suspend fun fetchPortfolioHistory(
        range: PortfolioHistoryRange,
        accountCreatedAt: String?,
        context: ActiveAccountContext,
    ): List<PortfolioHistoryPoint> =
        alpaca.fetchPortfolioHistory(range, accountCreatedAt, requireCredentials(context))

    override suspend fun fetchRecentOrders(context: ActiveAccountContext): List<AlpacaOrder> =
        alpaca.fetchRecentOrders(requireCredentials(context))

    override suspend fun fetchSymbolOrders(
        symbol: String,
        limit: Int,
        context: ActiveAccountContext,
    ): List<AlpacaOrder> =
        alpaca.fetchSymbolOrders(symbol = symbol, afterIso = null, limit = limit, credentials = requireCredentials(context))

    override suspend fun fetchOrder(
        orderId: String,
        nested: Boolean,
        context: ActiveAccountContext,
    ): AlpacaOrder = alpaca.fetchOrder(orderId, nested, requireCredentials(context))

    override suspend fun submitOrder(
        draft: OrderDraft,
        clientOrderId: String?,
        context: ActiveAccountContext,
    ): AlpacaOrder = alpaca.submitOrder(draft, clientOrderId, requireCredentials(context))

    override suspend fun replaceOrder(
        orderId: String,
        request: AlpacaReplaceOrderRequest,
        context: ActiveAccountContext,
    ): AlpacaOrder = alpaca.replaceOrder(orderId, request, requireCredentials(context))

    override suspend fun cancelOrder(orderId: String, context: ActiveAccountContext) {
        alpaca.cancelOrder(orderId, requireCredentials(context))
    }

    override suspend fun fetchAccountActivities(
        activityTypes: List<String>,
        pageToken: String?,
        pageSize: Int,
        context: ActiveAccountContext,
    ): AlpacaAccountActivitiesPage =
        alpaca.fetchAccountActivities(activityTypes, pageToken, pageSize, requireCredentials(context))

    private fun requireCredentials(context: ActiveAccountContext): AlpacaCredentials {
        val direct = context.route as? BrokerExecutionRoute.Direct
            ?: throw ApiClientError.InvalidResponse
        return direct.credentials
    }
}

class VicuTradingBrokerAdapter(
    private val trading: VicuTradingService,
) : BrokerGateway {
    override fun capabilities(context: ActiveAccountContext): BrokerCapabilities =
        BrokerCapabilities.VICU_MANAGED

    override suspend fun fetchAccount(context: ActiveAccountContext): AlpacaAccount =
        trading.getAccount(makeTarget(context))

    override suspend fun fetchPositions(context: ActiveAccountContext): List<AlpacaPosition> =
        trading.listPositions(makeTarget(context))

    override suspend fun fetchAsset(symbolOrAssetId: String, context: ActiveAccountContext): AlpacaAsset =
        trading.getAsset(makeTarget(context), symbolOrAssetId)

    override suspend fun fetchMarketSchedule(
        startDate: String?,
        endDate: String?,
        context: ActiveAccountContext,
    ): BrokerMarketSchedule = trading.getMarketSchedule(makeTarget(context), startDate, endDate)

    override suspend fun fetchPortfolioHistory(
        range: PortfolioHistoryRange,
        accountCreatedAt: String?,
        context: ActiveAccountContext,
    ): List<PortfolioHistoryPoint> = trading.getPortfolioHistory(makeTarget(context), range)

    override suspend fun fetchRecentOrders(context: ActiveAccountContext): List<AlpacaOrder> =
        trading.listOrders(makeTarget(context), status = "all", limit = 500)

    override suspend fun fetchSymbolOrders(
        symbol: String,
        limit: Int,
        context: ActiveAccountContext,
    ): List<AlpacaOrder> = trading.listOrders(
        target = makeTarget(context),
        status = "all",
        limit = limit,
        symbols = listOf(symbol.trim().uppercase()),
    )

    override suspend fun fetchOrder(
        orderId: String,
        nested: Boolean,
        context: ActiveAccountContext,
    ): AlpacaOrder = trading.getOrder(makeTarget(context), orderId, nested)

    override suspend fun submitOrder(
        draft: OrderDraft,
        clientOrderId: String?,
        context: ActiveAccountContext,
    ): AlpacaOrder = trading.placeOrder(makeTarget(context), draft, clientOrderId)

    override suspend fun replaceOrder(
        orderId: String,
        request: AlpacaReplaceOrderRequest,
        context: ActiveAccountContext,
    ): AlpacaOrder = trading.replaceOrder(makeTarget(context), orderId, request)

    override suspend fun cancelOrder(orderId: String, context: ActiveAccountContext) {
        trading.cancelOrder(makeTarget(context), orderId)
    }

    override suspend fun fetchAccountActivities(
        activityTypes: List<String>,
        pageToken: String?,
        pageSize: Int,
        context: ActiveAccountContext,
    ): AlpacaAccountActivitiesPage {
        throw BrokerError.UnsupportedCapability(
            "Account Activity is currently available in API Key Direct mode and Demo preview.",
        )
    }

    private fun makeTarget(context: ActiveAccountContext): VicuAccountTargetDto =
        when (val route = context.route) {
            is BrokerExecutionRoute.VicuManaged -> VicuAccountTargetDto(
                provider = route.provider,
                environment = context.environment,
                identityId = route.identityId,
            )
            is BrokerExecutionRoute.Direct -> {
                val id = context.serverOAuthIdentityId
                if (!id.isNullOrEmpty()) {
                    VicuAccountTargetDto(
                        provider = BrokerProvider.ALPACA,
                        environment = context.environment,
                        identityId = id,
                    )
                } else {
                    throw BrokerError.OAuthReconnectRequired(
                        environment = context.environment,
                        identityId = null,
                        reason = VicuTradingErrorReason.BROKER_OAUTH_REQUIRED,
                    )
                }
            }
        }
}

class RoutingBrokerGateway(
    private val direct: BrokerGateway,
    private val managed: BrokerGateway,
) : BrokerGateway {

    constructor(alpaca: AlpacaService, vicuTrading: VicuTradingService) : this(
        direct = DirectAlpacaBrokerAdapter(alpaca),
        managed = VicuTradingBrokerAdapter(vicuTrading),
    )

    private fun adapterFor(context: ActiveAccountContext): BrokerGateway =
        when (context.route) {
            is BrokerExecutionRoute.Direct -> direct
            is BrokerExecutionRoute.VicuManaged -> managed
        }

    override fun capabilities(context: ActiveAccountContext): BrokerCapabilities =
        adapterFor(context).capabilities(context)

    override suspend fun fetchAccount(context: ActiveAccountContext): AlpacaAccount =
        adapterFor(context).fetchAccount(context)

    override suspend fun fetchPositions(context: ActiveAccountContext): List<AlpacaPosition> =
        adapterFor(context).fetchPositions(context)

    override suspend fun fetchAsset(symbolOrAssetId: String, context: ActiveAccountContext): AlpacaAsset =
        adapterFor(context).fetchAsset(symbolOrAssetId, context)

    override suspend fun fetchMarketSchedule(
        startDate: String?,
        endDate: String?,
        context: ActiveAccountContext,
    ): BrokerMarketSchedule = adapterFor(context).fetchMarketSchedule(startDate, endDate, context)

    override suspend fun fetchPortfolioHistory(
        range: PortfolioHistoryRange,
        accountCreatedAt: String?,
        context: ActiveAccountContext,
    ): List<PortfolioHistoryPoint> =
        adapterFor(context).fetchPortfolioHistory(range, accountCreatedAt, context)

    override suspend fun fetchRecentOrders(context: ActiveAccountContext): List<AlpacaOrder> =
        adapterFor(context).fetchRecentOrders(context)

    override suspend fun fetchSymbolOrders(
        symbol: String,
        limit: Int,
        context: ActiveAccountContext,
    ): List<AlpacaOrder> = adapterFor(context).fetchSymbolOrders(symbol, limit, context)

    override suspend fun fetchOrder(
        orderId: String,
        nested: Boolean,
        context: ActiveAccountContext,
    ): AlpacaOrder = adapterFor(context).fetchOrder(orderId, nested, context)

    override suspend fun submitOrder(
        draft: OrderDraft,
        clientOrderId: String?,
        context: ActiveAccountContext,
    ): AlpacaOrder = adapterFor(context).submitOrder(draft, clientOrderId, context)

    override suspend fun replaceOrder(
        orderId: String,
        request: AlpacaReplaceOrderRequest,
        context: ActiveAccountContext,
    ): AlpacaOrder = adapterFor(context).replaceOrder(orderId, request, context)

    override suspend fun cancelOrder(orderId: String, context: ActiveAccountContext) {
        adapterFor(context).cancelOrder(orderId, context)
    }

    override suspend fun fetchAccountActivities(
        activityTypes: List<String>,
        pageToken: String?,
        pageSize: Int,
        context: ActiveAccountContext,
    ): AlpacaAccountActivitiesPage =
        adapterFor(context).fetchAccountActivities(activityTypes, pageToken, pageSize, context)
}
