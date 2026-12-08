package com.zhmushan.vicu.core.charts.engine

import com.zhmushan.vicu.core.charts.FinancialChartPoint
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

data class FinancialChartMorphSample(
    val u: Float,
    val v: Float,
)

/**
 * Fixed-topology resampled curve enabling smooth geometric morphing between chart periods
 * across differing point counts and 1D partial-width sessions (`FinancialChartMorphCanvas.swift`).
 */
data class FinancialChartMorphCurve(
    val samples: List<FinancialChartMorphSample>,
) {
    fun resampled(target: FinancialChartMorphCurve): FinancialChartMorphCurve {
        val targetCount = target.samples.size
        if (samples.size < 2 || targetCount < 2) return this

        val targetFirstU = target.samples[0].u
        val targetUSpan = target.samples[targetCount - 1].u - targetFirstU
        val relativePositions = (0 until targetCount).map { index ->
            if (targetUSpan > 1e-6f) {
                min(max((target.samples[index].u - targetFirstU) / targetUSpan, 0f), 1f)
            } else {
                index.toFloat() / (targetCount - 1).toFloat()
            }
        }
        return resampledAtRelativeU(relativePositions)
    }

    fun resampled(targetCount: Int): FinancialChartMorphCurve {
        if (samples.size < 2 || targetCount < 2) return this
        val relativePositions = (0 until targetCount).map { index ->
            index.toFloat() / (targetCount - 1).toFloat()
        }
        return resampledAtRelativeU(relativePositions)
    }

    private fun resampledAtRelativeU(relativePositions: List<Float>): FinancialChartMorphCurve {
        val targetCount = relativePositions.size
        if (samples.size < 2 || targetCount < 2) return this

        val firstU = samples[0].u
        val lastU = samples[samples.size - 1].u
        val uSpan = lastU - firstU
        val output = ArrayList<FinancialChartMorphSample>(targetCount)

        if (uSpan > 1e-6f) {
            var segmentIndex = 0
            val maxSegmentStart = samples.size - 2

            for (relU in relativePositions) {
                val targetU = firstU + uSpan * relU

                while (segmentIndex < maxSegmentStart && samples[segmentIndex + 1].u < targetU) {
                    segmentIndex++
                }

                val p0 = samples[segmentIndex]
                val p1 = samples[segmentIndex + 1]
                val segU = p1.u - p0.u
                val v = if (segU > 1e-6f) {
                    val localT = min(max((targetU - p0.u) / segU, 0f), 1f)
                    p0.v + (p1.v - p0.v) * localT
                } else {
                    p1.v
                }

                output.add(FinancialChartMorphSample(u = targetU, v = v))
            }
        } else {
            val lastSourceIndex = samples.size - 1
            for (index in 0 until targetCount) {
                val t = index.toDouble() / (targetCount - 1).toDouble()
                val scaled = t * lastSourceIndex.toDouble()
                val lowIndex = min(floor(scaled).toInt(), lastSourceIndex)
                val highIndex = min(lowIndex + 1, lastSourceIndex)
                val fraction = (scaled - lowIndex.toDouble()).toFloat()

                val p0 = samples[lowIndex]
                val p1 = samples[highIndex]
                output.add(
                    FinancialChartMorphSample(
                        u = p0.u + (p1.u - p0.u) * fraction,
                        v = p0.v + (p1.v - p0.v) * fraction,
                    ),
                )
            }
        }

        return FinancialChartMorphCurve(output)
    }

    fun screenPoints(plotRect: ChartRect): List<ChartPoint> =
        samples.map { sample ->
            ChartPoint(
                x = plotRect.minX + sample.u * plotRect.width,
                y = plotRect.minY + sample.v * plotRect.height,
            )
        }

    companion object {
        const val DEFAULT_SAMPLE_COUNT = 128

        fun exact(
            points: List<FinancialChartPoint>,
            coordinateSystem: FinancialChartCoordinateSystem,
        ): FinancialChartMorphCurve {
            val plotRect = coordinateSystem.plotRect
            if (points.size < 2 || plotRect.width <= 0f || plotRect.height <= 0f) {
                return flat(yFraction = 0.5f, sampleCount = 2)
            }
            val projected = points.map { point ->
                val sx = coordinateSystem.x(point.x)
                val sy = coordinateSystem.y(point.close)
                FinancialChartMorphSample(
                    u = (sx - plotRect.minX) / plotRect.width,
                    v = (sy - plotRect.minY) / plotRect.height,
                )
            }
            return FinancialChartMorphCurve(projected)
        }

        fun alignedPair(
            sourceCurve: FinancialChartMorphCurve,
            targetPoints: List<FinancialChartPoint>,
            coordinateSystem: FinancialChartCoordinateSystem,
        ): Pair<FinancialChartMorphCurve, FinancialChartMorphCurve> {
            val exactTarget = exact(targetPoints, coordinateSystem)
            val alignedSource = sourceCurve.resampled(target = exactTarget)
            return alignedSource to exactTarget
        }

        fun sample(
            points: List<FinancialChartPoint>,
            coordinateSystem: FinancialChartCoordinateSystem,
            sampleCount: Int = DEFAULT_SAMPLE_COUNT,
        ): FinancialChartMorphCurve =
            exact(points, coordinateSystem).resampled(targetCount = max(sampleCount, 2))

        fun loadingWave(
            phase: Double,
            sampleCount: Int = DEFAULT_SAMPLE_COUNT,
        ): FinancialChartMorphCurve {
            val count = max(sampleCount, 2)
            val samples = ArrayList<FinancialChartMorphSample>(count)
            for (index in 0 until count) {
                val u = index.toDouble() / (count - 1).toDouble()
                val primary = sin(u * PI * 2.4 - phase) * 0.13
                val secondary = sin(u * PI * 5.2 + phase * 0.65) * 0.055
                val tertiary = cos(u * PI * 1.15 - phase * 0.35) * 0.045
                val v = min(max(0.50 + primary + secondary + tertiary, 0.16), 0.84)
                samples.add(FinancialChartMorphSample(u = u.toFloat(), v = v.toFloat()))
            }
            return FinancialChartMorphCurve(samples)
        }

        fun flat(
            yFraction: Float = 0.5f,
            sampleCount: Int = DEFAULT_SAMPLE_COUNT,
        ): FinancialChartMorphCurve {
            val count = max(sampleCount, 2)
            val samples = (0 until count).map { index ->
                FinancialChartMorphSample(
                    u = index.toFloat() / (count - 1).toFloat(),
                    v = yFraction,
                )
            }
            return FinancialChartMorphCurve(samples)
        }

        fun interpolate(
            from: FinancialChartMorphCurve,
            to: FinancialChartMorphCurve,
            progress: Float,
        ): FinancialChartMorphCurve {
            val t = min(max(progress, 0f), 1f)
            val count = min(from.samples.size, to.samples.size)
            if (count < 2) return to

            val blended = ArrayList<FinancialChartMorphSample>(count)
            for (index in 0 until count) {
                val a = from.samples[index]
                val b = to.samples[index]
                blended.add(
                    FinancialChartMorphSample(
                        u = a.u + (b.u - a.u) * t,
                        v = a.v + (b.v - a.v) * t,
                    ),
                )
            }
            return FinancialChartMorphCurve(blended)
        }

        fun interpolatedScreenPoints(
            from: FinancialChartMorphCurve,
            to: FinancialChartMorphCurve,
            progress: Float,
            plotRect: ChartRect,
        ): List<ChartPoint> {
            val t = min(max(progress, 0f), 1f)
            val count = min(from.samples.size, to.samples.size)
            if (count < 2) return to.screenPoints(plotRect)

            val result = ArrayList<ChartPoint>(count)
            val originX = plotRect.minX
            val originY = plotRect.minY
            val width = plotRect.width
            val height = plotRect.height

            for (index in 0 until count) {
                val a = from.samples[index]
                val b = to.samples[index]
                val u = a.u + (b.u - a.u) * t
                val v = a.v + (b.v - a.v) * t
                result.add(ChartPoint(originX + u * width, originY + v * height))
            }
            return result
        }

        fun approximateEaseOutProgress(elapsedSeconds: Double, durationSeconds: Double): Float {
            if (durationSeconds <= 0.0) return 1f
            val x = min(max(elapsedSeconds / durationSeconds, 0.0), 1.0)
            val inv = 1.0 - x
            return (1.0 - inv * inv * inv).toFloat()
        }
    }
}
