package com.zhmushan.vicu.core.network.alpaca

import com.zhmushan.vicu.core.model.AlpacaCredentials
import com.zhmushan.vicu.core.model.AlpacaMarketBar
import com.zhmushan.vicu.core.model.AlpacaMarketDataFeed
import com.zhmushan.vicu.core.model.AlpacaRealtimeChannel
import com.zhmushan.vicu.core.model.AlpacaStockQuote
import com.zhmushan.vicu.core.model.AlpacaStockTrade
import com.zhmushan.vicu.core.model.AssetRealtimeConnectionStatus
import com.zhmushan.vicu.core.model.AssetRealtimeEvent
import com.zhmushan.vicu.core.model.BigDecimalMath
import com.zhmushan.vicu.core.network.vicuserver.VicuApiPaths
import com.zhmushan.vicu.core.network.vicuserver.VicuProtoJson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.math.BigDecimal
import java.util.concurrent.TimeUnit
import kotlin.math.min

/**
 * Direct Alpaca WebSocket market data client (`wss://stream.data.alpaca.markets/<feed>`).
 * Mirrors upstream `Services/Alpaca/AlpacaStockStreamClient.swift`, handling auth handshake,
 * differential subscriptions, array/single-object frame decoding, 406 connection-limit cooldowns,
 * 25s ping keepalive, and 6s idle disconnects.
 */
class AlpacaStockStreamClient(
    private val streamBaseUrl: String = VicuApiPaths.AlpacaStreams.MARKET_DATA_WS_BASE_URL,
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .pingInterval(25, TimeUnit.SECONDS)
        .build(),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private val _status = MutableStateFlow(AssetRealtimeConnectionStatus.DISCONNECTED)
    val status: StateFlow<AssetRealtimeConnectionStatus> = _status.asStateFlow()

    private val _events = MutableSharedFlow<AssetRealtimeEvent>(extraBufferCapacity = 256)
    val events: SharedFlow<AssetRealtimeEvent> = _events.asSharedFlow()

    private val lock = Any()
    private var credentials: AlpacaCredentials? = null
    private var currentFeed: AlpacaMarketDataFeed = AlpacaMarketDataFeed.IEX
    private var isForegroundActive: Boolean = false
    private var isAuthenticated: Boolean = false
    private var activeWebSocket: WebSocket? = null
    private var reconnectJob: Job? = null
    private var idleJob: Job? = null
    private var reconnectAttempts: Int = 0
    private var cooldownAttempt: Int = 0
    private var cooldownUntilMs: Long = 0L

    private val channelSymbols: MutableMap<AlpacaRealtimeChannel, MutableSet<String>> = linkedMapOf(
        AlpacaRealtimeChannel.Trades to linkedSetOf(),
        AlpacaRealtimeChannel.Quotes to linkedSetOf(),
        AlpacaRealtimeChannel.MinuteBars to linkedSetOf(),
        AlpacaRealtimeChannel.UpdatedBars to linkedSetOf(),
        AlpacaRealtimeChannel.DailyBars to linkedSetOf(),
        AlpacaRealtimeChannel.Statuses to linkedSetOf(),
    )

    @Serializable
    private data class AuthPayload(
        val action: String = "auth",
        val key: String,
        val secret: String,
    )

    @Serializable
    private data class SubscriptionCommandPayload(
        val action: String,
        val trades: List<String>? = null,
        val quotes: List<String>? = null,
        val bars: List<String>? = null,
        val updatedBars: List<String>? = null,
        val dailyBars: List<String>? = null,
        val statuses: List<String>? = null,
    )

    fun configure(credentials: AlpacaCredentials?, feed: AlpacaMarketDataFeed = AlpacaMarketDataFeed.IEX) {
        var shouldReconnect = false
        synchronized(lock) {
            val changed = this.credentials != credentials || this.currentFeed != feed
            this.credentials = credentials
            this.currentFeed = feed
            if (changed) {
                closeSocketLocked(AssetRealtimeConnectionStatus.DISCONNECTED)
                cooldownUntilMs = 0L
                cooldownAttempt = 0
                reconnectAttempts = 0
                shouldReconnect = credentials != null && isForegroundActive && hasAnySubscriptionLocked()
            }
        }
        if (shouldReconnect) ensureConnected()
    }

    fun setForegroundActive(active: Boolean) {
        var shouldConnect = false
        synchronized(lock) {
            isForegroundActive = active
            if (!active) {
                closeSocketLocked(AssetRealtimeConnectionStatus.DISCONNECTED)
            } else {
                shouldConnect = credentials != null && hasAnySubscriptionLocked()
            }
        }
        if (shouldConnect) ensureConnected()
    }

    fun subscribe(symbol: String, channels: Set<AlpacaRealtimeChannel>) {
        val clean = symbol.trim().uppercase()
        if (clean.isEmpty() || channels.isEmpty()) return
        val delta = linkedMapOf<AlpacaRealtimeChannel, List<String>>()
        var wsToSend: WebSocket? = null
        var shouldConnect = false
        synchronized(lock) {
            idleJob?.cancel()
            idleJob = null
            for (ch in channels) {
                val set = channelSymbols.getOrPut(ch) { linkedSetOf() }
                if (set.add(clean)) {
                    delta[ch] = listOf(clean)
                }
            }
            if (isAuthenticated && activeWebSocket != null) {
                wsToSend = activeWebSocket
            } else if (isForegroundActive && credentials != null && hasAnySubscriptionLocked()) {
                shouldConnect = true
            }
        }
        if (delta.isNotEmpty() && wsToSend != null) {
            sendSubscriptionDelta(wsToSend, "subscribe", delta)
        } else if (shouldConnect) {
            ensureConnected()
        }
    }

    fun unsubscribe(symbol: String, channels: Set<AlpacaRealtimeChannel>) {
        val clean = symbol.trim().uppercase()
        if (clean.isEmpty() || channels.isEmpty()) return
        val delta = linkedMapOf<AlpacaRealtimeChannel, List<String>>()
        var wsToSend: WebSocket? = null
        var becameEmpty = false
        synchronized(lock) {
            for (ch in channels) {
                val set = channelSymbols[ch] ?: continue
                if (set.remove(clean)) {
                    delta[ch] = listOf(clean)
                }
            }
            if (isAuthenticated && activeWebSocket != null) {
                wsToSend = activeWebSocket
            }
            becameEmpty = !hasAnySubscriptionLocked()
        }
        if (delta.isNotEmpty() && wsToSend != null) {
            sendSubscriptionDelta(wsToSend, "unsubscribe", delta)
        }
        if (becameEmpty) {
            scheduleIdleDisconnect()
        }
    }

    fun disconnect(clearSubscriptions: Boolean = true) {
        synchronized(lock) {
            if (clearSubscriptions) {
                channelSymbols.values.forEach { it.clear() }
            }
            closeSocketLocked(AssetRealtimeConnectionStatus.DISCONNECTED)
        }
    }

    private fun hasAnySubscriptionLocked(): Boolean =
        channelSymbols.values.any { it.isNotEmpty() }

    private fun scheduleIdleDisconnect() {
        synchronized(lock) {
            idleJob?.cancel()
            idleJob = scope.launch {
                delay(IDLE_DISCONNECT_MS)
                synchronized(lock) {
                    if (!hasAnySubscriptionLocked()) {
                        closeSocketLocked(AssetRealtimeConnectionStatus.DISCONNECTED)
                    }
                }
            }
        }
    }

    private fun ensureConnected() {
        val creds: AlpacaCredentials
        val feed: AlpacaMarketDataFeed
        val remainingCooldownMs: Long
        synchronized(lock) {
            if (!isForegroundActive || activeWebSocket != null || !hasAnySubscriptionLocked()) return
            creds = credentials ?: return
            feed = currentFeed
            val now = System.currentTimeMillis()
            remainingCooldownMs = (cooldownUntilMs - now).coerceAtLeast(0L)
            if (remainingCooldownMs > 0L) {
                updateStatusLocked(AssetRealtimeConnectionStatus.COOLDOWN, "Rate-limited cooldown")
                if (reconnectJob?.isActive != true) {
                    reconnectJob = scope.launch {
                        delay(remainingCooldownMs)
                        ensureConnected()
                    }
                }
                return
            }
            reconnectJob?.cancel()
            updateStatusLocked(AssetRealtimeConnectionStatus.CONNECTING)
        }

        val normalizedBase = streamBaseUrl.trimEnd('/')
            .replaceFirst("wss://", "https://")
            .replaceFirst("ws://", "http://")
        val url = "$normalizedBase/${feed.streamPath}"
        val request = Request.Builder().url(url).get().build()

        val ws = okHttpClient.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    webSocket.send(
                        wsJson.encodeToString(
                            AuthPayload(key = creds.keyId, secret = creds.secretKey),
                        ),
                    )
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    handleInboundMessage(webSocket, text)
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(code, reason)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    handleSocketTerminated(webSocket)
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    handleSocketTerminated(webSocket)
                }
            },
        )
        synchronized(lock) {
            activeWebSocket = ws
        }
    }

    private fun handleInboundMessage(socket: WebSocket, text: String) {
        val root = runCatching { VicuProtoJson.json.parseToJsonElement(text) }.getOrNull() ?: return
        val objects: List<JsonObject> = when (root) {
            is JsonArray -> root.mapNotNull { it as? JsonObject }
            is JsonObject -> listOf(root)
            else -> emptyList()
        }

        for (obj in objects) {
            val msgType = obj["T"]?.jsonPrimitive?.content ?: continue
            when (msgType) {
                "success" -> {
                    val msg = obj["msg"]?.jsonPrimitive?.content.orEmpty()
                    if (msg.equals("authenticated", ignoreCase = true)) {
                        val snapshot: Map<AlpacaRealtimeChannel, List<String>>
                        synchronized(lock) {
                            if (activeWebSocket !== socket) return
                            isAuthenticated = true
                            reconnectAttempts = 0
                            cooldownAttempt = 0
                            updateStatusLocked(AssetRealtimeConnectionStatus.AUTHENTICATED)
                            snapshot = channelSymbols
                                .filterValues { it.isNotEmpty() }
                                .mapValues { it.value.toList() }
                        }
                        if (snapshot.isNotEmpty()) {
                            sendSubscriptionDelta(socket, "subscribe", snapshot)
                        }
                    }
                }
                "error" -> {
                    val code = (obj["code"] as? JsonPrimitive)?.content?.toIntOrNull()
                    val msg = obj["msg"]?.jsonPrimitive?.content.orEmpty()
                    val isConnectionLimit = code == 406 ||
                        msg.contains("connection limit", ignoreCase = true)
                    if (isConnectionLimit) {
                        triggerConnectionLimitCooldown(socket, msg)
                    } else if (code == 401 || code == 402 || code == 403) {
                        synchronized(lock) {
                            closeSocketLocked(AssetRealtimeConnectionStatus.FAILED, msg)
                        }
                    }
                }
                "t" -> parseTrade(obj)?.let { _events.tryEmit(it) }
                "q" -> parseQuote(obj)?.let { _events.tryEmit(it) }
                "b" -> parseBar(obj, AlpacaRealtimeChannel.MinuteBars)?.let { _events.tryEmit(it) }
                "u" -> parseBar(obj, AlpacaRealtimeChannel.UpdatedBars)?.let { _events.tryEmit(it) }
                "d" -> parseBar(obj, AlpacaRealtimeChannel.DailyBars)?.let { _events.tryEmit(it) }
                "s" -> parseTradingStatus(obj)?.let { _events.tryEmit(it) }
            }
        }
    }

    private fun triggerConnectionLimitCooldown(socket: WebSocket, reason: String) {
        synchronized(lock) {
            if (activeWebSocket === socket) {
                activeWebSocket = null
                isAuthenticated = false
            }
            socket.close(1000, "cooldown")
            val delaySec = min(180L, 30L * (1L shl cooldownAttempt.coerceAtMost(3)))
            cooldownAttempt++
            cooldownUntilMs = System.currentTimeMillis() + delaySec * 1000L
            updateStatusLocked(AssetRealtimeConnectionStatus.COOLDOWN, reason)
            reconnectJob?.cancel()
            reconnectJob = scope.launch {
                delay(delaySec * 1000L)
                ensureConnected()
            }
        }
    }

    private fun handleSocketTerminated(socket: WebSocket) {
        var scheduleDelayMs: Long? = null
        synchronized(lock) {
            if (activeWebSocket !== socket) return
            activeWebSocket = null
            isAuthenticated = false
            if (_status.value == AssetRealtimeConnectionStatus.COOLDOWN) return
            updateStatusLocked(AssetRealtimeConnectionStatus.DISCONNECTED)
            if (isForegroundActive && credentials != null && hasAnySubscriptionLocked()) {
                val sec = min(15L, 1L shl reconnectAttempts.coerceAtMost(4))
                reconnectAttempts++
                scheduleDelayMs = sec * 1000L
            }
        }
        val delayMs = scheduleDelayMs ?: return
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(delayMs)
            ensureConnected()
        }
    }

    private fun closeSocketLocked(newStatus: AssetRealtimeConnectionStatus, message: String? = null) {
        reconnectJob?.cancel()
        reconnectJob = null
        idleJob?.cancel()
        idleJob = null
        activeWebSocket?.close(1000, "closed")
        activeWebSocket = null
        isAuthenticated = false
        updateStatusLocked(newStatus, message)
    }

    private fun updateStatusLocked(newStatus: AssetRealtimeConnectionStatus, message: String? = null) {
        _status.value = newStatus
        _events.tryEmit(AssetRealtimeEvent.ConnectionChanged(newStatus, message))
    }

    private fun sendSubscriptionDelta(
        socket: WebSocket,
        action: String,
        delta: Map<AlpacaRealtimeChannel, List<String>>,
    ) {
        val payload = SubscriptionCommandPayload(
            action = action,
            trades = delta[AlpacaRealtimeChannel.Trades]?.takeIf { it.isNotEmpty() },
            quotes = delta[AlpacaRealtimeChannel.Quotes]?.takeIf { it.isNotEmpty() },
            bars = delta[AlpacaRealtimeChannel.MinuteBars]?.takeIf { it.isNotEmpty() },
            updatedBars = delta[AlpacaRealtimeChannel.UpdatedBars]?.takeIf { it.isNotEmpty() },
            dailyBars = delta[AlpacaRealtimeChannel.DailyBars]?.takeIf { it.isNotEmpty() },
            statuses = delta[AlpacaRealtimeChannel.Statuses]?.takeIf { it.isNotEmpty() },
        )
        socket.send(wsJson.encodeToString(payload))
    }

    private fun parseTrade(obj: JsonObject): AssetRealtimeEvent.Trade? {
        val sym = obj["S"]?.strOrNull()?.uppercase() ?: return null
        val price = obj["p"]?.decimalOrNull() ?: return null
        return AssetRealtimeEvent.Trade(
            symbol = sym,
            trade = AlpacaStockTrade(
                timestamp = obj["t"]?.strOrNull(),
                price = price,
                size = obj["s"]?.decimalOrNull(),
                exchange = obj["x"]?.strOrNull(),
                tape = obj["z"]?.strOrNull(),
            ),
        )
    }

    private fun parseQuote(obj: JsonObject): AssetRealtimeEvent.Quote? {
        val sym = obj["S"]?.strOrNull()?.uppercase() ?: return null
        return AssetRealtimeEvent.Quote(
            symbol = sym,
            quote = AlpacaStockQuote(
                timestamp = obj["t"]?.strOrNull(),
                askExchange = obj["ax"]?.strOrNull(),
                askPrice = obj["ap"]?.decimalOrNull(),
                askSize = obj["as"]?.decimalOrNull(),
                bidExchange = obj["bx"]?.strOrNull(),
                bidPrice = obj["bp"]?.decimalOrNull(),
                bidSize = obj["bs"]?.decimalOrNull(),
                tape = obj["z"]?.strOrNull(),
            ),
        )
    }

    private fun parseBar(obj: JsonObject, channel: AlpacaRealtimeChannel): AssetRealtimeEvent.Bar? {
        val sym = obj["S"]?.strOrNull()?.uppercase() ?: return null
        return AssetRealtimeEvent.Bar(
            symbol = sym,
            channel = channel,
            bar = AlpacaMarketBar(
                timestamp = obj["t"]?.strOrNull(),
                open = obj["o"]?.decimalOrNull(),
                high = obj["h"]?.decimalOrNull(),
                low = obj["l"]?.decimalOrNull(),
                close = obj["c"]?.decimalOrNull(),
                volume = obj["v"]?.decimalOrNull(),
                vwap = obj["vw"]?.decimalOrNull(),
                tradeCount = (obj["n"] as? JsonPrimitive)?.content?.toLongOrNull(),
            ),
        )
    }

    private fun parseTradingStatus(obj: JsonObject): AssetRealtimeEvent.TradingStatus? {
        val sym = obj["S"]?.strOrNull()?.uppercase() ?: return null
        val code = obj["sc"]?.strOrNull() ?: return null
        return AssetRealtimeEvent.TradingStatus(
            symbol = sym,
            statusCode = code,
            statusMessage = obj["sm"]?.strOrNull(),
            reasonCode = obj["rc"]?.strOrNull(),
            timestamp = obj["t"]?.strOrNull(),
        )
    }

    private fun JsonElement.strOrNull(): String? =
        (this as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() && it != "null" }

    private fun JsonElement.decimalOrNull(): BigDecimal? =
        (this as? JsonPrimitive)?.content?.let { BigDecimalMath.parseFinite(it) }

    companion object {
        private const val IDLE_DISCONNECT_MS: Long = 6_000L
        private val wsJson: Json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            explicitNulls = false
        }
    }
}
