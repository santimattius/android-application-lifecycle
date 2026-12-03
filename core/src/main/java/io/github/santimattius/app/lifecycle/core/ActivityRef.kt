package io.github.santimattius.app.lifecycle.core

/**
 * Identity of an activity instance. It never holds a reference to the activity itself.
 *
 * @property instanceId identifier that is unique per activity instance.
 * @property className fully qualified class name of the activity.
 * @property taskId id of the task that hosts the activity, [UNKNOWN_TASK_ID] when it was not read.
 * Reading it is a binder call, which the capture never makes on the main thread.
 */
data class ActivityRef(
    val instanceId: Long,
    val className: String,
    val taskId: Int = UNKNOWN_TASK_ID,
) {

    companion object {
        const val UNKNOWN_TASK_ID = -1
    }
}
