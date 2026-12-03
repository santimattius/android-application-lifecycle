package io.github.santimattius.app.lifecycle.core

import java.util.concurrent.CopyOnWriteArrayList

/** Collects the events produced while it is open and waits for them. */
class Recorder : AutoCloseable {

    private val events = CopyOnWriteArrayList<LifecycleEvent>()
    private val registration = ActivityTracker.addEventListener { events.add(it) }

    val all: List<LifecycleEvent> get() = events.toList()

    inline fun <reified T : LifecycleEvent> of(): List<T> = all.filterIsInstance<T>()

    fun await(timeoutMillis: Long = 5_000, condition: (List<LifecycleEvent>) -> Boolean): Boolean {
        val deadline = System.nanoTime() + timeoutMillis * 1_000_000
        while (System.nanoTime() < deadline) {
            if (condition(all)) return true
            Thread.sleep(20)
        }
        return condition(all)
    }

    fun awaitOrFail(
        message: String,
        timeoutMillis: Long = 5_000,
        condition: (List<LifecycleEvent>) -> Boolean,
    ) {
        check(await(timeoutMillis, condition)) { "$message. Events: ${all.joinToString("\n")}" }
    }

    /** Lets late events arrive, for assertions about things that must not happen. */
    fun settle(millis: Long = 700) = Thread.sleep(millis)

    override fun close() = registration.close()
}
