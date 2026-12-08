package com.zhmushan.vicu.core.model

import java.math.BigDecimal

enum class PortfolioAllocationCategory {
    STOCKS,
    ETFS,
    OPTIONS,
    CRYPTO,
    CASH,
    ;

    companion object {
        fun fromPositionCategory(category: PositionAssetCategory): PortfolioAllocationCategory = when (category) {
            PositionAssetCategory.STOCK -> STOCKS
            PositionAssetCategory.ETF -> ETFS
            PositionAssetCategory.OPTION -> OPTIONS
            PositionAssetCategory.CRYPTO -> CRYPTO
        }
    }
}

data class PortfolioAllocationSegment(
    val category: PortfolioAllocationCategory,
    val grossValue: BigDecimal,
    val netValue: BigDecimal,
    val weight: BigDecimal,
    val percentOfGross: BigDecimal,
    val count: Int,
)

data class PortfolioAllocationBreakdown(
    val segments: List<PortfolioAllocationSegment>,
    val totalGrossExposure: BigDecimal,
    val cashBalance: BigDecimal,
    val isMarginActive: Boolean,
    val netEquity: BigDecimal = BigDecimal.ZERO,
    val currencyCode: String = "USD",
)

enum class HomePositionSortOrder {
    DEFAULT,
    MARKET_VALUE_DESC,
    UNREALIZED_PL_DESC,
    UNREALIZED_PL_PCT_DESC,
    SYMBOL_ASC,
}

object PortfolioAllocationCalculator {
    fun compute(
        account: AlpacaAccount?,
        positions: List<AlpacaPosition>,
    ): PortfolioAllocationBreakdown {
        val grouped = linkedMapOf<PortfolioAllocationCategory, MutableList<AlpacaPosition>>()
        for (pos in positions) {
            val cat = PortfolioAllocationCategory.fromPositionCategory(pos.assetCategory)
            grouped.getOrPut(cat) { ArrayList() }.add(pos)
        }

        val cash = account?.cashDecimal ?: BigDecimal.ZERO
        val cashGross = if (cash > BigDecimal.ZERO) cash else BigDecimal.ZERO

        val rawBuckets = mutableListOf<Triple<PortfolioAllocationCategory, BigDecimal, BigDecimal>>()
        val bucketCounts = mutableMapOf<PortfolioAllocationCategory, Int>()

        for (cat in listOf(
            PortfolioAllocationCategory.STOCKS,
            PortfolioAllocationCategory.ETFS,
            PortfolioAllocationCategory.OPTIONS,
            PortfolioAllocationCategory.CRYPTO,
        )) {
            val items = grouped[cat].orEmpty()
            if (items.isEmpty()) continue
            val gross = items.fold(BigDecimal.ZERO) { acc, pos ->
                acc.add((pos.marketValueDecimal ?: BigDecimal.ZERO).abs())
            }
            val net = items.fold(BigDecimal.ZERO) { acc, pos ->
                acc.add(pos.marketValueDecimal ?: BigDecimal.ZERO)
            }
            if (gross > BigDecimal.ZERO) {
                rawBuckets.add(Triple(cat, gross, net))
                bucketCounts[cat] = items.size
            }
        }

        if (cashGross > BigDecimal.ZERO) {
            rawBuckets.add(Triple(PortfolioAllocationCategory.CASH, cashGross, cash))
            bucketCounts[PortfolioAllocationCategory.CASH] = 1
        }

        val totalGross = rawBuckets.fold(BigDecimal.ZERO) { acc, item -> acc.add(item.second) }

        val segments = if (totalGross > BigDecimal.ZERO) {
            rawBuckets.map { (cat, gross, net) ->
                val weight = BigDecimalMath.safeDivide(gross, totalGross, scale = 4) ?: BigDecimal.ZERO
                val pct = weight.multiply(BigDecimalMath.ONE_HUNDRED)
                PortfolioAllocationSegment(
                    category = cat,
                    grossValue = gross,
                    netValue = net,
                    weight = weight,
                    percentOfGross = pct,
                    count = bucketCounts[cat] ?: 0,
                )
            }
        } else {
            emptyList()
        }

        val shortMv = (account?.shortMarketValueDecimal ?: BigDecimal.ZERO).abs()
        val hasShort = shortMv > BigDecimal.ZERO || positions.any { (it.quantityDecimal ?: BigDecimal.ZERO) < BigDecimal.ZERO }
        val multiplier = account?.multiplierDecimal ?: BigDecimal.ONE
        val equity = account?.equityDecimal ?: BigDecimal.ZERO
        val buyingPower = account?.buyingPowerDecimal ?: BigDecimal.ZERO
        val isMarginActive = cash < BigDecimal.ZERO ||
            hasShort ||
            (multiplier > BigDecimal.ONE && buyingPower > equity)

        return PortfolioAllocationBreakdown(
            segments = segments,
            totalGrossExposure = totalGross,
            cashBalance = cash,
            isMarginActive = isMarginActive,
            netEquity = equity,
            currencyCode = account?.currency?.takeIf { it.isNotBlank() } ?: "USD",
        )
    }

    fun filterAndSortPositions(
        positions: List<AlpacaPosition>,
        categoryFilter: PositionAssetCategory?,
        sortOrder: HomePositionSortOrder,
    ): List<AlpacaPosition> {
        val filtered = if (categoryFilter == null) {
            positions
        } else {
            positions.filter { it.assetCategory == categoryFilter }
        }

        return when (sortOrder) {
            HomePositionSortOrder.DEFAULT -> filtered
            HomePositionSortOrder.MARKET_VALUE_DESC -> filtered.sortedByDescending {
                (it.marketValueDecimal ?: BigDecimal.ZERO).abs()
            }
            HomePositionSortOrder.UNREALIZED_PL_DESC -> filtered.sortedByDescending {
                it.unrealizedPlDecimal ?: BigDecimal.ZERO
            }
            HomePositionSortOrder.UNREALIZED_PL_PCT_DESC -> filtered.sortedByDescending {
                it.unrealizedPlpcDecimal ?: BigDecimal.ZERO
            }
            HomePositionSortOrder.SYMBOL_ASC -> filtered.sortedBy { it.symbol.uppercase() }
        }
    }
}
