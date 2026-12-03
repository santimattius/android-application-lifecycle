package io.github.santimattius.app.lifecycle.core.runtime

/** Time base conversions. Every timestamp of the library is `SystemClock.elapsedRealtimeNanos()`. */
internal object ProcessClock {

    private const val NANOS_PER_MILLI = 1_000_000L

    /**
     * Process start expressed in nanoseconds since boot.
     *
     * @param nowNanos `SystemClock.elapsedRealtimeNanos()`.
     * @param nowMillis `SystemClock.elapsedRealtime()`, sampled at the same moment.
     * @param processStartMillis `Process.getStartElapsedRealtime()`, which has millisecond
     * resolution, so the result is only that precise.
     */
    fun processStartNanos(nowNanos: Long, nowMillis: Long, processStartMillis: Long): Long =
        nowNanos - (nowMillis - processStartMillis) * NANOS_PER_MILLI
}
