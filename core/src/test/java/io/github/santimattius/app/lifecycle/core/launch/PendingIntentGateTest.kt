package io.github.santimattius.app.lifecycle.core.launch

import io.github.santimattius.app.lifecycle.core.IntentSnapshot
import io.github.santimattius.app.lifecycle.core.engine.Signal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** The `PendingIntent.send` gate: reports only on API 31+ for activity pending intents. */
class PendingIntentGateTest {

    private val reported = mutableListOf<Signal>()
    private var onMain = true
    private val reporter = LaunchReporter(
        sink = { { signal -> reported.add(signal) } },
        clock = { 1_000L },
        nanoTime = { 0L },
        threadName = { if (onMain) "main" else "worker" },
        isMainThread = { onMain },
    )

    private val fillIn = IntentSnapshot(
        action = "act", componentClassName = "B", dataScheme = null,
        categories = emptySet(), flags = 0, extraKeys = emptySet(),
    )

    private var calls = 0
    private var isActivityEvaluated = 0

    private fun <T> gate(
        sdkInt: Int,
        isActivity: Boolean,
        callerId: Long? = 5L,
        call: () -> T,
    ): T = LaunchRuntime.trackIfActivityPendingIntent(
        reporter, sdkInt, { isActivityEvaluated++; isActivity },
        "A", "go", { callerId }, { listOf(fillIn) },
    ) { calls++; call() }

    @Test
    fun belowApi31CallsTheOriginalWithoutReportingOrEvaluatingIsActivity() {
        for (sdk in listOf(24, 28, 30)) {
            assertEquals("result", gate(sdk, isActivity = true) { "result" })
        }
        assertEquals(3, calls)
        assertEquals(0, isActivityEvaluated)
        assertTrue(reported.isEmpty())
    }

    @Test
    fun api31NotAnActivityCallsTheOriginalWithoutReporting() {
        gate(31, isActivity = false) { }
        gate(35, isActivity = false) { }
        assertEquals(2, calls)
        assertEquals(2, isActivityEvaluated)
        assertTrue(reported.isEmpty())
    }

    @Test
    fun api31ActivityIsReportedOnceWithTheFillInSnapshotAndCaller() {
        gate(31, isActivity = true) { }
        assertEquals(1, calls)
        val signal = reported.single() as Signal.LaunchRequested
        assertEquals(fillIn, signal.intent)
        assertEquals(5L, signal.callerInstanceId)
        assertEquals("A", signal.callerClassName)
        assertEquals("go", signal.callerMethodName)
        assertEquals("main", signal.threadName)
    }

    @Test
    fun newerApiActivityIsReported() {
        gate(35, isActivity = true) { }
        assertEquals(1, reported.size)
    }

    @Test
    fun unknownCallerIsReportedWithANullCallerId() {
        gate(34, isActivity = true, callerId = null) { }
        assertEquals(null, (reported.single() as Signal.LaunchRequested).callerInstanceId)
    }

    @Test
    fun exceptionPropagatesUnchangedAndNothingIsReportedOnTheMainThread() {
        val failure = IllegalStateException("canceled")
        try {
            gate<Unit>(33, isActivity = true) { throw failure }
            fail("expected the exception")
        } catch (e: IllegalStateException) {
            assertSame(failure, e)
        }
        assertTrue(reported.isEmpty())
    }

    @Test
    fun exceptionOffTheMainThreadRetractsTheReport() {
        onMain = false
        val failure = IllegalStateException("canceled")
        try {
            gate<Unit>(33, isActivity = true) { throw failure }
            fail("expected the exception")
        } catch (e: IllegalStateException) {
            assertSame(failure, e)
        }
        assertEquals(2, reported.size)
        val launch = reported[0] as Signal.LaunchRequested
        val retraction = reported[1] as Signal.LaunchRetracted
        assertEquals(launch.launchId, retraction.launchId)
    }

    @Test
    fun belowApi31ExceptionPropagatesUntouched() {
        val failure = IllegalStateException("canceled")
        try {
            gate<Unit>(29, isActivity = true) { throw failure }
            fail("expected the exception")
        } catch (e: IllegalStateException) {
            assertSame(failure, e)
        }
        assertTrue(reported.isEmpty())
    }
}
