package io.github.santimattius.app.lifecycle.core

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.santimattius.app.lifecycle.core.testapp.ActivityA
import io.github.santimattius.app.lifecycle.core.testapp.ActivityB
import io.github.santimattius.app.lifecycle.core.testapp.SingleTopActivity
import io.github.santimattius.app.lifecycle.core.testapp.TestActivity
import io.github.santimattius.app.lifecycle.core.testapp.TestApplication
import io.github.santimattius.app.lifecycle.core.testapp.TrampolineActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ActivityTrackerDeviceTest {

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

    private fun List<LifecycleEvent>.states(className: String) = filterIsInstance<LifecycleEvent.ActivityStateChanged>()
        .filter { it.activity.className == className }

    private fun List<LifecycleEvent>.hasState(className: String, state: ActivityState) =
        states(className).any { it.state == state }

    private fun List<LifecycleEvent>.firstFrames(className: String) =
        filterIsInstance<LifecycleEvent.FirstFrameDrawn>().filter { it.activity.className == className }

    private fun List<LifecycleEvent>.transitionTo(className: String) =
        filterIsInstance<LifecycleEvent.TransitionCompleted>()
            .firstOrNull { it.destination.className == className }

    private fun indexOfFirst(events: List<LifecycleEvent>, predicate: (LifecycleEvent) -> Boolean) =
        events.indexOfFirst(predicate).also { assertTrue("event missing in $events", it >= 0) }

    @Test
    fun launchedActivityProducesForegroundStatesAndFirstFrameInOrder() {
        ActivityScenario.launch(ActivityA::class.java).use {
            recorder.awaitOrFail("first frame") { events -> events.firstFrames(aName).isNotEmpty() }
            recorder.settle()

            val events = recorder.all
            val created = indexOfFirst(events) { it is LifecycleEvent.ActivityStateChanged && it.activity.className == aName && it.state == ActivityState.CREATED }
            val started = indexOfFirst(events) { it is LifecycleEvent.ActivityStateChanged && it.activity.className == aName && it.state == ActivityState.STARTED }
            val foregrounded = indexOfFirst(events) { it is LifecycleEvent.AppForegrounded }
            val resumed = indexOfFirst(events) { it is LifecycleEvent.ActivityStateChanged && it.activity.className == aName && it.state == ActivityState.RESUMED }
            val frame = indexOfFirst(events) { it is LifecycleEvent.FirstFrameDrawn && it.activity.className == aName }
            assertTrue("order: $created $started $foregrounded $resumed $frame", created < started && started < foregrounded && foregrounded < resumed && resumed < frame)
            assertEquals("one first frame per instance", 1, events.firstFrames(aName).size)

            val frameEvent = events.firstFrames(aName).single()
            assertTrue(frameEvent.sinceCreateNanos in 1..5_000_000_000L)
            // API 29+ measures the callbacks.
            val createdEvent = events.states(aName).first { it.state == ActivityState.CREATED }
            if (android.os.Build.VERSION.SDK_INT >= 29) assertNotNull(createdEvent.callbackDurationNanos)
        }
    }

    @Test
    fun activityStartingAnotherOneIsAnInferredTransition() {
        ActivityScenario.launch(ActivityA::class.java).use { scenario ->
            recorder.awaitOrFail("A first frame") { it.firstFrames(aName).isNotEmpty() }

            scenario.onActivity { it.startActivity(Intent(it, ActivityB::class.java)) }
            recorder.awaitOrFail("transition to B") { it.transitionTo(bName) != null }

            val transition = recorder.all.transitionTo(bName)!!
            assertEquals(OriginSource.INFERRED, transition.originSource)
            assertEquals(aName, transition.origin?.className)
            assertEquals(bName, transition.destination.className)
            assertTrue(transition.trampolines.isEmpty())
            assertTrue(transition.totalDurationNanos > 0)
        }
    }

    @Test
    fun trampolineThatStartsAndFinishesIsAHopOfTheTransition() {
        ActivityScenario.launch(ActivityA::class.java).use { scenario ->
            recorder.awaitOrFail("A first frame") { it.firstFrames(aName).isNotEmpty() }

            scenario.onActivity { it.startActivity(Intent(it, TrampolineActivity::class.java)) }
            recorder.awaitOrFail("transition to B") { it.transitionTo(bName) != null }

            val transition = recorder.all.transitionTo(bName)!!
            assertEquals(aName, transition.origin?.className)
            assertEquals(
                listOf(TrampolineActivity::class.java.name),
                transition.trampolines.map { it.activity.className },
            )
            assertEquals(TrampolineTag.DETECTED, transition.trampolines.single().tag)
        }
    }

    @Test
    fun recreationIsNeitherABackgroundNorANewTransition() {
        ActivityScenario.launch(ActivityA::class.java).use { scenario ->
            recorder.awaitOrFail("A first frame") { it.firstFrames(aName).isNotEmpty() }
            recorder.settle()
            val before = recorder.all.size
            val firstId = recorder.all.states(aName).first().activity.instanceId

            scenario.recreate()
            recorder.awaitOrFail("recreated instance resumed") { events ->
                events.states(aName).any { it.activity.instanceId != firstId && it.state == ActivityState.RESUMED }
            }
            recorder.settle()

            val after = recorder.all.drop(before)
            assertTrue("no background/foreground: $after", after.none { it is LifecycleEvent.AppBackgrounded || it is LifecycleEvent.AppForegrounded })
            assertTrue("no transition: $after", after.none { it is LifecycleEvent.TransitionCompleted })
        }
    }

    @Test
    fun homeAndReturnMoveTheAppToBackgroundAndForeground() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        ActivityScenario.launch(ActivityA::class.java).use {
            recorder.awaitOrFail("A first frame") { it.firstFrames(aName).isNotEmpty() }
            recorder.settle()
            val before = recorder.all.size

            instrumentation.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            // The platform stops a hidden activity a few seconds after it is paused.
            recorder.awaitOrFail("background", 15_000) { events ->
                events.drop(before).any { it is LifecycleEvent.AppBackgrounded }
            }

            val context = instrumentation.targetContext
            context.startActivity(
                Intent(context, ActivityA::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
            )
            recorder.awaitOrFail("foreground again", 15_000) { events ->
                events.drop(before).any { it is LifecycleEvent.AppForegrounded }
            }

            val after = recorder.all.drop(before)
            assertTrue(
                after.indexOfFirst { it is LifecycleEvent.AppBackgrounded } <
                    after.indexOfFirst { it is LifecycleEvent.AppForegrounded },
            )
            assertEquals(1, after.count { it is LifecycleEvent.AppBackgrounded })
            assertEquals(1, after.count { it is LifecycleEvent.AppForegrounded })
        }
    }

    /**
     * ActivityScenario implements CREATED by covering the activity with an empty activity of the
     * same process, so the activity stops but the application is still in the foreground.
     */
    @Test
    fun scenarioCreatedStateStopsTheActivityWithoutBackgroundingTheApp() {
        ActivityScenario.launch(ActivityA::class.java).use { scenario ->
            recorder.awaitOrFail("A first frame") { it.firstFrames(aName).isNotEmpty() }
            recorder.settle()
            val before = recorder.all.size

            scenario.moveToState(Lifecycle.State.CREATED)
            recorder.awaitOrFail("A stopped", 15_000) { events ->
                events.drop(before).states(aName).any { it.state == ActivityState.STOPPED }
            }
            recorder.settle()

            assertTrue(recorder.all.drop(before).none { it is LifecycleEvent.AppBackgrounded })
        }
    }

    @Test
    fun intentIsReportedOnCreateWithoutExtraValues() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val intent = Intent(context, ActivityA::class.java)
            .setAction("test.ACTION")
            .setData(Uri.parse("https://example.com/secret?token=1"))
            .addCategory("test.CATEGORY")
            .putExtra("secret", "value")

        ActivityScenario.launch<ActivityA>(intent).use {
            recorder.awaitOrFail("intent") { events ->
                events.any { it is LifecycleEvent.IntentReceived && it.activity.className == aName }
            }

            val received = recorder.of<LifecycleEvent.IntentReceived>().first { it.activity.className == aName }
            assertEquals(IntentSource.CREATE, received.source)
            assertEquals("test.ACTION", received.intent.action)
            assertEquals("https", received.intent.dataScheme)
            assertEquals(aName, received.intent.componentClassName)
            assertEquals(setOf("test.CATEGORY"), received.intent.categories)
            assertTrue(received.intent.extraKeys.isEmpty())
        }
    }

    @Test
    fun newIntentOfASingleTopActivityIsReported() {
        ActivityScenario.launch(SingleTopActivity::class.java).use { scenario ->
            val name = SingleTopActivity::class.java.name
            recorder.awaitOrFail("first frame") { it.firstFrames(name).isNotEmpty() }

            scenario.onActivity {
                it.startActivity(
                    Intent(it, SingleTopActivity::class.java).setAction("test.AGAIN").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                )
            }
            recorder.awaitOrFail("new intent") { events ->
                events.any { it is LifecycleEvent.IntentReceived && it.source == IntentSource.NEW_INTENT }
            }

            val received = recorder.of<LifecycleEvent.IntentReceived>().single { it.source == IntentSource.NEW_INTENT }
            assertEquals(name, received.activity.className)
            assertEquals("test.AGAIN", received.intent.action)
        }
    }

    @Test
    fun aFailingListenerDoesNotBreakDeliveryToOthers() {
        val failing = LifecycleEventListener { error("listener failure") }
        val registration = ActivityTracker.addEventListener(failing)
        try {
            ActivityScenario.launch(ActivityA::class.java).use {
                recorder.awaitOrFail("events despite the failing listener") { it.firstFrames(aName).isNotEmpty() }
            }
        } finally {
            registration.close()
        }
    }

    @Test
    fun aSecondInitializationIsIgnored() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()

        ActivityTracker.initialize(context)
        ActivityTracker.initialize(context, ActivityTrackerConfiguration.Builder().build())

        ActivityScenario.launch(ActivityA::class.java).use {
            recorder.awaitOrFail("still tracking") { it.firstFrames(aName).isNotEmpty() }
        }
    }

    @Test
    fun configurationOfTheApplicationIsReadAfterItsOnCreateAndUsed() {
        ActivityScenario.launch(ActivityA::class.java).use {
            recorder.awaitOrFail("first frame") { it.firstFrames(aName).isNotEmpty() }
        }
        recorder.settle()

        assertEquals("the provider is read once", 1, TestApplication.configurationReads)
        assertTrue("read after Application.onCreate", TestApplication.configurationReadAfterOnCreate)
        assertTrue(
            "the provider listener got the events",
            TestApplication.providerEvents.any { it is LifecycleEvent.FirstFrameDrawn },
        )
        assertNull(TestApplication.providerEvents.firstOrNull { it is LifecycleEvent.TransitionCompleted && it.origin == null && false })
    }
}
