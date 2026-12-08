package com.zhmushan.vicu.feature.options

import com.zhmushan.vicu.DemoOptionsFixture
import com.zhmushan.vicu.core.charts.OptionPayoffSide
import com.zhmushan.vicu.core.charts.OptionPayoffSpec
import com.zhmushan.vicu.core.model.ActiveAccountContext
import com.zhmushan.vicu.core.model.AlpacaMarketBar
import com.zhmushan.vicu.core.model.AlpacaOptionContractType
import com.zhmushan.vicu.core.model.AlpacaOptionSnapshot
import com.zhmushan.vicu.core.model.AlpacaOptionTrade
import com.zhmushan.vicu.core.model.AlpacaPosition
import com.zhmushan.vicu.core.model.AssetChartRange
import com.zhmushan.vicu.core.model.BigDecimalMath
import com.zhmushan.vicu.core.model.OptionContractDescriptor
import com.zhmushan.vicu.core.network.broker.OptionsGateway
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal

data class OptionDetailUiState(
    val contractSymbol: String,
    val descriptor: OptionContractDescriptor,
    val underlyingSpotPrice: BigDecimal? = null,
    val snapshot: AlpacaOptionSnapshot? = null,
    val fallbackTrade: AlpacaOptionTrade? = null,
    val selectedRange: AssetChartRange = AssetChartRange.ONE_DAY,
    val bars: List<AlpacaMarketBar> = emptyList(),
    val trades: List<AlpacaOptionTrade> = emptyList(),
    val payoffPreviewSide: OptionPayoffSide = OptionPayoffSide.LONG,
    val existingPosition: AlpacaPosition? = null,
    val isLoading: Boolean = false,
    val isLoadingChart: Boolean = false,
    val errorMessage: String? = null,
) {
    val displayPrice: BigDecimal?
        get() = snapshot?.displayPrice ?: fallbackTrade?.price?.takeIf { it >= BigDecimal.ZERO }

    val previousClose: BigDecimal?
        get() = bars.firstOrNull()?.open?.takeIf { it > BigDecimal.ZERO }
            ?: bars.firstOrNull()?.close?.takeIf { it > BigDecimal.ZERO }

    val periodChange: BigDecimal?
        get() {
            val current = displayPrice ?: return null
            val ref = previousClose ?: return null
            return BigDecimalMath.normalizeSignedZero(current.subtract(ref))
        }

    val periodChangeFraction: BigDecimal?
        get() {
            val current = displayPrice ?: return null
            val ref = previousClose ?: return null
            return BigDecimalMath.fractionalChange(current, ref)
        }

    val intrinsicValue: BigDecimal?
        get() = descriptor.intrinsicValue(underlyingSpotPrice)

    val extrinsicValue: BigDecimal?
        get() {
            val price = displayPrice ?: return null
            val intrinsic = intrinsicValue ?: return null
            return price.subtract(intrinsic).max(BigDecimal.ZERO)
        }

    val previewPayoffSpec: OptionPayoffSpec?
        get() {
            val contractType = descriptor.type ?: AlpacaOptionContractType.CALL
            val strike = descriptor.strike?.takeIf { it > BigDecimal.ZERO } ?: return null
            val premium = displayPrice?.takeIf { it > BigDecimal.ZERO } ?: return null
            return OptionPayoffSpec(
                contractType = contractType,
                side = payoffPreviewSide,
                strike = strike,
                premium = premium,
                contracts = 1,
                multiplier = OptionPayoffSpec.DEFAULT_MULTIPLIER,
                underlyingPrice = underlyingSpotPrice,
                isSimulatedPreview = true,
            )
        }
}

interface OptionDetailDataSource {
    suspend fun fetchSnapshot(contractSymbol: String, forceRefresh: Boolean): AlpacaOptionSnapshot?
    suspend fun fetchLatestTrade(contractSymbol: String, forceRefresh: Boolean): AlpacaOptionTrade?
    suspend fun fetchBars(contractSymbol: String, range: AssetChartRange, forceRefresh: Boolean): List<AlpacaMarketBar>
    suspend fun fetchTrades(contractSymbol: String, range: AssetChartRange, forceRefresh: Boolean): List<AlpacaOptionTrade>
}

class DemoOptionDetailDataSource(
    private val spotPriceProvider: () -> BigDecimal?,
) : OptionDetailDataSource {
    override suspend fun fetchSnapshot(contractSymbol: String, forceRefresh: Boolean): AlpacaOptionSnapshot =
        DemoOptionsFixture.snapshotForContract(contractSymbol, spotPriceProvider())

    override suspend fun fetchLatestTrade(contractSymbol: String, forceRefresh: Boolean): AlpacaOptionTrade? =
        DemoOptionsFixture.snapshotForContract(contractSymbol, spotPriceProvider()).latestTrade

    override suspend fun fetchBars(
        contractSymbol: String,
        range: AssetChartRange,
        forceRefresh: Boolean,
    ): List<AlpacaMarketBar> = DemoOptionsFixture.barsForContract(contractSymbol, range, spotPriceProvider())

    override suspend fun fetchTrades(
        contractSymbol: String,
        range: AssetChartRange,
        forceRefresh: Boolean,
    ): List<AlpacaOptionTrade> = DemoOptionsFixture.tradesForContract(contractSymbol, spotPriceProvider())
}

class LiveOptionDetailDataSource(
    private val optionsGateway: OptionsGateway,
    private val contextProvider: () -> ActiveAccountContext?,
) : OptionDetailDataSource {
    override suspend fun fetchSnapshot(contractSymbol: String, forceRefresh: Boolean): AlpacaOptionSnapshot? {
        val ctx = contextProvider() ?: return null
        return optionsGateway.fetchOptionSnapshot(contractSymbol, context = ctx, forceRefresh = forceRefresh)
    }

    override suspend fun fetchLatestTrade(contractSymbol: String, forceRefresh: Boolean): AlpacaOptionTrade? {
        val ctx = contextProvider() ?: return null
        return optionsGateway.fetchLatestOptionTrades(
            listOf(contractSymbol),
            context = ctx,
            forceRefresh = forceRefresh,
        )[contractSymbol.trim().uppercase()]
    }

    override suspend fun fetchBars(
        contractSymbol: String,
        range: AssetChartRange,
        forceRefresh: Boolean,
    ): List<AlpacaMarketBar> {
        val ctx = contextProvider() ?: return emptyList()
        return optionsGateway.fetchOptionBars(
            symbol = contractSymbol,
            range = range,
            context = ctx,
            forceRefresh = forceRefresh,
        ).bars
    }

    override suspend fun fetchTrades(
        contractSymbol: String,
        range: AssetChartRange,
        forceRefresh: Boolean,
    ): List<AlpacaOptionTrade> {
        val ctx = contextProvider() ?: return emptyList()
        return optionsGateway.fetchOptionTrades(
            symbol = contractSymbol,
            range = range,
            limit = 50,
            context = ctx,
            forceRefresh = forceRefresh,
        ).trades
    }
}

/**
 * State & data coordinator for Option Contract Detail (`Features/OptionDetail/OptionDetailStore.swift`).
 */
class OptionDetailStore(
    contractSymbol: String,
    initialUnderlyingPrice: BigDecimal?,
    initialSnapshot: AlpacaOptionSnapshot? = null,
    existingPosition: AlpacaPosition? = null,
    private val dataSource: OptionDetailDataSource,
    private val scope: CoroutineScope,
) {
    private val normalizedSymbol = contractSymbol.trim().uppercase()
    private val descriptor = OptionContractDescriptor.parse(normalizedSymbol)

    private val _state = MutableStateFlow(
        OptionDetailUiState(
            contractSymbol = normalizedSymbol,
            descriptor = descriptor,
            underlyingSpotPrice = initialUnderlyingPrice,
            snapshot = initialSnapshot,
            existingPosition = existingPosition,
        ),
    )
    val state: StateFlow<OptionDetailUiState> = _state.asStateFlow()

    private var loadJob: Job? = null
    private var chartJob: Job? = null

    fun start(forceRefresh: Boolean = false) {
        if (_state.value.bars.isNotEmpty() && !forceRefresh) return
        loadAll(forceRefresh = forceRefresh)
    }

    fun selectRange(range: AssetChartRange) {
        if (_state.value.selectedRange == range) return
        _state.update { it.copy(selectedRange = range) }
        reloadChart(range = range, forceRefresh = false)
    }

    fun selectPayoffPreviewSide(side: OptionPayoffSide) {
        _state.update { it.copy(payoffPreviewSide = side) }
    }

    fun updateExistingPosition(position: AlpacaPosition?) {
        _state.update { it.copy(existingPosition = position) }
    }

    fun refresh() = loadAll(forceRefresh = true)

    private fun loadAll(forceRefresh: Boolean) {
        loadJob?.cancel()
        loadJob = scope.launch {
            val range = _state.value.selectedRange
            _state.update { it.copy(isLoading = true, isLoadingChart = true, errorMessage = null) }
            try {
                val snapDef = async { runCatching { dataSource.fetchSnapshot(normalizedSymbol, forceRefresh) }.getOrNull() }
                val tradeDef = async { runCatching { dataSource.fetchLatestTrade(normalizedSymbol, forceRefresh) }.getOrNull() }
                val barsDef = async { runCatching { dataSource.fetchBars(normalizedSymbol, range, forceRefresh) }.getOrDefault(emptyList()) }
                val tradesDef = async { runCatching { dataSource.fetchTrades(normalizedSymbol, range, forceRefresh) }.getOrDefault(emptyList()) }

                val snap = snapDef.await()
                val latest = tradeDef.await()
                val bars = barsDef.await()
                val trades = tradesDef.await()

                _state.update { cur ->
                    cur.copy(
                        snapshot = snap ?: cur.snapshot,
                        fallbackTrade = latest ?: cur.fallbackTrade,
                        bars = bars,
                        trades = trades,
                        isLoading = false,
                        isLoadingChart = false,
                        errorMessage = if (snap == null && latest == null && cur.snapshot == null) {
                            "Contract market data unavailable"
                        } else {
                            null
                        },
                    )
                }
            } catch (err: Throwable) {
                _state.update {
                    it.copy(
                        isLoading = false,
                        isLoadingChart = false,
                        errorMessage = err.message ?: "Unable to load contract details",
                    )
                }
            }
        }
    }

    private fun reloadChart(range: AssetChartRange, forceRefresh: Boolean) {
        chartJob?.cancel()
        chartJob = scope.launch {
            _state.update { it.copy(isLoadingChart = true) }
            val bars = runCatching {
                dataSource.fetchBars(normalizedSymbol, range, forceRefresh)
            }.getOrDefault(emptyList())
            val trades = runCatching {
                dataSource.fetchTrades(normalizedSymbol, range, forceRefresh)
            }.getOrDefault(_state.value.trades)
            _state.update { cur ->
                cur.copy(bars = bars, trades = trades, isLoadingChart = false)
            }
        }
    }
}
