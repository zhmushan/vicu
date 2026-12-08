package com.zhmushan.vicu.core.charts.treemap

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class TreemapRect(
    val x: Double,
    val y: Double,
    val width: Double,
    val height: Double,
) {
    val minX: Double get() = x
    val minY: Double get() = y
    val maxX: Double get() = x + width
    val maxY: Double get() = y + height
    val midX: Double get() = x + width * 0.5
    val midY: Double get() = y + height * 0.5
    val area: Double get() = width * height

    companion object {
        val ZERO = TreemapRect(0.0, 0.0, 0.0, 0.0)
    }
}

/**
 * Squarified treemap layout (Bruls, Huizing & van Wijk, 2000), following d3-hierarchy's
 * `treemapSquarify` row-building rule. Ported 1:1 from upstream
 * `DesignSystem/Charts/Treemap/SquarifiedTreemapLayout.swift`.
 */
object SquarifiedTreemapLayout {
    val GOLDEN_RATIO: Double = (1.0 + sqrt(5.0)) / 2.0

    fun rects(
        weights: List<Double>,
        width: Double,
        height: Double,
        ratio: Double = GOLDEN_RATIO,
    ): List<TreemapRect> {
        val result = MutableList(weights.size) { TreemapRect.ZERO }
        val indices = weights.indices.filter { weights[it].isFinite() && weights[it] > 0.0 }
        if (indices.isEmpty() ||
            !width.isFinite() ||
            !height.isFinite() ||
            width <= 0.0 ||
            height <= 0.0 ||
            !ratio.isFinite() ||
            ratio <= 0.0
        ) {
            return result
        }

        val maxWeight = indices.fold(0.0) { acc, i -> max(acc, weights[i]) }
        if (!maxWeight.isFinite() || maxWeight <= 0.0) {
            return result
        }

        val normalizedWeights = indices.map { weights[it] / maxWeight }
        val suffixSums = DoubleArray(normalizedWeights.size)
        var runningSum = 0.0
        for (idx in normalizedWeights.indices.reversed()) {
            runningSum += normalizedWeights[idx]
            suffixSums[idx] = runningSum
        }

        var x0 = 0.0
        var y0 = 0.0
        val x1 = width
        val y1 = height
        var start = 0

        while (start < indices.size) {
            val dx = x1 - x0
            val dy = y1 - y0
            val remaining = suffixSums[start]
            if (dx <= 0.0 || dy <= 0.0 || !remaining.isFinite() || remaining <= 0.0) {
                break
            }

            var end = start + 1
            var rowSum = normalizedWeights[start]
            var rowMin = rowSum
            var rowMax = rowSum
            val alpha = max(dy / dx, dx / dy) / (remaining * ratio)
            var beta = rowSum * rowSum * alpha
            var worst = max(rowMax / beta, beta / rowMin)

            while (end < indices.size) {
                val weight = normalizedWeights[end]
                val candidateSum = rowSum + weight
                val candidateMin = min(rowMin, weight)
                val candidateMax = max(rowMax, weight)
                beta = candidateSum * candidateSum * alpha
                val candidateWorst = max(candidateMax / beta, beta / candidateMin)
                if (candidateWorst > worst) {
                    break
                }
                rowSum = candidateSum
                rowMin = candidateMin
                rowMax = candidateMax
                worst = candidateWorst
                end += 1
            }

            val isLastRow = end == indices.size
            if (dx < dy) {
                val rowHeight = if (isLastRow) dy else min(dy, dy * rowSum / remaining)
                var x = x0
                for (position in start until end) {
                    val index = indices[position]
                    val remainingWidth = max(0.0, x1 - x)
                    val cellWidth = if (position == end - 1) {
                        remainingWidth
                    } else {
                        min(remainingWidth, dx * normalizedWeights[position] / rowSum)
                    }
                    result[index] = TreemapRect(x = x, y = y0, width = cellWidth, height = rowHeight)
                    x += cellWidth
                }
                y0 += rowHeight
            } else {
                val columnWidth = if (isLastRow) dx else min(dx, dx * rowSum / remaining)
                var y = y0
                for (position in start until end) {
                    val index = indices[position]
                    val remainingHeight = max(0.0, y1 - y)
                    val cellHeight = if (position == end - 1) {
                        remainingHeight
                    } else {
                        min(remainingHeight, dy * normalizedWeights[position] / rowSum)
                    }
                    result[index] = TreemapRect(x = x0, y = y, width = columnWidth, height = cellHeight)
                    y += cellHeight
                }
                x0 += columnWidth
            }

            start = end
        }

        return result
    }
}
