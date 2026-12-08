package com.zhmushan.vicu.core.network.vicuserver

import com.zhmushan.vicu.core.model.ThemeDetailFrame
import com.zhmushan.vicu.core.model.ThemeQuotesFrame
import com.zhmushan.vicu.core.model.VicuLiveQuoteUpdate
import kotlinx.coroutines.CancellationException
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
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.LinkedHashSet
import kotlin.math.min

enum class VicuMarketStreamState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    AUTH_FAILED,
}

/**
 * Signed WebSocket client for `/ws/v1/market/quotes` streaming live equity quotes
 * (`snapshot` / `quote`) and theme topic feeds (`themes` / `theme:<slug>`).
 */
class VicuMarketStreamClient(
    private val serverClient: VicuServerClient,
    private val wsClient: OkHttpClient = serverClient.webSocketOkHttpClient(),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private val _connectionState = MutableStateFlow(VicuMarketStreamState.DISCONNECTED)
    val connectionState: StateFlow<VicuMarketStreamState> = _connectionState.asStateFlow()

    private val _quoteUpdates = MutableSharedFlow<VicuLiveQuoteUpdate>(extraBufferCapacity = 128)
    val quoteUpdates: SharedFlow<VicuLiveQuoteUpdate> = _quoteUpdates.asSharedFlow()

    private val _themeQuotesFrames = MutableSharedFlow<ThemeQuotesFrame>(extraBufferCapacity = 32)
    val themeQuotesFrames: SharedFlow<ThemeQuotesFrame> = _themeQuotesFrames.asSharedFlow()

    private val _themeDetailFrames = MutableSharedFlow<ThemeDetailFrame>(extraBufferCapacity = 32)
    val themeDetailFrames: SharedFlow<ThemeDetailFrame> = _themeDetailFrames.asSharedFlow()

    private val lock = Any()
    private val subscribedSymbols = LinkedHashSet<String>()
    private val subscribedTopics = LinkedHashSet<String>()
    private var activeWebSocket: WebSocket? = null
    private var isForegroundActive: Boolean = false
    private var isAuthBlocked: Boolean = false
    private var reconnectAttempt: Int = 0
    private var connectJob: Job? = null
    private var pingJob: Job? = null
    private var reconnectJob: Job? = null

    @Serializable
    private data class SubscribeSymbolsCommand(
        val action: String,
        val symbols: List<String>,
    )

    @Serializable
    private data class SubscribeTopicCommand(
        val action: String,
        val topic: String,
    )

    @Serializable
    private data class PingCommand(
        val action: String = "ping",
    )

    @Serializable
    private data class InboundFrameDto(
        val type: String = "",
        val topic: String? = null,
        val snapshot: VicuStockQuoteDto? = null,
        val quote: VicuStockQuoteDto? = null,
        val data: JsonObject? = null,
        val symbol: String? = null,
        @SerialName("last_done") val lastDone: kotlinx.serialization.json.JsonElement? = null,
    )

    fun setForegroundActive(active: Boolean) {
        var shouldConnect = false
        synchronized(lock) {
            isForegroundActive = active
            if (!active) {
                cancelSocketLocked(resetAuthBlock = false, newState = VicuMarketStreamState.DISCONNECTED)
            } else {
                shouldConnect = !isAuthBlocked && (subscribedSymbols.isNotEmpty() || subscribedTopics.isNotEmpty())
            }
        }
        if (shouldConnect) {
            ensureConnected()
        }
    }

    fun resetAuthAndReconnect() {
        val shouldConnect: Boolean
        synchronized(lock) {
            isAuthBlocked = false
            reconnectAttempt = 0
            shouldConnect = isForegroundActive && (subscribedSymbols.isNotEmpty() || subscribedTopics.isNotEmpty())
        }
        if (shouldConnect) {
            ensureConnected()
        }
    }

    fun disconnectAll(clearSubscriptions: Boolean = true) {
        synchronized(lock) {
            if (clearSubscriptions) {
                subscribedSymbols.clear()
                subscribedTopics.clear()
            }
            cancelSocketLocked(resetAuthBlock = true, newState = VicuMarketStreamState.DISCONNECTED)
        }
    }

    fun subscribeSymbols(symbols: Collection<String>) {
        val added = ArrayList<String>()
        var ws: WebSocket? = null
        var shouldConnect = false
        synchronized(lock) {
            for (raw in symbols) {
                val clean = raw.trim().uppercase()
                if (clean.isNotEmpty() && subscribedSymbols.add(clean)) {
                    added.add(clean)
                }
            }
            ws = activeWebSocket
            shouldConnect = isForegroundActive && !isAuthBlocked && subscribedSymbols.isNotEmpty() && ws == null
        }
        if (added.isNotEmpty() && ws != null) {
            ws.send(wsJson.encodeToString(SubscribeSymbolsCommand("subscribe", added)))
        } else if (shouldConnect) {
            ensureConnected()
        }
    }

    fun unsubscribeSymbols(symbols: Collection<String>) {
        val removed = ArrayList<String>()
        var ws: WebSocket? = null
        synchronized(lock) {
            for (raw in symbols) {
                val clean = raw.trim().uppercase()
                if (clean.isNotEmpty() && subscribedSymbols.remove(clean)) {
                    removed.add(clean)
                }
            }
            ws = activeWebSocket
        }
        if (removed.isNotEmpty()) {
            ws?.send(wsJson.encodeToString(SubscribeSymbolsCommand("unsubscribe", removed)))
        }
    }

    fun subscribeTopic(topic: String) {
        val clean = topic.trim()
        if (clean.isEmpty()) return
        var newlyAdded = false
        var ws: WebSocket? = null
        var shouldConnect = false
        synchronized(lock) {
            newlyAdded = subscribedTopics.add(clean)
            ws = activeWebSocket
            shouldConnect = isForegroundActive && !isAuthBlocked && ws == null
        }
        if (newlyAdded && ws != null) {
            ws.send(wsJson.encodeToString(SubscribeTopicCommand("subscribe_topic", clean)))
        } else if (shouldConnect) {
            ensureConnected()
        }
    }

    fun unsubscribeTopic(topic: String) {
        val clean = topic.trim()
        if (clean.isEmpty()) return
        var removed = false
        var ws: WebSocket? = null
        synchronized(lock) {
            removed = subscribedTopics.remove(clean)
            ws = activeWebSocket
        }
        if (removed) {
            ws?.send(wsJson.encodeToString(SubscribeTopicCommand("unsubscribe_topic", clean)))
        }
    }

    private fun ensureConnected() {
        synchronized(lock) {
            if (!isForegroundActive || isAuthBlocked) return
            if (activeWebSocket != null || connectJob?.isActive == true) return
            if (subscribedSymbols.isEmpty() && subscribedTopics.isEmpty()) return
            reconnectJob?.cancel()
            _connectionState.value = VicuMarketStreamState.CONNECTING
            connectJob = scope.launch {
                openSignedSocket()
            }
        }
    }

    private suspend fun openSignedSocket() {
        val request = try {
            serverClient.signedWebSocketUpgradeRequest(VicuApiPaths.Market.QUOTES_WEBSOCKET)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: VicuServerError.UnauthenticatedSession) {
            synchronized(lock) {
                isAuthBlocked = true
                cancelSocketLocked(resetAuthBlock = false, newState = VicuMarketStreamState.AUTH_FAILED)
            }
            return
        } catch (_: Throwable) {
            scheduleReconnect()
            return
        }

        val socket = wsClient.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    val symbolsSnapshot: List<String>
                    val topicsSnapshot: List<String>
                    synchronized(lock) {
                        if (activeWebSocket !== webSocket && activeWebSocket != null) {
                            webSocket.close(1000, "superseded")
                            return
                        }
                        reconnectAttempt = 0
                        _connectionState.value = VicuMarketStreamState.CONNECTED
                        symbolsSnapshot = subscribedSymbols.toList()
                        topicsSnapshot = subscribedTopics.toList()
                        startPingLoopLocked(webSocket)
                    }
                    if (symbolsSnapshot.isNotEmpty()) {
                        webSocket.send(wsJson.encodeToString(SubscribeSymbolsCommand("subscribe", symbolsSnapshot)))
                    }
                    for (topic in topicsSnapshot) {
                        webSocket.send(wsJson.encodeToString(SubscribeTopicCommand("subscribe_topic", topic)))
                    }
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    handleInboundText(text)
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(code, reason)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    handleSocketTerminated(webSocket, responseCode = code)
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    handleSocketTerminated(webSocket, responseCode = response?.code)
                }
            },
        )
        synchronized(lock) {
            activeWebSocket = socket
        }
    }

    private fun handleInboundText(text: String) {
        val frame = runCatching {
            VicuProtoJson.json.decodeFromString<InboundFrameDto>(text)
        }.getOrNull() ?: return

        when (frame.type.lowercase()) {
            "snapshot" -> {
                frame.snapshot?.toLiveQuoteUpdate()?.let { _quoteUpdates.tryEmit(it) }
            }
            "quote" -> {
                frame.quote?.toLiveQuoteUpdate()?.let { _quoteUpdates.tryEmit(it) }
            }
            "topic" -> {
                val topic = frame.topic?.trim().orEmpty()
                val data = frame.data ?: return
                when {
                    topic == TOPIC_THEMES -> {
                        VicuThemeClient.parseThemeQuotesFrame(data)?.let { _themeQuotesFrames.tryEmit(it) }
                    }
                    topic.startsWith(TOPIC_THEME_PREFIX) -> {
                        val slug = topic.removePrefix(TOPIC_THEME_PREFIX)
                        VicuThemeClient.parseThemeDetailFrame(slug, data)?.let { _themeDetailFrames.tryEmit(it) }
                    }
                }
            }
        }
    }

    private fun handleSocketTerminated(socket: WebSocket, responseCode: Int?) {
        var shouldReconnect = false
        synchronized(lock) {
            if (activeWebSocket === socket) {
                activeWebSocket = null
                pingJob?.cancel()
                pingJob = null
                if (responseCode == 401 || responseCode == 403 || responseCode == 1008) {
                    isAuthBlocked = true
                    _connectionState.value = VicuMarketStreamState.AUTH_FAILED
                } else {
                    _connectionState.value = VicuMarketStreamState.DISCONNECTED
                    shouldReconnect = isForegroundActive &&
                        !isAuthBlocked &&
                        (subscribedSymbols.isNotEmpty() || subscribedTopics.isNotEmpty())
                }
            }
        }
        if (shouldReconnect) {
            scheduleReconnect()
        }
    }

    private fun startPingLoopLocked(socket: WebSocket) {
        pingJob?.cancel()
        pingJob = scope.launch {
            while (true) {
                delay(PING_INTERVAL_MS)
                val current = synchronized(lock) { activeWebSocket }
                if (current !== socket) break
                socket.send(wsJson.encodeToString(PingCommand()))
            }
        }
    }

    private fun scheduleReconnect() {
        synchronized(lock) {
            if (!isForegroundActive || isAuthBlocked) return
            if (reconnectJob?.isActive == true) return
            val backoffSec = min(15L, 1L shl reconnectAttempt.coerceAtMost(4))
            reconnectAttempt++
            reconnectJob = scope.launch {
                delay(backoffSec * 1000L)
                ensureConnected()
            }
        }
    }

    private fun cancelSocketLocked(resetAuthBlock: Boolean, newState: VicuMarketStreamState) {
        connectJob?.cancel()
        connectJob = null
        pingJob?.cancel()
        pingJob = null
        reconnectJob?.cancel()
        reconnectJob = null
        activeWebSocket?.close(1000, "lifecycle")
        activeWebSocket = null
        if (resetAuthBlock) {
            isAuthBlocked = false
        }
        reconnectAttempt = 0
        _connectionState.value = newState
    }

    companion object {
        const val TOPIC_THEMES: String = "themes"
        const val TOPIC_THEME_PREFIX: String = "theme:"
        private const val PING_INTERVAL_MS: Long = 25_000L
        private val wsJson: Json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            explicitNulls = false
        }
    }
}
