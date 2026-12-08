package com.zhmushan.vicu.core.charts.engine

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import com.zhmushan.vicu.core.charts.FinancialChartInterpolation
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class CubicBezierSegment(
    val p0: ChartPoint,
    val c1: ChartPoint,
    val c2: ChartPoint,
    val p1: ChartPoint,
)

/**
 * Pure JVM Fritsch-Carlson monotone cubic Hermite spline + Compose [Path] builder
 * matching iOS `FinancialChartPathBuilder.swift` (zero overshoot across sharp step jumps).
 */
object FinancialChartPathBuilder {
    fun computeMonotoneCubicSegments(points: List<ChartPoint>): List<CubicBezierSegment> {
        val count = points.size
        if (count < 2) return emptyList()
        if (count == 2) {
            val p0 = points[0]
            val p1 = points[1]
            return listOf(CubicBezierSegment(p0, p0, p1, p1))
        }

        val dx = FloatArray(count - 1)
        val dy = FloatArray(count - 1)
        val secant = FloatArray(count - 1)

        for (i in 0 until count - 1) {
            dx[i] = points[i + 1].x - points[i].x
            dy[i] = points[i + 1].y - points[i].y
            secant[i] = if (abs(dx[i]) > 1e-6f) dy[i] / dx[i] else 0f
        }

        val tangent = FloatArray(count)
        tangent[0] = secant[0]
        tangent[count - 1] = secant[count - 2]

        for (i in 1 until count - 1) {
            tangent[i] = if (secant[i - 1] * secant[i] <= 0f) {
                0f
            } else {
                (secant[i - 1] + secant[i]) * 0.5f
            }
        }

        for (i in 0 until count - 1) {
            if (abs(secant[i]) < 1e-6f) {
                tangent[i] = 0f
                tangent[i + 1] = 0f
            } else {
                val alpha = tangent[i] / secant[i]
                val beta = tangent[i + 1] / secant[i]
                val sumSquares = alpha * alpha + beta * beta
                if (sumSquares > 9.0f) {
                    val scale = 3.0f / sqrt(sumSquares)
                    tangent[i] = scale * alpha * secant[i]
                    tangent[i + 1] = scale * beta * secant[i]
                }
            }
        }

        val segments = ArrayList<CubicBezierSegment>(count - 1)
        for (i in 0 until count - 1) {
            val p0 = points[i]
            val p1 = points[i + 1]
            val stepX = dx[i]
            if (stepX <= 1e-6f) {
                segments.add(CubicBezierSegment(p0, p0, p1, p1))
            } else {
                val c1 = ChartPoint(
                    x = p0.x + stepX / 3.0f,
                    y = p0.y + tangent[i] * stepX / 3.0f,
                )
                val c2 = ChartPoint(
                    x = p1.x - stepX / 3.0f,
                    y = p1.y - tangent[i + 1] * stepX / 3.0f,
                )
                segments.add(CubicBezierSegment(p0, c1, c2, p1))
            }
        }
        return segments
    }

    /**
     * Evaluates the tight bounding box across all cubic Bezier segments by sampling 16 subdivisions
     * per segment (plus exact endpoints and control points for verification in pure JVM tests).
     */
    fun evaluateBoundingRect(segments: List<CubicBezierSegment>): ChartRect {
        if (segments.isEmpty()) return ChartRect.Zero
        var minX = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE

        for (seg in segments) {
            for (step in 0..16) {
                val t = step / 16.0f
                val mt = 1.0f - t
                val mt2 = mt * mt
                val t2 = t * t
                val x = mt2 * mt * seg.p0.x + 3f * mt2 * t * seg.c1.x + 3f * mt * t2 * seg.c2.x + t2 * t * seg.p1.x
                val y = mt2 * mt * seg.p0.y + 3f * mt2 * t * seg.c1.y + 3f * mt * t2 * seg.c2.y + t2 * t * seg.p1.y
                minX = min(minX, x)
                maxX = max(maxX, x)
                minY = min(minY, y)
                maxY = max(maxY, y)
            }
        }
        return ChartRect(left = minX, top = minY, width = maxX - minX, height = maxY - minY)
    }

    fun buildLinePath(
        points: List<Offset>,
        interpolation: FinancialChartInterpolation,
    ): Path {
        val path = Path()
        val first = points.firstOrNull() ?: return path
        path.moveTo(first.x, first.y)
        if (points.size <= 1) return path

        when (interpolation) {
            FinancialChartInterpolation.LINEAR -> {
                for (i in 1 until points.size) {
                    path.lineTo(points[i].x, points[i].y)
                }
            }
            FinancialChartInterpolation.MONOTONE -> {
                val chartPoints = points.map { ChartPoint(it.x, it.y) }
                val segments = computeMonotoneCubicSegments(chartPoints)
                for (seg in segments) {
                    if (seg.c1 == seg.p0 && seg.c2 == seg.p1) {
                        path.lineTo(seg.p1.x, seg.p1.y)
                    } else {
                        path.cubicTo(
                            seg.c1.x, seg.c1.y,
                            seg.c2.x, seg.c2.y,
                            seg.p1.x, seg.p1.y,
                        )
                    }
                }
            }
        }
        return path
    }

    fun buildAreaPath(
        points: List<Offset>,
        interpolation: FinancialChartInterpolation,
        baselineY: Float,
    ): Path {
        if (points.size <= 1) return Path()
        val path = buildLinePath(points, interpolation)
        val first = points.first()
        val last = points.last()
        path.lineTo(last.x, baselineY)
        path.lineTo(first.x, baselineY)
        path.close()
        return path
    }
}
