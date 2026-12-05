package io.github.santimattius.app.lifecycle.core.launch

import io.github.santimattius.app.lifecycle.core.IntentSnapshot
import io.github.santimattius.app.lifecycle.core.engine.Signal
import java.util.concurrent.atomic.AtomicLong

/**
 * Wraps an instrumented start activity call: it performs the call exactly once and reports it as
 * [Signal.LaunchRequested]. Free of Android types so it can be unit tested.
 *
 * Contract:
 * - The call's result and exceptions pass through unchanged.
 * - Main thread: the launch is reported after the call, with its measured duration. The system
 *   delivers the launch through a later main looper message, so the report is queued before the
 *   new activity is created. A call that throws, or whose result is not `reportable` (a start
 *   that did not happen), is not reported.
 * - Other threads: the main thread handles the launch independently, so a report after the call
 *   could be queued after the new activity was created. The launch is reported BEFORE the call,
 *   with a unique `launchId` and a duration of -1 (not measured). If the call then throws or its
 *   result is not `reportable`, a [Signal.LaunchRetracted] follows.
 * - Failing to resolve the caller degrades to a `null` caller id; failing to snapshot the intents
 *   drops the report. Neither, nor reporting itself, ever throws.
 * - Only the outermost call on a thread reports, so a wrapper that calls another instrumented
 *   call is reported once.
 * - Nothing is gathered while [sink] is `null` (the tracker is not initialized).
 *
 * @param sink returns where signals go, or `null` when the tracker is not initialized.
 * @param clock `SystemClock.elapsedRealtimeNanos()`, the time base of every timestamp.
 * @param nanoTime `System.nanoTime()`, used only to measure the duration of the call.
 */
internal class LaunchReporter(
    private val sink: () -> ((Signal) -> Unit)?,
    private val clock: () -> Long,
    private val nanoTime: () -> Long,
    private val threadName: () -> String,
    private val isMainThread: () -> Boolean,
    private val onCall: (String?) -> Unit = {},
) {

    private val depth = ThreadLocal.withInitial { IntArray(1) }
    private val nextLaunchId = AtomicLong(1L)

    /** [track] for calls whose result never means "nothing started". */
    fun <T> track(
        callerClass: String,
        callerMethod: String,
        callerId: () -> Long?,
        snapshots: () -> List<IntentSnapshot>,
        call: () -> T,
    ): T = track(callerClass, callerMethod, callerId, snapshots, ALWAYS_REPORTABLE, call)

    /**
     * @param callerId resolved on the calling thread before the call.
     * @param snapshots one entry per launched intent, taken on the calling thread before the call.
     * @param reportable whether the result means that a launch really started.
     */
    fun <T> track(
        callerClass: String,
        callerMethod: String,
        callerId: () -> Long?,
        snapshots: () -> List<IntentSnapshot>,
        reportable: (T) -> Boolean,
        call: () -> T,
    ): T {
        val submit = sink() ?: return call()
        val guard = depth.get()!!
        if (guard[0] > 0) return call()
        guard[0] = 1
        try {
            return trackOutermost(submit, callerClass, callerMethod, callerId, snapshots, reportable, call)
        } finally {
            guard[0] = 0
        }
    }

    private fun <T> trackOutermost(
        submit: (Signal) -> Unit,
        callerClass: String,
        callerMethod: String,
        callerId: () -> Long?,
        snapshots: () -> List<IntentSnapshot>,
        reportable: (T) -> Boolean,
        call: () -> T,
    ): T {
        var timestamp = 0L
        var name = ""
        var main = true
        var intents: List<IntentSnapshot>? = null
        try {
            timestamp = clock()
            name = threadName()
            main = isMainThread()
            intents = snapshots()
        } catch (_: Throwable) {
            intents = null
        }
        val id = try {
            if (intents != null) callerId() else null
        } catch (_: Throwable) {
            null
        }

        if (intents == null) return call()
        // Before the call, so a trace span can start at the moment the intent is posted.
        try {
            onCall(intents.firstOrNull()?.componentClassName)
        } catch (_: Throwable) {
        }
        return if (main) {
            reportAfter(submit, timestamp, id, callerClass, callerMethod, name, intents, reportable, call)
        } else {
            reportBefore(submit, timestamp, id, callerClass, callerMethod, name, intents, reportable, call)
        }
    }

    private fun <T> reportAfter(
        submit: (Signal) -> Unit,
        timestamp: Long,
        id: Long?,
        callerClass: String,
        callerMethod: String,
        name: String,
        intents: List<IntentSnapshot>,
        reportable: (T) -> Boolean,
        call: () -> T,
    ): T {
        val start = nanoTime()
        val result = call()
        val duration = nanoTime() - start
        try {
            if (reportable(result)) {
                for (intent in intents) {
                    submit(launch(timestamp, id, callerClass, callerMethod, intent, name, duration, 0L))
                }
            }
        } catch (_: Throwable) {
            // Reporting must never alter the outcome of the application's call.
        }
        return result
    }

    private fun <T> reportBefore(
        submit: (Signal) -> Unit,
        timestamp: Long,
        id: Long?,
        callerClass: String,
        callerMethod: String,
        name: String,
        intents: List<IntentSnapshot>,
        reportable: (T) -> Boolean,
        call: () -> T,
    ): T {
        val submitted = ArrayList<Long>(intents.size)
        try {
            for (intent in intents) {
                val launchId = nextLaunchId.getAndIncrement()
                submit(launch(timestamp, id, callerClass, callerMethod, intent, name, NOT_MEASURED, launchId))
                submitted.add(launchId)
            }
        } catch (_: Throwable) {
            // Keep what was submitted: it is retracted below if the call does not start anything.
        }

        val result: T
        try {
            result = call()
        } catch (error: Throwable) {
            retract(submit, timestamp, submitted)
            throw error
        }
        try {
            if (!reportable(result)) retract(submit, timestamp, submitted)
        } catch (_: Throwable) {
            retract(submit, timestamp, submitted)
        }
        return result
    }

    private fun retract(submit: (Signal) -> Unit, timestamp: Long, launchIds: List<Long>) {
        try {
            for (launchId in launchIds) submit(Signal.LaunchRetracted(timestamp, launchId))
        } catch (_: Throwable) {
            // Nothing else can be done; the launch expires by itself.
        }
    }

    private fun launch(
        timestamp: Long,
        id: Long?,
        callerClass: String,
        callerMethod: String,
        intent: IntentSnapshot,
        name: String,
        duration: Long,
        launchId: Long,
    ) = Signal.LaunchRequested(
        timestampNanos = timestamp,
        callerInstanceId = id,
        callerClassName = callerClass,
        callerMethodName = callerMethod,
        intent = intent,
        threadName = name,
        callDurationNanos = duration,
        launchId = launchId,
    )

    private companion object {
        const val NOT_MEASURED = -1L
        val ALWAYS_REPORTABLE: (Any?) -> Boolean = { true }
    }
}
