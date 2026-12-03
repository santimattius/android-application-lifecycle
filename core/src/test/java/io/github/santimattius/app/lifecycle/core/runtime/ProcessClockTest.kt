package io.github.santimattius.app.lifecycle.core.runtime

import org.junit.Assert.assertEquals
import org.junit.Test

class ProcessClockTest {

    @Test
    fun `process start is converted to the nanosecond time base`() {
        // Now is 10.0005 s after boot, the process started 2.5 s after boot.
        val start = ProcessClock.processStartNanos(
            nowNanos = 10_000_500_000,
            nowMillis = 10_000,
            processStartMillis = 2_500,
        )

        assertEquals(10_000_500_000 - 7_500_000_000, start)
    }

    @Test
    fun `a process that just started has its start at now`() {
        assertEquals(
            5_000_000_000,
            ProcessClock.processStartNanos(5_000_000_000, 5_000, 5_000),
        )
    }
}
