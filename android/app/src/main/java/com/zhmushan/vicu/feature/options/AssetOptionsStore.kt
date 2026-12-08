package com.zhmushan.vicu.feature.options

import com.zhmushan.vicu.DemoOptionsFixture
import com.zhmushan.vicu.core.model.ActiveAccountContext
import com.zhmushan.vicu.core.model.AlpacaOptionChainPage
import com.zhmushan.vicu.core.model.AlpacaOptionContractType
import com.zhmushan.vicu.core.model.AlpacaOptionSnapshot
import com.zhmushan.vicu.core.model.OptionContractDescriptor
import com.zhmushan.vicu.core.model.OptionExpiration
import com.zhmushan.vicu.core.model.OptionExpirationGroup
import com.zhmushan.vicu.core.network.broker.OptionsGateway
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal

enum class AssetOptionTypeFilter(val contractType: AlpacaOptionContractType?) {
    ALL(null),
    CALLS(AlpacaOptionContractType.CALL),
    PUTS(AlpacaOptionContractType.PUT),
}

data class AssetOptionRowModel(
    val snapshot: AlpacaOptionSnapshot,
    val descriptor: OptionContractDescriptor,
    val isInTheMoney: Boolean?,
) {
    val stableId: String get() = snapshot.contractSymbol
    val displayPrice: BigDecimal? get() = snapshot.displayPrice
    val bidPrice: BigDecimal? get() = snapshot.bidPrice
    val askPrice: BigDecimal? get() = snapshot.askPrice
    val impliedVolatility: BigDecimal? get() = snapshot.impliedVolatility
    val openInterest: Long? get() = snapshot.openInterest
    val delta: BigDecimal? get() = snapshot.greeks?.delta
}

data class AssetOptionsUiState(
    val underlyingSymbol: String,
    val displayName: String,
    val underlyingSpotPrice: BigDecimal? = null,
    val selectedTypeFilter: AssetOptionTypeFilter = AssetOptionTypeFilter.ALL,
    val selectedExpirationId: String? = null, // null = All expirations
    val expirations: List<OptionExpiration> = emptyList(),
    val quickExpirations: List<OptionExpiration> = emptyList(),
    val expirationMenuGroups: List<OptionExpirationGroup> = emptyList(),
    val rows: List<AssetOptionRowModel> = emptyList(),
    val nextPageToken: String? = null,
    val isLoading: Boolean = false,
    val isLoadingExpirations: Boolean = false,
    val isLoadingMore: Boolean = false,
    val errorMessage: String? = null,
    val loadMoreErrorMessage: String? = null,
) {
    val showMoreExpirationsButton: Boolean
        get() = expirations.size > quickExpirations.size

    val canLoadMore: Boolean
        get() = !nextPageToken.isNullOrBlank() && !isLoading && !isLoadingMore
}

interface AssetOptionsDataSource {
    suspend fun fetchExpirations(symbol: String, forceRefresh: Boolean): List<OptionExpiration>
    suspend fun fetchOptionChain(
        symbol: String,
        type: AlpacaOptionContractType?,
        expirationDate: String?,
        pageToken: String?,
        forceRefresh: Boolean,
    ): AlpacaOptionChainPage
}

class DemoAssetOptionsDataSource(
    private val spotPriceProvider: () -> BigDecimal?,
) : AssetOptionsDataSource {
    override suspend fun fetchExpirations(symbol: String, forceRefresh: Boolean): List<OptionExpiration> =
        DemoOptionsFixture.expirationsFor(symbol)

    override suspend fun fetchOptionChain(
        symbol: String,
        type: AlpacaOptionContractType?,
        expirationDate: String?,
        pageToken: String?,
        forceRefresh: Boolean,
    ): AlpacaOptionChainPage = DemoOptionsFixture.chainFor(
        symbol = symbol,
        spotPrice = spotPriceProvider(),
        type = type,
        expirationDate = expirationDate,
    )
}

class LiveAssetOptionsDataSource(
    private val optionsGateway: OptionsGateway,
    private val contextProvider: () -> ActiveAccountContext?,
) : AssetOptionsDataSource {
    override suspend fun fetchExpirations(symbol: String, forceRefresh: Boolean): List<OptionExpiration> {
        val ctx = contextProvider() ?: return emptyList()
        return optionsGateway.fetchOptionExpirations(
            symbol = symbol,
            context = ctx,
            forceRefresh = forceRefresh,
        )
    }

    override suspend fun fetchOptionChain(
        symbol: String,
        type: AlpacaOptionContractType?,
        expirationDate: String?,
        pageToken: String?,
        forceRefresh: Boolean,
    ): AlpacaOptionChainPage {
        val ctx = contextProvider() ?: return AlpacaOptionChainPage()
        return optionsGateway.fetchOptionChain(
            symbol = symbol,
            type = type,
            expirationDate = expirationDate,
            limit = 250,
            pageToken = pageToken,
            context = ctx,
            forceRefresh = forceRefresh,
        )
    }
}

/**
 * State & pipeline manager for the per-asset Options Chain screen,
 * aligned with upstream `Features/AssetDetail/AssetOptionsStore.swift`.
 */
class AssetOptionsStore(
    underlyingSymbol: String,
    displayName: String,
    initialUnderlyingPrice: BigDecimal?,
    private val dataSource: AssetOptionsDataSource,
    private val scope: CoroutineScope,
) {
    private val normalizedSymbol = underlyingSymbol.trim().uppercase()

    private val _state = MutableStateFlow(
        AssetOptionsUiState(
            underlyingSymbol = normalizedSymbol,
            displayName = displayName,
            underlyingSpotPrice = initialUnderlyingPrice,
        ),
    )
    val state: StateFlow<AssetOptionsUiState> = _state.asStateFlow()

    private var expirationsJob: Job? = null
    private var chainJob: Job? = null
    private var loadMoreJob: Job? = null
    private var rowIds = linkedSetOf<String>()

    fun start(forceRefresh: Boolean = false) {
        if (_state.value.rows.isNotEmpty() && !forceRefresh) return
        loadExpirations(forceRefresh = forceRefresh)
        reloadChain(forceRefresh = forceRefresh)
    }

    fun updateUnderlyingSpot(price: BigDecimal?) {
        val valid = price?.takeIf { it > BigDecimal.ZERO } ?: return
        _state.update { current ->
            if (current.underlyingSpotPrice == valid) return@update current
            current.copy(
                underlyingSpotPrice = valid,
                rows = current.rows.map { row ->
                    row.copy(isInTheMoney = row.descriptor.isInTheMoney(valid))
                },
            )
        }
    }

    fun selectTypeFilter(filter: AssetOptionTypeFilter) {
        if (_state.value.selectedTypeFilter == filter) return
        _state.update { it.copy(selectedTypeFilter = filter) }
        reloadChain(forceRefresh = false)
    }

    fun selectExpiration(expirationId: String?) {
        val normalized = expirationId?.trim()?.takeIf { it.isNotEmpty() }
        if (_state.value.selectedExpirationId == normalized) return
        _state.update { current ->
            val derived = deriveExpirationGroups(current.expirations, normalized)
            current.copy(
                selectedExpirationId = normalized,
                quickExpirations = derived.first,
                expirationMenuGroups = derived.second,
            )
        }
        reloadChain(forceRefresh = false)
    }

    fun refresh() {
        loadExpirations(forceRefresh = true)
        reloadChain(forceRefresh = true)
    }

    fun loadMore() {
        val snapshotState = _state.value
        val token = snapshotState.nextPageToken?.takeIf { it.isNotBlank() } ?: return
        if (snapshotState.isLoading || snapshotState.isLoadingMore) return

        loadMoreJob?.cancel()
        loadMoreJob = scope.launch {
            _state.update { it.copy(isLoadingMore = true, loadMoreErrorMessage = null) }
            try {
                val page = dataSource.fetchOptionChain(
                    symbol = normalizedSymbol,
                    type = snapshotState.selectedTypeFilter.contractType,
                    expirationDate = snapshotState.selectedExpirationId,
                    pageToken = token,
                    forceRefresh = false,
                )
                val spot = _state.value.underlyingSpotPrice
                val addedRows = buildRows(page.snapshots, spot).filter { rowIds.add(it.stableId) }
                _state.update { cur ->
                    val merged = sortRows(cur.rows + addedRows)
                    cur.copy(
                        rows = merged,
                        nextPageToken = page.nextPageToken,
                        isLoadingMore = false,
                        loadMoreErrorMessage = null,
                    )
                }
            } catch (err: Throwable) {
                _state.update {
                    it.copy(
                        isLoadingMore = false,
                        loadMoreErrorMessage = err.message ?: "Failed to load more contracts",
                    )
                }
            }
        }
    }

    private fun loadExpirations(forceRefresh: Boolean) {
        expirationsJob?.cancel()
        expirationsJob = scope.launch {
            _state.update { it.copy(isLoadingExpirations = true) }
            runCatching {
                dataSource.fetchExpirations(normalizedSymbol, forceRefresh)
            }.onSuccess { list ->
                val sorted = list.distinct().sorted()
                _state.update { cur ->
                    val (quick, groups) = deriveExpirationGroups(sorted, cur.selectedExpirationId)
                    cur.copy(
                        expirations = sorted,
                        quickExpirations = quick,
                        expirationMenuGroups = groups,
                        isLoadingExpirations = false,
                    )
                }
            }.onFailure {
                _state.update { it.copy(isLoadingExpirations = false) }
            }
        }
    }

    private fun reloadChain(forceRefresh: Boolean) {
        chainJob?.cancel()
        loadMoreJob?.cancel()
        chainJob = scope.launch {
            val typeFilter = _state.value.selectedTypeFilter.contractType
            val expiry = _state.value.selectedExpirationId
            _state.update {
                it.copy(
                    isLoading = true,
                    isLoadingMore = false,
                    errorMessage = null,
                    loadMoreErrorMessage = null,
                )
            }
            try {
                val page = dataSource.fetchOptionChain(
                    symbol = normalizedSymbol,
                    type = typeFilter,
                    expirationDate = expiry,
                    pageToken = null,
                    forceRefresh = forceRefresh,
                )
                rowIds.clear()
                val spot = _state.value.underlyingSpotPrice
                val uniqueRows = buildRows(page.snapshots, spot).filter { rowIds.add(it.stableId) }
                val discoveredExpirations = uniqueRows.mapNotNull { it.descriptor.expiration }.distinct().sorted()
                _state.update { cur ->
                    val resolvedExpirations = cur.expirations.ifEmpty { discoveredExpirations }
                    val (quick, groups) = deriveExpirationGroups(resolvedExpirations, cur.selectedExpirationId)
                    cur.copy(
                        rows = sortRows(uniqueRows),
                        expirations = resolvedExpirations,
                        quickExpirations = quick,
                        expirationMenuGroups = groups,
                        nextPageToken = page.nextPageToken,
                        isLoading = false,
                        errorMessage = null,
                    )
                }
            } catch (err: Throwable) {
                _state.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = err.message ?: "Unable to load options chain",
                    )
                }
            }
        }
    }

    private fun buildRows(
        snapshots: List<AlpacaOptionSnapshot>,
        spotPrice: BigDecimal?,
    ): List<AssetOptionRowModel> = snapshots.map { snap ->
        val desc = OptionContractDescriptor.parse(snap.contractSymbol)
        AssetOptionRowModel(
            snapshot = snap,
            descriptor = desc,
            isInTheMoney = desc.isInTheMoney(spotPrice),
        )
    }

    private fun sortRows(rows: List<AssetOptionRowModel>): List<AssetOptionRowModel> = rows.sortedWith(
        Comparator { a, b ->
            val expCmp = a.descriptor.expirationSortKey.compareTo(b.descriptor.expirationSortKey)
            if (expCmp != 0) return@Comparator expCmp
            val typeCmp = a.descriptor.typeSortKey.compareTo(b.descriptor.typeSortKey)
            if (typeCmp != 0) return@Comparator typeCmp
            val kA = a.descriptor.strike ?: BigDecimal.ZERO
            val kB = b.descriptor.strike ?: BigDecimal.ZERO
            val strikeCmp = kA.compareTo(kB)
            if (strikeCmp != 0) return@Comparator strikeCmp
            a.snapshot.contractSymbol.compareTo(b.snapshot.contractSymbol)
        },
    )

    private fun deriveExpirationGroups(
        allExpirations: List<OptionExpiration>,
        selectedExpirationId: String?,
    ): Pair<List<OptionExpiration>, List<OptionExpirationGroup>> {
        val quickLimit = 6
        val baseQuick = allExpirations.take(quickLimit).toMutableList()
        val selected = selectedExpirationId?.let { id -> allExpirations.firstOrNull { it.id == id } }
        if (selected != null && baseQuick.none { it.id == selected.id }) {
            if (baseQuick.isNotEmpty()) {
                baseQuick[baseQuick.lastIndex] = selected
            } else {
                baseQuick.add(selected)
            }
        }
        val quickSet = baseQuick.map { it.id }.toSet()
        val overflow = allExpirations.filter { it.id !in quickSet }
        val groups = overflow
            .groupBy { it.year }
            .entries
            .sortedBy { it.key }
            .map { (year, list) ->
                OptionExpirationGroup(
                    year = year,
                    title = year.toString(),
                    expirations = list.sorted(),
                )
            }
        return baseQuick.sorted() to groups
    }
}
