package io.github.santimattius.app.lifecycle.core

/**
 * Identity of an activity instance. It never holds a reference to the activity itself.
 *
 * @property instanceId identifier that is unique per activity instance.
 * @property className fully qualified class name of the activity.
 * @property taskId id of the task that hosts the activity, [UNKNOWN_TASK_ID] when it could not be
 * read. It is a snapshot taken on the background worker shortly after the activity is created, not
 * on the main thread, because reading it is a binder call. It can be unknown when the activity is
 * already gone by then or the call fails.
 */
data class ActivityRef(
    val instanceId: Long,
    val className: String,
    val taskId: Int = UNKNOWN_TASK_ID,
) {

    companion object {
        /** The task id could not be read (same value as `ActivityManager`'s invalid task id). */
        const val UNKNOWN_TASK_ID = -1
    }
}
