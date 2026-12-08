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
            get() = code.equals("unimplemented", ignoreCase = true) || statusCode == 404 || statusCode == 501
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
        const val LIST_WATCHLISTS = "vicu.app.v1.TradingService/ListWatchlists"
        const val GET_WATCHLIST = "vicu.app.v1.TradingService/GetWatchlist"
        const val CREATE_WATCHLIST = "vicu.app.v1.TradingService/CreateWatchlist"
        const val UPDATE_WATCHLIST = "vicu.app.v1.TradingService/UpdateWatchlist"
        const val DELETE_WATCHLIST = "vicu.app.v1.TradingService/DeleteWatchlist"
        const val ADD_WATCHLIST_SYMBOL = "vicu.app.v1.TradingService/AddWatchlistSymbol"
        const val REMOVE_WATCHLIST_SYMBOL = "vicu.app.v1.TradingService/RemoveWatchlistSymbol"
    }

    object Market {
        const val GET_QUOTES = "vicu.app.v1.MarketService/GetQuotes"
        const val GET_DEPTH = "vicu.app.v1.MarketService/GetDepth"
        const val GET_CANDLESTICKS = "vicu.app.v1.MarketService/GetCandlesticks"
        const val GET_OPTION_CHAIN_EXPIRIES = "vicu.app.v1.MarketService/GetOptionChainExpiries"
        const val GET_OPTION_CHAIN = "vicu.app.v1.MarketService/GetOptionChain"
        const val GET_OPTION_QUOTES = "vicu.app.v1.MarketService/GetOptionQuotes"
        const val QUOTES_WEBSOCKET = "ws/v1/market/quotes"
    }

    object Themes {
        const val LIST_THEMES = "vicu.app.v1.ThemeService/ListThemes"
        const val GET_THEME = "vicu.app.v1.ThemeService/GetTheme"
    }

    object Companies {
        const val SEARCH_COMPANIES = "vicu.app.v1.CompanyService/SearchCompanies"
        const val BATCH_GET_COMPANY_BRIEFS = "vicu.app.v1.CompanyService/BatchGetCompanyBriefs"
    }

    object MarketIntelligence {
        const val GET_MARKET_TEMPERATURE = "vicu.app.v1.MarketIntelligenceService/GetMarketTemperature"
        const val GET_MARKET_PULSE = "vicu.app.v1.MarketIntelligenceService/GetMarketPulse"
        const val GET_THEME_BRIEF = "vicu.app.v1.MarketIntelligenceService/GetThemeBrief"
        const val GET_STOCK_INSIGHT = "vicu.app.v1.MarketIntelligenceService/GetStockInsight"
    }

    object AlpacaTrading {
        const val ACCOUNT = "v2/account"
        const val ACCOUNT_ACTIVITIES = "v2/account/activities"
        const val POSITIONS = "v2/positions"
        const val ORDERS = "v2/orders"
        const val ASSETS = "v2/assets"
        const val OPTION_CONTRACTS = "v2/options/contracts"
        const val WATCHLISTS = "v2/watchlists"
        const val MARKET_CLOCK = "v3/clock"
        const val PORTFOLIO_HISTORY = "v2/account/portfolio/history"
        fun position(symbolOrId: String): String = "v2/positions/${encodeSegment(symbolOrId)}"
        fun asset(symbolOrId: String): String = "v2/assets/${encodeSegment(symbolOrId)}"
        fun marketCalendar(market: String): String = "v3/calendar/${encodeSegment(market)}"
        fun order(id: String): String = "v2/orders/${encodeSegment(id)}"
        fun watchlist(id: String): String = "v2/watchlists/${encodeSegment(id)}"
        fun watchlistSymbol(id: String, symbol: String): String =
            "v2/watchlists/${encodeSegment(id)}/${encodeSegment(symbol)}"

        private fun encodeSegment(raw: String): String =
            java.net.URLEncoder.encode(raw.trim(), "UTF-8").replace("+", "%20")
    }

    object AlpacaMarketData {
        const val STOCK_BARS = "v2/stocks/bars"
        const val STOCK_SNAPSHOTS = "v2/stocks/snapshots"
        const val STOCK_LATEST_BARS = "v2/stocks/bars/latest"
        const val STOCK_LATEST_QUOTES = "v2/stocks/quotes/latest"
        const val STOCK_LATEST_TRADES = "v2/stocks/trades/latest"
        const val STOCK_QUOTES = "v2/stocks/quotes"
        const val OPTION_SNAPSHOTS = "v1beta1/options/snapshots"
        const val OPTION_BARS = "v1beta1/options/bars"
        const val OPTION_TRADES = "v1beta1/options/trades"
        const val OPTION_LATEST_TRADES = "v1beta1/options/trades/latest"
        const val NEWS = "v1beta1/news"
        const val MOST_ACTIVE_STOCKS = "v1beta1/screener/stocks/most-actives"
        const val TOP_MARKET_MOVERS = "v1beta1/screener/stocks/movers"

        fun optionChain(underlyingSymbol: String): String =
            "v1beta1/options/snapshots/${encodeSegment(underlyingSymbol)}"

        private fun encodeSegment(raw: String): String =
            java.net.URLEncoder.encode(raw.trim(), "UTF-8").replace("+", "%20")
    }

    object AlpacaStreams {
        const val MARKET_DATA_WS_BASE_URL = "wss://stream.data.alpaca.markets"
    }
}
