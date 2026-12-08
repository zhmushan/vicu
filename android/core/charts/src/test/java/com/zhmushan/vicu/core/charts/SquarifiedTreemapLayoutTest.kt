package com.zhmushan.vicu.core.charts

import com.zhmushan.vicu.core.charts.treemap.SquarifiedTreemapLayout
import com.zhmushan.vicu.core.charts.treemap.TreemapRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class SquarifiedTreemapLayoutTest {

    @Test
    fun `empty and non-positive inputs return zero rects matching count`() {
        assertTrue(SquarifiedTreemapLayout.rects(emptyList(), 400.0, 300.0).isEmpty())

        val invalid = SquarifiedTreemapLayout.rects(
            weights = listOf(0.0, -5.0, Double.NaN, Double.POSITIVE_INFINITY),
            width = 400.0,
            height = 300.0,
        )
        assertEquals(4, invalid.size)
        invalid.forEach { assertEquals(TreemapRect.ZERO, it) }

        val zeroBounds = SquarifiedTreemapLayout.rects(listOf(10.0, 20.0), width = 0.0, height = 300.0)
        assertEquals(listOf(TreemapRect.ZERO, TreemapRect.ZERO), zeroBounds)
    }

    @Test
    fun `single positive weight fills entire container`() {
        val rects = SquarifiedTreemapLayout.rects(listOf(42.0), width = 600.0, height = 400.0)
        assertEquals(1, rects.size)
        val r = rects.single()
        assertEquals(0.0, r.x, 1e-6)
        assertEquals(0.0, r.y, 1e-6)
        assertEquals(600.0, r.width, 1e-6)
        assertEquals(400.0, r.height, 1e-6)
    }

    @Test
    fun `rects conserve total area remain within bounds and never overlap`() {
        val weights = listOf(8.5, 6.2, 5.4, 4.1, 3.8, 2.9, 2.2, 1.7, 1.1, 0.9, 0.9, 0.9)
        val w = 1040.0
        val h = 720.0
        val rects = SquarifiedTreemapLayout.rects(weights, width = w, height = h)

        assertEquals(weights.size, rects.size)
        val totalWeight = weights.sum()
        val totalContainerArea = w * h

        rects.forEachIndexed { idx, r ->
            assertTrue("Width must be positive at $idx", r.width > 0.0)
            assertTrue("Height must be positive at $idx", r.height > 0.0)
            assertTrue("MinX in bounds at $idx", r.minX >= -1e-6)
            assertTrue("MinY in bounds at $idx", r.minY >= -1e-6)
            assertTrue("MaxX in bounds at $idx", r.maxX <= w + 1e-6)
            assertTrue("MaxY in bounds at $idx", r.maxY <= h + 1e-6)

            val expectedArea = totalContainerArea * (weights[idx] / totalWeight)
            assertTrue(
                "Area conservation failed at $idx: expected=$expectedArea actual=${r.area}",
                abs(expectedArea - r.area) <= 1.0,
            )
        }

        // Pairwise non-overlap check
        for (i in rects.indices) {
            for (j in i + 1 until rects.size) {
                val a = rects[i]
                val b = rects[j]
                val ix = minOf(a.maxX, b.maxX) - maxOf(a.minX, b.minX)
                val iy = minOf(a.maxY, b.maxY) - maxOf(a.minY, b.minY)
                assertTrue(
                    "Rects $i and $j overlap: ix=$ix iy=$iy",
                    ix <= 1e-4 || iy <= 1e-4,
                )
            }
        }
        assertEquals(totalContainerArea, rects.sumOf { it.area }, 1.0)
    }

    @Test
    fun `mixed positive and non-positive weights only allocate area to positive weights`() {
        val rects = SquarifiedTreemapLayout.rects(
            weights = listOf(10.0, 0.0, 5.0, -3.0),
            width = 300.0,
            height = 200.0,
        )
        assertEquals(4, rects.size)
        assertEquals(TreemapRect.ZERO, rects[1])
        assertEquals(TreemapRect.ZERO, rects[3])
        assertEquals(60_000.0 * (10.0 / 15.0), rects[0].area, 1e-3)
        assertEquals(60_000.0 * (5.0 / 15.0), rects[2].area, 1e-3)
    }
}
