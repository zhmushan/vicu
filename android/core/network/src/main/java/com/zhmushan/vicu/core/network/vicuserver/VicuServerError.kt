package com.zhmushan.vicu.core.network.vicuserver

import com.zhmushan.vicu.core.model.TradeEnvironment
import com.zhmushan.vicu.core.network.signing.VicuTradingErrorReason

sealed class VicuServerError(message: String, cause: Throwable? = null) : Exception(message, cause) {
    data object UnauthenticatedSession :
        VicuServerError("Your Vicu session expired or was revoked. Please sign in again.")

    data class ConnectError(
        val statusCode: Int,
        val code: String?,
        override val message: String,
        val reason: String? = null,
        val metadata: Map<String, String> = emptyMap(),
    ) : VicuServerError(message) {
        val tradingReason: VicuTradingErrorReason?
            get() = VicuTradingErrorReason.fromRaw(reason)

        val isUnimplemented: Boolean
            get() = code == "unimplemented" || statusCode == 404 || statusCode == 501
    }
}

sealed class BrokerError(message: String, cause: Throwable? = null) : Exception(message, cause) {
    data class OAuthReconnectRequired(
        val environment: TradeEnvironment,
        val identityId: String?,
        val reason: VicuTradingErrorReason,
    ) : BrokerError("Alpaca OAuth authorization for ${environment.rawValue} has expired. Please reconnect.")

    data class BrokerRejected(override val message: String) : BrokerError(message)

    data object OutcomeUnknown :
        BrokerError("The broker didn't confirm this request. Refresh orders and positions before retrying.")

    data class UnsupportedCapability(override val message: String) : BrokerError(message)
}

sealed class ApiClientError(message: String, cause: Throwable? = null) : Exception(message, cause) {
    data object InvalidUrl : ApiClientError("Invalid request URL.")
    data object InvalidResponse : ApiClientError("Unexpected server response.")
    data class RequestFailed(val statusCode: Int, override val message: String) : ApiClientError(message)
    data class DecodingFailed(val targetType: String, override val message: String) :
        ApiClientError("Failed to decode $targetType: $message")
    data class Transport(override val message: String, override val cause: Throwable? = null) :
        ApiClientError(message, cause)
}

object VicuApiPaths {
    object Auth {
        const val START_ALPACA_OAUTH = "vicu.auth.v1.AuthService/StartAlpacaOAuth"
        const val LOGIN_WITH_ALPACA_OAUTH = "vicu.auth.v1.AuthService/LoginWithAlpacaOAuth"
        const val START_LINK_ALPACA_OAUTH = "vicu.auth.v1.AuthService/StartLinkAlpacaOAuth"
        const val LINK_ALPACA_OAUTH = "vicu.auth.v1.AuthService/LinkAlpacaOAuth"
        const val UNLINK_IDENTITY = "vicu.auth.v1.AuthService/UnlinkIdentity"
        const val DELETE_ACCOUNT = "vicu.auth.v1.AuthService/DeleteAccount"
        const val REFRESH = "vicu.auth.v1.AuthService/Refresh"
        const val LOGOUT = "vicu.auth.v1.AuthService/Logout"
        const val GET_ME = "vicu.auth.v1.AuthService/GetMe"
    }

    object Trading {
        const val GET_ACCOUNT = "vicu.app.v1.TradingService/GetAccount"
        const val GET_PORTFOLIO_HISTORY = "vicu.app.v1.TradingService/GetPortfolioHistory"
        const val LIST_POSITIONS = "vicu.app.v1.TradingService/ListPositions"
        const val CLOSE_POSITION = "vicu.app.v1.TradingService/ClosePosition"
        const val LIST_ORDERS = "vicu.app.v1.TradingService/ListOrders"
        const val GET_ORDER = "vicu.app.v1.TradingService/GetOrder"
        const val PLACE_ORDER = "vicu.app.v1.TradingService/PlaceOrder"
        const val REPLACE_ORDER = "vicu.app.v1.TradingService/ReplaceOrder"
        const val CANCEL_ORDER = "vicu.app.v1.TradingService/CancelOrder"
        const val GET_ASSET = "vicu.app.v1.TradingService/GetAsset"
        const val GET_MARKET_SCHEDULE = "vicu.app.v1.TradingService/GetMarketSchedule"
    }

    object AlpacaTrading {
        const val ACCOUNT = "v2/account"
        const val POSITIONS = "v2/positions"
        const val ORDERS = "v2/orders"
        const val MARKET_CLOCK = "v3/clock"
        const val PORTFOLIO_HISTORY = "v2/account/portfolio/history"
        fun position(symbolOrId: String): String = "v2/positions/${encodeSegment(symbolOrId)}"
        fun asset(symbolOrId: String): String = "v2/assets/${encodeSegment(symbolOrId)}"
        fun marketCalendar(market: String): String = "v3/calendar/${encodeSegment(market)}"
        fun order(id: String): String = "v2/orders/${encodeSegment(id)}"

        private fun encodeSegment(raw: String): String =
            java.net.URLEncoder.encode(raw.trim(), "UTF-8").replace("+", "%20")
    }
}
