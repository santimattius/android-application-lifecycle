package io.github.santimattius.app.lifecycle.core.engine

import io.github.santimattius.app.lifecycle.core.ActivityRef
import io.github.santimattius.app.lifecycle.core.LifecycleEvent.AppBackgrounded
import io.github.santimattius.app.lifecycle.core.LifecycleEvent.AppForegrounded
import io.github.santimattius.app.lifecycle.core.LifecycleEvent.AppStarted
import io.github.santimattius.app.lifecycle.core.LifecycleEvent.TransitionCompleted
import io.github.santimattius.app.lifecycle.core.OriginSource
import io.github.santimattius.app.lifecycle.core.OriginSource.INFERRED
import io.github.santimattius.app.lifecycle.core.OriginSource.INSTRUMENTED
import io.github.santimattius.app.lifecycle.core.TrampolineHop
import io.github.santimattius.app.lifecycle.core.TrampolineTag.DECLARED
import io.github.santimattius.app.lifecycle.core.TrampolineTag.DETECTED
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TransitionTest {

    private val scenario = EngineScenario()

    /** Screen 1 is visible and its first frame is drawn. */
    private fun EngineScenario.openHome() = show(10, 1)

    private fun EngineScenario.leaveApp() {
        pause(20, 1)
        stop(21, 1)
    }

    private fun EngineScenario.completed(
        at: Long,
        origin: Long?,
        destination: Long,
        total: Long,
        source: OriginSource,
        hops: List<TrampolineHop> = emptyList(),
    ) = TransitionCompleted(at, origin?.let { ref(it) }, ref(destination), hops, total, source)

    @Test
    fun `inferred transition starts at the origin pause and ends at the first frame`() =
        with(scenario) {
            openHome()
            pause(100, 1)
            show(110, 2)

            assertEquals(listOf(completed(113, 1, 2, 13, INFERRED)), transitions())
        }

    @Test
    fun `instrumented transition starts at the launch`() = with(scenario) {
        openHome()
        launch(90, caller = 1, target = "Screen2")
        pause(100, 1)
        show(110, 2)

        assertEquals(listOf(completed(113, 1, 2, 23, INSTRUMENTED)), transitions())
    }

    @Test
    fun `instrumented origin wins over the inferred one`() = with(scenario) {
        openHome()
        show(20, 2)
        launch(90, caller = 1, target = "Screen3")
        show(110, 3)

        assertEquals(ref(1), transitions().last().origin)
    }

    @Test
    fun `launches are matched by component in FIFO order`() = with(scenario) {
        openHome()
        show(20, 2)
        launch(80, caller = 1, target = "Other")
        launch(85, caller = 2, target = "Screen3")
        launch(90, caller = 1, target = "Screen3")
        show(110, 3)

        assertEquals(completed(113, 2, 3, 28, INSTRUMENTED), transitions().last())
        assertEquals(2, engine.pendingLaunchCount)
    }

    @Test
    fun `a launch without component matches the next created activity`() = with(scenario) {
        openHome()
        launch(90, caller = 1, target = null)
        show(110, 2)

        assertEquals(listOf(completed(113, 1, 2, 23, INSTRUMENTED)), transitions())
        assertEquals(0, engine.pendingLaunchCount)
    }

    @Test
    fun `a launch with unknown caller falls back to inference`() = with(scenario) {
        openHome()
        launch(90, caller = null, target = "Screen2")
        pause(100, 1)
        show(110, 2)

        assertEquals(listOf(completed(113, 1, 2, 13, INFERRED)), transitions())
        assertEquals(0, engine.pendingLaunchCount)
    }

    @Test
    fun `a resumed origin without pause starts the transition at the destination creation`() =
        with(scenario) {
            openHome()
            show(110, 2)

            assertEquals(listOf(completed(113, 1, 2, 3, INFERRED)), transitions())
        }

    @Test
    fun `the first screen of an external launch produces no transition`() = with(scenario) {
        openHome()

        assertTrue(transitions().isEmpty())
    }

    @Test
    fun `an activity that draws nothing and launches another is a detected trampoline`() =
        with(scenario) {
            openHome()
            pause(100, 1)
            create(110, 2)
            launch(111, caller = 2, target = "Screen3")
            show(130, 3)
            destroy(140, 2)

            val hop = TrampolineHop(ref(2), 20, DETECTED)
            assertEquals(
                listOf(completed(133, 1, 3, 33, INFERRED, listOf(hop))),
                transitions(),
            )
        }

    @Test
    fun `a created trampoline preserves navigation when its origin stops before the destination starts`() =
        with(scenario) {
            openHome()
            pause(100, 1)
            create(110, 2)
            stop(120, 1)
            show(130, 3)

            assertEquals(
                listOf(completed(133, 1, 3, 33, INFERRED, listOf(TrampolineHop(ref(2), 20, DETECTED)))),
                transitions(),
            )
            assertTrue(all<AppBackgrounded>().isEmpty())
            assertEquals(1, all<AppForegrounded>().size)

            // The old trampoline must not keep the app foreground once its successor stops.
            pause(150, 3)
            stop(151, 3)
            assertEquals(
                listOf(AppBackgrounded(151)),
                all<AppBackgrounded>(),
            )
            destroy(160, 2)
            assertEquals(1, all<AppBackgrounded>().size)
        }

    @Test
    fun `destroying an unstarted navigation candidate without a successor backgrounds once`() =
        with(scenario) {
            openHome()
            pause(100, 1)
            create(110, 2)
            stop(120, 1)
            assertTrue(all<AppBackgrounded>().isEmpty())

            destroy(130, 2)
            destroy(140, 1)
            assertEquals(
                listOf(AppBackgrounded(130)),
                all<AppBackgrounded>(),
            )
            assertTrue(transitions().isEmpty())
        }

    @Test
    fun `a started destination stopping before its frame still backgrounds`() =
        with(scenario) {
            openHome()
            pause(100, 1)
            create(110, 2)
            start(111, 2)
            stop(120, 1)
            stop(130, 2)
            frame(140, 2)

            assertEquals(
                listOf(AppBackgrounded(130)),
                all<AppBackgrounded>(),
            )
            assertTrue(transitions().isEmpty())
        }

    @Test
    fun `late trampoline destruction during destination rotation does not background`() =
        with(scenario) {
            openHome()
            pause(100, 1)
            create(110, 2)
            show(130, 3)
            stop(140, 1)
            pause(150, 3)
            stop(151, 3, changing = true)
            destroy(152, 3, changing = true)
            destroy(153, 2)
            create(154, 4, name = "Screen3", recreated = true)
            start(155, 4)
            resume(156, 4)
            frame(157, 4)

            assertTrue(all<AppBackgrounded>().isEmpty())
            assertEquals(1, all<AppForegrounded>().size)
            assertEquals(1, transitions().size)
        }

    @Test
    fun `a trampoline destroyed before the destination first frame is still a hop`() =
        with(scenario) {
            openHome()
            launch(90, caller = 1, target = "Screen2")
            pause(100, 1)
            create(110, 2)
            launch(111, caller = 2, target = "Screen3")
            destroy(112, 2)
            show(130, 3)

            val hop = TrampolineHop(ref(2), 20, DETECTED)
            assertEquals(
                listOf(completed(133, 1, 3, 43, INSTRUMENTED, listOf(hop))),
                transitions(),
            )
        }

    @Test
    fun `an inferred trampoline destroyed after the destination creation is still a hop`() =
        with(scenario) {
            openHome()
            pause(100, 1)
            create(110, 2)
            create(130, 3)
            destroy(131, 2)
            frame(133, 3)

            assertEquals(listOf(ref(2)), transitions().single().trampolines.map { it.activity })
            assertEquals(ref(1), transitions().single().origin)
        }

    @Test
    fun `chained trampolines are collapsed`() = with(scenario) {
        openHome()
        pause(100, 1)
        create(110, 2)
        create(115, 3)
        show(130, 4)

        val hops = listOf(
            TrampolineHop(ref(2), 5, DETECTED),
            TrampolineHop(ref(3), 15, DETECTED),
        )
        assertEquals(listOf(completed(133, 1, 4, 33, INFERRED, hops)), transitions())
    }

    @Test
    fun `a declared trampoline is a hop even if it draws`() = with(scenario) {
        openHome()
        pause(100, 1)
        create(110, 2, declared = true)
        start(111, 2)
        resume(112, 2)
        frame(113, 2)
        pause(120, 2)
        show(130, 3)

        val hop = TrampolineHop(ref(2), 20, DECLARED)
        assertEquals(listOf(completed(133, 1, 3, 33, INFERRED, listOf(hop))), transitions())
    }

    @Test
    fun `an activity that draws before the destination is not a trampoline`() = with(scenario) {
        openHome()
        pause(100, 1)
        create(110, 2)
        create(115, 3)
        frame(116, 2)
        frame(120, 3)

        assertEquals(listOf(ref(2), ref(3)), transitions().map { it.destination })
        assertEquals(ref(2), transitions().last().origin)
        assertTrue(transitions().last().trampolines.isEmpty())
    }

    @Test
    fun `external trampoline has no origin and starts at its creation`() = with(scenario) {
        create(110, 2)
        launch(111, caller = 2, target = "Screen3")
        show(130, 3)
        destroy(140, 2)

        val hop = TrampolineHop(ref(2), 20, DETECTED)
        assertEquals(listOf(completed(133, null, 3, 23, INFERRED, listOf(hop))), transitions())
        assertEquals(listOf(AppStarted(133, 133, ref(3))), all<AppStarted>())
    }

    @Test
    fun `an external trampoline over a backgrounded app has no origin`() = with(scenario) {
        openHome()
        leaveApp()
        create(110, 2)
        show(130, 3)

        assertEquals(null, transitions().single().origin)
        assertEquals(23, transitions().single().totalDurationNanos)
    }

    @Test
    fun `configuration change recreation produces no transition`() = with(scenario) {
        openHome()
        pause(100, 1)
        stop(101, 1, changing = true)
        destroy(102, 1, changing = true)
        create(103, 2, name = "Screen1", recreated = true)
        frame(105, 2)

        assertTrue(transitions().isEmpty())
    }

    @Test
    fun `a recreated activity does not consume pending launches`() = with(scenario) {
        openHome()
        launch(90, caller = 1, target = null)
        create(103, 2, recreated = true)

        assertEquals(1, engine.pendingLaunchCount)
    }

    @Test
    fun `a recreated activity is not a trampoline`() = with(scenario) {
        create(10, 1, recreated = true)
        pause(20, 1)
        show(30, 2)

        assertEquals(ref(1), transitions().single().origin)
        assertTrue(transitions().single().trampolines.isEmpty())
    }

    @Test
    fun `returning to an existing activity produces no transition`() = with(scenario) {
        openHome()
        pause(100, 1)
        show(110, 2)
        pause(200, 2)
        start(201, 1)
        resume(202, 1)
        destroy(203, 2)

        assertEquals(1, transitions().size)
    }

    @Test
    fun `an activity finished inside onCreate is not the origin once destroyed`() =
        with(scenario) {
            openHome()
            pause(100, 1)
            create(110, 2)
            destroy(111, 2)
            show(130, 3)

            assertEquals(completed(133, 1, 3, 33, INFERRED), transitions().single())
        }

    @Test
    fun `no origin is inferred after the app went to background`() = with(scenario) {
        openHome()
        leaveApp()
        show(110, 2)

        assertTrue(transitions().isEmpty())
    }

    @Test
    fun `an activity can be the origin again after returning to foreground`() = with(scenario) {
        openHome()
        leaveApp()
        start(30, 1)
        resume(31, 1)
        pause(100, 1)
        show(110, 2)

        assertEquals(listOf(completed(113, 1, 2, 13, INFERRED)), transitions())
    }

    @Test
    fun `pending launches are discarded in background`() = with(scenario) {
        openHome()
        launch(15, caller = 1, target = null)
        leaveApp()

        assertEquals(0, engine.pendingLaunchCount)
    }

    @Test
    fun `an unfinished transition is discarded in background`() = with(scenario) {
        openHome()
        pause(100, 1)
        create(110, 2)
        start(111, 2)
        stop(112, 1)
        stop(113, 2)
        start(9_000, 2)
        frame(9_001, 2)

        assertTrue(transitions().isEmpty())
    }

    @Test
    fun `a launch delivered as new intent is consumed`() = with(scenario) {
        openHome()
        launch(90, caller = 1, target = "Screen1")
        newIntent(91, 1, intent("Screen1"))

        assertEquals(0, engine.pendingLaunchCount)
    }

    @Test
    fun `a launch is discarded when its caller resumes without a new activity`() =
        with(scenario) {
            openHome()
            launch(90, caller = 1, target = null)
            pause(91, 1)
            resume(95, 1)

            assertEquals(0, engine.pendingLaunchCount)
        }

    @Test
    fun `a launch survives the first resume of a caller that launched while starting`() =
        with(scenario) {
            create(10, 1)
            launch(11, caller = 1, target = "Screen2")
            start(12, 1)
            resume(13, 1)

            assertEquals(1, engine.pendingLaunchCount)
        }

    @Test
    fun `unmatched launches do not grow without bound`() = with(scenario) {
        repeat(200) { launch(it.toLong(), caller = null, target = "Missing") }

        assertEquals(TransitionTracker.MAX_PENDING_LAUNCHES, engine.pendingLaunchCount)
    }

    @Test
    fun `completed transitions do not retain previous records`() = with(scenario) {
        openHome()
        pause(100, 1)
        create(110, 2)
        show(130, 3)

        assertEquals(0, engine.linkedRecordCount)
    }

    /** Destroys [id] for a configuration change and creates it again as [newId]. */
    private fun EngineScenario.rotate(at: Long, id: Long, newId: Long, name: String = "Screen$id") {
        stop(at, id, changing = true)
        destroy(at + 1, id, changing = true)
        create(at + 2, newId, name = name, recreated = true)
    }

    @Test
    fun `a destination recreated before its first frame completes the same transition`() =
        with(scenario) {
            openHome()
            launch(90, caller = 1, target = "Screen2")
            pause(100, 1)
            create(110, 2)
            rotate(120, 2, newId = 3)
            frame(140, 3)

            val expected = completed(140, 1, 3, 50, INSTRUMENTED)
                .copy(destination = ref(3, "Screen2"))
            assertEquals(listOf(expected), transitions())
        }

    @Test
    fun `recreation is still matched when the task id is unknown`() = with(scenario) {
        taskId = ActivityRef.UNKNOWN_TASK_ID
        openHome()
        launch(90, caller = 1, target = "Screen2")
        pause(100, 1)
        create(110, 2)
        rotate(120, 2, newId = 3)
        frame(140, 3)

        val expected = completed(140, 1, 3, 50, INSTRUMENTED)
            .copy(destination = ref(3, "Screen2"))
        assertEquals(listOf(expected), transitions())
    }

    @Test
    fun `trampoline hops survive the recreation of the destination`() = with(scenario) {
        openHome()
        pause(100, 1)
        create(110, 2)
        create(130, 3)
        destroy(131, 2)
        rotate(140, 3, newId = 4)
        frame(160, 4)

        val expected = completed(
            160, 1, 4, 60, INFERRED, listOf(TrampolineHop(ref(2), 20, DETECTED)),
        ).copy(destination = ref(4, "Screen3"))
        assertEquals(listOf(expected), transitions())
    }

    @Test
    fun `a recreated trampoline does not duplicate the transition of its destination`() =
        with(scenario) {
            openHome()
            pause(100, 1)
            create(110, 2)
            create(130, 3)
            rotate(140, 2, newId = 4)
            frame(160, 3)
            frame(170, 4)

            assertEquals(listOf(ref(3)), transitions().map { it.destination })
        }

    private val second = 1_000_000_000L

    @Test
    fun `a launch left unresolved for too long is not claimed`() = with(scenario) {
        openHome()
        launch(15, caller = 1, target = null)
        pause(11 * second, 1)
        show(11 * second + 10, 2)

        assertEquals(INFERRED, transitions().single().originSource)
        assertEquals(13, transitions().single().totalDurationNanos)
        assertEquals(0, engine.pendingLaunchCount)
    }

    @Test
    fun `a launch is still claimable at the timeout`() = with(scenario) {
        openHome()
        launch(15, caller = 1, target = "Screen2")
        pause(20, 1)
        show(15 + 10 * second, 2)

        assertEquals(INSTRUMENTED, transitions().single().originSource)
    }

    @Test
    fun `a caller finishing after launching an existing screen drops the launch`() =
        with(scenario) {
            openHome()
            pause(20, 1)
            show(30, 2)
            launch(40, caller = 2, target = "Screen1")
            pause(41, 2)
            resume(42, 1)
            destroy(43, 2)

            assertEquals(0, engine.pendingLaunchCount)
        }

    @Test
    fun `a trampoline routing to an existing screen drops the launch once it resumes`() =
        with(scenario) {
            openHome()
            pause(20, 1)
            create(30, 2)
            launch(31, caller = 2, target = "Screen1")
            destroy(32, 2)
            resume(33, 1)

            assertEquals(0, engine.pendingLaunchCount)
        }

    @Test
    fun `a trampoline destroyed before its target is created keeps the instrumented hop`() =
        with(scenario) {
            openHome()
            launch(90, caller = 1, target = "Screen2")
            pause(100, 1)
            create(110, 2)
            launch(111, caller = 2, target = "Screen3")
            destroy(112, 2)
            show(130, 3)

            assertEquals(INSTRUMENTED, transitions().single().originSource)
            assertEquals(listOf(ref(2)), transitions().single().trampolines.map { it.activity })
        }

    @Test
    fun `a launch survives the configuration change of its caller`() = with(scenario) {
        openHome()
        launch(90, caller = 1, target = "Screen3")
        rotate(100, 1, newId = 2, name = "Screen1")
        resume(103, 2)
        pause(104, 2)
        show(110, 3)

        assertEquals(INSTRUMENTED, transitions().single().originSource)
    }
}
