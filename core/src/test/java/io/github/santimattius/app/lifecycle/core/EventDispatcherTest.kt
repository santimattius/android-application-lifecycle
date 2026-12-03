package io.github.santimattius.app.lifecycle.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class EventDispatcherTest {

    private val direct = Executor { it.run() }
    private val errors = mutableListOf<Throwable>()

    private class Recorder : LifecycleEventListener {
        val received = mutableListOf<Long>()
        override fun onEvent(event: LifecycleEvent) {
            received.add(event.timestampNanos)
        }
    }

    private fun event(timestamp: Long) = LifecycleEvent.AppForegrounded(timestamp)

    private fun dispatcher(executor: Executor = direct) =
        EventDispatcher(executor) { errors.add(it) }

    @Test
    fun `events are buffered until started and then delivered in order`() {
        val dispatcher = dispatcher()
        val listener = Recorder()

        dispatcher.dispatch(event(1))
        dispatcher.dispatch(event(2))
        assertTrue(listener.received.isEmpty())
        dispatcher.start(listOf(listener))
        dispatcher.dispatch(event(3))

        assertEquals(listOf(1L, 2L, 3L), listener.received)
    }

    @Test
    fun `delivery happens on the executor`() {
        val tasks = mutableListOf<Runnable>()
        val dispatcher = dispatcher { tasks.add(it) }
        val listener = Recorder()
        dispatcher.start(listOf(listener))

        dispatcher.dispatch(event(1))
        assertTrue(listener.received.isEmpty())
        tasks.toList().forEach { it.run() }

        assertEquals(listOf(1L), listener.received)
    }

    @Test
    fun `a throwing listener does not affect other listeners or later events`() {
        val dispatcher = dispatcher()
        val listener = Recorder()
        val failure = IllegalStateException("boom")
        dispatcher.start(listOf(LifecycleEventListener { throw failure }, listener))

        dispatcher.dispatch(event(1))
        dispatcher.dispatch(event(2))

        assertEquals(listOf(1L, 2L), listener.received)
        assertEquals(listOf<Throwable>(failure, failure), errors)
    }

    @Test
    fun `a listener added later gets no past events`() {
        val tasks = mutableListOf<Runnable>()
        val dispatcher = dispatcher { tasks.add(it) }
        val late = Recorder()
        dispatcher.start(emptyList())
        dispatcher.dispatch(event(1))

        dispatcher.addListener(late)
        dispatcher.dispatch(event(2))
        tasks.toList().forEach { it.run() }

        assertEquals(listOf(2L), late.received)
    }

    @Test
    fun `a removed listener stops receiving events`() {
        val dispatcher = dispatcher()
        val listener = Recorder()
        dispatcher.start(listOf(listener))
        dispatcher.dispatch(event(1))

        dispatcher.removeListener(listener)
        dispatcher.dispatch(event(2))

        assertEquals(listOf(1L), listener.received)
    }

    @Test
    fun `an event dispatched by a listener is delivered after the current one`() {
        val dispatcher = dispatcher()
        val order = mutableListOf<String>()
        dispatcher.start(
            listOf(
                LifecycleEventListener {
                    order.add("first:${it.timestampNanos}")
                    if (it.timestampNanos == 1L) dispatcher.dispatch(event(2))
                },
                LifecycleEventListener { order.add("second:${it.timestampNanos}") },
            ),
        )

        dispatcher.dispatch(event(1))

        assertEquals(listOf("first:1", "second:1", "first:2", "second:2"), order)
    }

    @Test
    fun `events are delivered one at a time and in order on a multi threaded executor`() {
        val pool = Executors.newFixedThreadPool(4)
        val dispatcher = dispatcher(pool)
        val total = 500
        val latch = CountDownLatch(total)
        val running = AtomicInteger()
        val overlaps = AtomicInteger()
        val received = Collections.synchronizedList(mutableListOf<Long>())
        dispatcher.start(
            listOf(
                LifecycleEventListener {
                    if (running.incrementAndGet() > 1) overlaps.incrementAndGet()
                    Thread.yield()
                    received.add(it.timestampNanos)
                    running.decrementAndGet()
                    latch.countDown()
                },
            ),
        )

        (1L..total).forEach { dispatcher.dispatch(event(it)) }

        assertTrue(latch.await(10, TimeUnit.SECONDS))
        pool.shutdown()
        assertEquals(0, overlaps.get())
        assertEquals((1L..total).toList(), received.toList())
    }

    @Test
    fun `delivery resumes after the executor rejects a task`() {
        var reject = true
        val dispatcher = dispatcher {
            if (reject) throw RejectedExecutionException("full")
            it.run()
        }
        val listener = Recorder()
        dispatcher.start(listOf(listener))

        dispatcher.dispatch(event(1))
        reject = false
        dispatcher.dispatch(event(2))

        assertEquals(listOf(1L, 2L), listener.received)
        assertEquals(1, errors.size)
    }

    @Test
    fun `delivery resumes after the executor throws an error`() {
        var fail = true
        val failure = OutOfMemoryError("no thread")
        val dispatcher = dispatcher {
            if (fail) throw failure
            it.run()
        }
        val listener = Recorder()
        dispatcher.start(listOf(listener))

        val thrown = assertThrows(OutOfMemoryError::class.java) { dispatcher.dispatch(event(1)) }
        fail = false
        dispatcher.dispatch(event(2))

        assertSame(failure, thrown)
        assertEquals(listOf(1L, 2L), listener.received)
    }

    @Test
    fun `the buffer drops the oldest events beyond its capacity`() {
        val dispatcher = EventDispatcher(direct, maxBufferedEvents = 3) { errors.add(it) }
        val listener = Recorder()

        (1L..5L).forEach { dispatcher.dispatch(event(it)) }
        dispatcher.start(listOf(listener))

        assertEquals(listOf(3L, 4L, 5L), listener.received)
    }

    @Test
    fun `the default capacity is the named constant`() {
        assertEquals(1000, EventDispatcher.DEFAULT_MAX_BUFFERED_EVENTS)
        val dispatcher = dispatcher()
        val listener = Recorder()

        (1L..1500L).forEach { dispatcher.dispatch(event(it)) }
        dispatcher.start(listOf(listener))

        assertEquals(1000, listener.received.size)
        assertEquals(501L, listener.received.first())
        assertEquals(1500L, listener.received.last())
    }

    @Test
    fun `a listener removed while an event is being delivered gets nothing more`() {
        val dispatcher = dispatcher()
        val second = Recorder()
        val remover = LifecycleEventListener { dispatcher.removeListener(second) }
        dispatcher.start(listOf(remover, second))

        dispatcher.dispatch(event(1))
        dispatcher.dispatch(event(2))

        assertTrue(second.received.isEmpty())
    }

    @Test
    fun `a listener removed after events were queued gets none of them`() {
        val tasks = mutableListOf<Runnable>()
        val dispatcher = dispatcher { tasks.add(it) }
        val listener = Recorder()
        dispatcher.start(listOf(listener))
        dispatcher.dispatch(event(1))

        dispatcher.removeListener(listener)
        tasks.forEach(Runnable::run)

        assertTrue(listener.received.isEmpty())
    }
}
