package io.github.santimattius.app.lifecycle.core.runtime

import io.github.santimattius.app.lifecycle.core.ActivityRef
import io.github.santimattius.app.lifecycle.core.EventDispatcher
import io.github.santimattius.app.lifecycle.core.LifecycleEvent
import io.github.santimattius.app.lifecycle.core.LifecycleEventListener
import io.github.santimattius.app.lifecycle.core.engine.LifecycleEngine
import io.github.santimattius.app.lifecycle.core.engine.Signal
import io.github.santimattius.app.lifecycle.core.engine.TaskIdSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.Executor

class SignalPipelineTest {

    private val direct = Executor { it.run() }
    private val received = mutableListOf<LifecycleEvent>()
    private val errors = mutableListOf<Throwable>()
    private val ref = ActivityRef(1, "A", 1)

    private fun started(): EventDispatcher =
        EventDispatcher(direct) { errors.add(it) }.also {
            it.start(listOf(LifecycleEventListener { event -> received.add(event) }))
        }

    private fun created() = Signal.ActivityCreated(
        10, Signal.Creation(ref, intent = null),
    )

    @Test
    fun `signals are processed and their events dispatched in order`() {
        val pipeline = SignalPipeline(LifecycleEngine(0), started(), direct) { errors.add(it) }

        pipeline.submit(created())
        pipeline.submit(Signal.ActivityStarted(20, 1))

        val states = received.filterIsInstance<LifecycleEvent.ActivityStateChanged>()
        assertEquals(2, states.size)
        assertTrue(received.any { it is LifecycleEvent.AppForegrounded })
    }

    @Test
    fun `processing happens on the worker executor`() {
        val tasks = mutableListOf<Runnable>()
        val pipeline = SignalPipeline(LifecycleEngine(0), started(), { tasks.add(it) }) {}

        pipeline.submit(created())

        assertTrue(received.isEmpty())
        tasks.forEach(Runnable::run)
        assertEquals(1, received.size)
    }

    @Test
    fun `a task that yields no signal produces nothing`() {
        val pipeline = SignalPipeline(LifecycleEngine(0), started(), direct) { errors.add(it) }

        pipeline.submit { null }

        assertTrue(received.isEmpty())
        assertTrue(errors.isEmpty())
    }

    @Test
    fun `a task that yields a signal is processed`() {
        val pipeline = SignalPipeline(LifecycleEngine(0), started(), direct) { errors.add(it) }

        pipeline.submit { created() }

        assertEquals(1, received.size)
    }

    @Test
    fun `a failing task is reported and the pipeline keeps working`() {
        val pipeline = SignalPipeline(LifecycleEngine(0), started(), direct) { errors.add(it) }

        pipeline.submit { error("boom") }
        pipeline.submit(created())

        assertEquals(1, errors.size)
        assertEquals(1, received.size)
    }

    // region task id resolution

    private class FakeSource(var result: () -> Int) : TaskIdSource {
        var calls = 0
        override fun resolve(): Int {
            calls++
            return result()
        }
    }

    private fun creationWith(source: TaskIdSource?, id: Long = 1, taskId: Int = ActivityRef.UNKNOWN_TASK_ID) =
        Signal.Creation(ActivityRef(id, "A", taskId), intent = null, taskIdSource = source)

    private fun taskIds() = received.filterIsInstance<LifecycleEvent.ActivityStateChanged>()
        .map { it.activity.taskId }

    @Test
    fun `an unknown task id is resolved on the worker before the engine runs`() {
        val source = FakeSource { 42 }
        val pipeline = SignalPipeline(LifecycleEngine(0), started(), direct) { errors.add(it) }

        pipeline.submit(Signal.ActivityCreated(10, creationWith(source)))

        assertEquals(listOf(42), taskIds())
    }

    @Test
    fun `resolution is deferred to the worker`() {
        val source = FakeSource { 42 }
        val tasks = mutableListOf<Runnable>()
        val pipeline = SignalPipeline(LifecycleEngine(0), started(), { tasks.add(it) }) {}

        pipeline.submit(Signal.ActivityCreated(10, creationWith(source)))

        assertEquals(0, source.calls)
        tasks.forEach(Runnable::run)
        assertEquals(1, source.calls)
    }

    @Test
    fun `pre created and created of one instance share one resolution`() {
        val source = FakeSource { 42 }
        val pipeline = SignalPipeline(LifecycleEngine(0), started(), direct) { errors.add(it) }

        pipeline.submit(Signal.ActivityPreCreated(5, creationWith(source)))
        pipeline.submit(Signal.ActivityCreated(10, creationWith(source)))

        assertEquals(1, source.calls)
        assertEquals(listOf(42), taskIds())
    }

    @Test
    fun `an invalid id stays unknown`() {
        val pipeline = SignalPipeline(LifecycleEngine(0), started(), direct) { errors.add(it) }

        pipeline.submit(Signal.ActivityCreated(10, creationWith(FakeSource { -1 })))

        assertEquals(listOf(ActivityRef.UNKNOWN_TASK_ID), taskIds())
    }

    @Test
    fun `a throwing source leaves the id unknown and nothing is reported`() {
        val pipeline = SignalPipeline(LifecycleEngine(0), started(), direct) { errors.add(it) }

        pipeline.submit(Signal.ActivityCreated(10, creationWith(FakeSource { throw IllegalStateException() })))

        assertEquals(listOf(ActivityRef.UNKNOWN_TASK_ID), taskIds())
        assertTrue(errors.isEmpty())
    }

    @Test
    fun `a signal without a source is untouched`() {
        val pipeline = SignalPipeline(LifecycleEngine(0), started(), direct) { errors.add(it) }

        pipeline.submit(Signal.ActivityCreated(10, creationWith(null)))

        assertEquals(listOf(ActivityRef.UNKNOWN_TASK_ID), taskIds())
    }

    @Test
    fun `a known task id is not resolved again`() {
        val source = FakeSource { 42 }
        val pipeline = SignalPipeline(LifecycleEngine(0), started(), direct) { errors.add(it) }

        pipeline.submit(Signal.ActivityCreated(10, creationWith(source, taskId = 7)))

        assertEquals(0, source.calls)
        assertEquals(listOf(7), taskIds())
    }

    @Test
    fun `the cache entry is dropped when the instance is destroyed`() {
        val source = FakeSource { 42 }
        val pipeline = SignalPipeline(LifecycleEngine(0), started(), direct) { errors.add(it) }

        pipeline.submit(Signal.ActivityCreated(10, creationWith(source)))
        pipeline.submit(Signal.ActivityDestroyed(20, 1, finishing = true))
        pipeline.submit(Signal.ActivityCreated(30, creationWith(source)))

        assertEquals(2, source.calls)
    }

    @Test
    fun `different instances are resolved independently`() {
        val source = FakeSource { 10 }
        val pipeline = SignalPipeline(LifecycleEngine(0), started(), direct) { errors.add(it) }

        pipeline.submit(Signal.ActivityCreated(10, creationWith(source, id = 1)))
        pipeline.submit(Signal.ActivityCreated(20, creationWith(FakeSource { 30 }, id = 2)))

        assertEquals(listOf(10, 30), taskIds())
    }

    // endregion
}
