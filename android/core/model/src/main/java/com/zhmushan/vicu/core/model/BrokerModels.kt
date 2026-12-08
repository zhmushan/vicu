package com.zhmushan.vicu.core.model

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import java.math.BigDecimal
import java.math.MathContext
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeParseException

/**
 * Decodes either JSON string or JSON numeric primitives into a canonical decimal string
 * without passing values through Double or Float.
 */
object FlexibleDecimalStringSerializer : KSerializer<String?> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("FlexibleDecimalString", PrimitiveKind.STRING)

    @OptIn(ExperimentalSerializationApi::class)
    override fun serialize(encoder: Encoder, value: String?) {
        if (value == null) {
            encoder.encodeNull()
        } else {
            encoder.encodeString(value)
        }
    }

    override fun deserialize(decoder: Decoder): String? {
        val jsonDecoder = decoder as? JsonDecoder ?: return decoder.decodeString()
        val element = jsonDecoder.decodeJsonElement()
        if (element is JsonNull) return null
        val primitive = element as? JsonPrimitive ?: return null
        val raw = primitive.content.trim()
        return raw.takeIf { it.isNotEmpty() }
    }
}

@Serializable
data class AlpacaAccount(
    val id: String,
    @SerialName("account_number") val accountNumber: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    val status: String? = null,
    val currency: String? = null,
    @SerialName("buying_power") val buyingPower: String? = null,
    @SerialName("regt_buying_power") val regtBuyingPower: String? = null,
    @SerialName("daytrading_buying_power") val daytradingBuyingPower: String? = null,
    @SerialName("effective_buying_power") val effectiveBuyingPower: String? = null,
    @SerialName("non_marginable_buying_power") val nonMarginableBuyingPower: String? = null,
    @SerialName("options_buying_power") val optionsBuyingPower: String? = null,
    @SerialName("bod_dtbp") val bodDtbp: String? = null,
    val cash: String? = null,
    @SerialName("accrued_fees") val accruedFees: String? = null,
    @SerialName("portfolio_value") val portfolioValue: String? = null,
    @SerialName("pattern_day_trader") val patternDayTrader: Boolean? = null,
    @SerialName("trading_blocked") val tradingBlocked: Boolean? = null,
    @SerialName("transfers_blocked") val transfersBlocked: Boolean? = null,
    @SerialName("account_blocked") val accountBlocked: Boolean? = null,
    @SerialName("trade_suspended_by_user") val tradeSuspendedByUser: Boolean? = null,
    val multiplier: String? = null,
    @SerialName("shorting_enabled") val shortingEnabled: Boolean? = null,
    val equity: String? = null,
    @SerialName("last_equity") val lastEquity: String? = null,
    @SerialName("long_market_value") val longMarketValue: String? = null,
    @SerialName("short_market_value") val shortMarketValue: String? = null,
    @SerialName("position_market_value") val positionMarketValue: String? = null,
    @SerialName("initial_margin") val initialMargin: String? = null,
    @SerialName("maintenance_margin") val maintenanceMargin: String? = null,
    @SerialName("last_maintenance_margin") val lastMaintenanceMargin: String? = null,
    val sma: String? = null,
    @SerialName("daytrade_count") val daytradeCount: Int? = null,
    @SerialName("balance_asof") val balanceAsOf: String? = null,
    @SerialName("crypto_status") val cryptoStatus: String? = null,
    @SerialName("options_approved_level") val optionsApprovedLevel: Int? = null,
    @SerialName("options_trading_level") val optionsTradingLevel: Int? = null,
    @SerialName("crypto_tier") val cryptoTier: Int? = null,
    @SerialName("intraday_adjustments") val intradayAdjustments: String? = null,
    @SerialName("pending_reg_taf_fees") val pendingRegTafFees: String? = null,
) {
    val equityDecimal: BigDecimal?
        get() = NumberParser.decimal(equity) ?: NumberParser.decimal(portfolioValue)

    val lastEquityDecimal: BigDecimal?
        get() = NumberParser.decimal(lastEquity)

    val dayChangeDecimal: BigDecimal?
        get() {
            val current = equityDecimal ?: return null
            val previous = lastEquityDecimal ?: return null
            return current.subtract(previous)
        }

    val dayChangePercentDecimal: BigDecimal?
        get() {
            val change = dayChangeDecimal ?: return null
            val previous = lastEquityDecimal ?: return null
            if (previous.compareTo(BigDecimal.ZERO) <= 0) return null
            return change.divide(previous, MathContext.DECIMAL128)
        }

    val buyingPowerDecimal: BigDecimal?
        get() = NumberParser.decimal(buyingPower)

    val cashDecimal: BigDecimal?
        get() = NumberParser.decimal(cash)

    val longMarketValueDecimal: BigDecimal?
        get() = NumberParser.decimal(longMarketValue)

    val shortMarketValueDecimal: BigDecimal?
        get() = NumberParser.decimal(shortMarketValue)

    val nonMarginableBuyingPowerDecimal: BigDecimal?
        get() = NumberParser.decimal(nonMarginableBuyingPower)

    val multiplierDecimal: BigDecimal?
        get() = NumberParser.decimal(multiplier)
}

enum class PositionAssetCategory(val rawValue: String) {
    STOCK("stock"),
    ETF("etf"),
    OPTION("option"),
    CRYPTO("crypto"),
    ;

    companion object {
        private val knownEtfSymbols: Set<String> = setOf(
            "ARKK", "BIL", "BOXX", "DIA", "EEM", "EFA", "GLD", "HYG", "IAU", "ICLN",
            "IEF", "IJH", "IWM", "IYR", "KWEB", "LQD", "MBB", "QQQ", "SCHD", "SHV",
            "SHY", "SLV", "SMH", "SOXX", "SPY", "TLT", "TQQQ", "UNG", "USO", "VEA",
            "VGT", "VNQ", "VOO", "VTI", "VTV", "VUG", "VXUS", "XBI", "XLE", "XLF",
            "XLK", "XLU", "XLY",
        )

        fun resolve(symbol: String, assetClass: String? = null): PositionAssetCategory {
            val normalizedClass = assetClass?.trim()?.lowercase().orEmpty()
            val normalizedSymbol = symbol.trim().uppercase().replace(" ", "")

            if (normalizedClass.contains("crypto") || normalizedSymbol.contains("/")) {
                return CRYPTO
            }
            if (normalizedClass.contains("option") || looksLikeOptionSymbol(normalizedSymbol)) {
                return OPTION
            }
            if (normalizedClass.contains("etf") || normalizedSymbol in knownEtfSymbols) {
                return ETF
            }
            return STOCK
        }

        private fun looksLikeOptionSymbol(symbol: String): Boolean {
            if (symbol.length < 15) return false
            val suffix = symbol.takeLast(15)
            val date = suffix.substring(0, 6)
            val type = suffix[6]
            val strike = suffix.substring(7, 15)
            return date.all { it.isDigit() } && (type == 'C' || type == 'P') && strike.all { it.isDigit() }
        }
    }
}

@Serializable
data class AlpacaPosition(
    @SerialName("asset_id") val assetId: String? = null,
    val symbol: String,
    val exchange: String? = null,
    @SerialName("asset_class") val assetClass: String? = null,
    @SerialName("asset_marginable") val assetMarginable: Boolean? = null,
    @SerialName("qty") val quantity: String? = null,
    @SerialName("qty_available") val quantityAvailable: String? = null,
    @SerialName("avg_entry_price") val averageEntryPrice: String? = null,
    val side: String? = null,
    @SerialName("market_value") val marketValue: String? = null,
    @SerialName("cost_basis") val costBasis: String? = null,
    @SerialName("unrealized_pl") val unrealizedPl: String? = null,
    @SerialName("unrealized_plpc") val unrealizedPlpc: String? = null,
    @SerialName("unrealized_intraday_pl") val unrealizedIntradayPl: String? = null,
    @SerialName("unrealized_intraday_plpc") val unrealizedIntradayPlpc: String? = null,
    @SerialName("current_price") val currentPrice: String? = null,
    @SerialName("lastday_price") val lastDayPrice: String? = null,
    @SerialName("change_today") val changeToday: String? = null,
) {
    val stableId: String
        get() = assetId?.takeIf { it.isNotBlank() } ?: symbol

    val assetCategory: PositionAssetCategory
        get() = PositionAssetCategory.resolve(symbol = symbol, assetClass = assetClass)

    val quantityDecimal: BigDecimal?
        get() = NumberParser.decimal(quantity)

    val quantityAvailableDecimal: BigDecimal?
        get() = NumberParser.decimal(quantityAvailable)

    val marketValueDecimal: BigDecimal?
        get() = NumberParser.decimal(marketValue)

    val unrealizedPlDecimal: BigDecimal?
        get() = NumberParser.decimal(unrealizedPl)

    val unrealizedPlpcDecimal: BigDecimal?
        get() = NumberParser.decimal(unrealizedPlpc)

    val currentPriceDecimal: BigDecimal?
        get() = NumberParser.decimal(currentPrice)

    val averageEntryPriceDecimal: BigDecimal?
        get() = NumberParser.decimal(averageEntryPrice)
}

@Serializable
data class AlpacaOrder(
    val id: String,
    @SerialName("client_order_id") val clientOrderId: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("submitted_at") val submittedAt: String? = null,
    @SerialName("filled_at") val filledAt: String? = null,
    @SerialName("expired_at") val expiredAt: String? = null,
    @SerialName("canceled_at") val canceledAt: String? = null,
    @SerialName("failed_at") val failedAt: String? = null,
    @SerialName("replaced_at") val replacedAt: String? = null,
    @SerialName("replaced_by") val replacedBy: String? = null,
    val replaces: String? = null,
    @SerialName("asset_id") val assetId: String? = null,
    val symbol: String,
    @SerialName("asset_class") val assetClass: String? = null,
    @SerialName("qty") val quantity: String? = null,
    @SerialName("filled_qty") val filledQuantity: String? = null,
    @SerialName("filled_avg_price") val filledAveragePrice: String? = null,
    val notional: String? = null,
    @SerialName("order_class") val orderClass: String? = null,
    @SerialName("order_type") val orderType: String? = null,
    val side: String? = null,
    val type: String? = null,
    @SerialName("position_intent") val positionIntent: String? = null,
    @SerialName("time_in_force") val timeInForce: String? = null,
    @SerialName("limit_price") val limitPrice: String? = null,
    @SerialName("stop_price") val stopPrice: String? = null,
    val status: String? = null,
    @SerialName("extended_hours") val extendedHours: Boolean? = null,
    val legs: List<AlpacaOrder>? = null,
    @SerialName("trail_percent") val trailPercent: String? = null,
    @SerialName("trail_price") val trailPrice: String? = null,
    @SerialName("hwm") val highWaterMark: String? = null,
    val subtag: String? = null,
    val source: String? = null,
    @SerialName("expires_at") val expiresAt: String? = null,
) {
    private val normalizedStatus: String?
        get() = status?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }

    val normalizedType: String
        get() = (type ?: orderType).orEmpty().trim().lowercase()

    val isNotionalOrder: Boolean
        get() = !notional.isNullOrBlank()

    private val isSupersededByReplacement: Boolean
        get() = !replacedBy.isNullOrBlank() || !replacedAt.isNullOrBlank()

    val isReplaced: Boolean
        get() = normalizedStatus == "replaced" || isSupersededByReplacement

    val isOpenOrder: Boolean
        get() = normalizedStatus in OPEN_STATUSES

    val isClosedOrder: Boolean
        get() = !isOpenOrder

    val supportsCancellation: Boolean
        get() = !isSupersededByReplacement && normalizedStatus in CANCELLABLE_STATUSES

    val editablePriceField: AlpacaOrderPriceField?
        get() = when (normalizedType) {
            "limit" -> AlpacaOrderPriceField.LIMIT_PRICE
            "stop" -> AlpacaOrderPriceField.STOP_PRICE
            "stop_limit" -> if (limitPrice.isNullOrBlank() && !stopPrice.isNullOrBlank()) {
                AlpacaOrderPriceField.STOP_PRICE
            } else {
                AlpacaOrderPriceField.LIMIT_PRICE
            }
            "trailing_stop" -> AlpacaOrderPriceField.TRAIL
            else -> null
        }

    val supportsLimitPriceEditing: Boolean
        get() = normalizedType == "limit" || normalizedType == "stop_limit"

    val supportsStopPriceEditing: Boolean
        get() = normalizedType == "stop" || normalizedType == "stop_limit"

    val supportsPriceReplacement: Boolean
        get() = editablePriceField != null &&
            !isNotionalOrder &&
            !isSupersededByReplacement &&
            normalizedStatus in REPLACEABLE_STATUSES

    val hasRowActions: Boolean
        get() = supportsCancellation || supportsPriceReplacement

    val fillProgressFraction: Float
        get() {
            if (normalizedStatus == "filled") return 1f
            val total = NumberParser.decimal(quantity) ?: return 0f
            val filled = NumberParser.decimal(filledQuantity) ?: return 0f
            if (total <= BigDecimal.ZERO || filled <= BigDecimal.ZERO) return 0f
            val ratio = BigDecimalMath.ratio(filled, total) ?: return 0f
            return ratio.toFloat().coerceIn(0f, 1f)
        }

    companion object {
        val OPEN_STATUSES = setOf(
            "accepted",
            "accepted_for_bidding",
            "new",
            "pending_new",
            "partially_filled",
            "pending_cancel",
            "pending_replace",
            "held",
            "stopped",
            "suspended",
            "calculated",
        )

        val CANCELED_STATUSES = setOf(
            "canceled",
            "rejected",
            "expired",
            "failed",
        )

        private val CANCELLABLE_STATUSES = setOf(
            "accepted",
            "accepted_for_bidding",
            "new",
            "pending_new",
            "partially_filled",
            "held",
            "stopped",
            "suspended",
            "calculated",
        )

        private val REPLACEABLE_STATUSES = setOf(
            "new",
            "partially_filled",
            "accepted",
            "pending_new",
            "held",
        )
    }
}

enum class AlpacaOrderPriceField(val rawValue: String) {
    LIMIT_PRICE("limitPrice"),
    STOP_PRICE("stopPrice"),
    TRAIL("trail"),
    ;

    fun currentValue(order: AlpacaOrder): String? = when (this) {
        LIMIT_PRICE -> order.limitPrice
        STOP_PRICE -> order.stopPrice
        TRAIL -> order.trailPrice ?: order.trailPercent
    }
}

@Serializable
data class AlpacaTakeProfitRequest(
    @SerialName("limit_price") val limitPrice: String,
)

@Serializable
data class AlpacaStopLossRequest(
    @SerialName("stop_price") val stopPrice: String,
    @SerialName("limit_price") val limitPrice: String? = null,
)

@Serializable
data class AlpacaOrderRequest(
    val symbol: String,
    val qty: String? = null,
    val notional: String? = null,
    val side: String,
    val type: String,
    @SerialName("position_intent") val positionIntent: String? = null,
    @SerialName("time_in_force") val timeInForce: String,
    @SerialName("limit_price") val limitPrice: String? = null,
    @SerialName("stop_price") val stopPrice: String? = null,
    @SerialName("trail_price") val trailPrice: String? = null,
    @SerialName("trail_percent") val trailPercent: String? = null,
    @SerialName("extended_hours") val extendedHours: Boolean? = null,
    @SerialName("client_order_id") val clientOrderId: String? = null,
    @SerialName("order_class") val orderClass: String? = null,
    @SerialName("take_profit") val takeProfit: AlpacaTakeProfitRequest? = null,
    @SerialName("stop_loss") val stopLoss: AlpacaStopLossRequest? = null,
)

@Serializable
data class AlpacaReplaceOrderRequest(
    val qty: String? = null,
    val notional: String? = null,
    @SerialName("time_in_force") val timeInForce: String? = null,
    @SerialName("limit_price") val limitPrice: String? = null,
    @SerialName("stop_price") val stopPrice: String? = null,
    val trail: String? = null,
    @SerialName("client_order_id") val clientOrderId: String? = null,
) {
    companion object {
        fun modify(
            limitPrice: String? = null,
            stopPrice: String? = null,
            trail: String? = null,
            quantity: String? = null,
            timeInForce: TimeInForce? = null,
            clientOrderId: String? = null,
        ): AlpacaReplaceOrderRequest = AlpacaReplaceOrderRequest(
            qty = quantity?.takeIf { it.isNotBlank() },
            notional = null,
            timeInForce = timeInForce?.rawValue,
            limitPrice = limitPrice?.takeIf { it.isNotBlank() },
            stopPrice = stopPrice?.takeIf { it.isNotBlank() },
            trail = trail?.takeIf { it.isNotBlank() },
            clientOrderId = clientOrderId?.takeIf { it.isNotBlank() },
        )
    }
}

@Serializable
data class AlpacaAsset(
    val id: String,
    @SerialName("class") val assetClass: String? = null,
    val exchange: String? = null,
    val symbol: String,
    val name: String? = null,
    val status: String? = null,
    val tradable: Boolean? = null,
    val marginable: Boolean? = null,
    @Serializable(with = FlexibleDecimalStringSerializer::class)
    @SerialName("maintenance_margin_requirement")
    val maintenanceMarginRequirement: String? = null,
    @SerialName("margin_requirement_long") val marginRequirementLong: String? = null,
    @SerialName("margin_requirement_short") val marginRequirementShort: String? = null,
    val shortable: Boolean? = null,
    @SerialName("easy_to_borrow") val easyToBorrow: Boolean? = null,
    @SerialName("borrow_status") val borrowStatus: String? = null,
    val fractionable: Boolean? = null,
    val attributes: List<String>? = null,
)

enum class MarketSessionKind(val rawValue: String) {
    OVERNIGHT("overnight"),
    PRE_MARKET("preMarket"),
    REGULAR("regular"),
    AFTER_HOURS("afterHours"),
}

@Serializable
data class AlpacaClock(
    val timestamp: String? = null,
    @SerialName("is_market_day") val isMarketDay: Boolean = false,
    @SerialName("is_open") val isOpen: Boolean = false,
    @SerialName("next_open") val nextOpen: String? = null,
    @SerialName("next_close") val nextClose: String? = null,
    val phase: String? = null,
    @SerialName("phase_until") val phaseUntil: String? = null,
) {
    val activeSession: MarketSessionKind?
        get() {
            val normalizedPhase = phase?.trim()?.lowercase() ?: return null
            if (normalizedPhase.contains("overnight")) {
                return MarketSessionKind.OVERNIGHT
            }
            if (!isMarketDay) return null
            if (isOpen || normalizedPhase == "open") {
                return MarketSessionKind.REGULAR
            }
            if (normalizedPhase.contains("pre")) {
                return MarketSessionKind.PRE_MARKET
            }
            if (normalizedPhase.contains("post") || normalizedPhase.contains("after")) {
                return MarketSessionKind.AFTER_HOURS
            }
            return null
        }
}

typealias AlpacaMarketClock = AlpacaClock

@Serializable
data class AlpacaCalendarDay(
    val date: String,
    @SerialName("core_start") val coreStart: String,
    @SerialName("core_end") val coreEnd: String,
    @SerialName("pre_start") val preStart: String? = null,
    @SerialName("pre_end") val preEnd: String? = null,
    @SerialName("post_start") val postStart: String? = null,
    @SerialName("post_end") val postEnd: String? = null,
    @SerialName("settlement_date") val settlementDate: String? = null,
)

data class BrokerMarketSchedule(
    val clock: AlpacaClock,
    val calendar: List<AlpacaCalendarDay>,
    val overnightCalendar: List<AlpacaCalendarDay>,
)

enum class PortfolioHistoryRange(val title: String) {
    ONE_DAY("1D"),
    ONE_WEEK("1W"),
    ONE_MONTH("1M"),
    THREE_MONTHS("3M"),
    ONE_YEAR("1Y"),
    YEAR_TO_DATE("YTD"),
    ;

    fun calendarWindowEpochSeconds(nowEpochSeconds: Long = Instant.now().epochSecond): Pair<Long, Long> {
        val nyZone = ZoneId.of("America/New_York")
        val endZdt = ZonedDateTime.ofInstant(Instant.ofEpochSecond(nowEpochSeconds), nyZone)
        val startZdt = when (this) {
            ONE_DAY -> endZdt.minusDays(1)
            ONE_WEEK -> endZdt.minusDays(7)
            ONE_MONTH -> endZdt.minusMonths(1)
            THREE_MONTHS -> endZdt.minusMonths(3)
            ONE_YEAR -> endZdt.minusYears(1)
            YEAR_TO_DATE -> ZonedDateTime.of(endZdt.year, 1, 1, 0, 0, 0, 0, nyZone)
        }
        val startSec = startZdt.toEpochSecond()
        val endSec = endZdt.toEpochSecond()
        return if (endSec <= startSec) {
            startSec to (startSec + 86_400L)
        } else {
            startSec to endSec
        }
    }
}

data class PortfolioHistoryPoint(
    val timestampEpochSeconds: Long,
    val equity: BigDecimal,
    val profitLoss: BigDecimal?,
    val profitLossPercent: BigDecimal?,
)

@Serializable
data class AlpacaWatchlistAsset(
    val id: String? = null,
    @SerialName("class") val assetClass: String? = null,
    val exchange: String? = null,
    val symbol: String,
    val name: String? = null,
    val status: String? = null,
    val tradable: Boolean? = null,
    val marginable: Boolean? = null,
    val shortable: Boolean? = null,
    @SerialName("easy_to_borrow") val easyToBorrow: Boolean? = null,
    val fractionable: Boolean? = null,
)

@Serializable
data class AlpacaWatchlist(
    val id: String,
    @SerialName("account_id") val accountId: String? = null,
    val name: String,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    val assets: List<AlpacaWatchlistAsset>? = null,
) {
    val symbols: List<String>
        get() = assets.orEmpty()
            .map { it.symbol.trim().uppercase() }
            .filter { it.isNotEmpty() }
            .distinct()

    val isDefaultFavorites: Boolean
        get() {
            val normalized = name.trim().lowercase()
            return normalized == "favorites" ||
                normalized == "my watchlist" ||
                normalized == "自选" ||
                normalized == "primary"
        }
}

enum class AccountActivityKind(val rawValue: String) {
    ALL("all"),
    FILL("FILL"),
    DIV("DIV"),
    TRANS("TRANS"),
    FEE("FEE"),
    OTHER("OTHER"),
    ;

    companion object {
        fun resolve(activityType: String?): AccountActivityKind {
            val normalized = activityType?.trim()?.uppercase().orEmpty()
            return when {
                normalized == "FILL" -> FILL
                normalized.startsWith("DIV") -> DIV
                normalized in setOf("CSD", "CSW", "ACATC", "ACATS", "TRANS", "JNLC", "JNLS") -> TRANS
                normalized in setOf("FEE", "CFEE", "REG", "TAF", "MAF") -> FEE
                else -> OTHER
            }
        }
    }
}

@Serializable
data class AlpacaAccountActivity(
    val id: String,
    @SerialName("activity_type") val activityType: String,
    val date: String? = null,
    @SerialName("transaction_time") val transactionTime: String? = null,
    @SerialName("net_amount")
    @Serializable(with = NullableBigDecimalSerializer::class)
    val netAmount: BigDecimal? = null,
    val description: String? = null,
    val symbol: String? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val qty: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val price: BigDecimal? = null,
    val side: String? = null,
    @SerialName("order_id") val orderId: String? = null,
    @SerialName("per_share_amount")
    @Serializable(with = NullableBigDecimalSerializer::class)
    val perShareAmount: BigDecimal? = null,
    val status: String? = null,
) {
    val kind: AccountActivityKind
        get() = AccountActivityKind.resolve(activityType)

    val effectiveTimestampIso: String?
        get() = transactionTime?.takeIf { it.isNotBlank() } ?: date?.takeIf { it.isNotBlank() }
}

data class AlpacaAccountActivitiesPage(
    val items: List<AlpacaAccountActivity>,
    val nextPageToken: String? = null,
)

/**
 * Full 5-state US equities session status for Markets HUD and 24-hour trading timeline.
 */
enum class MarketDisplaySession(val rawValue: String) {
    OVERNIGHT("overnight"),
    PRE_MARKET("preMarket"),
    REGULAR("regular"),
    AFTER_HOURS("afterHours"),
    CLOSED("closed"),
    ;

    val isTrading: Boolean
        get() = this != CLOSED

    val isExtended: Boolean
        get() = this == PRE_MARKET || this == AFTER_HOURS || this == OVERNIGHT

    companion object {
        fun fromSessionKind(kind: MarketSessionKind?): MarketDisplaySession = when (kind) {
            MarketSessionKind.OVERNIGHT -> OVERNIGHT
            MarketSessionKind.PRE_MARKET -> PRE_MARKET
            MarketSessionKind.REGULAR -> REGULAR
            MarketSessionKind.AFTER_HOURS -> AFTER_HOURS
            null -> CLOSED
        }
    }
}

data class MarketSessionInterval(
    val kind: MarketDisplaySession,
    val startEpochSeconds: Long,
    val endEpochSeconds: Long,
)

data class MarketSessionProgress(
    val session: MarketDisplaySession,
    val progressFraction: BigDecimal,
    val remainingDurationLabel: String?,
)

data class MarketSessionSnapshot(
    val session: MarketDisplaySession,
    val clock: AlpacaClock?,
    val nextTransitionEpochSeconds: Long?,
    val isNextTransitionOpen: Boolean,
    val intervals: List<MarketSessionInterval> = emptyList(),
    val progress: MarketSessionProgress? = null,
)

object MarketSessionSchedule {
    private val nyZone: ZoneId = ZoneId.of("America/New_York")

    fun resolveSnapshot(
        schedule: BrokerMarketSchedule?,
        nowEpochSeconds: Long = Instant.now().epochSecond,
    ): MarketSessionSnapshot {
        val clock = schedule?.clock
        val active = clock?.activeSession
        val session = when {
            active != null -> MarketDisplaySession.fromSessionKind(active)
            clock?.isOpen == true -> MarketDisplaySession.REGULAR
            else -> inferFromClockAndCalendar(schedule, nowEpochSeconds)
        }

        val phaseUntilEpoch = parseInstantSeconds(clock?.phaseUntil)
        val nextOpenEpoch = parseInstantSeconds(clock?.nextOpen)
        val nextCloseEpoch = parseInstantSeconds(clock?.nextClose)

        val (transitionEpoch, isNextOpen) = when {
            session == MarketDisplaySession.CLOSED && nextOpenEpoch != null -> nextOpenEpoch to true
            phaseUntilEpoch != null && phaseUntilEpoch > nowEpochSeconds -> phaseUntilEpoch to false
            session == MarketDisplaySession.REGULAR && nextCloseEpoch != null -> nextCloseEpoch to false
            nextOpenEpoch != null -> nextOpenEpoch to true
            else -> null to (session == MarketDisplaySession.CLOSED)
        }

        val intervals = buildIntervals(schedule, nowEpochSeconds)
        val currentInterval = intervals.firstOrNull {
            it.kind == session && nowEpochSeconds in it.startEpochSeconds..it.endEpochSeconds
        }
        val progress = currentInterval?.let { interval ->
            val span = (interval.endEpochSeconds - interval.startEpochSeconds).coerceAtLeast(1L)
            val elapsed = (nowEpochSeconds - interval.startEpochSeconds).coerceIn(0L, span)
            val fraction = BigDecimalMath.safeDivide(
                BigDecimal.valueOf(elapsed),
                BigDecimal.valueOf(span),
                scale = 4,
            ) ?: BigDecimal.ZERO
            MarketSessionProgress(
                session = session,
                progressFraction = fraction,
                remainingDurationLabel = formatDurationCompact(
                    (interval.endEpochSeconds - nowEpochSeconds).coerceAtLeast(0L),
                ),
            )
        }

        return MarketSessionSnapshot(
            session = session,
            clock = clock,
            nextTransitionEpochSeconds = transitionEpoch,
            isNextTransitionOpen = isNextOpen,
            intervals = intervals,
            progress = progress,
        )
    }

    private fun inferFromClockAndCalendar(
        schedule: BrokerMarketSchedule?,
        nowEpochSeconds: Long,
    ): MarketDisplaySession {
        val nowNy = ZonedDateTime.ofInstant(Instant.ofEpochSecond(nowEpochSeconds), nyZone)
        val todayStr = nowNy.toLocalDate().toString()
        val todayCal = schedule?.calendar?.firstOrNull { it.date == todayStr }
        if (todayCal != null) {
            val minuteOfDay = nowNy.hour * 60 + nowNy.minute
            val preStart = parseNyMinutes(todayCal.preStart) ?: (4 * 60)
            val coreStart = parseNyMinutes(todayCal.coreStart) ?: (9 * 60 + 30)
            val coreEnd = parseNyMinutes(todayCal.coreEnd) ?: (16 * 60)
            val postEnd = parseNyMinutes(todayCal.postEnd) ?: (20 * 60)
            return when {
                minuteOfDay in preStart until coreStart -> MarketDisplaySession.PRE_MARKET
                minuteOfDay in coreStart until coreEnd -> MarketDisplaySession.REGULAR
                minuteOfDay in coreEnd until postEnd -> MarketDisplaySession.AFTER_HOURS
                else -> {
                    val hasOvernight = schedule.overnightCalendar.any { it.date == todayStr }
                    if (hasOvernight && (minuteOfDay >= postEnd || minuteOfDay < preStart)) {
                        MarketDisplaySession.OVERNIGHT
                    } else {
                        MarketDisplaySession.CLOSED
                    }
                }
            }
        }
        val dayOfWeek = nowNy.dayOfWeek.value
        if (dayOfWeek in 1..5 && schedule == null) {
            val minuteOfDay = nowNy.hour * 60 + nowNy.minute
            return when {
                minuteOfDay in (4 * 60) until (9 * 60 + 30) -> MarketDisplaySession.PRE_MARKET
                minuteOfDay in (9 * 60 + 30) until (16 * 60) -> MarketDisplaySession.REGULAR
                minuteOfDay in (16 * 60) until (20 * 60) -> MarketDisplaySession.AFTER_HOURS
                else -> MarketDisplaySession.CLOSED
            }
        }
        return MarketDisplaySession.CLOSED
    }

    private fun buildIntervals(
        schedule: BrokerMarketSchedule?,
        nowEpochSeconds: Long,
    ): List<MarketSessionInterval> {
        val nowNy = ZonedDateTime.ofInstant(Instant.ofEpochSecond(nowEpochSeconds), nyZone)
        val date = nowNy.toLocalDate()
        val cal = schedule?.calendar?.firstOrNull { it.date == date.toString() }

        val overnightStart = ZonedDateTime.of(date.minusDays(1), LocalTime.of(20, 0), nyZone).toEpochSecond()
        val preStart = ZonedDateTime.of(date, parseLocalTime(cal?.preStart) ?: LocalTime.of(4, 0), nyZone).toEpochSecond()
        val coreStart = ZonedDateTime.of(date, parseLocalTime(cal?.coreStart) ?: LocalTime.of(9, 30), nyZone).toEpochSecond()
        val coreEnd = ZonedDateTime.of(date, parseLocalTime(cal?.coreEnd) ?: LocalTime.of(16, 0), nyZone).toEpochSecond()
        val postEnd = ZonedDateTime.of(date, parseLocalTime(cal?.postEnd) ?: LocalTime.of(20, 0), nyZone).toEpochSecond()

        return listOf(
            MarketSessionInterval(MarketDisplaySession.OVERNIGHT, overnightStart, preStart),
            MarketSessionInterval(MarketDisplaySession.PRE_MARKET, preStart, coreStart),
            MarketSessionInterval(MarketDisplaySession.REGULAR, coreStart, coreEnd),
            MarketSessionInterval(MarketDisplaySession.AFTER_HOURS, coreEnd, postEnd),
        )
    }

    private fun parseInstantSeconds(iso: String?): Long? {
        if (iso.isNullOrBlank()) return null
        return try {
            Instant.parse(iso.trim()).epochSecond
        } catch (_: DateTimeParseException) {
            null
        }
    }

    private fun parseNyMinutes(raw: String?): Int? {
        val t = parseLocalTime(raw) ?: return null
        return t.hour * 60 + t.minute
    }

    private fun parseLocalTime(raw: String?): LocalTime? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        return try {
            when {
                text.contains("T") -> ZonedDateTime.parse(text).withZoneSameInstant(nyZone).toLocalTime()
                text.length == 4 && text.all { it.isDigit() } ->
                    LocalTime.of(text.substring(0, 2).toInt(), text.substring(2, 4).toInt())
                text.contains(":") -> LocalTime.parse(if (text.length == 5) "$text:00" else text)
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun formatDurationCompact(seconds: Long): String {
        val safe = Duration.ofSeconds(seconds.coerceAtLeast(0L))
        val hours = safe.toHours()
        val minutes = (safe.toMinutes() % 60L)
        return when {
            hours > 0 -> "${hours}h ${minutes}m"
            else -> "${minutes}m"
        }
    }
}
