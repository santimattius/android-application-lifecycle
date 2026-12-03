package io.github.santimattius.app.lifecycle.core.engine

import io.github.santimattius.app.lifecycle.core.ActivityRef

/**
 * Finds out the id of the task that hosts an activity instance. Reading it can be a binder call,
 * so [resolve] is only called on the worker thread, never on the main thread, and it must not
 * hold on to the activity: implementations keep a weak reference at most.
 */
internal fun interface TaskIdSource {

    /** The task id, or [ActivityRef.UNKNOWN_TASK_ID] when it cannot be told. May block briefly. */
    fun resolve(): Int
}
