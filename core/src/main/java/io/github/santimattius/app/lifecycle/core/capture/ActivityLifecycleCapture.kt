package io.github.santimattius.app.lifecycle.core.capture

import android.app.Activity
import android.app.Application
import android.os.Build
import android.os.Bundle
import androidx.annotation.RequiresApi
import io.github.santimattius.app.lifecycle.core.ActivityRef
import io.github.santimattius.app.lifecycle.core.engine.Signal
import io.github.santimattius.app.lifecycle.core.engine.TaskIdSource
import io.github.santimattius.app.lifecycle.core.tracing.TraceCallback
import io.github.santimattius.app.lifecycle.core.tracing.TracePlanner
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/**
 * Turns activity callbacks into [Signal]s. Everything here runs on the main thread, so it only
 * builds small immutable values and hands them over: no I/O, no logging, no string formatting, and
 * no reference to an activity or an intent outlives a callback.
 *
 * API 29+ uses the `onActivityPre*` and `onActivityPost*` callbacks, which bracket the activity's
 * own code, so the creation is announced before the activity's `onCreate` runs and every
 * transition carries the time spent in the callback. API 24-28 only has the plain callbacks:
 * `ActivityCreated` is then dispatched from within `super.onCreate`, so the time before that call
 * is counted as before creation, and durations are unknown (`null`).
 *
 * @param declaredTrampoline evaluated on the main thread; a failing predicate means "no".
 * @param beforeCallback runs first in every callback, used to resolve the configuration lazily.
 * @param trace is told about each callback at the moment it happens, because trace sections cannot
 * be backdated. When tracing is off it returns immediately, see [TracePlanner].
 */
internal class ActivityLifecycleCapture(
    private val clock: () -> Long,
    private val submit: (Signal) -> Unit,
    private val firstFrame: FirstFrameObserver,
    private val declaredTrampoline: () -> (Activity) -> Boolean,
    private val beforeCallback: () -> Unit,
    private val trace: TracePlanner,
    private val hasPrePostCallbacks: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q,
) : Application.ActivityLifecycleCallbacks {

    // Main thread only from here on.
    private val ids = WeakHashMap<Activity, Long>()
    private val framesObserved = HashSet<Long>()
    private var nextId = 1L
    private var callbackStart = 0L
    private var pendingCreation: Signal.Creation? = null

    // region Creation

    @RequiresApi(Build.VERSION_CODES.Q)
    override fun onActivityPreCreated(activity: Activity, savedInstanceState: Bundle?) {
        beforeCallback()
        val now = clock()
        callbackStart = now
        trace.callbackBegin(TraceCallback.CREATE, activity.javaClass.name)
        val creation = creation(activity, savedInstanceState)
        traceCreating(creation, activity)
        pendingCreation = creation
        submit(Signal.ActivityPreCreated(now, creation))
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
        beforeCallback()
        val id = idOf(activity)
        NewIntentSupport.register(activity) { intent ->
            IntentSnapshots.of(intent)?.let { submit(Signal.NewIntent(clock(), id, it)) }
        }
        if (!hasPrePostCallbacks) {
            val creation = creation(activity, savedInstanceState)
            traceCreating(creation, activity)
            submit(Signal.ActivityCreated(clock(), creation))
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    override fun onActivityPostCreated(activity: Activity, savedInstanceState: Bundle?) {
        val now = clock()
        trace.callbackEnd(TraceCallback.CREATE)
        val creation = pendingCreation ?: creation(activity, savedInstanceState)
        pendingCreation = null
        submit(Signal.ActivityCreated(now, creation, now - callbackStart))
    }

    // endregion

    // region Started

    override fun onActivityStarted(activity: Activity) {
        beforeCallback()
        if (hasPrePostCallbacks) return
        val id = idOf(activity)
        trace.onStarted(id)
        observeFirstFrame(activity)
        submit(Signal.ActivityStarted(clock(), id))
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    override fun onActivityPreStarted(activity: Activity) = markCallbackStart(TraceCallback.START, activity)

    @RequiresApi(Build.VERSION_CODES.Q)
    override fun onActivityPostStarted(activity: Activity) {
        val now = clock()
        trace.callbackEnd(TraceCallback.START)
        val id = idOf(activity)
        trace.onStarted(id)
        observeFirstFrame(activity)
        submit(Signal.ActivityStarted(now, id, now - callbackStart))
    }

    // endregion

    // region Resumed

    override fun onActivityResumed(activity: Activity) {
        beforeCallback()
        if (hasPrePostCallbacks) return
        val id = idOf(activity)
        trace.onResumed(id)
        submit(Signal.ActivityResumed(clock(), id))
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    override fun onActivityPreResumed(activity: Activity) = markCallbackStart(TraceCallback.RESUME, activity)

    @RequiresApi(Build.VERSION_CODES.Q)
    override fun onActivityPostResumed(activity: Activity) {
        val now = clock()
        trace.callbackEnd(TraceCallback.RESUME)
        val id = idOf(activity)
        trace.onResumed(id)
        submit(Signal.ActivityResumed(now, id, now - callbackStart))
    }

    // endregion

    // region Paused

    override fun onActivityPaused(activity: Activity) {
        beforeCallback()
        if (hasPrePostCallbacks) return
        val id = idOf(activity)
        trace.onPaused(id, activity.isChangingConfigurations)
        submit(Signal.ActivityPaused(clock(), id))
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    override fun onActivityPrePaused(activity: Activity) = markCallbackStart(TraceCallback.PAUSE, activity)

    @RequiresApi(Build.VERSION_CODES.Q)
    override fun onActivityPostPaused(activity: Activity) {
        val now = clock()
        trace.callbackEnd(TraceCallback.PAUSE)
        val id = idOf(activity)
        trace.onPaused(id, activity.isChangingConfigurations)
        submit(Signal.ActivityPaused(now, id, now - callbackStart))
    }

    // endregion

    // region Stopped

    override fun onActivityStopped(activity: Activity) {
        beforeCallback()
        if (hasPrePostCallbacks) return
        val id = idOf(activity)
        trace.onStopped(id, activity.isChangingConfigurations)
        submit(Signal.ActivityStopped(clock(), id, activity.isChangingConfigurations))
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    override fun onActivityPreStopped(activity: Activity) = markCallbackStart(TraceCallback.STOP, activity)

    @RequiresApi(Build.VERSION_CODES.Q)
    override fun onActivityPostStopped(activity: Activity) {
        val now = clock()
        trace.callbackEnd(TraceCallback.STOP)
        val id = idOf(activity)
        trace.onStopped(id, activity.isChangingConfigurations)
        submit(
            Signal.ActivityStopped(
                now, id, activity.isChangingConfigurations, now - callbackStart,
            ),
        )
    }

    // endregion

    // region Destroyed

    override fun onActivityDestroyed(activity: Activity) {
        beforeCallback()
        if (hasPrePostCallbacks) return
        destroyed(activity, clock(), null)
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    override fun onActivityPreDestroyed(activity: Activity) = markCallbackStart(TraceCallback.DESTROY, activity)

    @RequiresApi(Build.VERSION_CODES.Q)
    override fun onActivityPostDestroyed(activity: Activity) {
        val now = clock()
        trace.callbackEnd(TraceCallback.DESTROY)
        destroyed(activity, now, now - callbackStart)
    }

    private fun destroyed(activity: Activity, now: Long, durationNanos: Long?) {
        val id = idOf(activity)
        trace.onDestroyed(id, activity.isChangingConfigurations)
        submit(
            Signal.ActivityDestroyed(
                now, id, activity.isChangingConfigurations, activity.isFinishing, durationNanos,
            ),
        )
        ids.remove(activity)
        framesObserved.remove(id)
    }

    // endregion

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

    private fun markCallbackStart(callback: TraceCallback, activity: Activity) {
        beforeCallback()
        callbackStart = clock()
        trace.callbackBegin(callback, activity.javaClass.name)
    }

    private fun traceCreating(creation: Signal.Creation, activity: Activity) {
        trace.onCreating(
            creation.activity.instanceId, activity.javaClass.name, creation.recreated,
            creation.declaredTrampoline,
        )
    }

    private fun observeFirstFrame(activity: Activity) {
        val id = idOf(activity)
        if (framesObserved.add(id)) firstFrame.observe(activity, id)
    }

    /** The id of an activity already seen by the capture, `null` otherwise. Main thread only. */
    fun knownIdOf(activity: Activity): Long? = ids[activity]

    private fun idOf(activity: Activity): Long = ids.getOrPut(activity) { nextId++ }

    private fun creation(activity: Activity, savedInstanceState: Bundle?) = Signal.Creation(
        activity = ActivityRef(idOf(activity), activity.javaClass.name),
        intent = IntentSnapshots.of(activity.intent),
        // A saved state also exists after process death, so this is "restored", not strictly
        // "recreated by a configuration change".
        recreated = savedInstanceState != null,
        declaredTrampoline = try {
            declaredTrampoline()(activity)
        } catch (_: Exception) {
            false
        },
        taskIdSource = WeakTaskIdSource(activity),
    )

    /**
     * Reads `Activity.taskId`, an IPC to the activity manager, so it is only called on the worker
     * thread. The id is a snapshot taken shortly after creation. It holds the activity weakly and
     * yields [ActivityRef.UNKNOWN_TASK_ID] when the activity is gone or the call fails.
     */
    private class WeakTaskIdSource(activity: Activity) : TaskIdSource {
        private val reference = WeakReference(activity)

        override fun resolve(): Int = try {
            reference.get()?.taskId ?: ActivityRef.UNKNOWN_TASK_ID
        } catch (_: Throwable) {
            ActivityRef.UNKNOWN_TASK_ID
        }
    }
}
