package io.github.santimattius.app.lifecycle.core

/** Something that happened to the application or to one of its activities. */
sealed interface LifecycleEvent {

    /** Monotonic time, in nanoseconds, at which the event happened. */
    val timestampNanos: Long

    /**
     * Cold start finished. Emitted at most once per process.
     *
     * @property durationNanos time from process start to the first frame.
     * @property activity activity that drew that first frame.
     */
    data class AppStarted(
        override val timestampNanos: Long,
        val durationNanos: Long,
        val activity: ActivityRef,
    ) : LifecycleEvent

    /** The first activity became visible. Not emitted for configuration changes. */
    data class AppForegrounded(override val timestampNanos: Long) : LifecycleEvent

    /** The last visible activity was stopped. Not emitted for configuration changes. */
    data class AppBackgrounded(override val timestampNanos: Long) : LifecycleEvent

    /**
     * An activity moved to a new state.
     *
     * @property callbackDurationNanos approximate time spent in the lifecycle callback, `null`
     * when it could not be measured.
     */
    data class ActivityStateChanged(
        override val timestampNanos: Long,
        val activity: ActivityRef,
        val state: ActivityState,
        val callbackDurationNanos: Long?,
    ) : LifecycleEvent

    /**
     * An activity drew its first frame.
     *
     * @property sinceCreateNanos time elapsed since the activity creation started.
     */
    data class FirstFrameDrawn(
        override val timestampNanos: Long,
        val activity: ActivityRef,
        val sinceCreateNanos: Long,
    ) : LifecycleEvent

    /** An activity received an intent, either on creation or through `onNewIntent`. */
    data class IntentReceived(
        override val timestampNanos: Long,
        val activity: ActivityRef,
        val intent: IntentSnapshot,
        val source: IntentSource,
    ) : LifecycleEvent {
        /** Shape-based hint, not a verified source; UNKNOWN means no supported shape matched. */
        val launchSourceHint: IntentLaunchSourceHint
            get() = when {
                intent.action == "android.intent.action.MAIN" &&
                    "android.intent.category.LAUNCHER" in intent.categories -> IntentLaunchSourceHint.LAUNCHER_LIKE
                intent.action == "android.intent.action.VIEW" &&
                    "android.intent.category.BROWSABLE" in intent.categories &&
                    !intent.dataScheme.isNullOrBlank() -> IntentLaunchSourceHint.DEEP_LINK_LIKE
                else -> IntentLaunchSourceHint.UNKNOWN
            }
    }

    /**
     * Application code asked to start an activity.
     *
     * @property callDurationNanos time spent inside the start call, or -1 when it was not measured:
     * calls made off the main thread are reported before they are performed, so
     * such a call that then fails may still be reported here, although it started nothing.
     */
    data class ActivityLaunchRequested(
        override val timestampNanos: Long,
        val callerClassName: String,
        val callerMethodName: String,
        val intent: IntentSnapshot,
        val threadName: String,
        val callDurationNanos: Long,
    ) : LifecycleEvent

    /**
     * Navigation to a new screen finished, that is, the destination drew its first frame.
     *
     * @property origin screen the navigation started from, `null` when the application was entered
     * from outside through trampolines.
     * @property destination screen that was reached.
     * @property trampolines intermediate activities, in the order they were traversed.
     * @property totalDurationNanos time from the start of the navigation to the first frame of
     * [destination].
     * @property originSource how [origin] was determined.
     */
    data class TransitionCompleted(
        override val timestampNanos: Long,
        val origin: ActivityRef?,
        val destination: ActivityRef,
        val trampolines: List<TrampolineHop>,
        val totalDurationNanos: Long,
        val originSource: OriginSource,
    ) : LifecycleEvent
}

/** States reported by [LifecycleEvent.ActivityStateChanged]. */
enum class ActivityState { CREATED, STARTED, RESUMED, PAUSED, STOPPED, DESTROYED }

/** Where an intent reported by [LifecycleEvent.IntentReceived] came from. */
enum class IntentSource { CREATE, NEW_INTENT }

/**
 * An intermediate activity traversed during a transition.
 *
 * @property durationNanos time from its creation to the creation of the next activity.
 */
data class TrampolineHop(
    val activity: ActivityRef,
    val durationNanos: Long,
    val tag: TrampolineTag,
)

/** Why an activity was considered a trampoline. */
enum class TrampolineTag {
    /** It launched another activity without ever drawing a frame. */
    DETECTED,

    /** It was declared as a trampoline through the configuration. */
    DECLARED,
}

/** How the origin of a transition was determined. */
enum class OriginSource {
    /** Taken from an observed start activity call. */
    INSTRUMENTED,

    /** Deduced from the lifecycle of the other activities. */
    INFERRED,
}
