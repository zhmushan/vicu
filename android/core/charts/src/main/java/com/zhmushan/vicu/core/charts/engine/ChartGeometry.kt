package com.zhmushan.vicu.core.charts.engine

import kotlin.math.abs

/**
 * Pure JVM geometry primitives matching CoreGraphics CGSize / CGPoint / CGRect so the entire
 * chart math engine, coordinate system, and monotone cubic solver execute natively on JVM unit tests
 * without Android framework dependencies.
 */
data class ChartSize(
    val width: Float,
    val height: Float,
)

data class ChartPoint(
    val x: Float,
    val y: Float,
)

data class ChartRect(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
) {
    val minX: Float get() = left
    val maxX: Float get() = left + width
    val minY: Float get() = top
    val maxY: Float get() = top + height
    val midX: Float get() = left + width * 0.5f
    val midY: Float get() = top + height * 0.5f

    fun intersects(other: ChartRect): Boolean =
        minX < other.maxX && maxX > other.minX && minY < other.maxY && maxY > other.minY

    companion object {
        val Zero = ChartRect(0f, 0f, 0f, 0f)
    }
}

data class DoubleDomain(
    val lowerBound: Double,
    val upperBound: Double,
) {
    val span: Double get() = upperBound - lowerBound

    operator fun contains(value: Double): Boolean = value >= lowerBound && value <= upperBound

    fun almostEquals(other: DoubleDomain, tolerance: Double = 1e-6): Boolean =
        abs(lowerBound - other.lowerBound) <= tolerance && abs(upperBound - other.upperBound) <= tolerance

    companion object {
        val Unit = DoubleDomain(0.0, 1.0)
    }
}

infix fun Double.domainTo(upperBound: Double): DoubleDomain =
    if (upperBound >= this) DoubleDomain(this, upperBound) else DoubleDomain(upperBound, this)
