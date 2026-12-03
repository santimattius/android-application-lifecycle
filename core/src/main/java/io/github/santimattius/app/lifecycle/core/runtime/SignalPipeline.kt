package io.github.santimattius.app.lifecycle.core.runtime

import io.github.santimattius.app.lifecycle.core.ActivityRef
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

    // Worker thread only. Task id resolved per live instance, so the pre created and the created
    // signals of one instance agree on it without a second binder call.
    private val resolvedTaskIds = HashMap<Long, Int>()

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
            engine.process(withTaskId(signal)).forEach(dispatcher::dispatch)
        } catch (error: Exception) {
            // A defect in the tracker must never take the host application down.
            onError(error)
        }
    }

    /**
     * Fills the task id of a creation signal on the worker, where the binder call is allowed. The
     * id is a snapshot taken shortly after creation. Any failure leaves it unknown.
     */
    private fun withTaskId(signal: Signal): Signal = when (signal) {
        is Signal.ActivityPreCreated -> signal.copy(creation = resolve(signal.creation))
        is Signal.ActivityCreated -> signal.copy(creation = resolve(signal.creation))
        is Signal.ActivityDestroyed -> signal.also { resolvedTaskIds.remove(it.instanceId) }
        else -> signal
    }

    private fun resolve(creation: Signal.Creation): Signal.Creation {
        val source = creation.taskIdSource ?: return creation
        if (creation.activity.taskId != ActivityRef.UNKNOWN_TASK_ID) return creation
        val instanceId = creation.activity.instanceId
        val taskId = resolvedTaskIds.getOrPut(instanceId) {
            try {
                source.resolve().takeIf { it > 0 } ?: ActivityRef.UNKNOWN_TASK_ID
            } catch (_: Throwable) {
                ActivityRef.UNKNOWN_TASK_ID
            }
        }
        return creation.copy(activity = creation.activity.copy(taskId = taskId))
    }
}
