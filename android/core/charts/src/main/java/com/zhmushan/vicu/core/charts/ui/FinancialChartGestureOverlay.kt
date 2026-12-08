package com.zhmushan.vicu.core.charts.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.dp
import kotlin.math.hypot

/**
 * Interactive chart gesture modifier implementing strict directional arbitration:
 * - Left [edgeExclusionDp] (24dp default) is untouched so Android predictive system back works.
 * - Vertical drag yields smoothly to parent `LazyColumn` scroll containers.
 * - Horizontal drag (when unzoomed, or after a 120ms hold) claims pointer events for scrubbing.
 * - 2-finger pinch zooms and single-finger horizontal drag pans when [isZoomed] && [allowsZoomAndPan].
 * - Double-tap resets zoom when zoomed in.
 */
fun Modifier.financialChartGestures(
    enabled: Boolean,
    allowsZoomAndPan: Boolean,
    isZoomed: Boolean,
    onScrubStart: (screenX: Float) -> Unit,
    onScrubMove: (screenX: Float) -> Unit,
    onScrubEnd: () -> Unit,
    onZoom: (factor: Double, anchorFraction: Double) -> Unit,
    onPanDeltaFraction: (deltaFraction: Double) -> Unit,
    onResetZoom: () -> Unit,
): Modifier = composed {
    if (!enabled) return@composed this

    val density = LocalDensity.current
    val viewConfig = LocalViewConfiguration.current
    val haptic = LocalHapticFeedback.current
    val edgeExclusionPx = with(density) { 24.dp.toPx() }
    val touchSlopPx = viewConfig.touchSlop

    val currentAllowsZoom by rememberUpdatedState(allowsZoomAndPan)
    val currentIsZoomed by rememberUpdatedState(isZoomed)
    val currentOnScrubStart by rememberUpdatedState(onScrubStart)
    val currentOnScrubMove by rememberUpdatedState(onScrubMove)
    val currentOnScrubEnd by rememberUpdatedState(onScrubEnd)
    val currentOnZoom by rememberUpdatedState(onZoom)
    val currentOnPanDelta by rememberUpdatedState(onPanDeltaFraction)
    val currentOnResetZoom by rememberUpdatedState(onResetZoom)

    val lastTapTracker = remember { LastTapTracker() }

    this.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val startPos = down.position

            // Leave the leading edge completely unconsumed for Android predictive back gesture.
            if (startPos.x <= edgeExclusionPx) {
                return@awaitEachGesture
            }

            val holdThresholdMs = 120L
            val doubleTapTimeoutMs = viewConfig.doubleTapTimeoutMillis
            val downTimeMs = System.currentTimeMillis()
            var mode = GestureMode.UNDECIDED
            var previousMultiSpan = 0f

            while (true) {
                val event = if (mode == GestureMode.UNDECIDED) {
                    val elapsed = System.currentTimeMillis() - downTimeMs
                    val remaining = (holdThresholdMs - elapsed).coerceAtLeast(1L)
                    withTimeoutOrNull(remaining) {
                        awaitPointerEvent(PointerEventPass.Main)
                    }
                } else {
                    awaitPointerEvent(PointerEventPass.Main)
                }

                if (event == null) {
                    // Hold threshold reached without exceeding touch slop: enter scrub immediately.
                    if (mode == GestureMode.UNDECIDED) {
                        mode = GestureMode.SCRUBBING
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        currentOnScrubStart(startPos.x)
                    }
                    continue
                }

                val pressedChanges = event.changes.filter { it.pressed }
                if (pressedChanges.isEmpty()) {
                    // Check quick single tap -> double-tap zoom reset
                    if (mode == GestureMode.UNDECIDED) {
                        val upChange = event.changes.firstOrNull { it.changedToUpIgnoreConsumed() }
                        val upPos = upChange?.position ?: startPos
                        val travel = hypot(upPos.x - startPos.x, upPos.y - startPos.y)
                        if (travel <= touchSlopPx) {
                            val now = System.currentTimeMillis()
                            if (currentAllowsZoom && currentIsZoomed &&
                                now - lastTapTracker.lastUpEpochMs <= doubleTapTimeoutMs &&
                                hypot(upPos.x - lastTapTracker.lastX, upPos.y - lastTapTracker.lastY) <= touchSlopPx * 4f
                            ) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                currentOnResetZoom()
                                lastTapTracker.reset()
                            } else {
                                lastTapTracker.record(now, upPos.x, upPos.y)
                            }
                        }
                    } else if (mode == GestureMode.SCRUBBING) {
                        currentOnScrubEnd()
                    }
                    break
                }

                // Multi-touch pinch-to-zoom takes priority when allowed.
                if (pressedChanges.size >= 2 && currentAllowsZoom) {
                    val p1 = pressedChanges[0].position
                    val p2 = pressedChanges[1].position
                    val span = hypot(p2.x - p1.x, p2.y - p1.y)
                    if (mode == GestureMode.SCRUBBING) {
                        currentOnScrubEnd()
                    }
                    if (mode != GestureMode.PINCH_ZOOM) {
                        mode = GestureMode.PINCH_ZOOM
                        previousMultiSpan = span
                    } else if (previousMultiSpan > 8f && span > 8f && size.width > 0) {
                        val factor = (span / previousMultiSpan).toDouble()
                        val midX = (p1.x + p2.x) * 0.5f
                        val anchorFraction = (midX / size.width.toFloat()).toDouble().coerceIn(0.0, 1.0)
                        if (factor.isFinite() && factor > 0.0) {
                            currentOnZoom(factor, anchorFraction)
                        }
                        previousMultiSpan = span
                    }
                    pressedChanges.forEach { it.consume() }
                    continue
                }

                val active: PointerInputChange = pressedChanges.first()
                when (mode) {
                    GestureMode.UNDECIDED -> {
                        val dx = active.position.x - startPos.x
                        val dy = active.position.y - startPos.y
                        when (ChartGestureArbiter.classifyDrag(startPos.x, dx, dy, edgeExclusionPx, touchSlopPx)) {
                            ChartGestureArbiter.DragIntent.UNDECIDED -> {
                                // Still inside slop; observe without consuming.
                            }
                            ChartGestureArbiter.DragIntent.YIELD_TO_SYSTEM_BACK,
                            ChartGestureArbiter.DragIntent.YIELD_TO_VERTICAL_SCROLL -> {
                                // Hand back cleanly so LazyColumn handles vertical scrolling natively.
                                return@awaitEachGesture
                            }
                            ChartGestureArbiter.DragIntent.CLAIM_HORIZONTAL -> {
                                active.consume()
                                if (currentAllowsZoom && currentIsZoomed) {
                                    mode = GestureMode.PANNING
                                    if (size.width > 0) {
                                        currentOnPanDelta((dx / size.width.toFloat()).toDouble())
                                    }
                                } else {
                                    mode = GestureMode.SCRUBBING
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    currentOnScrubStart(active.position.x)
                                }
                            }
                        }
                    }

                    GestureMode.SCRUBBING -> {
                        active.consume()
                        currentOnScrubMove(active.position.x)
                    }

                    GestureMode.PANNING -> {
                        val deltaX = active.positionChange().x
                        active.consume()
                        if (size.width > 0 && deltaX != 0f) {
                            currentOnPanDelta((deltaX / size.width.toFloat()).toDouble())
                        }
                    }

                    GestureMode.PINCH_ZOOM -> {
                        // Finger lifted from 2-finger pinch down to 1 finger: consume remaining tail safely.
                        active.consume()
                    }
                }
            }
        }
    }
}

private enum class GestureMode {
    UNDECIDED,
    SCRUBBING,
    PANNING,
    PINCH_ZOOM,
}

private class LastTapTracker {
    var lastUpEpochMs: Long = 0L
    var lastX: Float = 0f
    var lastY: Float = 0f

    fun record(epochMs: Long, x: Float, y: Float) {
        lastUpEpochMs = epochMs
        lastX = x
        lastY = y
    }

    fun reset() {
        lastUpEpochMs = 0L
    }
}
