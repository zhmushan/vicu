package com.zhmushan.vicu.core.network.broker

import com.zhmushan.vicu.core.model.ActiveAccountContext
import com.zhmushan.vicu.core.model.AlpacaMarketDataFeed
import com.zhmushan.vicu.core.model.AlpacaRealtimeChannel
import com.zhmushan.vicu.core.model.AlpacaTradeUpdateEvent
import com.zhmushan.vicu.core.model.AssetRealtimeConnectionStatus
import com.zhmushan.vicu.core.model.AssetRealtimeEvent
import com.zhmushan.vicu.core.model.BrokerExecutionRoute
import com.zhmushan.vicu.core.model.ThemeDetailFrame
import com.zhmushan.vicu.core.model.ThemeQuotesFrame
import com.zhmushan.vicu.core.model.VicuLiveQuoteUpdate
import com.zhmushan.vicu.core.network.alpaca.AlpacaActivityStreamClient
import com.zhmushan.vicu.core.network.alpaca.AlpacaStockStreamClient
import com.zhmushan.vicu.core.network.vicuserver.VicuMarketStreamClient
import com.zhmushan.vicu.core.network.vicuserver.VicuMarketStreamState
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Coordinates lifecycle, authentication resets, and account-context transitions for
 * [VicuMarketStreamClient] (`/ws/v1/market/quotes`), [AlpacaStockStreamClient], and
 * [AlpacaActivityStreamClient] (`/stream` `trade_updates`).
 * Mirrors upstream `Services/Realtime/RealtimeEventCoordinator.swift`.
 */
class RealtimeEventCoordinator(
    private val vicuMarketStream: VicuMarketStreamClient,
    private val alpacaStockStream: AlpacaStockStreamClient,
    private val alpacaActivityStream: AlpacaActivityStreamClient = AlpacaActivityStreamClient(),
) {
    val vicuConnectionState: StateFlow<VicuMarketStreamState>
        get() = vicuMarketStream.connectionState

    val quoteUpdates: SharedFlow<VicuLiveQuoteUpdate>
        get() = vicuMarketStream.quoteUpdates

    val themeQuotesFrames: SharedFlow<ThemeQuotesFrame>
        get() = vicuMarketStream.themeQuotesFrames

    val themeDetailFrames: SharedFlow<ThemeDetailFrame>
        get() = vicuMarketStream.themeDetailFrames

    val alpacaConnectionStatus: StateFlow<AssetRealtimeConnectionStatus>
        get() = alpacaStockStream.status

    val alpacaEvents: SharedFlow<AssetRealtimeEvent>
        get() = alpacaStockStream.events

    val tradeUpdateStatus: StateFlow<AssetRealtimeConnectionStatus>
        get() = alpacaActivityStream.status

    val tradeUpdates: SharedFlow<AlpacaTradeUpdateEvent>
        get() = alpacaActivityStream.tradeUpdates

    fun setForegroundActive(active: Boolean) {
        vicuMarketStream.setForegroundActive(active)
        alpacaStockStream.setForegroundActive(active)
        alpacaActivityStream.setForegroundActive(active)
    }

    fun onAccountContextChanged(
        context: ActiveAccountContext?,
        feed: AlpacaMarketDataFeed = AlpacaMarketDataFeed.IEX,
    ) {
        if (context == null) {
            alpacaStockStream.configure(null, feed)
            alpacaActivityStream.configure(null)
            vicuMarketStream.disconnectAll(clearSubscriptions = true)
            return
        }
        when (val route = context.route) {
            is BrokerExecutionRoute.Direct -> {
                alpacaStockStream.configure(route.credentials, feed)
                alpacaActivityStream.configure(route.credentials)
            }
            is BrokerExecutionRoute.VicuManaged -> {
                alpacaStockStream.configure(null, feed)
                alpacaActivityStream.configure(null)
            }
        }
    }

    fun emitSimulatedTradeUpdate(event: AlpacaTradeUpdateEvent) {
        alpacaActivityStream.emitLocalEvent(event)
    }

    fun onVicuSessionRefreshed() {
        vicuMarketStream.resetAuthAndReconnect()
    }

    fun subscribeQuoteSymbols(symbols: Collection<String>) {
        vicuMarketStream.subscribeSymbols(symbols)
    }

    fun unsubscribeQuoteSymbols(symbols: Collection<String>) {
        vicuMarketStream.unsubscribeSymbols(symbols)
    }

    fun subscribeThemesCatalog() {
        vicuMarketStream.subscribeTopic(VicuMarketStreamClient.TOPIC_THEMES)
    }

    fun unsubscribeThemesCatalog() {
        vicuMarketStream.unsubscribeTopic(VicuMarketStreamClient.TOPIC_THEMES)
    }

    fun subscribeThemeDetail(slug: String) {
        val clean = slug.trim()
        if (clean.isNotEmpty()) {
            vicuMarketStream.subscribeTopic("${VicuMarketStreamClient.TOPIC_THEME_PREFIX}$clean")
        }
    }

    fun unsubscribeThemeDetail(slug: String) {
        val clean = slug.trim()
        if (clean.isNotEmpty()) {
            vicuMarketStream.unsubscribeTopic("${VicuMarketStreamClient.TOPIC_THEME_PREFIX}$clean")
        }
    }

    fun subscribeDirectAsset(symbol: String) {
        alpacaStockStream.subscribe(
            symbol,
            setOf(
                AlpacaRealtimeChannel.Trades,
                AlpacaRealtimeChannel.Quotes,
                AlpacaRealtimeChannel.MinuteBars,
                AlpacaRealtimeChannel.UpdatedBars,
                AlpacaRealtimeChannel.DailyBars,
                AlpacaRealtimeChannel.Statuses,
            ),
        )
    }

    fun unsubscribeDirectAsset(symbol: String) {
        alpacaStockStream.unsubscribe(
            symbol,
            setOf(
                AlpacaRealtimeChannel.Trades,
                AlpacaRealtimeChannel.Quotes,
                AlpacaRealtimeChannel.MinuteBars,
                AlpacaRealtimeChannel.UpdatedBars,
                AlpacaRealtimeChannel.DailyBars,
                AlpacaRealtimeChannel.Statuses,
            ),
        )
    }
}
