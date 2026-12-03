package io.github.santimattius.app.lifecycle.core.engine

import io.github.santimattius.app.lifecycle.core.ActivityState
import io.github.santimattius.app.lifecycle.core.IntentSource
import io.github.santimattius.app.lifecycle.core.LifecycleEvent.ActivityLaunchRequested
import io.github.santimattius.app.lifecycle.core.LifecycleEvent.ActivityStateChanged
import io.github.santimattius.app.lifecycle.core.LifecycleEvent.AppBackgrounded
import io.github.santimattius.app.lifecycle.core.LifecycleEvent.AppForegrounded
import io.github.santimattius.app.lifecycle.core.LifecycleEvent.AppStarted
import io.github.santimattius.app.lifecycle.core.LifecycleEvent.FirstFrameDrawn
import io.github.santimattius.app.lifecycle.core.LifecycleEvent.IntentReceived
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LifecycleEngineTest {

    private val scenario = EngineScenario(processStartNanos = 100)

    @Test
    fun `every callback is reported as a state change`() = with(scenario) {
        create(110, 1)
        start(111, 1)
        resume(112, 1)
        pause(113, 1)
        stop(114, 1)
        destroy(115, 1)

        val changes = all<ActivityStateChanged>()
        assertEquals(ActivityState.entries.toList(), changes.map { it.state })
        assertEquals((110L..115L).toList(), changes.map { it.timestampNanos })
        assertEquals(ref(1), changes.first().activity)
    }

    @Test
    fun `callback duration is forwarded`() = with(scenario) {
        send(Signal.ActivityCreated(110, creation(1), callbackDurationNanos = 7))
        send(Signal.ActivityStarted(111, 1, callbackDurationNanos = 8))

        assertEquals(listOf(7L, 8L), all<ActivityStateChanged>().map { it.callbackDurationNanos })
    }

    @Test
    fun `signals of unknown activities are ignored`() = with(scenario) {
        start(111, 9)
        stop(112, 9)
        destroy(113, 9)
        frame(114, 9)
        newIntent(115, 9, intent(null))

        assertTrue(events.isEmpty())
    }

    @Test
    fun `app is foregrounded by the first started activity and backgrounded by the last stop`() =
        with(scenario) {
            show(110, 1)
            pause(120, 1)
            show(121, 2)
            stop(130, 1)
            pause(140, 2)
            stop(141, 2)

            assertEquals(listOf(111L), all<AppForegrounded>().map { it.timestampNanos })
            assertEquals(listOf(141L), all<AppBackgrounded>().map { it.timestampNanos })
        }

    @Test
    fun `returning to the app foregrounds it again`() = with(scenario) {
        show(110, 1)
        pause(120, 1)
        stop(121, 1)
        start(130, 1)

        assertEquals(listOf(111L, 130L), all<AppForegrounded>().map { it.timestampNanos })
    }

    @Test
    fun `a configuration change emits neither background nor foreground`() = with(scenario) {
        show(110, 1)
        pause(120, 1)
        stop(121, 1, changing = true)
        destroy(122, 1, changing = true)
        create(123, 2, recreated = true)
        start(124, 2)

        assertEquals(1, all<AppForegrounded>().size)
        assertTrue(all<AppBackgrounded>().isEmpty())
    }

    @Test
    fun `destroying a started activity backgrounds the app`() = with(scenario) {
        show(110, 1)
        destroy(120, 1)

        assertEquals(listOf(120L), all<AppBackgrounded>().map { it.timestampNanos })
    }

    @Test
    fun `first frame is reported once with the time since creation`() = with(scenario) {
        preCreate(110, 1)
        create(112, 1)
        frame(150, 1)
        frame(160, 1)

        val frames = all<FirstFrameDrawn>()
        assertEquals(listOf(FirstFrameDrawn(150, ref(1), 40)), frames)
    }

    @Test
    fun `cold start is measured from process start to the first frame only once`() =
        with(scenario) {
            show(110, 1)
            show(120, 2)

            assertEquals(listOf(AppStarted(113, 13, ref(1))), all<AppStarted>())
        }

    @Test
    fun `no cold start when the process started in background`() = with(scenario) {
        send(Signal.ProcessStartedInBackground(101))
        show(5_000, 1)

        assertTrue(all<AppStarted>().isEmpty())
    }

    @Test
    fun `cold start skips a trampoline that never draws`() = with(scenario) {
        create(110, 1)
        show(120, 2)

        assertEquals(listOf(AppStarted(123, 23, ref(2))), all<AppStarted>())
    }

    @Test
    fun `cold start skips a declared trampoline even if it draws`() = with(scenario) {
        create(110, 1, declared = true)
        frame(111, 1)
        show(120, 2)

        assertEquals(listOf(AppStarted(123, 23, ref(2))), all<AppStarted>())
    }

    @Test
    fun `the creation intent is reported`() = with(scenario) {
        val intent = intent("Screen1")
        create(110, 1, intent = intent)

        assertEquals(
            listOf(IntentReceived(110, ref(1), intent, IntentSource.CREATE)),
            all<IntentReceived>(),
        )
    }

    @Test
    fun `a new intent is reported`() = with(scenario) {
        val intent = intent("Screen1")
        create(110, 1)
        newIntent(120, 1, intent)

        assertEquals(
            listOf(IntentReceived(120, ref(1), intent, IntentSource.NEW_INTENT)),
            all<IntentReceived>(),
        )
    }

    @Test
    fun `pre create followed by create yields a single created state`() = with(scenario) {
        preCreate(110, 1)
        create(112, 1)

        assertEquals(listOf(ActivityState.CREATED), all<ActivityStateChanged>().map { it.state })
        assertEquals(1, engine.trackedActivityCount)
    }

    @Test
    fun `a launch request is reported`() = with(scenario) {
        launch(110, caller = null, target = "Screen2")

        assertEquals(
            listOf(
                ActivityLaunchRequested(110, "Caller", "open", intent("Screen2"), "main", 3),
            ),
            all<ActivityLaunchRequested>(),
        )
    }

    @Test
    fun `destroyed activities are not tracked anymore`() = with(scenario) {
        repeat(50) {
            val id = it.toLong()
            show(id * 10, id)
            pause(id * 10 + 4, id)
            stop(id * 10 + 5, id)
            destroy(id * 10 + 6, id)
        }

        assertEquals(0, engine.trackedActivityCount)
    }

    @Test
    fun `no cold start when the app was backgrounded before the first frame`() = with(scenario) {
        create(110, 1)
        start(111, 1)
        stop(112, 1)
        start(9_000, 1)
        frame(9_001, 1)

        assertTrue(all<AppStarted>().isEmpty())
    }

    @Test
    fun `no cold start for a later activity after the first one left without drawing`() =
        with(scenario) {
            create(110, 1)
            start(111, 1)
            destroy(112, 1)
            show(9_000, 2)

            assertTrue(all<AppStarted>().isEmpty())
        }

    @Test
    fun `rotation before the first frame keeps the cold start`() = with(scenario) {
        create(110, 1)
        start(111, 1)
        stop(112, 1, changing = true)
        destroy(113, 1, changing = true)
        create(114, 2, recreated = true)
        start(115, 2)
        frame(120, 2)

        assertEquals(listOf(AppStarted(120, 20, ref(2))), all<AppStarted>())
    }
}
