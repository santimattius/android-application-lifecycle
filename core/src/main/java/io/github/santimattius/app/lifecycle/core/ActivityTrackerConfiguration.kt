package io.github.santimattius.app.lifecycle.core

import android.app.Activity
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/** Settings of the activity tracker. Instances are created with [Builder]. */
class ActivityTrackerConfiguration private constructor(builder: Builder) {

    internal val eventListeners: List<LifecycleEventListener> = builder.eventListeners.toList()

    internal val trampolinePredicate: (Activity) -> Boolean = builder.trampolinePredicate

    internal val isTracingEnabled: Boolean = builder.tracingEnabled

    internal val eventExecutor: Executor = builder.eventExecutor ?: defaultExecutor

    class Builder {

        internal val eventListeners = mutableListOf<LifecycleEventListener>()
        internal var trampolinePredicate: (Activity) -> Boolean = { false }
            private set
        internal var tracingEnabled = true
            private set
        internal var eventExecutor: Executor? = null
            private set

        /** Adds a listener that receives every event, including the ones of the app startup. */
        fun addEventListener(listener: LifecycleEventListener) = apply {
            eventListeners.add(listener)
        }

        /**
         * Declares which activities are trampolines. The predicate must not keep a reference to
         * the activity it receives.
         */
        fun setTrampolinePredicate(predicate: (Activity) -> Boolean) = apply {
            trampolinePredicate = predicate
        }

        /**
         * Enables or disables the system trace sections of the tracker (app start, activity
         * callbacks, first frames, transitions and a foreground counter), visible in Perfetto and
         * measurable with Macrobenchmark's `TraceSectionMetric`. Enabled by default. Sections are
         * only written while a trace is being recorded; otherwise they cost a flag read.
         *
         * The setting is read after `Application.onCreate`. Until then the default applies, and a
         * section cannot be backdated, so an app that disables tracing through
         * [ActivityTrackerConfiguration.Provider] can still show a short `ActivityTracker.appStart`
         * slice that is closed as soon as the setting is read. A configuration passed to
         * `ActivityTracker.initialize` is honored from the start.
         */
        fun setTracingEnabled(enabled: Boolean) = apply {
            tracingEnabled = enabled
        }

        /** Sets the executor used to deliver events. Defaults to a single background thread. */
        fun setEventExecutor(executor: Executor) = apply {
            eventExecutor = executor
        }

        fun build() = ActivityTrackerConfiguration(this)
    }

    /** Implemented by the `Application` to supply its configuration. */
    interface Provider {

        val activityTrackerConfiguration: ActivityTrackerConfiguration
    }

    private companion object {

        val defaultExecutor: Executor by lazy {
            Executors.newSingleThreadExecutor { runnable ->
                Thread(runnable, "activity-tracker-events").apply { isDaemon = true }
            }
        }
    }
}
