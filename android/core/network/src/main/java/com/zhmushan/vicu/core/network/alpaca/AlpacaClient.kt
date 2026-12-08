package com.zhmushan.vicu.core.network.alpaca

import com.zhmushan.vicu.core.model.AlpacaAccount
import com.zhmushan.vicu.core.model.AlpacaAsset
import com.zhmushan.vicu.core.model.AlpacaCalendarDay
import com.zhmushan.vicu.core.model.AlpacaClock
import com.zhmushan.vicu.core.model.AlpacaCredentials
import com.zhmushan.vicu.core.model.AlpacaOrder
import com.zhmushan.vicu.core.model.AlpacaPosition
import com.zhmushan.vicu.core.model.BrokerMarketSchedule
import com.zhmushan.vicu.core.model.OrderDraft
import com.zhmushan.vicu.core.model.PortfolioHistoryPoint
import com.zhmushan.vicu.core.model.PortfolioHistoryRange
import com.zhmushan.vicu.core.model.TradeEnvironment
import com.zhmushan.vicu.core.network.vicuserver.ApiClientError
import com.zhmushan.vicu.core.network.vicuserver.VicuApiPaths
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

interface AlpacaService {
    suspend fun testConnection(credentials: AlpacaCredentials)
    suspend fun fetchAccount(credentials: AlpacaCredentials): AlpacaAccount
    suspend fun fetchPositions(credentials: AlpacaCredentials): List<AlpacaPosition>
    suspend fun fetchOpenPosition(symbolOrAssetId: String, credentials: AlpacaCredentials): AlpacaPosition?
    suspend fun fetchAsset(symbolOrAssetId: String, credentials: AlpacaCredentials): AlpacaAsset
    suspend fun fetchClock(credentials: AlpacaCredentials): AlpacaClock
    suspend fun fetchMarketSchedule(startDate: String?, endDate: String?, credentials: AlpacaCredentials): BrokerMarketSchedule
    suspend fun fetchPortfolioHistory(
        range: PortfolioHistoryRange,
        accountCreatedAt: String?,
        credentials: AlpacaCredentials,
    ): List<PortfolioHistoryPoint>
    suspend fun fetchRecentOrders(credentials: AlpacaCredentials): List<AlpacaOrder>
    suspend fun submitOrder(draft: OrderDraft, clientOrderId: String?, credentials: AlpacaCredentials): AlpacaOrder
    suspend fun cancelOrder(orderId: String, credentials: AlpacaCredentials)
}

/**
 * Direct Alpaca REST client built on Ktor (`ktor-client-okhttp`) + strict `kotlinx.serialization`.
 */
class AlpacaClient(
    private val baseUrlProvider: (TradeEnvironment) -> String = { it.alpacaTradingBaseUrl },
    okHttpClient: OkHttpClient? = null,
) : AlpacaService {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
        explicitNulls = false
    }

    private val httpClient = HttpClient(OkHttp) {
        engine {
            preconfigured = okHttpClient ?: OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .build()
        }
    }

    @Serializable
    private data class AlpacaErrorBody(
        val code: JsonElement? = null,
        val message: String? = null,
    )

    @Serializable
    private data class AlpacaClockResponse(
        val clocks: List<AlpacaClockPayload> = emptyList(),
    ) {
        @Serializable
        data class AlpacaClockPayload(
            @SerialName("is_market_day") val isMarketDay: Boolean = false,
            val market: MarketInfo,
            val timestamp: String? = null,
            @SerialName("next_market_open") val nextOpen: String? = null,
            @SerialName("next_market_close") val nextClose: String? = null,
            val phase: String? = null,
            @SerialName("phase_until") val phaseUntil: String? = null,
        ) {
            @Serializable
            data class MarketInfo(val acronym: String = "")

            fun toClock(): AlpacaClock = AlpacaClock(
                timestamp = timestamp,
                isMarketDay = isMarketDay,
                isOpen = phase == "open",
                nextOpen = nextOpen,
                nextClose = nextClose,
                phase = phase,
                phaseUntil = phaseUntil,
            )
        }
    }

    @Serializable
    private data class AlpacaCalendarResponse(val calendar: List<AlpacaCalendarDay> = emptyList())

    @Serializable
    private data class AlpacaPortfolioHistoryDto(
        val timestamp: List<Long>? = null,
        val equity: List<JsonElement?>? = null,
        @SerialName("profit_loss") val profitLoss: List<JsonElement?>? = null,
        @SerialName("profit_loss_pct") val profitLossPct: List<JsonElement?>? = null,
    ) {
        fun toPoints(): List<PortfolioHistoryPoint> {
            val tsList = timestamp ?: return emptyList()
            val eqList = equity ?: return emptyList()
            val map = sortedMapOf<Long, PortfolioHistoryPoint>()
            val count = minOf(tsList.size, eqList.size)
            for (i in 0 until count) {
                val eq = (eqList[i] as? JsonPrimitive)?.content?.toBigDecimalOrNull() ?: continue
                val ts = tsList[i]
                val pl = (profitLoss?.getOrNull(i) as? JsonPrimitive)?.content?.toBigDecimalOrNull()
                val plPct = (profitLossPct?.getOrNull(i) as? JsonPrimitive)?.content?.toBigDecimalOrNull()
                map[ts] = PortfolioHistoryPoint(
                    timestampEpochSeconds = ts,
                    equity = eq,
                    profitLoss = pl,
                    profitLossPercent = plPct,
                )
            }
            return map.values.toList()
        }
    }

    override suspend fun testConnection(credentials: AlpacaCredentials) {
        fetchAccount(credentials)
    }

    override suspend fun fetchAccount(credentials: AlpacaCredentials): AlpacaAccount =
        getJson(VicuApiPaths.AlpacaTrading.ACCOUNT, credentials)

    override suspend fun fetchPositions(credentials: AlpacaCredentials): List<AlpacaPosition> =
        getJson(VicuApiPaths.AlpacaTrading.POSITIONS, credentials)

    override suspend fun fetchOpenPosition(symbolOrAssetId: String, credentials: AlpacaCredentials): AlpacaPosition? {
        return try {
            getJson(VicuApiPaths.AlpacaTrading.position(symbolOrAssetId), credentials)
        } catch (err: ApiClientError.RequestFailed) {
            if (err.statusCode == 404) null else throw err
        }
    }

    override suspend fun fetchAsset(symbolOrAssetId: String, credentials: AlpacaCredentials): AlpacaAsset =
        getJson(VicuApiPaths.AlpacaTrading.asset(symbolOrAssetId), credentials)

    override suspend fun fetchClock(credentials: AlpacaCredentials): AlpacaClock {
        val resp: AlpacaClockResponse = getJson(
            path = VicuApiPaths.AlpacaTrading.MARKET_CLOCK,
            credentials = credentials,
            queryParams = mapOf("markets" to "NYSE,NASDAQ"),
        )
        val nyse = resp.clocks.firstOrNull { it.market.acronym == "NYSE" }
            ?: resp.clocks.firstOrNull()
            ?: throw ApiClientError.DecodingFailed("AlpacaClockResponse", "Missing NYSE clock")
        return nyse.toClock()
    }

    override suspend fun fetchMarketSchedule(
        startDate: String?,
        endDate: String?,
        credentials: AlpacaCredentials,
    ): BrokerMarketSchedule {
        val start = startDate?.takeIf { it.isNotBlank() } ?: LocalDate.now(ZoneOffset.UTC).minusDays(1).toString()
        val end = endDate?.takeIf { it.isNotBlank() } ?: LocalDate.now(ZoneOffset.UTC).plusDays(14).toString()
        val clock = fetchClock(credentials)
        val calResp: AlpacaCalendarResponse = getJson(
            path = VicuApiPaths.AlpacaTrading.marketCalendar("NYSE"),
            credentials = credentials,
            queryParams = mapOf("start" to start, "end" to end),
        )
        return BrokerMarketSchedule(clock = clock, calendar = calResp.calendar, overnightCalendar = emptyList())
    }

    override suspend fun fetchPortfolioHistory(
        range: PortfolioHistoryRange,
        accountCreatedAt: String?,
        credentials: AlpacaCredentials,
    ): List<PortfolioHistoryPoint> {
        val query = when (range) {
            PortfolioHistoryRange.ONE_DAY -> mapOf(
                "period" to "1D",
                "timeframe" to "5Min",
                "intraday_reporting" to "continuous",
            )
            PortfolioHistoryRange.ONE_WEEK -> mapOf(
                "period" to "1W",
                "timeframe" to "1H",
                "intraday_reporting" to "continuous",
                "pnl_reset" to "no_reset",
            )
            else -> {
                val (startSec, endSec) = range.calendarWindowEpochSeconds()
                val fmt = DateTimeFormatter.ISO_OFFSET_DATE_TIME
                val ny = java.time.ZoneId.of("America/New_York")
                mapOf(
                    "start" to java.time.Instant.ofEpochSecond(startSec).atZone(ny).format(fmt),
                    "end" to java.time.Instant.ofEpochSecond(endSec).atZone(ny).format(fmt),
                    "timeframe" to "1D",
                    "pnl_reset" to "no_reset",
                )
            }
        }
        val dto: AlpacaPortfolioHistoryDto = getJson(
            path = VicuApiPaths.AlpacaTrading.PORTFOLIO_HISTORY,
            credentials = credentials,
            queryParams = query,
        )
        return dto.toPoints()
    }

    override suspend fun fetchRecentOrders(credentials: AlpacaCredentials): List<AlpacaOrder> =
        getJson(
            path = VicuApiPaths.AlpacaTrading.ORDERS,
            credentials = credentials,
            queryParams = mapOf("status" to "all", "limit" to "50", "direction" to "desc"),
        )

    override suspend fun submitOrder(
        draft: OrderDraft,
        clientOrderId: String?,
        credentials: AlpacaCredentials,
    ): AlpacaOrder {
        val payload = draft.requestPayload(clientOrderId)
        val url = "${baseUrlProvider(credentials.environment).trimEnd('/')}/${VicuApiPaths.AlpacaTrading.ORDERS}"
        val bodyText = json.encodeToString(payload)
        val response = executeSafe {
            httpClient.post(url) {
                header("APCA-API-KEY-ID", credentials.keyId)
                header("APCA-API-SECRET-KEY", credentials.secretKey)
                header("Accept", "application/json")
                contentType(ContentType.Application.Json)
                setBody(bodyText)
            }
        }
        val bytes = validateResponse(response)
        return json.decodeFromString(bytes.toString(Charsets.UTF_8))
    }

    override suspend fun cancelOrder(orderId: String, credentials: AlpacaCredentials) {
        val url = "${baseUrlProvider(credentials.environment).trimEnd('/')}/${VicuApiPaths.AlpacaTrading.order(orderId)}"
        val response = executeSafe {
            httpClient.delete(url) {
                header("APCA-API-KEY-ID", credentials.keyId)
                header("APCA-API-SECRET-KEY", credentials.secretKey)
                header("Accept", "application/json")
            }
        }
        validateResponse(response)
    }

    private suspend inline fun <reified T> getJson(
        path: String,
        credentials: AlpacaCredentials,
        queryParams: Map<String, String> = emptyMap(),
    ): T {
        val base = baseUrlProvider(credentials.environment).trimEnd('/')
        val url = "$base/${path.trimStart('/')}"
        val response = executeSafe {
            httpClient.get(url) {
                header("APCA-API-KEY-ID", credentials.keyId)
                header("APCA-API-SECRET-KEY", credentials.secretKey)
                header("Accept", "application/json")
                queryParams.forEach { (k, v) -> parameter(k, v) }
            }
        }
        val bytes = validateResponse(response)
        val text = bytes.toString(Charsets.UTF_8)
        return try {
            json.decodeFromString(text)
        } catch (err: Throwable) {
            throw ApiClientError.DecodingFailed(T::class.simpleName ?: "Unknown", err.message ?: "decode error")
        }
    }

    private suspend inline fun executeSafe(block: () -> HttpResponse): HttpResponse =
        try {
            block()
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (err: Throwable) {
            throw ApiClientError.Transport(err.message ?: "Network request failed", err)
        }

    private suspend fun validateResponse(response: HttpResponse): ByteArray {
        val status = response.status.value
        val bytes = response.bodyAsBytes()
        if (status in 200..299) return bytes

        val rawText = bytes.toString(Charsets.UTF_8)
        val parsedMsg = runCatching { json.decodeFromString<AlpacaErrorBody>(rawText) }
            .getOrNull()
            ?.let { it.message?.takeIf { m -> m.isNotBlank() } ?: (it.code as? JsonPrimitive)?.content }
        throw ApiClientError.RequestFailed(
            statusCode = status,
            message = parsedMsg ?: rawText.ifBlank { "HTTP $status" },
        )
    }
}
