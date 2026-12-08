package com.zhmushan.vicu.core.charts.mapper

import com.zhmushan.vicu.core.model.AssetSessionInterval
import com.zhmushan.vicu.core.model.AssetSessionProgress
import com.zhmushan.vicu.core.model.MarketSessionKind
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.max
import kotlin.math.min

data class MarketSessionTimelineSegment(
    val id: String,
    val session: MarketSessionKind,
    val startEpochMillis: Long,
    val endEpochMillis: Long,
    val marketDate: String,
) {
    constructor(interval: AssetSessionInterval) : this(
        id = interval.id,
        session = interval.session,
        startEpochMillis = interval.startEpochMillis,
        endEpochMillis = interval.endEpochMillis,
        marketDate = interval.marketDate,
    )

    val durationMillis: Long
        get() = max(endEpochMillis - startEpochMillis, 0L)
}

/**
 * 24-hour session timeline model tracking current & scrubbed prior-cycle intraday positions
 * (`DesignSystem/Components/MarketSessionTimelineView.swift`).
 */
data class MarketSessionTimeline(
    val segments: List<MarketSessionTimelineSegment>,
    val referenceEpochMillis: Long,
) {
    val startEpochMillis: Long?
        get() = segments.firstOrNull()?.startEpochMillis

    val endEpochMillis: Long?
        get() = segments.lastOrNull()?.endEpochMillis

    fun isWithinCycle(epochMillis: Long): Boolean {
        val start = startEpochMillis ?: return false
        val end = endEpochMillis ?: return false
        return epochMillis in start..end
    }

    fun isPriorCycle(epochMillis: Long?): Boolean {
        val target = epochMillis ?: return false
        val start = startEpochMillis ?: return false
        return target < start
    }

    fun markerEpochMillis(selectedEpochMillis: Long?): Long {
        if (selectedEpochMillis != null) {
            if (isWithinCycle(selectedEpochMillis)) {
                return selectedEpochMillis
            }
            if (isPriorCycle(selectedEpochMillis)) {
                val pos = resolveEasternSessionPosition(selectedEpochMillis)
                if (pos != null) {
                    val match = segments.firstOrNull { it.session == pos.first }
                    if (match != null) {
                        return match.startEpochMillis + (match.durationMillis.toDouble() * pos.second).toLong()
                    }
                }
            }
        }
        val start = startEpochMillis ?: return referenceEpochMillis
        val end = endEpochMillis ?: return referenceEpochMillis
        return min(max(referenceEpochMillis, start), end)
    }

    fun activeSession(selectedEpochMillis: Long?): MarketSessionKind? {
        if (selectedEpochMillis != null) {
            if (isWithinCycle(selectedEpochMillis)) {
                segments.firstOrNull {
                    it.startEpochMillis <= selectedEpochMillis && selectedEpochMillis < it.endEpochMillis
                }?.let { return it.session }
                segments.lastOrNull {
                    it.startEpochMillis <= selectedEpochMillis && selectedEpochMillis <= it.endEpochMillis
                }?.let { return it.session }
            } else if (isPriorCycle(selectedEpochMillis)) {
                val pos = resolveEasternSessionPosition(selectedEpochMillis)
                if (pos != null && segments.any { it.session == pos.first }) {
                    return pos.first
                }
            }
        }
        return segments.firstOrNull {
            it.startEpochMillis <= referenceEpochMillis && referenceEpochMillis < it.endEpochMillis
        }?.session
    }

    companion object {
        private val nyZone: ZoneId = ZoneId.of("America/New_York")

        fun from(progress: AssetSessionProgress?): MarketSessionTimeline? {
            if (progress == null || progress.intervals.isEmpty()) return null
            return MarketSessionTimeline(
                segments = progress.intervals.map { MarketSessionTimelineSegment(it) },
                referenceEpochMillis = progress.referenceEpochMillis,
            )
        }

        private fun resolveEasternSessionPosition(epochMillis: Long): Pair<MarketSessionKind, Double>? {
            val zdt = ZonedDateTime.ofInstant(Instant.ofEpochMilli(epochMillis), nyZone)
            val minutes = zdt.hour * 60 + zdt.minute
            return when {
                minutes in (20 * 60) until (24 * 60) ->
                    MarketSessionKind.OVERNIGHT to ((minutes - 20 * 60).toDouble() / (8 * 60).toDouble())
                minutes in 0 until (4 * 60) ->
                    MarketSessionKind.OVERNIGHT to ((minutes + 4 * 60).toDouble() / (8 * 60).toDouble())
                minutes in (4 * 60) until (9 * 60 + 30) ->
                    MarketSessionKind.PRE_MARKET to ((minutes - 4 * 60).toDouble() / (5 * 60 + 30).toDouble())
                minutes in (9 * 60 + 30) until (16 * 60) ->
                    MarketSessionKind.REGULAR to ((minutes - (9 * 60 + 30)).toDouble() / (6 * 60 + 30).toDouble())
                minutes in (16 * 60) until (20 * 60) ->
                    MarketSessionKind.AFTER_HOURS to ((minutes - 16 * 60).toDouble() / (4 * 60).toDouble())
                else -> null
            }
        }
    }
}
