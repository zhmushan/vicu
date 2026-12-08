package com.zhmushan.vicu.core.network.signing

import java.util.concurrent.atomic.AtomicReference
import kotlin.math.floor

/**
 * Thread-safe in-memory clock offset store (`VICU-SIG-V1` section 6.3).
 *
 * When the server responds with `CLOCK_SKEW` and `metadata["server_time"]`,
 * call [correctClock] so subsequent signatures apply `serverTime - localTime`.
 */
class VicuSigningClock(
    private val nowMillisProvider: () -> Long = { System.currentTimeMillis() },
) {
    private val offsetSecondsRef = AtomicReference(0.0)

    val offsetSeconds: Double
        get() = offsetSecondsRef.get()

    fun correctClock(serverUnixSeconds: Long) {
        if (serverUnixSeconds <= 0L) return
        val localSeconds = nowMillisProvider() / 1000.0
        offsetSecondsRef.set(serverUnixSeconds.toDouble() - localSeconds)
    }

    fun reset() {
        offsetSecondsRef.set(0.0)
    }

    fun serverNowEpochMs(): Long {
        val localMs = nowMillisProvider()
        val offsetMs = (offsetSecondsRef.get() * 1000.0).toLong()
        return localMs + offsetMs
    }

    fun signingTimestampSeconds(): Long {
        val serverSeconds = (nowMillisProvider() / 1000.0) + offsetSecondsRef.get()
        return floor(serverSeconds).toLong()
    }
}
