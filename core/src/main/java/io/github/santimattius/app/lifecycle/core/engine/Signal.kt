package io.github.santimattius.app.lifecycle.core.engine

import io.github.santimattius.app.lifecycle.core.ActivityRef
import io.github.santimattius.app.lifecycle.core.IntentSnapshot

/**
 * Timestamped fact captured on the main thread. Signals are snapshots: they never hold activity
 * or intent references.
 */
internal sealed interface Signal {

    val timestampNanos: Long

    /** What is known about an activity instance when it is being created. */
    data class Creation(
        val activity: ActivityRef,
        val intent: IntentSnapshot?,
        /** The instance restores saved state, so it is not a new screen. */
        val recreated: Boolean = false,
        val declaredTrampoline: Boolean = false,
        /**
         * Finds out the task id off the main thread when [activity] does not carry it yet. Never
         * called by the engine: the pipeline resolves it on the worker before processing.
         */
        val taskIdSource: TaskIdSource? = null,
    )

    /** Creation is about to start. Optional, only available on recent platform versions. */
    data class ActivityPreCreated(
        override val timestampNanos: Long,
        val creation: Creation,
    ) : Signal

    data class ActivityCreated(
        override val timestampNanos: Long,
        val creation: Creation,
        val callbackDurationNanos: Long? = null,
    ) : Signal

    data class ActivityStarted(
        override val timestampNanos: Long,
        val instanceId: Long,
        val callbackDurationNanos: Long? = null,
    ) : Signal

    data class ActivityResumed(
        override val timestampNanos: Long,
        val instanceId: Long,
        val callbackDurationNanos: Long? = null,
    ) : Signal

    data class ActivityPaused(
        override val timestampNanos: Long,
        val instanceId: Long,
        val callbackDurationNanos: Long? = null,
    ) : Signal

    data class ActivityStopped(
        override val timestampNanos: Long,
        val instanceId: Long,
        val changingConfigurations: Boolean = false,
        val callbackDurationNanos: Long? = null,
    ) : Signal

    data class ActivityDestroyed(
        override val timestampNanos: Long,
        val instanceId: Long,
        val changingConfigurations: Boolean = false,
        val finishing: Boolean = false,
        val callbackDurationNanos: Long? = null,
    ) : Signal

    data class FirstFrame(
        override val timestampNanos: Long,
        val instanceId: Long,
    ) : Signal

    data class NewIntent(
        override val timestampNanos: Long,
        val instanceId: Long,
        val intent: IntentSnapshot,
    ) : Signal

    /**
     * An instrumented start activity call. [timestampNanos] is the moment of the call.
     *
     * A call made off the main thread is submitted before the call is performed, because the main
     * thread handles the launch on its own and the signal could otherwise arrive after the new
     * activity was created. Such a signal carries a [launchId] and a [callDurationNanos] of -1
     * (not measured), and may be followed by [LaunchRetracted]. [launchId] 0 means not retractable.
     */
    data class LaunchRequested(
        override val timestampNanos: Long,
        val callerInstanceId: Long?,
        val callerClassName: String,
        val callerMethodName: String,
        val intent: IntentSnapshot,
        val threadName: String,
        val callDurationNanos: Long,
        val launchId: Long = 0L,
    ) : Signal

    /** The call of the launch [launchId] threw or did not start anything: forget it if pending. */
    data class LaunchRetracted(
        override val timestampNanos: Long,
        val launchId: Long,
    ) : Signal

    data class ProcessStartedInBackground(override val timestampNanos: Long) : Signal
}
