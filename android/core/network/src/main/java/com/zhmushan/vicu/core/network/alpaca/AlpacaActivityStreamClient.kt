package com.zhmushan.vicu.core.network.alpaca

import com.zhmushan.vicu.core.model.AlpacaCredentials
import com.zhmushan.vicu.core.model.AlpacaOrder
import com.zhmushan.vicu.core.model.AlpacaTradeUpdateEvent
import com.zhmushan.vicu.core.model.AlpacaTradeUpdateType
import com.zhmushan.vicu.core.model.AssetRealtimeConnectionStatus
import com.zhmushan.vicu.core.model.BigDecimalMath
import com.zhmushan.vicu.core.model.TradeEnvironment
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
import kotlinx.serialization.json.decodeFromJsonElement
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.util.concurrent.TimeUnit
import kotlin.math.min

/**
 * Direct Alpaca Trading WebSocket `trade_updates` client (`wss://paper-api.alpaca.markets/stream`
 * or `wss://api.alpaca.markets/stream`).
 *
 * Handles:
 * - JSON auth handshake (`{"action":"auth","key":...,"secret":...}`)
 * - `trade_updates` stream subscription (`{"action":"listen","data":{"streams":["trade_updates"]}}`)
 * - Text & binary UTF-8 WebSocket frames
 * - Bounded deduplication (`execution_id` + `(event, orderId, timestamp, status)`)
 * - Exponential backoff reconnect & 25s WebSocket ping keepalive
 */
class AlpacaActivityStreamClient(
    private val wsUrlProvider: (TradeEnvironment) -> String = { it.alpacaTradeStreamWsUrl },
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .pingInterval(25, TimeUnit.SECONDS)
        .build(),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val backoffDelayMsProvider: (Int) -> Long = { attempt ->
        min(15L, 1L shl attempt.coerceAtMost(4)) * 1000L
    },
) {
    private val _status = MutableStateFlow(AssetRealtimeConnectionStatus.DISCONNECTED)
    val status: StateFlow<AssetRealtimeConnectionStatus> = _status.asStateFlow()

    private val _tradeUpdates = MutableSharedFlow<AlpacaTradeUpdateEvent>(extraBufferCapacity = 128)
    val tradeUpdates: SharedFlow<AlpacaTradeUpdateEvent> = _tradeUpdates.asSharedFlow()

    private val lock = Any()
    private var credentials: AlpacaCredentials? = null
    private var isForegroundActive: Boolean = false
    private var isAuthenticated: Boolean = false
    private var isAuthBlocked: Boolean = false
    private var activeWebSocket: WebSocket? = null
    private var reconnectJob: Job? = null
    private var reconnectAttempts: Int = 0

    private val recentDedupeKeys = LinkedHashSet<String>()
    private val recentDedupeOrder = ArrayDeque<String>()

    @Serializable
    private data class AuthPayload(
        val action: String = "auth",
        val key: String,
        val secret: String,
    )

    @Serializable
    private data class ListenPayload(
        val action: String = "listen",
        val data: ListenStreams,
    ) {
        @Serializable
        data class ListenStreams(
            val streams: List<String>,
        )
    }

    fun configure(credentials: AlpacaCredentials?) {
        var shouldConnect = false
        synchronized(lock) {
            val changed = this.credentials != credentials
            this.credentials = credentials
            if (changed) {
                isAuthBlocked = false
                reconnectAttempts = 0
                closeSocketLocked(AssetRealtimeConnectionStatus.DISCONNECTED)
                if (credentials == null) {
                    recentDedupeKeys.clear()
                    recentDedupeOrder.clear()
                }
            }
            shouldConnect = credentials != null && isForegroundActive && !isAuthBlocked && activeWebSocket == null
        }
        if (shouldConnect) {
            ensureConnected()
        }
    }

    fun setForegroundActive(active: Boolean) {
        var shouldConnect = false
        synchronized(lock) {
            isForegroundActive = active
            if (!active) {
                closeSocketLocked(AssetRealtimeConnectionStatus.DISCONNECTED)
            } else {
                shouldConnect = credentials != null && !isAuthBlocked && activeWebSocket == null
            }
        }
        if (shouldConnect) {
            ensureConnected()
        }
    }

    fun disconnect(clearCredentials: Boolean = false) {
        synchronized(lock) {
            if (clearCredentials) {
                credentials = null
                isAuthBlocked = false
                recentDedupeKeys.clear()
                recentDedupeOrder.clear()
            }
            reconnectAttempts = 0
            closeSocketLocked(AssetRealtimeConnectionStatus.DISCONNECTED)
        }
    }

    fun clearDeduplicationState() {
        synchronized(lock) {
            recentDedupeKeys.clear()
            recentDedupeOrder.clear()
        }
    }

    fun emitLocalEvent(event: AlpacaTradeUpdateEvent) {
        if (recordEventKeyIfNew(event.dedupeKey)) {
            _tradeUpdates.tryEmit(event)
        }
    }

    private fun ensureConnected() {
        val creds: AlpacaCredentials
        synchronized(lock) {
            if (!isForegroundActive || isAuthBlocked || activeWebSocket != null) return
            creds = credentials ?: return
            reconnectJob?.cancel()
            reconnectJob = null
            _status.value = AssetRealtimeConnectionStatus.CONNECTING
        }

        val httpUrl = wsUrlProvider(creds.environment).trim()
            .replaceFirst("wss://", "https://")
            .replaceFirst("ws://", "http://")
        val request = Request.Builder().url(httpUrl).get().build()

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
                    handleInboundText(webSocket, text)
                }

                override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                    handleInboundText(webSocket, bytes.utf8())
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
            if (credentials != creds || !isForegroundActive || isAuthBlocked) {
                ws.close(1000, "superseded")
            } else {
                activeWebSocket = ws
            }
        }
    }

    private fun handleInboundText(socket: WebSocket, text: String) {
        val root = runCatching { VicuProtoJson.json.parseToJsonElement(text) }.getOrNull() ?: return
        val objects: List<JsonObject> = when (root) {
            is JsonArray -> root.mapNotNull { it as? JsonObject }
            is JsonObject -> listOf(root)
            else -> emptyList()
        }

        for (obj in objects) {
            val stream = obj["stream"]?.strOrNull()?.lowercase() ?: continue
            val data = obj["data"] as? JsonObject ?: continue
            when (stream) {
                "authorization" -> handleAuthorization(socket, data)
                "listening" -> {
                    synchronized(lock) {
                        if (activeWebSocket === socket && isAuthenticated) {
                            _status.value = AssetRealtimeConnectionStatus.AUTHENTICATED
                        }
                    }
                }
                "trade_updates" -> parseTradeUpdate(data)?.let { event ->
                    if (recordEventKeyIfNew(event.dedupeKey)) {
                        _tradeUpdates.tryEmit(event)
                    }
                }
            }
        }
    }

    private fun handleAuthorization(socket: WebSocket, data: JsonObject) {
        val authStatus = data["status"]?.strOrNull()?.lowercase().orEmpty()
        when (authStatus) {
            "authorized" -> {
                synchronized(lock) {
                    if (activeWebSocket !== socket) return
                    isAuthenticated = true
                    reconnectAttempts = 0
                    _status.value = AssetRealtimeConnectionStatus.AUTHENTICATED
                }
                socket.send(
                    wsJson.encodeToString(
                        ListenPayload(data = ListenPayload.ListenStreams(streams = listOf("trade_updates"))),
                    ),
                )
            }
            "unauthorized" -> {
                synchronized(lock) {
                    if (activeWebSocket !== socket) return
                    isAuthBlocked = true
                    closeSocketLocked(AssetRealtimeConnectionStatus.FAILED)
                }
            }
        }
    }

    private fun parseTradeUpdate(data: JsonObject): AlpacaTradeUpdateEvent? {
        val rawEvent = data["event"]?.strOrNull() ?: return null
        val orderObj = data["order"] as? JsonObject ?: return null
        val order = runCatching {
            VicuProtoJson.json.decodeFromJsonElement<AlpacaOrder>(orderObj)
        }.getOrNull() ?: return null

        return AlpacaTradeUpdateEvent(
            eventType = AlpacaTradeUpdateType.fromRaw(rawEvent),
            rawEvent = rawEvent,
            order = order,
            timestamp = data["timestamp"]?.strOrNull(),
            executionId = data["execution_id"]?.strOrNull(),
            price = data["price"]?.decimalOrNull(),
            qty = data["qty"]?.decimalOrNull(),
            positionQty = data["position_qty"]?.decimalOrNull(),
        )
    }

    private fun recordEventKeyIfNew(key: String): Boolean = synchronized(lock) {
        if (!recentDedupeKeys.add(key)) {
            return@synchronized false
        }
        recentDedupeOrder.addLast(key)
        while (recentDedupeOrder.size > MAX_DEDUPE_KEYS) {
            val oldest = recentDedupeOrder.removeFirst()
            recentDedupeKeys.remove(oldest)
        }
        true
    }

    private fun handleSocketTerminated(socket: WebSocket, responseCode: Int?) {
        var scheduleDelayMs: Long? = null
        synchronized(lock) {
            if (activeWebSocket !== socket) return
            activeWebSocket = null
            isAuthenticated = false
            if (responseCode == 401 || responseCode == 403 || responseCode == 1008) {
                isAuthBlocked = true
                _status.value = AssetRealtimeConnectionStatus.FAILED
                return
            }
            _status.value = AssetRealtimeConnectionStatus.DISCONNECTED
            if (isForegroundActive && credentials != null && !isAuthBlocked) {
                scheduleDelayMs = backoffDelayMsProvider(reconnectAttempts)
                reconnectAttempts++
            }
        }
        val delayMs = scheduleDelayMs ?: return
        synchronized(lock) {
            if (!isForegroundActive || credentials == null || isAuthBlocked) return
            reconnectJob?.cancel()
            reconnectJob = scope.launch {
                delay(delayMs)
                ensureConnected()
            }
        }
    }

    private fun closeSocketLocked(newStatus: AssetRealtimeConnectionStatus) {
        reconnectJob?.cancel()
        reconnectJob = null
        activeWebSocket?.close(1000, "closed")
        activeWebSocket = null
        isAuthenticated = false
        _status.value = newStatus
    }

    private fun JsonElement.strOrNull(): String? =
        (this as? JsonPrimitive)?.content?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }

    private fun JsonElement.decimalOrNull() =
        (this as? JsonPrimitive)?.content?.let { BigDecimalMath.parseFinite(it) }

    companion object {
        private const val MAX_DEDUPE_KEYS = 200
        private val wsJson: Json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            explicitNulls = false
        }
    }
}
