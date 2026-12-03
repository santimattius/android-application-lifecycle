package io.github.santimattius.app.lifecycle.core.runtime

import io.github.santimattius.app.lifecycle.core.EventDispatcher
import io.github.santimattius.app.lifecycle.core.engine.LifecycleEngine
import io.github.santimattius.app.lifecycle.core.engine.Signal
import java.util.concurrent.Executor

/**
 * Moves signals from the capture, which runs on the main thread, to the engine and the dispatcher,
 * which run on [worker]. [worker] must run tasks one at a time and in order, because the engine is
 * not thread safe.
 */
internal class SignalPipeline(
    private val engine: LifecycleEngine,
    private val dispatcher: EventDispatcher,
    private val worker: Executor,
    private val onError: (Throwable) -> Unit,
) {

    /** Processes [signal] on the worker. */
    fun submit(signal: Signal) {
        worker.execute { run { signal } }
    }

    /**
     * Runs [producer] on the worker, in order with the other submissions, and processes the signal
     * it returns, if any. Used for facts that are costly to find out, so they are not found out
     * on the main thread.
     */
    fun submit(producer: () -> Signal?) {
        worker.execute { run(producer) }
    }

    private fun run(producer: () -> Signal?) {
        try {
            val signal = producer() ?: return
            engine.process(signal).forEach(dispatcher::dispatch)
        } catch (error: Exception) {
            // A defect in the tracker must never take the host application down.
            onError(error)
        }
    }
}
