package io.github.santimattius.app.lifecycle.core

import android.accessibilityservice.AccessibilityService
import android.app.UiAutomation
import android.content.Intent
import android.os.Debug
import android.util.Log
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.santimattius.app.lifecycle.core.testapp.ActivityA
import io.github.santimattius.app.lifecycle.core.testapp.ActivityB
import io.github.santimattius.app.lifecycle.core.testapp.TestActivity
import io.github.santimattius.app.lifecycle.core.testapp.TrampolineActivity
import io.github.santimattius.app.lifecycle.core.tracing.AndroidTraceSink
import io.github.santimattius.app.lifecycle.core.tracing.TraceCallback
import io.github.santimattius.app.lifecycle.core.tracing.TracePlanner
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Drives the scenarios that the system trace is checked against, and measures what tracing costs
 * while it is off. Run [chainForTraceCapture] while a trace of this package is being recorded.
 */
@RunWith(AndroidJUnit4::class)
class TracingDeviceTest {

    private lateinit var recorder: Recorder
    private val aName = ActivityA::class.java.name
    private val bName = ActivityB::class.java.name

    @Before
    fun setUp() {
        recorder = Recorder()
    }

    @After
    fun tearDown() {
        TestActivity.finishAll()
        recorder.settle(300)
        recorder.close()
    }

    private fun List<LifecycleEvent>.transitionsTo(className: String) =
        filterIsInstance<LifecycleEvent.TransitionCompleted>().filter { it.destination.className == className }

    @Test
    fun chainForTraceCapture() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val automation = instrumentation.uiAutomation
        ActivityScenario.launch(ActivityA::class.java).use { scenario ->
            recorder.awaitOrFail("A first frame") { e ->
                e.filterIsInstance<LifecycleEvent.FirstFrameDrawn>().any { it.activity.className == aName }
            }
            recorder.settle(500)

            // A starts B.
            scenario.onActivity { it.startActivity(Intent(it, ActivityB::class.java)) }
            recorder.awaitOrFail("transition to B") { it.transitionsTo(bName).size == 1 }
            recorder.settle(500)

            // B starts a trampoline that starts another B.
            TestActivity.current()!!.let { top ->
                top.runOnUiThread { top.startActivity(Intent(top, TrampolineActivity::class.java)) }
            }
            recorder.awaitOrFail("transition to B again") { it.transitionsTo(bName).size == 2 }
            recorder.settle(500)

            // Rotation.
            val before = recorder.all.size
            automation.setRotation(UiAutomation.ROTATION_FREEZE_90)
            recorder.awaitOrFail("recreated after rotation", 10_000) { e ->
                e.drop(before).count { it is LifecycleEvent.FirstFrameDrawn } >= 1
            }
            recorder.settle(500)
            automation.setRotation(UiAutomation.ROTATION_FREEZE_0)
            recorder.settle(1_000)
            automation.setRotation(UiAutomation.ROTATION_UNFREEZE)

            // Back to the previous screen.
            TestActivity.current()!!.let { top -> top.runOnUiThread { top.finish() } }
            recorder.settle(1_000)

            // Home and back.
            val mark = recorder.all.size
            automation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            recorder.awaitOrFail("background", 15_000) { e -> e.drop(mark).any { it is LifecycleEvent.AppBackgrounded } }
            val context = instrumentation.targetContext
            context.startActivity(
                Intent(context, ActivityA::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
            )
            recorder.awaitOrFail("foreground again", 15_000) { e -> e.drop(mark).any { it is LifecycleEvent.AppForegrounded } }
            recorder.settle(1_000)
        }
        Log.i("TraceChain", "DONE")
    }

    /**
     * With no trace session the planner must be a few reads: no allocation. The platform's own
     * `Trace.isEnabled` is the only cost, measured here against an empty loop.
     */
    @Test
    fun disabledTracingAllocatesNothing() {
        // Below API 29 androidx.tracing checks the flag through reflection, which allocates.
        assumeTrue("Trace.isEnabled is allocation-free only on API 29+", android.os.Build.VERSION.SDK_INT >= 29)
        assumeFalse("a trace session is recording", AndroidTraceSink.isEnabled)
        val planner = TracePlanner(AndroidTraceSink, System::nanoTime)
        val callbacks = TraceCallback.values()
        fun oneActivityLifecycle(id: Long) {
            planner.callbackBegin(callbacks[0], "p.ActivityA")
            planner.onCreating(id, "p.ActivityA", false, false)
            planner.callbackEnd(callbacks[0])
            planner.onStarted(id)
            planner.onResumed(id)
            planner.onPaused(id, false)
            planner.onFirstFrame(id)
            planner.onStopped(id, false)
            planner.onDestroyed(id, false)
        }
        repeat(20_000) { oneActivityLifecycle(it.toLong()) }

        val iterations = 2_000_000
        System.gc()
        val allocBefore = Debug.getRuntimeStat("art.gc.bytes-allocated").toLong()
        val start = System.nanoTime()
        for (i in 0 until iterations) oneActivityLifecycle(i.toLong())
        val tracedNanos = System.nanoTime() - start
        val allocated = Debug.getRuntimeStat("art.gc.bytes-allocated").toLong() - allocBefore

        var sink = 0L
        val baseStart = System.nanoTime()
        for (i in 0 until iterations) sink += i
        val baseNanos = System.nanoTime() - baseStart

        Log.i(
            "TraceCost",
            "disabled: ${tracedNanos / iterations} ns per 9 hooks (${tracedNanos / iterations / 9} ns each), " +
                "empty loop ${baseNanos / iterations} ns, allocated $allocated bytes over $iterations lifecycles ($sink)",
        )
        // Any per call allocation would be at least 16 bytes times 18 million calls.
        assertTrue("allocated $allocated bytes", allocated < 1_000_000)
    }
}
