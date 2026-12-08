package com.zhmushan.vicu.core.charts

import java.math.BigDecimal

/**
 * BigDecimal-backed OHLCV bar shared between market data clients and Canvas renderers.
 * Pixel coordinates are derived from these exact prices only at draw time.
 */
data class OhlcBar(
    val epochMillis: Long,
    val open: BigDecimal,
    val high: BigDecimal,
    val low: BigDecimal,
    val close: BigDecimal,
    val volume: BigDecimal,
)

/**
 * Gesture arbitration constants aligned with iOS FinancialChartGestureOverlay:
 * vertical scroll yields to parent scrolling containers, and leading 24dp edge
 * remains reserved for Android predictive back.
 */
object ChartGesturePolicy {
    const val EDGE_BACK_EXCLUSION_DP = 24
    const val LONG_PRESS_CROSSHAIR_MS = 180L
}
