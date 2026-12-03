package io.github.santimattius.app.lifecycle.core.runtime

import io.github.santimattius.app.lifecycle.core.ActivityRef
import io.github.santimattius.app.lifecycle.core.EventDispatcher
import io.github.santimattius.app.lifecycle.core.LifecycleEvent
import io.github.santimattius.app.lifecycle.core.LifecycleEventListener
import io.github.santimattius.app.lifecycle.core.engine.LifecycleEngine
import io.github.santimattius.app.lifecycle.core.engine.Signal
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
}
