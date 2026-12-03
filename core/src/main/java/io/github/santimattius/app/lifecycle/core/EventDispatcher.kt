package io.github.santimattius.app.lifecycle.core

import java.util.concurrent.Executor

/**
 * Delivers events to listeners in order and one at a time, whatever the threading of [executor].
 * Events are buffered until [start] is called. The buffer holds at most [maxBufferedEvents]; beyond
 * that the oldest events are dropped, so an app that never starts delivery cannot grow it forever.
 */
internal class EventDispatcher(
    private val executor: Executor,
    private val maxBufferedEvents: Int = DEFAULT_MAX_BUFFERED_EVENTS,
    private val onError: (Throwable) -> Unit = { it.printStackTrace() },
) {

    /** A listener and the sequence number of the first event it is entitled to. */
    private class Registration(val listener: LifecycleEventListener, val fromSequence: Long) {

        /** Cleared on removal; checked right before each delivery. */
        @Volatile
        var active = true
    }

    private class Pending(val sequence: Long, val event: LifecycleEvent)

    private val lock = Any()
    private val queue = ArrayDeque<Pending>()
    private val registrations = mutableListOf<Registration>()
    private var nextSequence = 0L
    private var started = false
    private var draining = false

    /** Registers [listeners], which also receive the buffered events, and begins delivery. */
    fun start(listeners: List<LifecycleEventListener>) {
        synchronized(lock) {
            listeners.forEach { registrations.add(Registration(it, fromSequence = 0)) }
            started = true
        }
        scheduleDrain()
    }

    fun addListener(listener: LifecycleEventListener) {
        synchronized(lock) {
            val from = if (started) nextSequence else 0
            registrations.add(Registration(listener, from))
        }
    }

    fun removeListener(listener: LifecycleEventListener) {
        synchronized(lock) {
            registrations.removeAll {
                (it.listener === listener).also { match -> if (match) it.active = false }
            }
        }
    }

    fun dispatch(event: LifecycleEvent) {
        synchronized(lock) {
            queue.addLast(Pending(nextSequence++, event))
            while (queue.size > maxBufferedEvents) queue.removeFirst()
        }
        scheduleDrain()
    }

    private fun scheduleDrain() {
        synchronized(lock) {
            if (!started || draining || queue.isEmpty()) return
            draining = true
        }
        try {
            executor.execute(::drain)
        } catch (error: Throwable) {
            // The events stay queued and the next dispatch tries again.
            synchronized(lock) { draining = false }
            // Errors are not ours to swallow.
            if (error is Error) throw error
            onError(error)
        }
    }

    private fun drain() {
        while (true) {
            val pending: Pending
            val targets: List<Registration>
            synchronized(lock) {
                val next = queue.removeFirstOrNull()
                if (next == null) {
                    draining = false
                    return
                }
                pending = next
                targets = registrations.filter { it.fromSequence <= next.sequence }
            }
            targets.forEach { if (it.active) deliver(it.listener, pending.event) }
        }
    }

    private fun deliver(listener: LifecycleEventListener, event: LifecycleEvent) {
        try {
            listener.onEvent(event)
        } catch (error: Throwable) {
            // A faulty listener must not break delivery for the others.
            onError(error)
        }
    }

    internal companion object {

        /** Capacity of the buffer of events waiting for delivery. */
        const val DEFAULT_MAX_BUFFERED_EVENTS = 1000
    }
}
