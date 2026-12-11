@file:Suppress("DEPRECATION")

package io.github.santimattius.app.lifecycle.core

import android.app.Fragment
import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.santimattius.app.lifecycle.core.testapp.ActivityB
import io.github.santimattius.app.lifecycle.core.testapp.FrameworkFragmentHostActivity
import io.github.santimattius.app.lifecycle.core.testapp.GroupHostActivity
import io.github.santimattius.app.lifecycle.core.testapp.TestActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Calls the `startActivityFromChild`, `startActivityFromFragment` and framework `android.app.Fragment`
 * launch hooks directly, as the rewritten bytecode will.
 */
@RunWith(AndroidJUnit4::class)
class LegacyLaunchHooksDeviceTest {

    private lateinit var recorder: Recorder

    private val frameworkHostName = FrameworkFragmentHostActivity::class.java.name
    private val groupHostName = GroupHostActivity::class.java.name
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

    private fun assertReportedAndLinked(caller: String, method: String, originName: String) {
        recorder.awaitOrFail("transition to B") { it.transitionTo(bName) != null }
        val launch = recorder.all.launches().single()
        assertEquals(caller, launch.callerClassName)
        assertEquals(method, launch.callerMethodName)
        assertEquals(bName, launch.intent.componentClassName)
        assertEquals("main", launch.threadName)
        assertTrue(launch.callDurationNanos >= 0)
        val transition = recorder.all.transitionTo(bName)!!
        assertEquals(OriginSource.INSTRUMENTED, transition.originSource)
        assertEquals(originName, transition.origin?.className)
    }

    @Test
    fun startActivityFromChildReportsTheLaunchAndLinksTheTransition() {
        ActivityScenario.launch(GroupHostActivity::class.java).use { scenario ->
            awaitFirstFrame(groupHostName)
            scenario.onActivity {
                startActivityFromChild(it, it, Intent(it, ActivityB::class.java), -1, "com.example.Child", "openB")
            }
            assertReportedAndLinked("com.example.Child", "openB", groupHostName)
        }
    }

    @Test
    fun startActivityFromFragmentReportsTheLaunchAndLinksTheTransition() {
        ActivityScenario.launch(FrameworkFragmentHostActivity::class.java).use { scenario ->
            awaitFirstFrame(frameworkHostName)
            scenario.onActivity {
                val fragment = Fragment()
                it.fragmentManager.beginTransaction().add(fragment, "f").commitNow()
                startActivityFromFragment(it, fragment, Intent(it, ActivityB::class.java), -1, "com.example.Host", "openB")
            }
            assertReportedAndLinked("com.example.Host", "openB", frameworkHostName)
        }
    }

    @Test
    fun frameworkFragmentStartActivityReportsTheLaunchAndLinksTheTransition() {
        ActivityScenario.launch(FrameworkFragmentHostActivity::class.java).use { scenario ->
            awaitFirstFrame(frameworkHostName)
            scenario.onActivity {
                val fragment = Fragment()
                it.fragmentManager.beginTransaction().add(fragment, "f").commitNow()
                startActivity(fragment, Intent(it, ActivityB::class.java), "com.example.LegacyFrag", "openB")
            }
            assertReportedAndLinked("com.example.LegacyFrag", "openB", frameworkHostName)
        }
    }

    @Test
    fun unattachedFrameworkFragmentThrowsAndNothingIsReported() {
        ActivityScenario.launch(FrameworkFragmentHostActivity::class.java).use { scenario ->
            awaitFirstFrame(frameworkHostName)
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
