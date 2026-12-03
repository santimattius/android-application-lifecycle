package io.github.santimattius.app.lifecycle.core

import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.santimattius.app.lifecycle.core.testapp.ActivityA
import io.github.santimattius.app.lifecycle.core.testapp.ActivityB
import io.github.santimattius.app.lifecycle.core.testapp.TestActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The task id is read off the main thread and reaches the events. */
@RunWith(AndroidJUnit4::class)
class TaskIdDeviceTest {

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

    private fun List<LifecycleEvent>.states(className: String) =
        filterIsInstance<LifecycleEvent.ActivityStateChanged>().filter { it.activity.className == className }

    private fun List<LifecycleEvent>.transitionTo(className: String) =
        filterIsInstance<LifecycleEvent.TransitionCompleted>().firstOrNull { it.destination.className == className }

    @Test
    fun launchedActivityReportsARealTaskId() {
        ActivityScenario.launch(ActivityA::class.java).use {
            recorder.awaitOrFail("A resumed") { events ->
                events.states(aName).any { it.state == ActivityState.RESUMED }
            }

            val ids = recorder.all.states(aName).map { it.activity.taskId }.toSet()
            assertEquals("one task id for every state: $ids", 1, ids.size)
            assertTrue("real task id: $ids", ids.single() > 0)
        }
    }

    @Test
    fun activitiesOfTheSameTaskShareTheTaskIdAndTheTransitionCarriesIt() {
        ActivityScenario.launch(ActivityA::class.java).use { scenario ->
            recorder.awaitOrFail("A resumed") { events -> events.states(aName).any { it.state == ActivityState.RESUMED } }

            scenario.onActivity { it.startActivity(Intent(it, ActivityB::class.java)) }
            recorder.awaitOrFail("transition to B") { it.transitionTo(bName) != null }

            val taskA = recorder.all.states(aName).first().activity.taskId
            val taskB = recorder.all.states(bName).first().activity.taskId
            val transition = recorder.all.transitionTo(bName)!!
            assertTrue(taskA > 0)
            assertEquals(taskA, taskB)
            assertEquals(taskA, transition.destination.taskId)
            assertEquals(taskA, transition.origin?.taskId)
        }
    }

    @Test
    fun activityStartedInANewTaskReportsADifferentTaskId() {
        ActivityScenario.launch(ActivityA::class.java).use { scenario ->
            recorder.awaitOrFail("A resumed") { events -> events.states(aName).any { it.state == ActivityState.RESUMED } }

            scenario.onActivity {
                it.startActivity(
                    Intent(it, ActivityB::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK),
                )
            }
            recorder.awaitOrFail("B resumed") { events -> events.states(bName).any { it.state == ActivityState.RESUMED } }

            val taskA = recorder.all.states(aName).first().activity.taskId
            val taskB = recorder.all.states(bName).first().activity.taskId
            assertTrue(taskA > 0 && taskB > 0)
            assertNotEquals(taskA, taskB)
        }
    }

    @Test
    fun recreatedActivityKeepsItsTaskIdWithoutAnExtraTransition() {
        ActivityScenario.launch(ActivityA::class.java).use { scenario ->
            recorder.awaitOrFail("A resumed") { events -> events.states(aName).any { it.state == ActivityState.RESUMED } }
            recorder.settle()
            val before = recorder.all.size
            val firstId = recorder.all.states(aName).first().activity.instanceId
            val firstTask = recorder.all.states(aName).first().activity.taskId

            scenario.recreate()
            recorder.awaitOrFail("recreated instance resumed") { events ->
                events.states(aName).any { it.activity.instanceId != firstId && it.state == ActivityState.RESUMED }
            }
            recorder.settle()

            val recreated = recorder.all.states(aName).filter { it.activity.instanceId != firstId }
            assertTrue(firstTask > 0)
            assertTrue("recreated: $recreated", recreated.isNotEmpty())
            assertTrue(recreated.all { it.activity.taskId == firstTask })
            assertTrue(recorder.all.drop(before).none { it is LifecycleEvent.TransitionCompleted })
        }
    }
}
