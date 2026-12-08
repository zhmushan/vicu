package com.zhmushan.vicu.core.charts.ui

import kotlin.math.abs

/**
 * Pure directional gesture arbitration policy for interactive financial charts inside a vertical scroll container.
 *
 * Priorities:
 * 1. Left-edge margin (`<= edgeExclusionPx`) is unconditionally yielded to Android predictive system back.
 * 2. Horizontal movement (`|dx| > |dy| * 1.05`) is claimed by the chart for crosshair scrubbing or panning.
 * 3. Vertical movement is yielded back to parent `LazyColumn` / scroll containers.
 */
object ChartGestureArbiter {

    enum class DragIntent {
        UNDECIDED,
        YIELD_TO_SYSTEM_BACK,
        YIELD_TO_VERTICAL_SCROLL,
        CLAIM_HORIZONTAL,
    }

    /**
     * Classifies a pointer displacement once movement exceeds [touchSlopPx].
     *
     * @param startX Initial pointer X coordinate relative to the chart surface in pixels.
     * @param dx Total horizontal delta since pointer down in pixels.
     * @param dy Total vertical delta since pointer down in pixels.
     * @param edgeExclusionPx Left-edge width in pixels reserved for Android predictive back (typically 24.dp).
     * @param touchSlopPx Minimum travel before deciding direction.
     */
    fun classifyDrag(
        startX: Float,
        dx: Float,
        dy: Float,
        edgeExclusionPx: Float,
        touchSlopPx: Float,
    ): DragIntent {
        if (edgeExclusionPx > 0f && startX <= edgeExclusionPx) {
            return DragIntent.YIELD_TO_SYSTEM_BACK
        }
        val absX = abs(dx)
        val absY = abs(dy)
        if (absX < touchSlopPx && absY < touchSlopPx) {
            return DragIntent.UNDECIDED
        }
        return if (absX > absY * 1.05f) {
            DragIntent.CLAIM_HORIZONTAL
        } else {
            DragIntent.YIELD_TO_VERTICAL_SCROLL
        }
    }
}
