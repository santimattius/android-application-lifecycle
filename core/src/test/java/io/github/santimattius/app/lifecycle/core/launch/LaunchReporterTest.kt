package io.github.santimattius.app.lifecycle.core.launch

import io.github.santimattius.app.lifecycle.core.IntentSnapshot
import io.github.santimattius.app.lifecycle.core.engine.Signal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class LaunchReporterTest {

    private val reported = mutableListOf<Signal>()
    private var sinkAvailable = true
    private var wallClock = 1_000L
    private var monotonic = 0L
    private var thread = "main"
    private var onMain = true

    private val recordingSink: (Signal) -> Unit = { reported.add(it) }
    private val failingSink: (Signal) -> Unit = { throw IllegalStateException("sink") }

    private val reporter = LaunchReporter(
        sink = { if (sinkAvailable) recordingSink else null },
        clock = { wallClock },
        nanoTime = { monotonic },
        threadName = { thread },
        isMainThread = { onMain },
        onCall = { calledWith.add(it) },
    )
    private val calledWith = mutableListOf<String?>()

    private fun snap(component: String) = IntentSnapshot(
        action = null, componentClassName = component, dataScheme = null,
        categories = emptySet(), flags = 0, extraKeys = emptySet(),
    )

    private fun <T> track(
        id: () -> Long? = { 7L },
        snapshots: () -> List<IntentSnapshot> = { listOf(snap("B")) },
        reportable: (T) -> Boolean = { true },
        call: () -> T,
    ): T = reporter.track("A", "go", id, snapshots, reportable, call)

    @Test
    fun tellsTheTraceAboutTheTargetOnceBeforeTheCall() {
        track {
            assertEquals(listOf<String?>("B"), calledWith) // already told when the call runs
            "result"
        }
        assertEquals(listOf<String?>("B"), calledWith)
    }

    @Test
    fun doesNotTellTheTraceWhenTheTrackerIsNotInitialized() {
        sinkAvailable = false
        track { "result" }
        assertEquals(emptyList<String?>(), calledWith)
    }

    @Test
    fun reportsOneSignalWithTheValuesOfTheCall() {
        val result = track {
            wallClock = 5_000L // the timestamp must be taken before the call
            monotonic += 250
            "result"
        }

        assertEquals("result", result)
        val signal = reported.single() as Signal.LaunchRequested
        assertEquals(1_000L, signal.timestampNanos)
        assertEquals(7L, signal.callerInstanceId)
        assertEquals("A", signal.callerClassName)
        assertEquals("go", signal.callerMethodName)
        assertEquals("B", signal.intent.componentClassName)
        assertEquals("main", signal.threadName)
        assertEquals(250L, signal.callDurationNanos)
    }

    @Test
    fun resultIsReturnedUnchanged() {
        val value = Any()
        assertSame(value, track { value })
        assertEquals(false, track { false })
    }

    @Test
    fun onePerIntentInOrder() {
        track(snapshots = { listOf(snap("B"), snap("C")) }) { Unit }

        assertEquals(
            listOf("B", "C"),
            reported.map { (it as Signal.LaunchRequested).intent.componentClassName },
        )
    }

    @Test
    fun thrownExceptionPropagatesUnchangedAndIsNotReported() {
        val error = IllegalStateException("no activity")
        try {
            track<Unit> { throw error }
            fail("expected the exception")
        } catch (thrown: IllegalStateException) {
            assertSame(error, thrown)
        }
        assertTrue(reported.isEmpty())
    }

    @Test
    fun anExceptionDoesNotLeaveTheGuardClosed() {
        try {
            track<Unit> { throw IllegalStateException() }
        } catch (_: IllegalStateException) {
        }
        track { Unit }
        assertEquals(1, reported.size)
    }

    @Test
    fun onlyTheOutermostCallReports() {
        val result = track {
            track { Unit }
            "outer"
        }

        assertEquals("outer", result)
        assertEquals(1, reported.size)
    }

    @Test
    fun aReportingFailureNeverChangesTheResult() {
        val failing = LaunchReporter(
            sink = { failingSink },
            clock = { 0L }, nanoTime = { 0L }, threadName = { "t" }, isMainThread = { true },
        )
        assertEquals("ok", failing.track("A", "go", { 1L }, { listOf(snap("B")) }, { true }) { "ok" })
        val offMain = LaunchReporter(
            sink = { failingSink },
            clock = { 0L }, nanoTime = { 0L }, threadName = { "t" }, isMainThread = { false },
        )
        assertEquals("ok", offMain.track("A", "go", { 1L }, { listOf(snap("B")) }, { true }) { "ok" })
    }

    @Test
    fun aFailingSnapshotDropsTheReportButNeverBreaksTheCallNorTheGuard() {
        val result = track(snapshots = { throw IllegalStateException() }) { "ok" }
        assertEquals("ok", result)
        assertTrue(reported.isEmpty())

        track { Unit }
        assertEquals(1, reported.size)
    }

    @Test
    fun aFailingCallerIdDegradesToNullAndStillReports() {
        track(id = { throw IllegalStateException() }) { Unit }

        assertNull((reported.single() as Signal.LaunchRequested).callerInstanceId)
    }

    @Test
    fun mainThreadReportsAfterTheCallWithTheMeasuredDuration() {
        val order = mutableListOf<String>()
        val recording: (Signal) -> Unit = { order.add("report"); reported.add(it) }
        val ordered = LaunchReporter(
            sink = { recording }, clock = { 1L }, nanoTime = { monotonic }, threadName = { "main" },
            isMainThread = { true },
        )
        ordered.track("A", "go", { 1L }, { listOf(snap("B")) }, { true }) {
            order.add("call")
            monotonic += 40
        }

        assertEquals(listOf("call", "report"), order)
        assertEquals(40L, (reported.single() as Signal.LaunchRequested).callDurationNanos)
    }

    @Test
    fun mainThreadReportsNothingWhenTheResultIsNotReportable() {
        val result = track(reportable = { it }) { false }

        assertEquals(false, result)
        assertTrue(reported.isEmpty())
    }

    @Test
    fun offMainThreadReportsBeforeTheCallWithoutMeasuredDuration() {
        onMain = false
        val order = mutableListOf<String>()
        val recording: (Signal) -> Unit = { order.add("report"); reported.add(it) }
        val ordered = LaunchReporter(
            sink = { recording }, clock = { 1L }, nanoTime = { monotonic }, threadName = { "bg" },
            isMainThread = { false },
        )
        ordered.track("A", "go", { null }, { listOf(snap("B")) }, { true }) {
            order.add("call")
        }

        assertEquals(listOf("report", "call"), order)
        val signal = reported.single() as Signal.LaunchRequested
        assertEquals(-1L, signal.callDurationNanos)
        assertTrue(signal.launchId != 0L)
    }

    @Test
    fun offMainThreadLaunchIdsAreUniquePerLaunchAndPerIntent() {
        onMain = false
        track(snapshots = { listOf(snap("B"), snap("C")) }) { Unit }
        track { Unit }

        val ids = reported.map { (it as Signal.LaunchRequested).launchId }
        assertEquals(3, ids.toSet().size)
    }

    @Test
    fun offMainThreadRetractsEveryLaunchWhenTheCallThrows() {
        onMain = false
        try {
            track(snapshots = { listOf(snap("B"), snap("C")) }) { throw IllegalStateException("x") }
            fail("expected the exception")
        } catch (_: IllegalStateException) {
        }

        val launches = reported.filterIsInstance<Signal.LaunchRequested>().map { it.launchId }
        val retracted = reported.filterIsInstance<Signal.LaunchRetracted>().map { it.launchId }
        assertEquals(2, launches.size)
        assertEquals(launches.sorted(), retracted.sorted())
    }

    @Test
    fun offMainThreadRetractsWhenTheResultIsNotReportable() {
        onMain = false
        track(reportable = { it }) { false }

        val launch = reported.filterIsInstance<Signal.LaunchRequested>().single()
        assertEquals(listOf(launch.launchId), reported.filterIsInstance<Signal.LaunchRetracted>().map { it.launchId })
    }

    @Test
    fun offMainThreadDoesNotRetractAReportableResult() {
        onMain = false
        track(reportable = { it }) { true }

        assertTrue(reported.filterIsInstance<Signal.LaunchRetracted>().isEmpty())
    }

    @Test
    fun uninitializedTrackerJustPerformsTheCall() {
        sinkAvailable = false
        var snapshotsTaken = false
        var calls = 0
        val result = track(snapshots = { snapshotsTaken = true; emptyList() }) { ++calls }

        assertEquals(1, result)
        assertEquals(1, calls)
        assertTrue(reported.isEmpty())
        assertEquals(false, snapshotsTaken)
    }

    @Test
    fun theCallIsPerformedExactlyOnce() {
        var calls = 0
        track { calls++ }
        assertEquals(1, calls)
    }

    @Test
    fun nullCallerIdIsReportedAsNull() {
        track(id = { null }) { Unit }
        assertNull((reported.single() as Signal.LaunchRequested).callerInstanceId)
    }

    @Test
    fun guardIsPerThread() {
        var otherThreadReports = 0
        track {
            val worker = Thread { track { Unit }; otherThreadReports = reported.size }
            worker.start()
            worker.join()
            Unit
        }
        // The worker is not nested in the caller's depth: it reported on its own.
        assertEquals(1, otherThreadReports)
        assertEquals(2, reported.size)
    }
}
