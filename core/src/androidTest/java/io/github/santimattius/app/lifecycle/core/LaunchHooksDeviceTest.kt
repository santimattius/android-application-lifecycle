package io.github.santimattius.app.lifecycle.core

import android.content.ComponentName
import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.santimattius.app.lifecycle.core.capture.IntentSnapshots
import io.github.santimattius.app.lifecycle.core.testapp.ActivityA
import io.github.santimattius.app.lifecycle.core.testapp.ActivityB
import io.github.santimattius.app.lifecycle.core.testapp.SingleTopActivity
import io.github.santimattius.app.lifecycle.core.testapp.TestActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Calls the launch hooks directly, as the rewritten bytecode will. */
@RunWith(AndroidJUnit4::class)
class LaunchHooksDeviceTest {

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

    private fun List<LifecycleEvent>.launches() = filterIsInstance<LifecycleEvent.ActivityLaunchRequested>()

    private fun List<LifecycleEvent>.transitionTo(className: String) =
        filterIsInstance<LifecycleEvent.TransitionCompleted>()
            .firstOrNull { it.destination.className == className }

    private fun awaitFirstFrame(className: String) =
        recorder.awaitOrFail("first frame of $className") { events ->
            events.filterIsInstance<LifecycleEvent.FirstFrameDrawn>().any { it.activity.className == className }
        }

    @Test
    fun hookFromTheMainThreadReportsTheLaunchAndLinksTheTransition() {
        ActivityScenario.launch(ActivityA::class.java).use { scenario ->
            awaitFirstFrame(aName)

            scenario.onActivity {
                startActivity(it, Intent(it, ActivityB::class.java), "com.example.Caller", "openB")
            }
            recorder.awaitOrFail("transition to B") { it.transitionTo(bName) != null }

            val launch = recorder.all.launches().single()
            assertEquals("com.example.Caller", launch.callerClassName)
            assertEquals("openB", launch.callerMethodName)
            assertEquals(bName, launch.intent.componentClassName)
            assertEquals("main", launch.threadName)
            assertTrue(launch.callDurationNanos >= 0)

            val transition = recorder.all.transitionTo(bName)!!
            assertEquals(OriginSource.INSTRUMENTED, transition.originSource)
            assertEquals(aName, transition.origin?.className)
        }
    }

    @Test
    fun hookFromABackgroundThreadIsReportedBeforeTheNewActivityIsCreated() {
        ActivityScenario.launch(ActivityA::class.java).use { scenario ->
            awaitFirstFrame(aName)
            lateinit var activity: TestActivity
            scenario.onActivity { activity = it }

            val worker = Thread({
                startActivity(activity, Intent(activity, ActivityB::class.java), "Bg", "fromWorker")
            }, "launch-worker")
            worker.start()
            worker.join()

            recorder.awaitOrFail("transition to B") { it.transitionTo(bName) != null }
            val events = recorder.all
            val launch = events.launches().single()
            assertEquals("launch-worker", launch.threadName)
            assertEquals("Bg", launch.callerClassName)
            assertEquals(-1L, launch.callDurationNanos)
            // The race: the report must be queued before the system creates the destination.
            val launchIndex = events.indexOf(launch)
            val createdIndex = events.indexOfFirst {
                it is LifecycleEvent.ActivityStateChanged && it.activity.className == bName &&
                    it.state == ActivityState.CREATED
            }
            assertTrue("launch $launchIndex before creation $createdIndex", launchIndex in 0 until createdIndex)
            // Off the main thread there is no caller id, so the origin is inferred, not lost.
            assertEquals(aName, events.transitionTo(bName)!!.origin?.className)
        }
    }

    @Test
    fun nestedHookCallsReportOnce() {
        ActivityScenario.launch(ActivityA::class.java).use { scenario ->
            awaitFirstFrame(aName)

            scenario.onActivity { activity ->
                val outer = Intent(activity, ActivityB::class.java)
                // A wrapper that is itself instrumented and calls another instrumented call.
                io.github.santimattius.app.lifecycle.core.launch.LaunchRuntime.reporter.track(
                    "Wrapper", "outer", { null }, { listOf(IntentSnapshots.of(outer)!!) },
                ) {
                    startActivity(activity, outer, "Inner", "inner")
                }
            }
            recorder.awaitOrFail("B shown") { it.transitionTo(bName) != null }
            recorder.settle()

            // Only the outermost call reports: the wrapper, not the inner hook.
            assertEquals(listOf("Wrapper"), recorder.all.launches().map { it.callerClassName })
        }
    }

    @Test
    fun startActivitiesReportsOneLaunchPerIntentInOrder() {
        ActivityScenario.launch(ActivityA::class.java).use { scenario ->
            awaitFirstFrame(aName)

            scenario.onActivity {
                startActivities(
                    it,
                    arrayOf(Intent(it, SingleTopActivity::class.java), Intent(it, ActivityB::class.java)),
                    "Caller", "both",
                )
            }
            recorder.awaitOrFail("two launches") { it.launches().size >= 2 }

            assertEquals(
                listOf(SingleTopActivity::class.java.name, bName),
                recorder.all.launches().map { it.intent.componentClassName },
            )
        }
    }

    @Test
    fun booleanResultOfTheOriginalCallIsReturnedUnchanged() {
        ActivityScenario.launch(ActivityA::class.java).use { scenario ->
            awaitFirstFrame(aName)
            var result: Boolean? = null
            scenario.onActivity {
                // No activity matches the action, so there is no next matching activity: false.
                result = startNextMatchingActivity(it, Intent("no.such.action"), "C", "m")
            }
            assertEquals(false, result)
            recorder.settle()
            assertTrue("a launch that did not start is not reported", recorder.all.launches().isEmpty())

            // A later, unrelated screen is not linked to the failed launch.
            scenario.onActivity { it.startActivity(Intent(it, ActivityB::class.java)) }
            recorder.awaitOrFail("transition to B") { it.transitionTo(bName) != null }
            assertEquals(OriginSource.INFERRED, recorder.all.transitionTo(bName)!!.originSource)
        }
    }

    @Test
    fun falseFromABackgroundThreadDoesNotLinkALaterScreen() {
        ActivityScenario.launch(ActivityA::class.java).use { scenario ->
            awaitFirstFrame(aName)
            lateinit var activity: TestActivity
            scenario.onActivity { activity = it }
            var result: Boolean? = null

            val worker = Thread({
                result = startNextMatchingActivity(activity, Intent("no.such.action"), "Bg", "m")
            }, "launch-worker")
            worker.start()
            worker.join()
            assertEquals(false, result)
            recorder.settle()

            scenario.onActivity { it.startActivity(Intent(it, ActivityB::class.java)) }
            recorder.awaitOrFail("transition to B") { it.transitionTo(bName) != null }
            assertEquals(OriginSource.INFERRED, recorder.all.transitionTo(bName)!!.originSource)
        }
    }

    @Test
    fun launchThatThrowsPropagatesTheSameExceptionAndIsNotReported() {
        ActivityScenario.launch(ActivityA::class.java).use { scenario ->
            awaitFirstFrame(aName)
            var thrown: Throwable? = null
            scenario.onActivity {
                val missing = Intent().setComponent(ComponentName(it.packageName, "does.not.Exist"))
                try {
                    startActivity(it, missing, "C", "m")
                    fail("expected ActivityNotFoundException")
                } catch (error: android.content.ActivityNotFoundException) {
                    thrown = error
                }
            }
            assertNotNull(thrown)
            recorder.settle()
            assertTrue(recorder.all.launches().isEmpty())

            // The guard was released: the next launch reports.
            scenario.onActivity { startActivity(it, Intent(it, ActivityB::class.java), "C", "ok") }
            recorder.awaitOrFail("launch request") { it.launches().isNotEmpty() }
        }
    }

    @Test
    fun activityWrappedInAContextWrapperIsResolved() {
        ActivityScenario.launch(ActivityA::class.java).use { scenario ->
            awaitFirstFrame(aName)

            scenario.onActivity {
                val wrapped = android.content.ContextWrapper(android.content.ContextWrapper(it))
                startActivity(wrapped, Intent(it, ActivityB::class.java), "W", "wrapped")
            }
            recorder.awaitOrFail("transition to B") { it.transitionTo(bName) != null }
            assertEquals(OriginSource.INSTRUMENTED, recorder.all.transitionTo(bName)!!.originSource)
        }
    }
}
