package io.github.santimattius.app.lifecycle.core

import android.content.Intent
import androidx.fragment.app.Fragment
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.santimattius.app.lifecycle.core.testapp.ActivityB
import io.github.santimattius.app.lifecycle.core.testapp.FragmentHostActivity
import io.github.santimattius.app.lifecycle.core.testapp.TestActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Calls the androidx Fragment launch hooks directly, as the rewritten bytecode will. */
@RunWith(AndroidJUnit4::class)
class FragmentLaunchHooksDeviceTest {

    private lateinit var recorder: Recorder

    private val hostName = FragmentHostActivity::class.java.name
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
    fun fragmentStartActivityReportsTheLaunchAndLinksTheTransition() {
        ActivityScenario.launch(FragmentHostActivity::class.java).use { scenario ->
            awaitFirstFrame(hostName)
            scenario.onActivity {
                val fragment = Fragment()
                it.supportFragmentManager.beginTransaction().add(fragment, "f").commitNow()
                startActivity(fragment, Intent(it, ActivityB::class.java), "com.example.FragCaller", "openB")
            }
            recorder.awaitOrFail("transition to B") { it.transitionTo(bName) != null }

            val launch = recorder.all.launches().single()
            assertEquals("com.example.FragCaller", launch.callerClassName)
            assertEquals("openB", launch.callerMethodName)
            assertEquals(bName, launch.intent.componentClassName)
            assertEquals("main", launch.threadName)
            assertTrue(launch.callDurationNanos >= 0)

            val transition = recorder.all.transitionTo(bName)!!
            assertEquals(OriginSource.INSTRUMENTED, transition.originSource)
            assertEquals(hostName, transition.origin?.className)
        }
    }

    @Test
    fun unattachedFragmentThrowsAndNothingIsReported() {
        ActivityScenario.launch(FragmentHostActivity::class.java).use { scenario ->
            awaitFirstFrame(hostName)
            var thrown: Throwable? = null
            scenario.onActivity {
                try {
                    startActivity(Fragment(), Intent(it, ActivityB::class.java), "Frag", "detached")
                    fail("expected IllegalStateException")
                } catch (error: IllegalStateException) {
                    thrown = error
                }
            }
            assertNotNull(thrown)
            recorder.settle()
            assertTrue(recorder.all.launches().isEmpty())
            assertEquals(null, recorder.all.transitionTo(bName))
        }
    }
}
