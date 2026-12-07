package io.github.santimattius.app.lifecycle.core.tracing

/** The activity callbacks that get a synchronous section. */
internal enum class TraceCallback(val methodName: String) {
    CREATE("onCreate"),
    START("onStart"),
    RESUME("onResume"),
    PAUSE("onPause"),
    STOP("onStop"),
    DESTROY("onDestroy"),
}

/**
 * Decides which trace sections begin and end, and when. It is fed with what the capture sees on
 * the main thread, at the moment it happens, because a system trace section cannot be backdated:
 * the timestamp of a section is the moment the call is made.
 *
 * Sections written:
 * - `ActivityTracker.appStart` (async): from the initializer to the first frame of the first
 *   activity that is not a declared trampoline. Ended without a frame when the process was started
 *   in the background, when the app is backgrounded first, or on [abandonAppStart].
 * - `<Class>.onCreate` ... `<Class>.onDestroy` (sync, API 29+): wrap the activity's own callback.
 * - `ActivityTracker.firstFrame <Class>` (async): from creation to the first frame of that
 *   instance, or until it is stopped or destroyed without an observed frame. An
 *   `ActivityTracker.noFirstFrame <Class>` marker identifies that second outcome.
 * - `ActivityTracker.transition from <Class>` (async): from the pause of the origin until the next
 *   first frame of another activity. The destination is the `firstFrame` span that ends at the
 *   same time. Cancelled, with an `ActivityTracker.transition.cancelled` marker, when no
 *   transition follows. A completed transition also leaves an `ActivityTracker.transition from
 *   <Origin> to <Destination>` marker at its end.
 * - `ActivityTracker.launch <Class>` (async): from an instrumented start activity call until the
 *   first frame of the first screen that is not a declared trampoline, so a chain through
 *   trampolines is one span. `<Class>` is the target of the first call, left out when unknown.
 *   Only one is open at a time: a call made while it is open (a trampoline starting the real
 *   screen) belongs to it. It starts at the call, before the system sees the intent, which the
 *   `transition` span cannot do because it starts at the pause of the origin.
 * - `ActivityTracker.foreground` (counter): 1 while some activity is started.
 *
 * Every begin is recorded and every end is issued from that record, so nothing stays open on any
 * path, and an end is never written for a begin that was skipped.
 *
 * Cost when tracing is off: [sink] is asked [TraceSink.isEnabled] and nothing else happens. No
 * name is built, no lock is taken and nothing is allocated. State exists only for activities that
 * were created while tracing was on.
 *
 * A transition nobody answers is dropped by the next event that arrives after
 * [TRANSITION_TIMEOUT_NANOS], not by a timer, so it can stay open until then.
 *
 * The foreground counter is only written while every activity of the process is tracked. If one
 * was created while tracing was off (a session that began mid process), the counter is never
 * written afterwards, because it could not tell whether the app is in the foreground.
 *
 * Thread safe. Events come from the main thread, the frame thread and the engine worker, and are
 * serialized by one lock that is only taken while tracing is on.
 */
internal class TracePlanner(
    private val sink: TraceSink,
    private val clock: () -> Long,
) {

    private class Names(simple: String) {
        val callbacks = Array(TraceCallback.values().size) {
            fit("", simple, "." + TraceCallback.values()[it].methodName)
        }
        val firstFrame = fit("$FIRST_FRAME ", simple, "")
        val transition = fit("$TRANSITION ", simple, "")
        val launch = fit("$LAUNCH ", simple, "")
    }

    private class ActivityState(val names: Names, val className: String, val declaredTrampoline: Boolean) {
        var openName: String? = null
        var cookie = 0
        var started = false
        var drewFirstFrame = false
    }

    private val lock = Any()

    /** Written under [lock], read without it as the fast path. */
    @Volatile
    private var tracking = false

    @Volatile
    private var configured = true

    // Everything below is guarded by lock.
    private val activities = HashMap<Long, ActivityState>()
    private val names = HashMap<String, Names>()
    private var nextCookie = 1
    private var startedCount = 0
    private var foreground = false
    @Volatile
    private var untracked = false
    private var syncOpen = false
    private var appStartOpen = false
    private var appStartCookie = 0
    private var appStartResolved = false
    private var transitionName: String? = null
    private var transitionCookie = 0
    private var transitionOriginId = 0L
    private var transitionOriginClass = ""
    private var transitionAt = 0L
    private var launchName: String? = null
    private var launchCookie = 0
    private var launchAt = 0L

    private fun canBegin() = configured && sink.isEnabled

    // region Process

    /** Honors `setTracingEnabled`. Turning tracing off closes every section that is open. */
    fun onConfigurationResolved(tracingEnabled: Boolean) {
        configured = tracingEnabled
        if (tracingEnabled) return
        synchronized(lock) {
            endAppStart(abandoned = false)
            activities.values.forEach(::endActivitySpan)
            activities.clear()
            endTransition(cancelled = false)
            endLaunch()
            startedCount = 0
            if (foreground) sink.counter(FOREGROUND, 0)
            foreground = false
            refresh()
        }
    }

    /** The tracker was installed. Returns whether the app start span began. */
    fun onProcessInstalled(): Boolean {
        if (!canBegin()) return false
        synchronized(lock) {
            if (appStartOpen || appStartResolved) return false
            appStartCookie = nextCookie++
            sink.beginAsync(APP_START, appStartCookie)
            appStartOpen = true
            tracking = true
        }
        return true
    }

    fun onProcessStartedInBackground() = abandonAppStart()

    /** The app start will not finish: background start, or too long to be waiting for a frame. */
    fun abandonAppStart() {
        if (!tracking) {
            // The engine resolves the cold start too, so a later frame must not claim it.
            synchronized(lock) { appStartResolved = true }
            return
        }
        synchronized(lock) {
            endAppStart(abandoned = true)
            appStartResolved = true
            refresh()
        }
    }

    // endregion

    // region Callbacks

    fun callbackBegin(callback: TraceCallback, className: String) {
        val enabled = canBegin()
        if (!enabled && !tracking) return
        synchronized(lock) {
            if (syncOpen) {
                // The previous callback never reported its end, for instance because it threw.
                sink.endSection()
                syncOpen = false
            }
            if (enabled) {
                sink.beginSection(namesOf(className).callbacks[callback.ordinal])
                syncOpen = true
            }
            refresh()
        }
    }

    fun callbackEnd(@Suppress("UNUSED_PARAMETER") callback: TraceCallback) {
        if (!tracking) return
        synchronized(lock) {
            if (syncOpen) {
                sink.endSection()
                syncOpen = false
            }
            refresh()
        }
    }

    // endregion

    // region Activities

    /** Creation of an activity instance is about to run. */
    fun onCreating(instanceId: Long, className: String, recreated: Boolean, declaredTrampoline: Boolean) {
        if (!canBegin()) {
            // Not under the lock, and only a flag: this is the path of every app with tracing off.
            untracked = true
            return
        }
        synchronized(lock) {
            expireTransition()
            if (activities.containsKey(instanceId)) return
            val activityNames = namesOf(className)
            val state = ActivityState(activityNames, className, declaredTrampoline)
            activities[instanceId] = state
            // The same screen again, not a navigation.
            if (recreated && transitionName != null && transitionOriginClass == className) {
                endTransition(cancelled = true)
            }
            state.cookie = nextCookie++
            state.openName = activityNames.firstFrame
            sink.beginAsync(activityNames.firstFrame, state.cookie)
            tracking = true
        }
    }

    fun onStarted(instanceId: Long) {
        if (!tracking) return
        synchronized(lock) {
            val state = activities[instanceId] ?: return
            if (state.started) return
            state.started = true
            startedCount++
            if (!foreground && !untracked) {
                foreground = true
                sink.counter(FOREGROUND, 1)
            }
        }
    }

    fun onResumed(instanceId: Long) {
        if (!tracking) return
        synchronized(lock) {
            expireTransition()
            if (transitionName == null) return
            // Coming back to the origin, or to a screen that already drew, is not a launch.
            if (instanceId == transitionOriginId || activities[instanceId]?.drewFirstFrame == true) {
                endTransition(cancelled = true)
                refresh()
            }
        }
    }

    /**
     * An instrumented start activity call is about to run, on any thread. [targetClassName] is the
     * explicit component of the first intent, or `null`.
     */
    fun onLaunchCall(targetClassName: String?) {
        if (!canBegin()) return
        synchronized(lock) {
            expireTransition()
            if (launchName != null || !sink.isEnabled) return
            val name = if (targetClassName == null) LAUNCH else namesOf(targetClassName).launch
            launchName = name
            launchCookie = nextCookie++
            launchAt = clock()
            sink.beginAsync(name, launchCookie)
            tracking = true
        }
    }

    fun onPaused(instanceId: Long, changingConfigurations: Boolean) {
        if (!tracking) return
        synchronized(lock) {
            expireTransition()
            if (changingConfigurations || transitionName != null || !sink.isEnabled) return
            val state = activities[instanceId] ?: return
            transitionName = state.names.transition
            transitionCookie = nextCookie++
            transitionOriginId = instanceId
            transitionOriginClass = state.className
            transitionAt = clock()
            sink.beginAsync(state.names.transition, transitionCookie)
        }
    }

    fun onStopped(instanceId: Long, changingConfigurations: Boolean) {
        if (!tracking) return
        synchronized(lock) {
            val state = activities[instanceId] ?: return
            val wasStarted = state.started
            if (wasStarted) {
                state.started = false
                startedCount--
            }
            if (changingConfigurations) return
            // A frame drawn after the app was away would not measure the launch.
            endWithoutObservedFrame(state)
            if (wasStarted) backgroundIfNothingStarted()
            refresh()
        }
    }

    fun onDestroyed(instanceId: Long, changingConfigurations: Boolean) {
        if (!tracking) return
        synchronized(lock) {
            val state = activities.remove(instanceId) ?: return
            if (state.started) {
                state.started = false
                startedCount--
                if (!changingConfigurations) backgroundIfNothingStarted()
            }
            endWithoutObservedFrame(state)
            if (activities.isEmpty()) endTransition(cancelled = true)
            refresh()
        }
    }

    /** Called from any thread, at the moment the frame is known to be done. */
    fun onFirstFrame(instanceId: Long) {
        if (!tracking) return
        synchronized(lock) {
            expireTransition()
            val state = activities[instanceId] ?: return
            if (state.drewFirstFrame) return
            state.drewFirstFrame = true
            endActivitySpan(state)
            // A declared trampoline is only a step towards the screen that completes the launch.
            if (!state.declaredTrampoline) {
                if (appStartOpen) endAppStart(abandoned = false)
                appStartResolved = true
                endLaunch()
                if (transitionName != null && transitionOriginId != instanceId) {
                    endTransition(cancelled = false, destinationClass = state.className)
                }
            }
            refresh()
        }
    }

    // endregion

    // region Internals, under the lock

    private fun backgroundIfNothingStarted() {
        if (!foreground || startedCount > 0) return
        foreground = false
        sink.counter(FOREGROUND, 0)
        endAppStart(abandoned = true)
        appStartResolved = true
        endLaunch()
        endTransition(cancelled = true)
    }

    private fun endWithoutObservedFrame(state: ActivityState) {
        if (state.openName == null) return
        endActivitySpan(state)
        marker(fit("$NO_FIRST_FRAME ", simpleName(state.className), ""))
    }

    private fun endActivitySpan(state: ActivityState) {
        val name = state.openName ?: return
        state.openName = null
        sink.endAsync(name, state.cookie)
    }

    private fun endAppStart(abandoned: Boolean) {
        if (!appStartOpen) return
        appStartOpen = false
        sink.endAsync(APP_START, appStartCookie)
        if (abandoned) marker(APP_START_ABANDONED)
    }

    private fun endTransition(cancelled: Boolean, destinationClass: String? = null) {
        val name = transitionName ?: return
        transitionName = null
        sink.endAsync(name, transitionCookie)
        if (cancelled) {
            marker(TRANSITION_CANCELLED)
        } else if (destinationClass != null) {
            // The span name cannot carry the destination (it is unknown when the span opens and a
            // section cannot be renamed), so a completed transition also leaves this marker.
            marker(fit("$TRANSITION ", "${simpleName(transitionOriginClass)} to ${simpleName(destinationClass)}", ""))
        }
    }

    private fun expireTransition() {
        if (transitionName != null && clock() - transitionAt > TRANSITION_TIMEOUT_NANOS) {
            endTransition(cancelled = true)
        }
        if (launchName != null && clock() - launchAt > TRANSITION_TIMEOUT_NANOS) endLaunch()
    }

    private fun endLaunch() {
        val name = launchName ?: return
        launchName = null
        sink.endAsync(name, launchCookie)
    }

    /** An empty section, to flag an outcome that has no name of its own. */
    private fun marker(name: String) {
        sink.beginSection(name)
        sink.endSection()
    }

    private fun simpleName(className: String) = className.substringAfterLast('.')

    private fun namesOf(className: String): Names =
        names.getOrPut(className) { Names(className.substringAfterLast('.')) }

    private fun refresh() {
        tracking = syncOpen || appStartOpen || transitionName != null || launchName != null ||
            activities.isNotEmpty()
    }

    // endregion

    internal companion object {
        const val APP_START = "ActivityTracker.appStart"
        const val APP_START_ABANDONED = "ActivityTracker.appStart.abandoned"
        const val FIRST_FRAME = "ActivityTracker.firstFrame"
        private const val NO_FIRST_FRAME = "ActivityTracker.noFirstFrame"
        const val LAUNCH = "ActivityTracker.launch"
        const val TRANSITION = "ActivityTracker.transition from"
        const val TRANSITION_CANCELLED = "ActivityTracker.transition.cancelled"
        const val FOREGROUND = "ActivityTracker.foreground"

        /** The platform cuts longer section names. */
        const val MAX_NAME_LENGTH = 127

        /** Same as the engine: a launch nobody answered within this time is unresolved. */
        const val TRANSITION_TIMEOUT_NANOS = 10_000_000_000L

        /** Joins the parts, cutting [simple] first so the method name is never lost. */
        private fun fit(prefix: String, simple: String, suffix: String): String {
            val room = MAX_NAME_LENGTH - prefix.length - suffix.length
            return prefix + (if (simple.length <= room) simple else simple.substring(0, room)) + suffix
        }
    }
}
