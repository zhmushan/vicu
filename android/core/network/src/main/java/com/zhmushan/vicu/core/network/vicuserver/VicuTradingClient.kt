package com.zhmushan.vicu.core.network.vicuserver

import com.zhmushan.vicu.core.model.AlpacaAccount
import com.zhmushan.vicu.core.model.AlpacaAsset
import com.zhmushan.vicu.core.model.AlpacaCalendarDay
import com.zhmushan.vicu.core.model.AlpacaClock
import com.zhmushan.vicu.core.model.AlpacaOrder
import com.zhmushan.vicu.core.model.AlpacaOrderRequest
import com.zhmushan.vicu.core.model.AlpacaPosition
import com.zhmushan.vicu.core.model.AlpacaReplaceOrderRequest
import com.zhmushan.vicu.core.model.AlpacaWatchlist
import com.zhmushan.vicu.core.model.AlpacaWatchlistAsset
import com.zhmushan.vicu.core.model.BrokerMarketSchedule
import com.zhmushan.vicu.core.model.BrokerProvider
import com.zhmushan.vicu.core.model.OrderDraft
import com.zhmushan.vicu.core.model.OrderDraftError
import com.zhmushan.vicu.core.model.PortfolioHistoryPoint
import com.zhmushan.vicu.core.model.PortfolioHistoryRange
import com.zhmushan.vicu.core.model.TradeEnvironment
import com.zhmushan.vicu.core.network.signing.VicuSigningAuthMode
import com.zhmushan.vicu.core.network.signing.VicuTradingErrorReason
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import java.math.BigDecimal

@Serializable
data class VicuAccountTargetDto(
    val provider: String,
    val env: String,
    val identityId: String? = null,
) {
    constructor(
        provider: BrokerProvider = BrokerProvider.ALPACA,
        environment: TradeEnvironment,
        identityId: String?,
    ) : this(
        provider = when (provider) {
            BrokerProvider.ALPACA -> "BROKER_PROVIDER_ALPACA"
        },
        env = environment.protoAccountEnv,
        identityId = identityId?.trim()?.takeIf { it.isNotEmpty() },
    )
}

interface VicuTradingService {
    suspend fun getAccount(target: VicuAccountTargetDto): AlpacaAccount
    suspend fun listPositions(target: VicuAccountTargetDto): List<AlpacaPosition>
    suspend fun getAsset(target: VicuAccountTargetDto, symbolOrAssetId: String): AlpacaAsset
    suspend fun getMarketSchedule(target: VicuAccountTargetDto, startDate: String?, endDate: String?): BrokerMarketSchedule
    suspend fun getPortfolioHistory(target: VicuAccountTargetDto, range: PortfolioHistoryRange): List<PortfolioHistoryPoint>
    suspend fun listOrders(
        target: VicuAccountTargetDto,
        status: String = "all",
        limit: Int = 500,
        symbols: List<String>? = null,
        afterIso: String? = null,
    ): List<AlpacaOrder>
    suspend fun getOrder(target: VicuAccountTargetDto, orderId: String, nested: Boolean = true): AlpacaOrder
    suspend fun placeOrder(target: VicuAccountTargetDto, draft: OrderDraft, clientOrderId: String? = null): AlpacaOrder
    suspend fun replaceOrder(
        target: VicuAccountTargetDto,
        orderId: String,
        request: AlpacaReplaceOrderRequest,
    ): AlpacaOrder
    suspend fun cancelOrder(target: VicuAccountTargetDto, orderId: String)
    suspend fun listWatchlists(target: VicuAccountTargetDto): List<AlpacaWatchlist>
    suspend fun getWatchlist(target: VicuAccountTargetDto, watchlistId: String): AlpacaWatchlist
    suspend fun createWatchlist(target: VicuAccountTargetDto, name: String, symbols: List<String>): AlpacaWatchlist
    suspend fun updateWatchlist(target: VicuAccountTargetDto, watchlistId: String, name: String, symbols: List<String>): AlpacaWatchlist
    suspend fun deleteWatchlist(target: VicuAccountTargetDto, watchlistId: String)
    suspend fun addWatchlistSymbol(target: VicuAccountTargetDto, watchlistId: String, symbol: String): AlpacaWatchlist
    suspend fun removeWatchlistSymbol(target: VicuAccountTargetDto, watchlistId: String, symbol: String): AlpacaWatchlist
}

@Serializable
data class PlaceOrderRequestDto(
    val target: VicuAccountTargetDto,
    val symbol: String,
    val side: String,
    val orderType: String,
    val timeInForce: String,
    val qty: String? = null,
    val notional: String? = null,
    val limitPrice: String? = null,
    val stopPrice: String? = null,
    val trailPrice: String? = null,
    val trailPercent: String? = null,
    val extendedHours: Boolean? = null,
    val clientOrderId: String? = null,
    val positionIntent: String? = null,
) {
    companion object {
        fun fromPayload(target: VicuAccountTargetDto, payload: AlpacaOrderRequest): PlaceOrderRequestDto {
            val orderClass = payload.orderClass?.trim()?.lowercase()
            if ((!orderClass.isNullOrEmpty() && orderClass != "simple") ||
                payload.takeProfit != null ||
                payload.stopLoss != null
            ) {
                throw BrokerError.UnsupportedCapability(
                    "Take-profit / stop-loss bracket orders are currently only supported in API Key Direct mode.",
                )
            }

            val validQty = VicuProtoJson.requestDecimalString(payload.qty)
            val validNotional = VicuProtoJson.requestDecimalString(payload.notional)
            if ((validQty != null) == (validNotional != null)) {
                throw OrderDraftError.ConflictingSize
            }

            val side = protoSide(payload.side) ?: throw ApiClientError.InvalidResponse
            val orderType = protoOrderType(payload.type) ?: throw ApiClientError.InvalidResponse
            val timeInForce = protoTimeInForce(payload.timeInForce) ?: throw ApiClientError.InvalidResponse
            val positionIntent = VicuProtoJson.nonEmptyString(payload.positionIntent)?.let { raw ->
                protoPositionIntent(raw) ?: throw ApiClientError.InvalidResponse
            }

            return PlaceOrderRequestDto(
                target = target,
                symbol = payload.symbol,
                side = side,
                orderType = orderType,
                timeInForce = timeInForce,
                qty = validQty,
                notional = validNotional,
                limitPrice = VicuProtoJson.requestDecimalString(payload.limitPrice),
                stopPrice = VicuProtoJson.requestDecimalString(payload.stopPrice),
                trailPrice = VicuProtoJson.requestDecimalString(payload.trailPrice),
                trailPercent = VicuProtoJson.requestDecimalString(payload.trailPercent),
                extendedHours = if (payload.extendedHours == true) true else null,
                clientOrderId = VicuProtoJson.nonEmptyString(payload.clientOrderId),
                positionIntent = positionIntent,
            )
        }

        fun protoSide(raw: String): String? = when (raw.trim().lowercase()) {
            "buy" -> "ORDER_SIDE_BUY"
            "sell" -> "ORDER_SIDE_SELL"
            else -> null
        }

        fun protoOrderType(raw: String): String? = when (raw.trim().lowercase()) {
            "market" -> "ORDER_TYPE_MARKET"
            "limit" -> "ORDER_TYPE_LIMIT"
            "stop" -> "ORDER_TYPE_STOP"
            "stop_limit" -> "ORDER_TYPE_STOP_LIMIT"
            "trailing_stop" -> "ORDER_TYPE_TRAILING_STOP"
            else -> null
        }

        fun protoTimeInForce(raw: String?): String? = when (raw?.trim()?.lowercase()) {
            "day" -> "TIME_IN_FORCE_DAY"
            "gtc" -> "TIME_IN_FORCE_GTC"
            "opg" -> "TIME_IN_FORCE_OPG"
            "cls" -> "TIME_IN_FORCE_CLS"
            "ioc" -> "TIME_IN_FORCE_IOC"
            "fok" -> "TIME_IN_FORCE_FOK"
            else -> null
        }

        fun protoPositionIntent(raw: String?): String? = when (raw?.trim()?.lowercase()) {
            "buy_to_open" -> "POSITION_INTENT_BUY_TO_OPEN"
            "buy_to_close" -> "POSITION_INTENT_BUY_TO_CLOSE"
            "sell_to_open" -> "POSITION_INTENT_SELL_TO_OPEN"
            "sell_to_close" -> "POSITION_INTENT_SELL_TO_CLOSE"
            else -> null
        }
    }
}

@Serializable
data class ReplaceOrderRequestDto(
    val target: VicuAccountTargetDto,
    val orderId: String,
    val qty: String? = null,
    val timeInForce: String? = null,
    val limitPrice: String? = null,
    val stopPrice: String? = null,
    val trail: String? = null,
    val clientOrderId: String? = null,
) {
    companion object {
        fun fromPayload(
            target: VicuAccountTargetDto,
            orderId: String,
            payload: AlpacaReplaceOrderRequest,
        ): ReplaceOrderRequestDto {
            // Proto ReplaceOrderRequest has no notional field: refuse rather than drop requested change.
            if (VicuProtoJson.nonEmptyString(payload.notional) != null) {
                throw ApiClientError.InvalidResponse
            }
            val cleanOrderId = VicuProtoJson.nonEmptyString(orderId) ?: throw ApiClientError.InvalidResponse
            val tif = VicuProtoJson.nonEmptyString(payload.timeInForce)?.let { raw ->
                PlaceOrderRequestDto.protoTimeInForce(raw) ?: throw ApiClientError.InvalidResponse
            }
            return ReplaceOrderRequestDto(
                target = target,
                orderId = cleanOrderId,
                qty = VicuProtoJson.requestDecimalString(payload.qty),
                timeInForce = tif,
                limitPrice = VicuProtoJson.requestDecimalString(payload.limitPrice),
                stopPrice = VicuProtoJson.requestDecimalString(payload.stopPrice),
                trail = VicuProtoJson.requestDecimalString(payload.trail),
                clientOrderId = VicuProtoJson.nonEmptyString(payload.clientOrderId),
            )
        }
    }
}

@Serializable
data class GetAccountResponseDto(
    val account: VicuTradingAccountDto? = null,
)

@Serializable
data class VicuTradingAccountDto(
    val id: String = "",
    val accountNumber: String? = null,
    val status: String? = null,
    val cryptoStatus: String? = null,
    val currency: String? = null,
    val cash: String? = null,
    val buyingPower: String? = null,
    val equity: String? = null,
    val lastEquity: String? = null,
    val portfolioValue: String? = null,
    val longMarketValue: String? = null,
    val shortMarketValue: String? = null,
    val daytradeCount: Int = 0,
    val patternDayTrader: Boolean = false,
    val tradingBlocked: Boolean = false,
    val transfersBlocked: Boolean = false,
    val accountBlocked: Boolean = false,
    val createdAt: String? = null,
    val shortingEnabled: Boolean = false,
    val multiplier: String? = null,
    val nonMarginableBuyingPower: String? = null,
    val tradeSuspendedByUser: Boolean = false,
    val optionsBuyingPower: String? = null,
    val optionsApprovedLevel: Int? = null,
    val optionsTradingLevel: Int? = null,
) {
    fun toAlpacaAccount(): AlpacaAccount = AlpacaAccount(
        id = id,
        accountNumber = VicuProtoJson.nonEmptyString(accountNumber),
        createdAt = VicuProtoJson.nonEmptyString(createdAt),
        status = VicuProtoJson.nonEmptyString(status),
        currency = VicuProtoJson.nonEmptyString(currency) ?: "USD",
        buyingPower = VicuProtoJson.canonicalDecimalString(buyingPower),
        effectiveBuyingPower = VicuProtoJson.canonicalDecimalString(buyingPower),
        nonMarginableBuyingPower = VicuProtoJson.canonicalDecimalString(nonMarginableBuyingPower),
        optionsBuyingPower = VicuProtoJson.canonicalDecimalString(optionsBuyingPower),
        cash = VicuProtoJson.canonicalDecimalString(cash),
        portfolioValue = VicuProtoJson.canonicalDecimalString(portfolioValue),
        patternDayTrader = patternDayTrader,
        tradingBlocked = tradingBlocked,
        transfersBlocked = transfersBlocked,
        accountBlocked = accountBlocked,
        tradeSuspendedByUser = tradeSuspendedByUser,
        multiplier = VicuProtoJson.canonicalDecimalString(multiplier),
        shortingEnabled = shortingEnabled,
        equity = VicuProtoJson.canonicalDecimalString(equity),
        lastEquity = VicuProtoJson.canonicalDecimalString(lastEquity),
        longMarketValue = VicuProtoJson.canonicalDecimalString(longMarketValue),
        shortMarketValue = VicuProtoJson.canonicalDecimalString(shortMarketValue),
        daytradeCount = daytradeCount,
        cryptoStatus = VicuProtoJson.nonEmptyString(cryptoStatus),
        optionsApprovedLevel = optionsApprovedLevel,
        optionsTradingLevel = optionsTradingLevel,
    )
}

class VicuTradingClient(
    private val serverClient: VicuServerClient,
    private val sessionCoordinator: VicuSessionCoordinator,
    private val onOAuthReconnectRequired: ((TradeEnvironment, String?) -> Unit)? = null,
) : VicuTradingService {

    @Serializable
    private data class TargetOnlyRequestDto(val target: VicuAccountTargetDto)

    @Serializable
    private data class GetAssetRequestDto(val target: VicuAccountTargetDto, val symbolOrAssetId: String)

    @Serializable
    private data class GetMarketScheduleRequestDto(
        val target: VicuAccountTargetDto,
        val startDate: String? = null,
        val endDate: String? = null,
    )

    @Serializable
    private data class GetPortfolioHistoryRequestDto(
        val target: VicuAccountTargetDto,
        val period: String? = null,
        val timeframe: String? = null,
        val start: String? = null,
        val end: String? = null,
        val intradayReporting: String? = null,
        val pnlReset: String? = null,
    )

    @Serializable
    private data class ListOrdersRequestDto(
        val target: VicuAccountTargetDto,
        val status: String,
        val limit: Int,
        val symbols: List<String>? = null,
        val after: String? = null,
        val nested: Boolean? = null,
    )

    @Serializable
    private data class GetOrderRequestDto(
        val target: VicuAccountTargetDto,
        val orderId: String,
        val nested: Boolean,
    )

    @Serializable
    private data class CancelOrderRequestDto(val target: VicuAccountTargetDto, val orderId: String)

    @Serializable
    private data class ListPositionsResponseDto(val positions: List<VicuPositionDto> = emptyList())

    @Serializable
    private data class VicuPositionDto(
        val assetId: String? = null,
        val symbol: String = "",
        val exchange: String? = null,
        val assetClass: String? = null,
        val assetMarginable: Boolean? = null,
        val side: String? = null,
        val qty: String? = null,
        val qtyAvailable: String? = null,
        val avgEntryPrice: String? = null,
        val currentPrice: String? = null,
        val lastdayPrice: String? = null,
        val marketValue: String? = null,
        val costBasis: String? = null,
        val unrealizedPl: String? = null,
        val unrealizedPlpc: String? = null,
        val unrealizedIntradayPl: String? = null,
        val unrealizedIntradayPlpc: String? = null,
        val changeToday: String? = null,
    ) {
        fun toAlpacaPosition(): AlpacaPosition = AlpacaPosition(
            assetId = VicuProtoJson.nonEmptyString(assetId),
            symbol = symbol,
            exchange = VicuProtoJson.nonEmptyString(exchange),
            assetClass = VicuProtoJson.nonEmptyString(assetClass),
            assetMarginable = assetMarginable,
            quantity = VicuProtoJson.canonicalDecimalString(qty),
            quantityAvailable = VicuProtoJson.canonicalDecimalString(qtyAvailable),
            averageEntryPrice = VicuProtoJson.canonicalDecimalString(avgEntryPrice),
            side = VicuProtoJson.nonEmptyString(side),
            marketValue = VicuProtoJson.canonicalDecimalString(marketValue),
            costBasis = VicuProtoJson.canonicalDecimalString(costBasis),
            unrealizedPl = VicuProtoJson.canonicalDecimalString(unrealizedPl),
            unrealizedPlpc = VicuProtoJson.canonicalDecimalString(unrealizedPlpc),
            unrealizedIntradayPl = VicuProtoJson.canonicalDecimalString(unrealizedIntradayPl),
            unrealizedIntradayPlpc = VicuProtoJson.canonicalDecimalString(unrealizedIntradayPlpc),
            currentPrice = VicuProtoJson.canonicalDecimalString(currentPrice),
            lastDayPrice = VicuProtoJson.canonicalDecimalString(lastdayPrice),
            changeToday = VicuProtoJson.canonicalDecimalString(changeToday),
        )
    }

    @Serializable
    private data class ListOrdersResponseDto(val orders: List<VicuOrderDto> = emptyList())

    @Serializable
    private data class OrderEnvelopeResponseDto(val order: VicuOrderDto? = null)

    @Serializable
    private data class VicuOrderDto(
        val id: String = "",
        val clientOrderId: String? = null,
        val symbol: String = "",
        val assetId: String? = null,
        val assetClass: String? = null,
        val side: String? = null,
        val orderType: String? = null,
        val timeInForce: String? = null,
        val status: String? = null,
        val qty: String? = null,
        val notional: String? = null,
        val filledQty: String? = null,
        val filledAvgPrice: String? = null,
        val limitPrice: String? = null,
        val stopPrice: String? = null,
        val extendedHours: Boolean = false,
        val createdAt: String? = null,
        val submittedAt: String? = null,
        val updatedAt: String? = null,
        val filledAt: String? = null,
        val canceledAt: String? = null,
        val expiredAt: String? = null,
        val trailPrice: String? = null,
        val trailPercent: String? = null,
        val positionIntent: String? = null,
        val replacedBy: String? = null,
        val replaces: String? = null,
        val orderClass: String? = null,
        val legs: List<VicuOrderDto>? = null,
        val failedAt: String? = null,
        val replacedAt: String? = null,
        val highWaterMark: String? = null,
    ) {
        fun toAlpacaOrder(): AlpacaOrder = AlpacaOrder(
            id = id,
            clientOrderId = VicuProtoJson.nonEmptyString(clientOrderId),
            createdAt = VicuProtoJson.nonEmptyString(createdAt),
            updatedAt = VicuProtoJson.nonEmptyString(updatedAt),
            submittedAt = VicuProtoJson.nonEmptyString(submittedAt),
            filledAt = VicuProtoJson.nonEmptyString(filledAt),
            expiredAt = VicuProtoJson.nonEmptyString(expiredAt),
            canceledAt = VicuProtoJson.nonEmptyString(canceledAt),
            failedAt = VicuProtoJson.nonEmptyString(failedAt),
            replacedAt = VicuProtoJson.nonEmptyString(replacedAt),
            replacedBy = VicuProtoJson.nonEmptyString(replacedBy),
            replaces = VicuProtoJson.nonEmptyString(replaces),
            assetId = VicuProtoJson.nonEmptyString(assetId),
            symbol = symbol,
            assetClass = VicuProtoJson.nonEmptyString(assetClass),
            quantity = VicuProtoJson.canonicalDecimalString(qty),
            filledQuantity = VicuProtoJson.canonicalDecimalString(filledQty),
            filledAveragePrice = VicuProtoJson.canonicalDecimalString(filledAvgPrice),
            notional = VicuProtoJson.canonicalDecimalString(notional),
            orderClass = VicuProtoJson.nonEmptyString(orderClass),
            orderType = domainOrderType(orderType),
            side = domainSide(side),
            type = domainOrderType(orderType),
            positionIntent = domainPositionIntent(positionIntent),
            timeInForce = domainTimeInForce(timeInForce),
            limitPrice = VicuProtoJson.canonicalDecimalString(limitPrice),
            stopPrice = VicuProtoJson.canonicalDecimalString(stopPrice),
            status = VicuProtoJson.nonEmptyString(status),
            extendedHours = extendedHours,
            legs = legs?.takeIf { it.isNotEmpty() }?.map { it.toAlpacaOrder() },
            trailPercent = VicuProtoJson.canonicalDecimalString(trailPercent),
            trailPrice = VicuProtoJson.canonicalDecimalString(trailPrice),
            highWaterMark = VicuProtoJson.canonicalDecimalString(highWaterMark),
            expiresAt = VicuProtoJson.nonEmptyString(expiredAt),
        )

        private fun domainSide(raw: String?): String? = when (raw) {
            "ORDER_SIDE_BUY", "buy" -> "buy"
            "ORDER_SIDE_SELL", "sell" -> "sell"
            else -> null
        }

        private fun domainOrderType(raw: String?): String? = when (raw) {
            "ORDER_TYPE_MARKET", "market" -> "market"
            "ORDER_TYPE_LIMIT", "limit" -> "limit"
            "ORDER_TYPE_STOP", "stop" -> "stop"
            "ORDER_TYPE_STOP_LIMIT", "stop_limit" -> "stop_limit"
            "ORDER_TYPE_TRAILING_STOP", "trailing_stop" -> "trailing_stop"
            else -> null
        }

        private fun domainTimeInForce(raw: String?): String? = when (raw) {
            "TIME_IN_FORCE_DAY", "day" -> "day"
            "TIME_IN_FORCE_GTC", "gtc" -> "gtc"
            "TIME_IN_FORCE_OPG", "opg" -> "opg"
            "TIME_IN_FORCE_CLS", "cls" -> "cls"
            "TIME_IN_FORCE_IOC", "ioc" -> "ioc"
            "TIME_IN_FORCE_FOK", "fok" -> "fok"
            else -> null
        }

        private fun domainPositionIntent(raw: String?): String? = when (raw) {
            "POSITION_INTENT_BUY_TO_OPEN", "buy_to_open" -> "buy_to_open"
            "POSITION_INTENT_BUY_TO_CLOSE", "buy_to_close" -> "buy_to_close"
            "POSITION_INTENT_SELL_TO_OPEN", "sell_to_open" -> "sell_to_open"
            "POSITION_INTENT_SELL_TO_CLOSE", "sell_to_close" -> "sell_to_close"
            else -> null
        }
    }

    @Serializable
    private data class GetAssetResponseDto(val asset: VicuAssetDto? = null)

    @Serializable
    private data class VicuAssetDto(
        val id: String = "",
        val assetClass: String? = null,
        val exchange: String? = null,
        val symbol: String = "",
        val name: String? = null,
        val status: String? = null,
        val tradable: Boolean = false,
        val marginable: Boolean = false,
        val maintenanceMarginRequirement: JsonElement? = null,
        val marginRequirementLong: String? = null,
        val marginRequirementShort: String? = null,
        val shortable: Boolean = false,
        val easyToBorrow: Boolean = false,
        val borrowStatus: String? = null,
        val fractionable: Boolean = false,
        val attributes: List<String>? = null,
    ) {
        fun toAlpacaAsset(): AlpacaAsset = AlpacaAsset(
            id = id,
            assetClass = VicuProtoJson.nonEmptyString(assetClass),
            exchange = VicuProtoJson.nonEmptyString(exchange),
            symbol = symbol,
            name = VicuProtoJson.nonEmptyString(name),
            status = VicuProtoJson.nonEmptyString(status),
            tradable = tradable,
            marginable = marginable,
            maintenanceMarginRequirement = (maintenanceMarginRequirement as? JsonPrimitive)?.content?.toBigDecimalOrNull()?.toPlainString(),
            marginRequirementLong = VicuProtoJson.canonicalDecimalString(marginRequirementLong),
            marginRequirementShort = VicuProtoJson.canonicalDecimalString(marginRequirementShort),
            shortable = shortable,
            easyToBorrow = easyToBorrow,
            borrowStatus = VicuProtoJson.nonEmptyString(borrowStatus),
            fractionable = fractionable,
            attributes = attributes?.map { it.trim() }?.filter { it.isNotEmpty() }?.ifEmpty { null },
        )
    }

    @Serializable
    private data class GetMarketScheduleResponseDto(
        val clock: VicuMarketClockDto? = null,
        val calendar: List<VicuMarketCalendarDayDto> = emptyList(),
        val overnightCalendar: List<VicuMarketCalendarDayDto> = emptyList(),
    )

    @Serializable
    private data class VicuMarketClockDto(
        val timestamp: String? = null,
        val isMarketDay: Boolean = false,
        val isOpen: Boolean = false,
        val nextOpen: String? = null,
        val nextClose: String? = null,
        val phase: String? = null,
        val phaseUntil: String? = null,
    ) {
        fun toAlpacaClock(): AlpacaClock = AlpacaClock(
            timestamp = VicuProtoJson.nonEmptyString(timestamp),
            isMarketDay = isMarketDay,
            isOpen = isOpen,
            nextOpen = VicuProtoJson.nonEmptyString(nextOpen),
            nextClose = VicuProtoJson.nonEmptyString(nextClose),
            phase = VicuProtoJson.nonEmptyString(phase),
            phaseUntil = VicuProtoJson.nonEmptyString(phaseUntil),
        )
    }

    @Serializable
    private data class VicuMarketCalendarDayDto(
        val date: String = "",
        val coreStart: String = "",
        val coreEnd: String = "",
        val preStart: String? = null,
        val preEnd: String? = null,
        val postStart: String? = null,
        val postEnd: String? = null,
        val settlementDate: String? = null,
    ) {
        fun toAlpacaCalendarDay(): AlpacaCalendarDay = AlpacaCalendarDay(
            date = date,
            coreStart = coreStart,
            coreEnd = coreEnd,
            preStart = VicuProtoJson.nonEmptyString(preStart),
            preEnd = VicuProtoJson.nonEmptyString(preEnd),
            postStart = VicuProtoJson.nonEmptyString(postStart),
            postEnd = VicuProtoJson.nonEmptyString(postEnd),
            settlementDate = VicuProtoJson.nonEmptyString(settlementDate),
        )
    }

    @Serializable
    private data class GetPortfolioHistoryResponseDto(val points: List<PointDto> = emptyList()) {
        @Serializable
        data class PointDto(
            val timestamp: JsonElement? = null,
            val equity: JsonElement? = null,
            val profitLoss: JsonElement? = null,
            val profitLossPct: JsonElement? = null,
        )

        fun toPortfolioHistoryPoints(): List<PortfolioHistoryPoint> {
            val byTs = sortedMapOf<Long, PortfolioHistoryPoint>()
            for (p in points) {
                val ts = (p.timestamp as? JsonPrimitive)?.content?.toLongOrNull() ?: continue
                if (ts <= 0L) continue
                val eq = (p.equity as? JsonPrimitive)?.content?.toBigDecimalOrNull() ?: BigDecimal.ZERO
                byTs[ts] = PortfolioHistoryPoint(
                    timestampEpochSeconds = ts,
                    equity = eq,
                    profitLoss = (p.profitLoss as? JsonPrimitive)?.content?.toBigDecimalOrNull(),
                    profitLossPercent = (p.profitLossPct as? JsonPrimitive)?.content?.toBigDecimalOrNull(),
                )
            }
            return byTs.values.toList()
        }
    }

    @Serializable
    private class EmptyResponse

    override suspend fun getAccount(target: VicuAccountTargetDto): AlpacaAccount {
        val response: GetAccountResponseDto = sendTradingRpc(
            path = VicuApiPaths.Trading.GET_ACCOUNT,
            body = TargetOnlyRequestDto(target),
            target = target,
        )
        return (response.account ?: throw ApiClientError.InvalidResponse).toAlpacaAccount()
    }

    override suspend fun listPositions(target: VicuAccountTargetDto): List<AlpacaPosition> {
        val response: ListPositionsResponseDto = sendTradingRpc(
            path = VicuApiPaths.Trading.LIST_POSITIONS,
            body = TargetOnlyRequestDto(target),
            target = target,
        )
        return response.positions.map { it.toAlpacaPosition() }
    }

    override suspend fun getAsset(target: VicuAccountTargetDto, symbolOrAssetId: String): AlpacaAsset {
        val response: GetAssetResponseDto = sendTradingRpc(
            path = VicuApiPaths.Trading.GET_ASSET,
            body = GetAssetRequestDto(target, symbolOrAssetId.trim()),
            target = target,
        )
        return (response.asset ?: throw ApiClientError.InvalidResponse).toAlpacaAsset()
    }

    override suspend fun getMarketSchedule(
        target: VicuAccountTargetDto,
        startDate: String?,
        endDate: String?,
    ): BrokerMarketSchedule {
        val response: GetMarketScheduleResponseDto = sendTradingRpc(
            path = VicuApiPaths.Trading.GET_MARKET_SCHEDULE,
            body = GetMarketScheduleRequestDto(
                target = target,
                startDate = VicuProtoJson.nonEmptyString(startDate),
                endDate = VicuProtoJson.nonEmptyString(endDate),
            ),
            target = target,
        )
        val clock = response.clock?.toAlpacaClock() ?: throw ApiClientError.InvalidResponse
        return BrokerMarketSchedule(
            clock = clock,
            calendar = response.calendar.map { it.toAlpacaCalendarDay() },
            overnightCalendar = response.overnightCalendar.map { it.toAlpacaCalendarDay() },
        )
    }

    override suspend fun getPortfolioHistory(
        target: VicuAccountTargetDto,
        range: PortfolioHistoryRange,
    ): List<PortfolioHistoryPoint> {
        val nowSec = serverClient.signer.clock.serverNowEpochMs() / 1000L
        val req = when (range) {
            PortfolioHistoryRange.ONE_DAY -> GetPortfolioHistoryRequestDto(
                target = target,
                period = "1D",
                timeframe = "5Min",
                intradayReporting = "continuous",
            )
            PortfolioHistoryRange.ONE_WEEK -> GetPortfolioHistoryRequestDto(
                target = target,
                period = "1W",
                timeframe = "1H",
                intradayReporting = "continuous",
                pnlReset = "no_reset",
            )
            else -> {
                val (startSec, endSec) = range.calendarWindowEpochSeconds(nowSec)
                GetPortfolioHistoryRequestDto(
                    target = target,
                    timeframe = "1D",
                    start = VicuProtoJson.formatTimestamp(startSec),
                    end = VicuProtoJson.formatTimestamp(endSec),
                    pnlReset = "no_reset",
                )
            }
        }
        val response: GetPortfolioHistoryResponseDto = sendTradingRpc(
            path = VicuApiPaths.Trading.GET_PORTFOLIO_HISTORY,
            body = req,
            target = target,
        )
        return response.toPortfolioHistoryPoints()
    }

    override suspend fun listOrders(
        target: VicuAccountTargetDto,
        status: String,
        limit: Int,
        symbols: List<String>?,
        afterIso: String?,
    ): List<AlpacaOrder> {
        val protoStatus = when (status.lowercase()) {
            "open" -> "ORDER_STATUS_FILTER_OPEN"
            "closed" -> "ORDER_STATUS_FILTER_CLOSED"
            else -> "ORDER_STATUS_FILTER_ALL"
        }
        val normalizedSymbols = symbols.orEmpty()
            .map { it.trim().uppercase() }
            .filter { it.isNotEmpty() }
        val response: ListOrdersResponseDto = sendTradingRpc(
            path = VicuApiPaths.Trading.LIST_ORDERS,
            body = ListOrdersRequestDto(
                target = target,
                status = protoStatus,
                limit = limit.coerceIn(1, 500),
                symbols = normalizedSymbols.ifEmpty { null },
                after = VicuProtoJson.nonEmptyString(afterIso),
                nested = true,
            ),
            target = target,
        )
        return response.orders.map { it.toAlpacaOrder() }
    }

    override suspend fun getOrder(
        target: VicuAccountTargetDto,
        orderId: String,
        nested: Boolean,
    ): AlpacaOrder {
        val response: OrderEnvelopeResponseDto = sendTradingRpc(
            path = VicuApiPaths.Trading.GET_ORDER,
            body = GetOrderRequestDto(target = target, orderId = orderId.trim(), nested = nested),
            target = target,
        )
        return (response.order ?: throw ApiClientError.InvalidResponse).toAlpacaOrder()
    }

    override suspend fun placeOrder(
        target: VicuAccountTargetDto,
        draft: OrderDraft,
        clientOrderId: String?,
    ): AlpacaOrder {
        val payload = draft.requestPayload(clientOrderId)
        val request = PlaceOrderRequestDto.fromPayload(target, payload)
        val response: OrderEnvelopeResponseDto = sendTradingRpc(
            path = VicuApiPaths.Trading.PLACE_ORDER,
            body = request,
            target = target,
        )
        return (response.order ?: throw ApiClientError.InvalidResponse).toAlpacaOrder()
    }

    override suspend fun replaceOrder(
        target: VicuAccountTargetDto,
        orderId: String,
        request: AlpacaReplaceOrderRequest,
    ): AlpacaOrder {
        val dto = ReplaceOrderRequestDto.fromPayload(target, orderId, request)
        val response: OrderEnvelopeResponseDto = sendTradingRpc(
            path = VicuApiPaths.Trading.REPLACE_ORDER,
            body = dto,
            target = target,
        )
        return (response.order ?: throw ApiClientError.InvalidResponse).toAlpacaOrder()
    }

    override suspend fun cancelOrder(target: VicuAccountTargetDto, orderId: String) {
        sendTradingRpc<CancelOrderRequestDto, EmptyResponse>(
            path = VicuApiPaths.Trading.CANCEL_ORDER,
            body = CancelOrderRequestDto(target, orderId),
            target = target,
        )
    }

    @Serializable
    private data class VicuWatchlistAssetDto(
        val id: String? = null,
        val assetClass: String? = null,
        val exchange: String? = null,
        val symbol: String = "",
        val name: String? = null,
        val status: String? = null,
        val tradable: Boolean? = null,
        val marginable: Boolean? = null,
        val shortable: Boolean? = null,
        val easyToBorrow: Boolean? = null,
        val fractionable: Boolean? = null,
    ) {
        fun toDomain(): AlpacaWatchlistAsset = AlpacaWatchlistAsset(
            id = id,
            assetClass = assetClass,
            exchange = exchange,
            symbol = symbol.trim().uppercase(),
            name = name,
            status = status,
            tradable = tradable,
            marginable = marginable,
            shortable = shortable,
            easyToBorrow = easyToBorrow,
            fractionable = fractionable,
        )
    }

    @Serializable
    private data class VicuWatchlistDto(
        val id: String = "",
        val accountId: String? = null,
        val name: String = "",
        val createdAt: String? = null,
        val updatedAt: String? = null,
        val assets: List<VicuWatchlistAssetDto> = emptyList(),
        val symbols: List<String> = emptyList(),
    ) {
        fun toDomain(): AlpacaWatchlist {
            val resolvedAssets = if (assets.isNotEmpty()) {
                assets.map { it.toDomain() }.filter { it.symbol.isNotEmpty() }
            } else {
                symbols.map { AlpacaWatchlistAsset(symbol = it.trim().uppercase()) }.filter { it.symbol.isNotEmpty() }
            }
            return AlpacaWatchlist(
                id = id,
                accountId = accountId,
                name = name,
                createdAt = createdAt,
                updatedAt = updatedAt,
                assets = resolvedAssets,
            )
        }
    }

    @Serializable
    private data class WatchlistIdRequestDto(
        val target: VicuAccountTargetDto,
        val watchlistId: String,
    )

    @Serializable
    private data class CreateWatchlistRequestDto(
        val target: VicuAccountTargetDto,
        val name: String,
        val symbols: List<String>,
    )

    @Serializable
    private data class UpdateWatchlistRequestDto(
        val target: VicuAccountTargetDto,
        val watchlistId: String,
        val name: String,
        val symbols: List<String>,
    )

    @Serializable
    private data class WatchlistSymbolRequestDto(
        val target: VicuAccountTargetDto,
        val watchlistId: String,
        val symbol: String,
    )

    @Serializable
    private data class ListWatchlistsResponseDto(
        val watchlists: List<VicuWatchlistDto> = emptyList(),
    )

    @Serializable
    private data class WatchlistEnvelopeResponseDto(
        val watchlist: VicuWatchlistDto? = null,
    )

    override suspend fun listWatchlists(target: VicuAccountTargetDto): List<AlpacaWatchlist> {
        val response: ListWatchlistsResponseDto = sendTradingRpc(
            path = VicuApiPaths.Trading.LIST_WATCHLISTS,
            body = TargetOnlyRequestDto(target),
            target = target,
        )
        return response.watchlists.map { it.toDomain() }.filter { it.id.isNotEmpty() }
    }

    override suspend fun getWatchlist(target: VicuAccountTargetDto, watchlistId: String): AlpacaWatchlist {
        val response: WatchlistEnvelopeResponseDto = sendTradingRpc(
            path = VicuApiPaths.Trading.GET_WATCHLIST,
            body = WatchlistIdRequestDto(target, watchlistId.trim()),
            target = target,
        )
        return (response.watchlist ?: throw ApiClientError.InvalidResponse).toDomain()
    }

    override suspend fun createWatchlist(
        target: VicuAccountTargetDto,
        name: String,
        symbols: List<String>,
    ): AlpacaWatchlist {
        val cleanSymbols = symbols.map { it.trim().uppercase() }.filter { it.isNotEmpty() }.distinct()
        val response: WatchlistEnvelopeResponseDto = sendTradingRpc(
            path = VicuApiPaths.Trading.CREATE_WATCHLIST,
            body = CreateWatchlistRequestDto(target, name.trim(), cleanSymbols),
            target = target,
        )
        return (response.watchlist ?: throw ApiClientError.InvalidResponse).toDomain()
    }

    override suspend fun updateWatchlist(
        target: VicuAccountTargetDto,
        watchlistId: String,
        name: String,
        symbols: List<String>,
    ): AlpacaWatchlist {
        val cleanSymbols = symbols.map { it.trim().uppercase() }.filter { it.isNotEmpty() }.distinct()
        val response: WatchlistEnvelopeResponseDto = sendTradingRpc(
            path = VicuApiPaths.Trading.UPDATE_WATCHLIST,
            body = UpdateWatchlistRequestDto(target, watchlistId.trim(), name.trim(), cleanSymbols),
            target = target,
        )
        return (response.watchlist ?: throw ApiClientError.InvalidResponse).toDomain()
    }

    override suspend fun deleteWatchlist(target: VicuAccountTargetDto, watchlistId: String) {
        sendTradingRpc<WatchlistIdRequestDto, EmptyResponse>(
            path = VicuApiPaths.Trading.DELETE_WATCHLIST,
            body = WatchlistIdRequestDto(target, watchlistId.trim()),
            target = target,
        )
    }

    override suspend fun addWatchlistSymbol(
        target: VicuAccountTargetDto,
        watchlistId: String,
        symbol: String,
    ): AlpacaWatchlist {
        val response: WatchlistEnvelopeResponseDto = sendTradingRpc(
            path = VicuApiPaths.Trading.ADD_WATCHLIST_SYMBOL,
            body = WatchlistSymbolRequestDto(target, watchlistId.trim(), symbol.trim().uppercase()),
            target = target,
        )
        return (response.watchlist ?: throw ApiClientError.InvalidResponse).toDomain()
    }

    override suspend fun removeWatchlistSymbol(
        target: VicuAccountTargetDto,
        watchlistId: String,
        symbol: String,
    ): AlpacaWatchlist {
        val response: WatchlistEnvelopeResponseDto = sendTradingRpc(
            path = VicuApiPaths.Trading.REMOVE_WATCHLIST_SYMBOL,
            body = WatchlistSymbolRequestDto(target, watchlistId.trim(), symbol.trim().uppercase()),
            target = target,
        )
        return (response.watchlist ?: throw ApiClientError.InvalidResponse).toDomain()
    }

    private suspend inline fun <reified Req, reified Res> sendTradingRpc(
        path: String,
        body: Req,
        target: VicuAccountTargetDto,
    ): Res {
        val env = if (target.env == TradeEnvironment.PAPER.protoAccountEnv) {
            TradeEnvironment.PAPER
        } else {
            TradeEnvironment.LIVE
        }
        try {
            return serverClient.post(path = path, body = body, auth = VicuSigningAuthMode.REQUIRED_APP_SESSION)
        } catch (err: VicuServerError.ConnectError) {
            when (err.tradingReason) {
                VicuTradingErrorReason.BROKER_OAUTH_REQUIRED,
                VicuTradingErrorReason.BROKER_OAUTH_EXPIRED -> {
                    sessionCoordinator.markIdentityOAuthDisconnected(env, target.identityId)
                    onOAuthReconnectRequired?.invoke(env, target.identityId)
                    throw BrokerError.OAuthReconnectRequired(env, target.identityId, err.tradingReason!!)
                }
                VicuTradingErrorReason.BROKER_REJECTED -> {
                    // Normal broker business rejection must NEVER clear OAuth connection state.
                    throw BrokerError.BrokerRejected(err.message)
                }
                VicuTradingErrorReason.BROKER_OUTCOME_UNKNOWN -> throw BrokerError.OutcomeUnknown
                null -> {
                    if (err.statusCode == 400) throw BrokerError.BrokerRejected(err.message)
                    throw err
                }
            }
        }
    }
}
