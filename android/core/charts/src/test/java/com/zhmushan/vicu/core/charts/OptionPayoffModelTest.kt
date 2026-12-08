package com.zhmushan.vicu.core.charts

import com.zhmushan.vicu.core.charts.ui.ChartGestureArbiter
import com.zhmushan.vicu.core.model.AlpacaOptionContractType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class OptionPayoffModelTest {

    @Test
    fun `long call payoff matches US equity standard breakeven max loss and intrinsic slope`() {
        val spec = OptionPayoffSpec(
            contractType = AlpacaOptionContractType.CALL,
            side = OptionPayoffSide.LONG,
            strike = BigDecimal("150"),
            premium = BigDecimal("5.00"),
            contracts = 2,
            underlyingPrice = BigDecimal("152"),
        )
        val metrics = OptionPayoffEngine.computeMetrics(spec)

        assertEquals(0, BigDecimal("155.00").compareTo(metrics.breakeven))
        assertEquals(OptionPayoffBound.Unlimited, metrics.maxProfit)
        assertEquals(
            OptionPayoffBound.Finite(BigDecimal("-1000.00")),
            OptionPayoffBound.Finite((metrics.maxLoss as OptionPayoffBound.Finite).value.setScale(2)),
        )
        // Spot 152: (max(152-150,0) - 5) * 200 = -600
        assertEquals(0, BigDecimal("-600").compareTo(metrics.spotPnL))
        // Breakeven check: 155 -> 0
        assertEquals(0, BigDecimal.ZERO.compareTo(OptionPayoffEngine.expirationPnL(spec, BigDecimal("155"))))
        // Above strike ITM: 165 -> (15 - 5) * 200 = +2000
        assertEquals(0, BigDecimal("2000").compareTo(OptionPayoffEngine.expirationPnL(spec, BigDecimal("165"))))
    }

    @Test
    fun `short call payoff mirrors long call with unlimited loss and capped credit max profit`() {
        val spec = OptionPayoffSpec(
            contractType = AlpacaOptionContractType.CALL,
            side = OptionPayoffSide.SHORT,
            strike = BigDecimal("150"),
            premium = BigDecimal("4.50"),
            contracts = 1,
        )
        val metrics = OptionPayoffEngine.computeMetrics(spec)

        assertEquals(0, BigDecimal("154.50").compareTo(metrics.breakeven))
        assertEquals(0, BigDecimal("450.00").compareTo((metrics.maxProfit as OptionPayoffBound.Finite).value))
        assertEquals(OptionPayoffBound.Unlimited, metrics.maxLoss)
        assertEquals(0, BigDecimal.ZERO.compareTo(OptionPayoffEngine.expirationPnL(spec, BigDecimal("154.50"))))
        assertEquals(0, BigDecimal("-550").compareTo(OptionPayoffEngine.expirationPnL(spec, BigDecimal("160"))))
    }

    @Test
    fun `long and short put payoffs cap max profit and max loss at zero underlying floor`() {
        val longPut = OptionPayoffSpec(
            contractType = AlpacaOptionContractType.PUT,
            side = OptionPayoffSide.LONG,
            strike = BigDecimal("100"),
            premium = BigDecimal("3.00"),
            contracts = 1,
        )
        val longMetrics = OptionPayoffEngine.computeMetrics(longPut)
        assertEquals(0, BigDecimal("97").compareTo(longMetrics.breakeven))
        assertEquals(0, BigDecimal("9700").compareTo((longMetrics.maxProfit as OptionPayoffBound.Finite).value))
        assertEquals(0, BigDecimal("-300").compareTo((longMetrics.maxLoss as OptionPayoffBound.Finite).value))
        assertEquals(0, BigDecimal.ZERO.compareTo(OptionPayoffEngine.expirationPnL(longPut, BigDecimal("97"))))

        val shortPut = longPut.copy(side = OptionPayoffSide.SHORT)
        val shortMetrics = OptionPayoffEngine.computeMetrics(shortPut)
        assertEquals(0, BigDecimal("97").compareTo(shortMetrics.breakeven))
        assertEquals(0, BigDecimal("300").compareTo((shortMetrics.maxProfit as OptionPayoffBound.Finite).value))
        assertEquals(0, BigDecimal("-9700").compareTo((shortMetrics.maxLoss as OptionPayoffBound.Finite).value))

        // Deep ITM put where premium >= strike -> null breakeven
        val zeroBePut = longPut.copy(strike = BigDecimal("5"), premium = BigDecimal("6"))
        assertNull(OptionPayoffEngine.computeMetrics(zeroBePut).breakeven)
    }

    @Test
    fun `exactVertices preserves ordered unique vertices with exact zero at breakeven`() {
        val spec = OptionPayoffSpec(
            contractType = AlpacaOptionContractType.CALL,
            side = OptionPayoffSide.LONG,
            strike = BigDecimal("140"),
            premium = BigDecimal("4.20"),
            contracts = 1,
            underlyingPrice = BigDecimal("142"),
        )
        val metrics = OptionPayoffEngine.computeMetrics(spec)
        val vertices = OptionPayoffEngine.exactVertices(spec, metrics)

        assertEquals(4, vertices.size)
        for (i in 1 until vertices.size) {
            assertTrue(vertices[i].price > vertices[i - 1].price)
        }
        val beVertex = vertices.first { it.price.compareTo(BigDecimal("144.20")) == 0 }
        assertEquals(0, BigDecimal.ZERO.compareTo(beVertex.pnl))
    }

    @Test
    fun `scrubSample magnetically snaps near breakeven strike and spot`() {
        val spec = OptionPayoffSpec(
            contractType = AlpacaOptionContractType.CALL,
            side = OptionPayoffSide.LONG,
            strike = BigDecimal("100"),
            premium = BigDecimal("10"),
            contracts = 1,
            underlyingPrice = BigDecimal("130"),
        )
        val metrics = OptionPayoffEngine.computeMetrics(spec)
        val span = metrics.priceMax.subtract(metrics.priceMin).toDouble()

        val nearBreakevenNorm = ((110.0 - metrics.priceMin.toDouble()) / span).toFloat()
        val snappedBe = OptionPayoffEngine.scrubSample(spec, metrics, nearBreakevenNorm + 0.004f)
        assertEquals(OptionPayoffAnchor.BREAKEVEN, snappedBe.snappedAnchor)
        assertEquals(0, BigDecimal("110").compareTo(snappedBe.underlyingPrice))
        assertEquals(0, BigDecimal.ZERO.compareTo(snappedBe.expirationPnL))

        val nearStrikeNorm = ((100.0 - metrics.priceMin.toDouble()) / span).toFloat()
        val snappedStrike = OptionPayoffEngine.scrubSample(spec, metrics, nearStrikeNorm - 0.004f)
        assertEquals(OptionPayoffAnchor.STRIKE, snappedStrike.snappedAnchor)
        assertEquals(0, BigDecimal("100").compareTo(snappedStrike.underlyingPrice))
    }

    @Test
    fun `gesture arbiter yields left 24dp edge to system back and claims horizontal pans`() {
        assertEquals(
            ChartGestureArbiter.DragIntent.YIELD_TO_SYSTEM_BACK,
            ChartGestureArbiter.classifyDrag(startX = 18f, dx = 32f, dy = 2f, edgeExclusionPx = 48f, touchSlopPx = 8f),
        )
        assertEquals(
            ChartGestureArbiter.DragIntent.CLAIM_HORIZONTAL,
            ChartGestureArbiter.classifyDrag(startX = 120f, dx = 28f, dy = 4f, edgeExclusionPx = 48f, touchSlopPx = 8f),
        )
        assertEquals(
            ChartGestureArbiter.DragIntent.YIELD_TO_VERTICAL_SCROLL,
            ChartGestureArbiter.classifyDrag(startX = 120f, dx = 4f, dy = 28f, edgeExclusionPx = 48f, touchSlopPx = 8f),
        )
    }
}
