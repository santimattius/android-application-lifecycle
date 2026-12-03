package io.github.santimattius.app.lifecycle.core

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.santimattius.app.lifecycle.core.capture.ActivityLifecycleCapture
import io.github.santimattius.app.lifecycle.core.capture.FirstFrameObserver
import io.github.santimattius.app.lifecycle.core.engine.LifecycleEngine
import io.github.santimattius.app.lifecycle.core.launch.LaunchRuntime
import io.github.santimattius.app.lifecycle.core.runtime.ConfigurationResolver
import io.github.santimattius.app.lifecycle.core.runtime.SignalPipeline
import io.github.santimattius.app.lifecycle.core.testapp.ActivityB
import io.github.santimattius.app.lifecycle.core.testapp.ProbeActivity
import io.github.santimattius.app.lifecycle.core.tracing.AndroidTraceSink
import io.github.santimattius.app.lifecycle.core.tracing.TracePlanner
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Measures what the library costs ON THE MAIN THREAD, per call, in nanoseconds. Skipped unless the
 * instrumentation argument `runBenchmarks=true` is set, so a normal `connectedDebugAndroidTest`
 * stays fast and free of timing flakiness. The README section
 * "Main thread cost" explains how to run it with and without a trace session.
 *
 * What is real: the capture, the signal pipeline (a single thread `ThreadPoolExecutor` over an
 * unbounded `LinkedBlockingQueue`, exactly what `Executors.newSingleThreadExecutor` builds), the
 * engine, the dispatcher, the trace planner and the first frame observer. What the test owns is a
 * second instance of that stack, so it can call the capture's callbacks directly and read the
 * queue. The launch hook tests use the installed tracker.
 *
 * Each sample is one call timed with `System.nanoTime` on the main thread; the cost of the timer
 * itself (two back to back reads) is reported as the floor and is part of every figure. Results go
 * to logcat (tag `MainThreadCost`) and to `main-thread-cost-trace-<on|off>.txt` in the external
 * files directory of the test app.
 */
@RunWith(AndroidJUnit4::class)
class MainThreadCostTest {

    @Before
    fun requireFlag() {
        assumeTrue("set -e runBenchmarks true to run the benchmarks", Bench.enabled)
        assumeTrue("needs API 29 callbacks", Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
    }

    // region Capture callbacks

    private class Step(val name: String, val call: (ActivityLifecycleCapture, Activity, Bundle) -> Unit)

    private val steps = listOf(
        Step("PreCreated") { c, a, _ -> c.onActivityPreCreated(a, null) },
        Step("Created") { c, a, _ -> c.onActivityCreated(a, null) },
        Step("PostCreated") { c, a, _ -> c.onActivityPostCreated(a, null) },
        Step("PreStarted") { c, a, _ -> c.onActivityPreStarted(a) },
        Step("Started") { c, a, _ -> c.onActivityStarted(a) },
        Step("PostStarted") { c, a, _ -> c.onActivityPostStarted(a) },
        Step("PreResumed") { c, a, _ -> c.onActivityPreResumed(a) },
        Step("Resumed") { c, a, _ -> c.onActivityResumed(a) },
        Step("PostResumed") { c, a, _ -> c.onActivityPostResumed(a) },
        Step("PrePaused") { c, a, _ -> c.onActivityPrePaused(a) },
        Step("Paused") { c, a, _ -> c.onActivityPaused(a) },
        Step("PostPaused") { c, a, _ -> c.onActivityPostPaused(a) },
        Step("SaveInstanceState") { c, a, b -> c.onActivitySaveInstanceState(a, b) },
        Step("PreStopped") { c, a, _ -> c.onActivityPreStopped(a) },
        Step("Stopped") { c, a, _ -> c.onActivityStopped(a) },
        Step("PostStopped") { c, a, _ -> c.onActivityPostStopped(a) },
        Step("PreDestroyed") { c, a, _ -> c.onActivityPreDestroyed(a) },
        Step("Destroyed") { c, a, _ -> c.onActivityDestroyed(a) },
        Step("PostDestroyed") { c, a, _ -> c.onActivityPostDestroyed(a) },
    )

    /** The real stack, with a second pipeline whose queue the test can look at. */
    private class Harness {
        val clock = SystemClock::elapsedRealtimeNanos
        val queue = LinkedBlockingQueue<Runnable>()
        val worker = ThreadPoolExecutor(
            1, 1, 0L, TimeUnit.MILLISECONDS, queue,
            ThreadFactory { Thread(it, "bench-engine").apply { isDaemon = true } },
        )
        private val eventsExecutor = Executors.newSingleThreadExecutor { Thread(it, "bench-events").apply { isDaemon = true } }
        val errors = AtomicInteger()
        val delivered = AtomicInteger()
        private val dispatcher = EventDispatcher(eventsExecutor, onError = { errors.incrementAndGet() })
        val pipeline = SignalPipeline(LifecycleEngine(clock()), dispatcher, worker) { errors.incrementAndGet() }
        val trace = TracePlanner(AndroidTraceSink, clock)
        val firstFrame = FirstFrameObserver(clock, pipeline::submit, trace)
        private val resolver = ConfigurationResolver(
            explicit = ActivityTrackerConfiguration.Builder().build(),
            application = { null },
            onResolved = { dispatcher.start(listOf(LifecycleEventListener { delivered.incrementAndGet() })) },
            onError = { errors.incrementAndGet() },
        )
        val capture: ActivityLifecycleCapture

        init {
            worker.execute(firstFrame::prepare)
            capture = ActivityLifecycleCapture(
                clock = clock,
                submit = pipeline::submit,
                firstFrame = firstFrame,
                declaredTrampoline = { { false } },
                beforeCallback = resolver::resolve,
                trace = trace,
            )
        }

        fun drain(timeoutMillis: Long = 60_000): Boolean {
            val deadline = System.nanoTime() + timeoutMillis * 1_000_000
            while (System.nanoTime() < deadline) {
                if (queue.isEmpty() && worker.activeCount == 0) return true
                Thread.sleep(5)
            }
            return false
        }

        fun close() {
            worker.shutdownNow()
            eventsExecutor.shutdownNow()
        }
    }

    /**
     * One full lifecycle. When [control] is given, an empty timed region (two back to back timer
     * reads) follows every callback, so the environment's own noise (preemption, GC pauses of the
     * test process) shows up on the same time line and can be told apart from the library's cost.
     */
    private fun cycle(
        h: Harness,
        activity: Activity,
        bundle: Bundle,
        samples: Array<LongArray>?,
        index: Int,
        control: LongArray? = null,
    ) {
        for (k in steps.indices) {
            val t0 = System.nanoTime()
            steps[k].call(h.capture, activity, bundle)
            val dt = System.nanoTime() - t0
            if (samples != null) samples[k][index] = dt
            if (control != null) {
                val c0 = System.nanoTime()
                control[index * steps.size + k] = System.nanoTime() - c0
            }
        }
    }

    private fun gcCount() = android.os.Debug.getRuntimeStat("art.gc.gc-count").toLong()

    @Test
    fun captureCallbacksCostOnTheMainThread() {
        val rounds = 32
        val discarded = 2
        val iterations = 100
        val h = Harness()
        val bundle = Bundle()
        val timed = Array(steps.size) { LongArray((rounds - discarded) * iterations) }
        val allocObjects = DoubleArray(steps.size)
        val allocBytes = DoubleArray(steps.size)
        var maxEnqueueDepth = 0
        val control = LongArray((rounds - discarded) * iterations * steps.size)
        var gcs = 0L
        repeat(rounds) { round ->
            ActivityScenario.launch(ProbeActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    repeat(30) { cycle(h, activity, bundle, null, 0) }
                    if (round >= discarded) {
                        val gc0 = gcCount()
                        for (i in 0 until iterations) {
                            cycle(h, activity, bundle, timed, (round - discarded) * iterations + i, control)
                            if (i % 10 == 0) maxEnqueueDepth = maxOf(maxEnqueueDepth, h.queue.size)
                        }
                        gcs += gcCount() - gc0
                    }
                    if (round == rounds - 1) allocationPass(h, activity, bundle, allocObjects, allocBytes)
                }
            }
        }
        check(h.drain()) { "the worker did not drain" }
        val floor = Bench.nanoTimeFloor()
        report.line("== captureCallbacks trace=${traceLabel()} sdk=${Build.VERSION.SDK_INT} device=${Build.MODEL}")
        report.line("timer floor (two nanoTime reads): $floor")
        var worst = 0L
        for (k in steps.indices) {
            val stats = Stats(timed[k])
            worst = maxOf(worst, stats.max)
            report.line(
                "%-18s %s %s".format(
                    steps[k].name, stats,
                    Allocation(allocObjects[k], allocBytes[k]),
                ),
            )
        }
        val cycleTotals = LongArray(timed[0].size) { i -> steps.indices.sumOf { timed[it][i] } }
        report.line("whole 19 callback lifecycle (sum of its calls): ${Stats(cycleTotals)}")
        report.line("control (empty timed region between callbacks, the environment's noise): ${Stats(control)}")
        report.line("GC runs of the process during the ${timed[0].size} timed lifecycles: $gcs")
        report.line("peak worker queue seen while sampling: $maxEnqueueDepth, engine errors: ${h.errors.get()}, events delivered: ${h.delivered.get()}")
        h.close()
        assertTrue(timed[0].isNotEmpty())
    }

    private fun allocationPass(h: Harness, activity: Activity, bundle: Bundle, objects: DoubleArray, bytes: DoubleArray) {
        val iterations = 300
        @Suppress("DEPRECATION")
        android.os.Debug.startAllocCounting()
        val count = LongArray(steps.size)
        val size = LongArray(steps.size)
        repeat(iterations) {
            for (k in steps.indices) {
                @Suppress("DEPRECATION")
                val c0 = android.os.Debug.getThreadAllocCount()
                @Suppress("DEPRECATION")
                val s0 = android.os.Debug.getThreadAllocSize()
                steps[k].call(h.capture, activity, bundle)
                @Suppress("DEPRECATION")
                count[k] += (android.os.Debug.getThreadAllocCount() - c0).toLong()
                @Suppress("DEPRECATION")
                size[k] += (android.os.Debug.getThreadAllocSize() - s0).toLong()
            }
        }
        @Suppress("DEPRECATION")
        android.os.Debug.stopAllocCounting()
        for (k in steps.indices) {
            objects[k] = count[k].toDouble() / iterations
            bytes[k] = size[k].toDouble() / iterations
        }
    }

    // endregion

    // region Burst

    /**
     * Fires cycles of start, resume, pause, stop without yielding, far faster than any app, and
     * watches whether the main thread ever waits for the worker. Created and destroyed are left
     * out: each one registers a listener on the activity, which would grow without bound here.
     */
    @Test
    fun burstNeverBlocksTheMainThread() {
        val cycles = 50_000
        val first = 3
        val last = 14
        val h = Harness()
        val bundle = Bundle()
        val perCall = LongArray(cycles * (last - first + 1))
        var peakQueue = 0
        var mainLoopNanos = 0L
        ActivityScenario.launch(ProbeActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                for (k in 0..2) steps[k].call(h.capture, activity, bundle)
                repeat(500) { for (k in first..last) steps[k].call(h.capture, activity, bundle) }
                var n = 0
                val loopStart = System.nanoTime()
                for (i in 0 until cycles) {
                    for (k in first..last) {
                        val t0 = System.nanoTime()
                        steps[k].call(h.capture, activity, bundle)
                        perCall[n++] = System.nanoTime() - t0
                    }
                    if (i % 500 == 0) peakQueue = maxOf(peakQueue, h.queue.size)
                }
                mainLoopNanos = System.nanoTime() - loopStart
                peakQueue = maxOf(peakQueue, h.queue.size)
            }
        }
        val drainStart = System.nanoTime()
        val drained = h.drain(120_000)
        val drainNanos = System.nanoTime() - drainStart
        report.line("== burst trace=${traceLabel()}: $cycles cycles x ${last - first + 1} callbacks without yielding")
        report.line("per call on main: ${Stats(perCall)}")
        report.line(
            "main loop took ${Bench.millis(mainLoopNanos)} ms, queue peaked at $peakQueue pending signals, " +
                "worker needed ${Bench.millis(drainNanos)} ms more to drain (drained=$drained), engine errors=${h.errors.get()}",
        )
        h.close()
        assertTrue(drained)
    }

    // endregion

    // region Enqueue

    /**
     * The cost of handing a signal over when the worker is parked and has to be woken (the common
     * case in an app: signals arrive far apart), against a worker that is busy (the burst test).
     * A `LinkedBlockingQueue` is unbounded, so `offer` never waits for space; what remains is
     * taking two short locks and, when idle, waking the worker thread.
     */
    @Test
    fun enqueueToAnIdleWorkerCost() {
        val h = Harness()
        val signal = io.github.santimattius.app.lifecycle.core.engine.Signal.LaunchRetracted(0L, 0L)
        val iterations = 5_000
        val samples = LongArray(iterations)
        Bench.onMain {
            repeat(500) {
                h.pipeline.submit(signal)
                java.util.concurrent.locks.LockSupport.parkNanos(300_000)
            }
            for (i in 0 until iterations) {
                java.util.concurrent.locks.LockSupport.parkNanos(300_000)
                val t0 = System.nanoTime()
                h.pipeline.submit(signal)
                samples[i] = System.nanoTime() - t0
            }
        }
        h.drain()

        // Control: waking a plain parked thread, no library code at all.
        val parked = LongArray(iterations)
        val stop = java.util.concurrent.atomic.AtomicBoolean(false)
        val sleeper = Thread {
            while (!stop.get()) {
                java.util.concurrent.locks.LockSupport.park()
            }
        }.apply { isDaemon = true; start() }
        Bench.onMain {
            repeat(500) {
                java.util.concurrent.locks.LockSupport.unpark(sleeper)
                java.util.concurrent.locks.LockSupport.parkNanos(300_000)
            }
            for (i in 0 until iterations) {
                java.util.concurrent.locks.LockSupport.parkNanos(300_000)
                val t0 = System.nanoTime()
                java.util.concurrent.locks.LockSupport.unpark(sleeper)
                parked[i] = System.nanoTime() - t0
            }
        }
        stop.set(true)
        java.util.concurrent.locks.LockSupport.unpark(sleeper)

        report.line("== enqueue trace=${traceLabel()}: pipeline.submit(signal) on main, worker parked beforehand (0.3 ms gaps)")
        report.line("submit to an idle worker: ${Stats(samples)}")
        report.line("control, LockSupport.unpark of a parked plain thread (the wake alone): ${Stats(parked)}")
        h.close()
        assertTrue(samples.isNotEmpty())
    }

    // endregion

    // region Launch hooks

    private class NoopContext(base: Context?) : ContextWrapper(base) {
        override fun startActivity(intent: Intent) = Unit
    }

    /** Calls the hook from inside the original call: the inner hook must be suppressed. */
    private class NestingContext(base: Context?, private val inner: Context, private val sink: LongArray) :
        ContextWrapper(base) {
        var index = 0
        override fun startActivity(intent: Intent) {
            val t0 = System.nanoTime()
            hook(inner, intent)
            val dt = System.nanoTime() - t0
            if (index < sink.size) sink[index++] = dt
        }
    }

    private fun measureHook(context: Context, intent: Intent, iterations: Int = 20_000): Triple<Stats, Stats, Allocation> {
        repeat(5_000) { hook(context, intent) }
        val hooked = LongArray(iterations)
        val direct = LongArray(iterations)
        for (i in 0 until iterations) {
            val t0 = System.nanoTime()
            hook(context, intent)
            hooked[i] = System.nanoTime() - t0
            val t1 = System.nanoTime()
            context.startActivity(intent)
            direct[i] = System.nanoTime() - t1
        }
        val alloc = Bench.allocation(5_000) { hook(context, intent) }
        return Triple(Stats(hooked), Stats(direct), alloc)
    }

    private fun describe(label: String, result: Triple<Stats, Stats, Allocation>) {
        report.line("%-32s hook: %s".format(label, result.first))
        report.line("%-32s hook allocation: %s".format("", result.third))
        report.line("%-32s no-op original call alone (the floor): p50=%dns p99=%dns".format("", result.second.p50, result.second.p99))
    }

    @Test
    fun launchHooksCost() {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = Intent(target, ActivityB::class.java)
        report.line("== launchHooks trace=${traceLabel()}; hook time includes the no-op original call and two nanoTime reads")

        val bareContext = NoopContext(null)
        var main: Triple<Stats, Stats, Allocation>? = null
        Bench.onMain { main = measureHook(bareContext, intent) }
        describe("main thread, no activity", main!!)

        ActivityScenario.launch(ProbeActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val withActivity = measureHook(NoopContext(activity), intent)
                describe("main thread, caller activity", withActivity)
                val sink = LongArray(20_000)
                val nested = NestingContext(null, NoopContext(activity), sink)
                repeat(5_000) { hook(nested, intent) }
                nested.index = 0
                repeat(20_000) { hook(nested, intent) }
                report.line("%-32s inner hook (suppressed): %s".format("main thread, nested", Stats(sink, nested.index)))
            }
        }

        var off: Triple<Stats, Stats, Allocation>? = null
        val thread = Thread { off = measureHook(bareContext, intent) }.apply { name = "bench-caller" }
        thread.start()
        thread.join()
        describe("background thread", off!!)

        val field = LaunchRuntime::class.java.getDeclaredField("submit").apply { isAccessible = true }
        val saved = field.get(LaunchRuntime)
        var notInitialized: Triple<Stats, Stats, Allocation>? = null
        try {
            field.set(LaunchRuntime, null)
            Bench.onMain { notInitialized = measureHook(bareContext, intent) }
        } finally {
            field.set(LaunchRuntime, saved)
        }
        describe("main thread, not initialized", notInitialized!!)
        assertEquals(saved, field.get(LaunchRuntime))
    }

    // endregion

    // region First frame observer

    @Test
    fun firstFrameObserverRegistrationCost() {
        val rounds = 124
        val h = Harness()
        val plain = FirstFrameObserver(h.clock, {}, h.trace) // never prepared: draw listener fallback
        val frames = FirstFrameObserver(h.clock, {}, h.trace)
        Thread { frames.prepare() }.apply { start() }.join()
        val metrics = ArrayList<Long>()
        val draw = ArrayList<Long>()
        var id = 1L
        try {
            repeat(rounds) { round ->
                ProbeActivity.onStartProbe = { activity ->
                    val useMetrics = round % 2 == 0
                    val observer = if (useMetrics) frames else plain
                    val t0 = System.nanoTime()
                    observer.observe(activity, id++)
                    val dt = System.nanoTime() - t0
                    if (round >= 4) (if (useMetrics) metrics else draw).add(dt)
                }
                ActivityScenario.launch(ProbeActivity::class.java).close()
            }
        } finally {
            ProbeActivity.onStartProbe = null
        }
        report.line("== firstFrameObserver trace=${traceLabel()}: registration inside onStart, first call per activity")
        report.line("FrameMetrics listener (API 26+): ${Stats(metrics.toLongArray())}")
        report.line("OnDrawListener fallback (API 24-25 or frame thread not ready): ${Stats(draw.toLongArray())}")
        h.close()
        assertTrue(metrics.isNotEmpty() && draw.isNotEmpty())
    }

    // endregion

    companion object {
        private lateinit var report: BenchReport

        private fun traceLabel() = if (AndroidTraceSink.isEnabled) "on" else "off"

        @BeforeClass
        @JvmStatic
        fun openReport() {
            if (!Bench.enabled) return
            val expected = InstrumentationRegistry.getArguments().getString("expectTrace")
            if (expected != null) {
                assertEquals("trace session state differs from -e expectTrace", expected == "on", AndroidTraceSink.isEnabled)
            }
            report = BenchReport("main-thread-cost-trace-${traceLabel()}.txt")
        }

        @AfterClass
        @JvmStatic
        fun closeReport() {
            if (Bench.enabled) report.write()
        }
    }
}

private fun hook(context: Context, intent: Intent) = startActivity(context, intent, "bench.Caller", "run")
