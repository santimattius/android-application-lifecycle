package io.github.santimattius.app.lifecycle.core

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.santimattius.app.lifecycle.core.testapp.ActivityA
import io.github.santimattius.app.lifecycle.core.testapp.ActivityB
import io.github.santimattius.app.lifecycle.core.testapp.BackgroundReceiver
import io.github.santimattius.app.lifecycle.core.testapp.TestActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Calls the `PendingIntent.send` hooks directly, as the rewritten bytecode will. Only activity
 * pending intents on API 31+ are reported; elsewhere the send happens untouched.
 */
@RunWith(AndroidJUnit4::class)
class PendingIntentLaunchHooksDeviceTest {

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
    fun activityPendingIntentIsReportedWithTheFillInSnapshotOnApi31AndNewer() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
        ActivityScenario.launch(ActivityA::class.java).use { scenario ->
            awaitFirstFrame(aName)
            scenario.onActivity {
                val pending = PendingIntent.getActivity(
                    it, 0, Intent(it, ActivityB::class.java), PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                send(pending, it, 0, Intent("fill.in.ACTION"), "com.example.Caller", "openB")
            }
            recorder.awaitOrFail("transition to B") { it.transitionTo(bName) != null }
            recorder.settle()

            val launch = recorder.all.launches().single()
            assertEquals("com.example.Caller", launch.callerClassName)
            assertEquals("openB", launch.callerMethodName)
            assertEquals("fill.in.ACTION", launch.intent.action)
            assertNull(launch.intent.componentClassName)
            assertEquals("main", launch.threadName)
            assertTrue(launch.callDurationNanos >= 0)
            val transition = recorder.all.transitionTo(bName)!!
            assertEquals(OriginSource.INSTRUMENTED, transition.originSource)
            assertEquals(aName, transition.origin?.className)
        }
    }

    @Test
    fun noArgumentActivitySendIsReportedWithAnEmptySnapshot() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
        ActivityScenario.launch(ActivityA::class.java).use { scenario ->
            awaitFirstFrame(aName)
            scenario.onActivity {
                val pending = PendingIntent.getActivity(
                    it, 1, Intent(it, ActivityB::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                send(pending, "com.example.Caller", "openB")
            }
            recorder.awaitOrFail("transition to B") { it.transitionTo(bName) != null }
            recorder.settle()

            val launch = recorder.all.launches().single()
            assertNull(launch.intent.action)
            assertNull(launch.intent.componentClassName)
            assertEquals("openB", launch.callerMethodName)
        }
    }

    @Test
    fun broadcastPendingIntentIsNotReported() {
        ActivityScenario.launch(ActivityA::class.java).use { scenario ->
            awaitFirstFrame(aName)
            scenario.onActivity {
                val pending = PendingIntent.getBroadcast(
                    it, 2, Intent(it, BackgroundReceiver::class.java), PendingIntent.FLAG_IMMUTABLE,
                )
                send(pending, it, 0, null, "com.example.Caller", "ping")
            }
            recorder.settle()
            assertTrue(recorder.all.launches().isEmpty())
        }
    }

    @Test
    fun activityPendingIntentBelowApi31StillLaunchesButIsNotReported() {
        assumeTrue(Build.VERSION.SDK_INT < Build.VERSION_CODES.S)
        ActivityScenario.launch(ActivityA::class.java).use { scenario ->
            awaitFirstFrame(aName)
            scenario.onActivity {
                val pending = PendingIntent.getActivity(it, 3, Intent(it, ActivityB::class.java), 0)
                send(pending, "com.example.Caller", "openB")
            }
            recorder.awaitOrFail("transition to B") { it.transitionTo(bName) != null }
            recorder.settle()
            assertTrue(recorder.all.launches().isEmpty())
        }
    }
}
