package com.zhmushan.vicu

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Throttled foreground portfolio polling aligned with `HomeAccountPolling.swift` (30s interval,
 * 8s minimum coalesce window, cancelled in background/demo/disconnected states).
 */
class HomeAccountPollingController(
    private val scope: CoroutineScope,
    private val onPollTick: suspend () -> Unit,
    private val intervalMs: Long = 30_000L,
    private val minIntervalSinceLastRefreshMs: Long = 8_000L,
    private val nowMs: () -> Long = { System.currentTimeMillis() },
) {
    private var pollingJob: Job? = null
    private var isForeground: Boolean = false
    private var isLiveEligible: Boolean = false
    private var lastRefreshCompletedMs: Long = 0L

    fun updateState(foreground: Boolean, liveEligible: Boolean) {
        isForeground = foreground
        isLiveEligible = liveEligible
        if (isForeground && isLiveEligible) {
            ensureRunning()
        } else {
            stop()
        }
    }

    fun markRefreshCompleted() {
        lastRefreshCompletedMs = nowMs()
    }

    fun stop() {
        pollingJob?.cancel()
        pollingJob = null
    }

    private fun ensureRunning() {
        if (pollingJob?.isActive == true) return
        pollingJob = scope.launch {
            while (isActive) {
                delay(intervalMs)
                if (!isForeground || !isLiveEligible) break
                val elapsed = nowMs() - lastRefreshCompletedMs
                if (elapsed >= minIntervalSinceLastRefreshMs) {
                    runCatching { onPollTick() }
                    lastRefreshCompletedMs = nowMs()
                }
            }
        }
    }
}
