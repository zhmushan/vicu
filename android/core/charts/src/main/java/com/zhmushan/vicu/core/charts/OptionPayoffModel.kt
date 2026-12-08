package com.zhmushan.vicu.core.charts

import com.zhmushan.vicu.core.model.AlpacaOptionContractType
import com.zhmushan.vicu.core.model.BigDecimalMath
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/**
 * Contract direction for a single-leg US equity option payoff profile.
 */
enum class OptionPayoffSide {
    LONG,
    SHORT,
}

/**
 * Pure BigDecimal specification for a standard single-leg US equity option expiration payoff
 * aligned 1:1 with upstream `DesignSystem/Charts/Options/OptionPayoffModel.swift`.
 */
data class OptionPayoffSpec(
    val contractType: AlpacaOptionContractType,
    val side: OptionPayoffSide,
    val strike: BigDecimal,
    val premium: BigDecimal,
    val contracts: Int,
    val multiplier: BigDecimal = DEFAULT_MULTIPLIER,
    val underlyingPrice: BigDecimal? = null,
    val currencyCode: String = "USD",
    val isSimulatedPreview: Boolean = false,
) {
    val safeContracts: Int get() = contracts.coerceAtLeast(1)

    val safeUnderlyingPrice: BigDecimal?
        get() = underlyingPrice?.takeIf { it > BigDecimal.ZERO }

    val isValid: Boolean
        get() = strike > BigDecimal.ZERO &&
            premium > BigDecimal.ZERO &&
            contracts > 0 &&
            multiplier > BigDecimal.ZERO

    val totalMultiplier: BigDecimal
        get() = BigDecimal(safeContracts).multiply(multiplier)

    val totalPremium: BigDecimal
        get() = premium.multiply(totalMultiplier)

    companion object {
        val DEFAULT_MULTIPLIER: BigDecimal = BigDecimal("100")
    }
}

sealed interface OptionPayoffBound {
    data class Finite(val value: BigDecimal) : OptionPayoffBound
    data object Unlimited : OptionPayoffBound
}

data class OptionPayoffMetrics(
    val breakeven: BigDecimal?,
    val maxProfit: OptionPayoffBound,
    val maxLoss: OptionPayoffBound,
    val spotPnL: BigDecimal?,
    val priceMin: BigDecimal,
    val priceMax: BigDecimal,
    val pnlMin: BigDecimal,
    val pnlMax: BigDecimal,
)

enum class OptionPayoffAnchor {
    STRIKE,
    BREAKEVEN,
    SPOT,
}

data class OptionPayoffScrubSample(
    val underlyingPrice: BigDecimal,
    val expirationPnL: BigDecimal,
    val returnFraction: BigDecimal?,
    val normalizedX: Float,
    val snappedAnchor: OptionPayoffAnchor?,
)

data class OptionPayoffVertex(
    val price: BigDecimal,
    val pnl: BigDecimal,
)

/**
 * Pure, O(1) BigDecimal engine for standard US equity single-leg option P&L curves.
 */
object OptionPayoffEngine {
    private val MIN_PNL_SPAN = BigDecimal("10")
    private val MIN_PRICE_SPAN = BigDecimal("0.01")
    private val VERTEX_EPS = BigDecimal("0.000001")
    private val HALF = BigDecimal("0.5")
    private val VERTICAL_PADDING_RATIO = BigDecimal("0.16")
    private val SNAP_THRESHOLD_RATIO = BigDecimal("0.022")
    private val SCALE_BASE = BigDecimal("0.18")
    private val SCALE_PREMIUM = BigDecimal("2.2")
    private val SPAN_PADDING_RATIO = BigDecimal("0.35")
    private val RIGHT_MARGIN_PREMIUM = BigDecimal("1.4")
    private val RIGHT_MARGIN_STRIKE = BigDecimal("0.08")
    private val FALLBACK_WIDTH_RATIO = BigDecimal("0.25")
    private val EXACT_ZERO_TOLERANCE = BigDecimal("0.005")

    fun expirationPnL(spec: OptionPayoffSpec, underlyingPrice: BigDecimal): BigDecimal {
        val clampedS = if (underlyingPrice < BigDecimal.ZERO) BigDecimal.ZERO else underlyingPrice
        val intrinsic = when (spec.contractType) {
            AlpacaOptionContractType.CALL -> clampedS.subtract(spec.strike).max(BigDecimal.ZERO)
            AlpacaOptionContractType.PUT -> spec.strike.subtract(clampedS).max(BigDecimal.ZERO)
        }
        val perSharePnL = when (spec.side) {
            OptionPayoffSide.LONG -> intrinsic.subtract(spec.premium)
            OptionPayoffSide.SHORT -> spec.premium.subtract(intrinsic)
        }
        return BigDecimalMath.normalizeSignedZero(perSharePnL.multiply(spec.totalMultiplier))
    }

    fun computeMetrics(spec: OptionPayoffSpec): OptionPayoffMetrics {
        val breakeven: BigDecimal?
        val maxProfit: OptionPayoffBound
        val maxLoss: OptionPayoffBound

        when (spec.contractType to spec.side) {
            AlpacaOptionContractType.CALL to OptionPayoffSide.LONG -> {
                breakeven = spec.strike.add(spec.premium)
                maxProfit = OptionPayoffBound.Unlimited
                maxLoss = OptionPayoffBound.Finite(spec.totalPremium.negate())
            }
            AlpacaOptionContractType.CALL to OptionPayoffSide.SHORT -> {
                breakeven = spec.strike.add(spec.premium)
                maxProfit = OptionPayoffBound.Finite(spec.totalPremium)
                maxLoss = OptionPayoffBound.Unlimited
            }
            AlpacaOptionContractType.PUT to OptionPayoffSide.LONG -> {
                val be = spec.strike.subtract(spec.premium)
                breakeven = if (be > BigDecimal.ZERO) be else null
                val atZero = spec.strike.subtract(spec.premium).multiply(spec.totalMultiplier).max(BigDecimal.ZERO)
                maxProfit = OptionPayoffBound.Finite(atZero)
                maxLoss = OptionPayoffBound.Finite(spec.totalPremium.negate())
            }
            AlpacaOptionContractType.PUT to OptionPayoffSide.SHORT -> {
                val be = spec.strike.subtract(spec.premium)
                breakeven = if (be > BigDecimal.ZERO) be else null
                val atZeroLoss = spec.strike.subtract(spec.premium).multiply(spec.totalMultiplier)
                    .max(BigDecimal.ZERO)
                    .negate()
                maxProfit = OptionPayoffBound.Finite(spec.totalPremium)
                maxLoss = OptionPayoffBound.Finite(atZeroLoss)
            }
            else -> {
                breakeven = null
                maxProfit = OptionPayoffBound.Unlimited
                maxLoss = OptionPayoffBound.Finite(spec.totalPremium.negate())
            }
        }

        val (priceMin, priceMax) = computePriceDomain(spec = spec, breakeven = breakeven)

        val cornerPrices = listOfNotNull(priceMin, spec.strike, breakeven, spec.safeUnderlyingPrice, priceMax)
            .filter { it >= priceMin && it <= priceMax }
        val cornerPnLs = cornerPrices.map { expirationPnL(spec, it) }

        val rawMinPnL = (cornerPnLs.minOrNull() ?: spec.totalPremium.negate()).min(BigDecimal.ZERO)
        val rawMaxPnL = (cornerPnLs.maxOrNull() ?: spec.totalPremium).max(BigDecimal.ZERO)
        val rawSpan = rawMaxPnL.subtract(rawMinPnL)
        val minRequiredSpan = spec.totalPremium.multiply(HALF).max(MIN_PNL_SPAN)
        val span = rawSpan.max(minRequiredSpan)
        val verticalPadding = span.multiply(VERTICAL_PADDING_RATIO)

        val spotPnL = spec.safeUnderlyingPrice?.let { expirationPnL(spec, it) }

        return OptionPayoffMetrics(
            breakeven = breakeven,
            maxProfit = maxProfit,
            maxLoss = maxLoss,
            spotPnL = spotPnL,
            priceMin = priceMin,
            priceMax = priceMax,
            pnlMin = rawMinPnL.subtract(verticalPadding),
            pnlMax = rawMaxPnL.add(verticalPadding),
        )
    }

    fun scrubSample(
        spec: OptionPayoffSpec,
        metrics: OptionPayoffMetrics,
        normalizedX: Float,
    ): OptionPayoffScrubSample {
        val clampedNorm = normalizedX.coerceIn(0f, 1f)
        val priceSpan = metrics.priceMax.subtract(metrics.priceMin).max(MIN_PRICE_SPAN)
        var resolvedPrice = metrics.priceMin.add(
            BigDecimal(clampedNorm.toDouble(), MathContext.DECIMAL64).multiply(priceSpan),
        )
        var snappedAnchor: OptionPayoffAnchor? = null

        val snapThreshold = priceSpan.multiply(SNAP_THRESHOLD_RATIO)
        val candidates = listOf(
            OptionPayoffAnchor.BREAKEVEN to metrics.breakeven,
            OptionPayoffAnchor.STRIKE to spec.strike,
            OptionPayoffAnchor.SPOT to spec.safeUnderlyingPrice,
        )

        var bestDistance = snapThreshold
        for ((anchor, target) in candidates) {
            if (target == null || target < metrics.priceMin || target > metrics.priceMax) continue
            val distance = resolvedPrice.subtract(target).abs()
            if (distance < bestDistance) {
                bestDistance = distance
                resolvedPrice = target
                snappedAnchor = anchor
            }
        }

        val snappedNorm = resolvedPrice.subtract(metrics.priceMin)
            .divide(priceSpan, 6, RoundingMode.HALF_UP)
            .toFloat()
            .coerceIn(0f, 1f)

        val pnl = if (snappedAnchor == OptionPayoffAnchor.BREAKEVEN) {
            BigDecimal.ZERO
        } else {
            expirationPnL(spec, resolvedPrice)
        }

        val basis: BigDecimal? = when (spec.side) {
            OptionPayoffSide.LONG -> spec.totalPremium.takeIf { it > BigDecimal.ZERO }
            OptionPayoffSide.SHORT -> when (val loss = metrics.maxLoss) {
                is OptionPayoffBound.Finite -> loss.value.abs().takeIf { it > BigDecimal.ZERO }
                    ?: spec.totalPremium.takeIf { it > BigDecimal.ZERO }
                OptionPayoffBound.Unlimited -> spec.totalPremium.takeIf { it > BigDecimal.ZERO }
            }
        }

        val returnFraction = basis?.let { b ->
            if (pnl.abs() < EXACT_ZERO_TOLERANCE) {
                BigDecimal.ZERO
            } else {
                pnl.divide(b, 6, RoundingMode.HALF_UP)
            }
        }

        return OptionPayoffScrubSample(
            underlyingPrice = resolvedPrice,
            expirationPnL = pnl,
            returnFraction = returnFraction,
            normalizedX = snappedNorm,
            snappedAnchor = snappedAnchor,
        )
    }

    fun exactVertices(
        spec: OptionPayoffSpec,
        metrics: OptionPayoffMetrics,
    ): List<OptionPayoffVertex> {
        val xs = mutableListOf(metrics.priceMin, metrics.priceMax)
        if (spec.strike > metrics.priceMin && spec.strike < metrics.priceMax) {
            xs.add(spec.strike)
        }
        val be = metrics.breakeven
        if (be != null && be > metrics.priceMin && be < metrics.priceMax) {
            xs.add(be)
        }
        xs.sort()

        val deduplicated = ArrayList<BigDecimal>(xs.size)
        for (x in xs) {
            val last = deduplicated.lastOrNull()
            if (last != null && last.subtract(x).abs() < VERTEX_EPS) {
                continue
            }
            deduplicated.add(x)
        }

        return deduplicated.map { x ->
            val pnl = if (be != null && x.subtract(be).abs() < VERTEX_EPS) {
                BigDecimal.ZERO
            } else {
                expirationPnL(spec, x)
            }
            OptionPayoffVertex(price = x, pnl = pnl)
        }
    }

    private fun computePriceDomain(
        spec: OptionPayoffSpec,
        breakeven: BigDecimal?,
    ): Pair<BigDecimal, BigDecimal> {
        val anchors = mutableListOf(spec.strike)
        if (breakeven != null && breakeven > BigDecimal.ZERO) {
            anchors.add(breakeven)
        }
        spec.safeUnderlyingPrice?.let { anchors.add(it) }

        val anchorMin = anchors.minOrNull() ?: spec.strike
        val anchorMax = anchors.maxOrNull() ?: spec.strike
        val anchorSpan = anchorMax.subtract(anchorMin)

        val baseScale = spec.strike.multiply(SCALE_BASE)
            .max(spec.premium.multiply(SCALE_PREMIUM))
            .max(BigDecimal.ONE)
        val padding = anchorSpan.multiply(SPAN_PADDING_RATIO).max(baseScale)

        val rawMin = anchorMin.subtract(padding).max(BigDecimal.ZERO)
        var rawMax = anchorMax.add(padding)

        if (breakeven != null) {
            val minMarginRight = spec.premium.multiply(RIGHT_MARGIN_PREMIUM)
                .max(spec.strike.multiply(RIGHT_MARGIN_STRIKE))
            rawMax = rawMax.max(breakeven.add(minMarginRight))
        }

        val minUpper = rawMin.add(MIN_PRICE_SPAN)
        if (rawMax <= minUpper) {
            rawMax = rawMin.add(spec.strike.multiply(FALLBACK_WIDTH_RATIO).max(BigDecimal.ONE))
        }

        return rawMin to rawMax
    }
}
