package io.github.santimattius.app.lifecycle.core.engine

import io.github.santimattius.app.lifecycle.core.ActivityState
import io.github.santimattius.app.lifecycle.core.IntentSource
import io.github.santimattius.app.lifecycle.core.LifecycleEvent

/**
 * Turns [Signal]s into [LifecycleEvent]s. All time values come from the signals and from
 * [processStartNanos]; the engine never reads a clock.
 *
 * Not thread safe: signals must be processed one at a time, in the order they were captured.
 */
internal class LifecycleEngine(private val processStartNanos: Long) {

    private val records = LinkedHashMap<Long, ActivityRecord>()
    private val events = mutableListOf<LifecycleEvent>()
    private val transitions = TransitionTracker()
    private var foreground = false
    private var coldStartResolved = false

    val trackedActivityCount: Int get() = records.size

    val pendingLaunchCount: Int get() = transitions.pendingLaunchCount

    /** Living activities that still reference the navigation that led to them. */
    val linkedRecordCount: Int get() = records.values.count { it.link != null }

    fun process(signal: Signal): List<LifecycleEvent> {
        when (signal) {
            is Signal.ActivityPreCreated -> register(signal.creation, signal.timestampNanos)
            is Signal.ActivityCreated -> onCreated(signal)
            is Signal.ActivityStarted -> onStarted(signal)
            is Signal.ActivityResumed -> withRecord(signal.instanceId) {
                transitions.onResumed(it)
                stateChanged(it, ActivityState.RESUMED, signal, signal.callbackDurationNanos)
            }

            is Signal.ActivityPaused -> withRecord(signal.instanceId) {
                transitions.onPaused(it, signal.timestampNanos)
                stateChanged(it, ActivityState.PAUSED, signal, signal.callbackDurationNanos)
            }

            is Signal.ActivityStopped -> onStopped(signal)
            is Signal.ActivityDestroyed -> onDestroyed(signal)
            is Signal.FirstFrame -> onFirstFrame(signal)
            is Signal.NewIntent -> onNewIntent(signal)
            is Signal.LaunchRequested -> onLaunchRequested(signal)
            is Signal.LaunchRetracted -> transitions.onLaunchRetracted(signal.launchId)
            is Signal.ProcessStartedInBackground -> coldStartResolved = true
        }
        val emitted = events.toList()
        events.clear()
        return emitted
    }

    private inline fun withRecord(instanceId: Long, block: (ActivityRecord) -> Unit) {
        records[instanceId]?.let(block)
    }

    /** Creates the record on the first creation signal of an instance. */
    private fun register(creation: Signal.Creation, timestampNanos: Long): ActivityRecord =
        records.getOrPut(creation.activity.instanceId) {
            ActivityRecord(
                ref = creation.activity,
                createdAt = timestampNanos,
                recreated = creation.recreated,
                declaredTrampoline = creation.declaredTrampoline,
            ).also {
                transitions.onActivityCreated(it, records.values)
                it.link?.parent?.awaitingStartOrSuccessor = false
            }
        }

    private fun onCreated(signal: Signal.ActivityCreated) {
        val record = register(signal.creation, signal.timestampNanos)
        if (record.created) return
        record.created = true
        stateChanged(record, ActivityState.CREATED, signal, signal.callbackDurationNanos)
        signal.creation.intent?.let { intent ->
            events.add(
                LifecycleEvent.IntentReceived(
                    signal.timestampNanos, record.ref, intent, IntentSource.CREATE,
                ),
            )
        }
    }

    private fun onStarted(signal: Signal.ActivityStarted) = withRecord(signal.instanceId) {
        it.started = true
        it.awaitingStartOrSuccessor = false
        it.inferable = true
        stateChanged(it, ActivityState.STARTED, signal, signal.callbackDurationNanos)
        if (!foreground) {
            foreground = true
            events.add(LifecycleEvent.AppForegrounded(signal.timestampNanos))
        }
    }

    private fun onStopped(signal: Signal.ActivityStopped) = withRecord(signal.instanceId) {
        val wasStarted = it.started
        it.started = false
        stateChanged(it, ActivityState.STOPPED, signal, signal.callbackDurationNanos)
        if (wasStarted && !signal.changingConfigurations) {
            backgroundIfNothingStarted(signal.timestampNanos)
        }
    }

    private fun onDestroyed(signal: Signal.ActivityDestroyed) = withRecord(signal.instanceId) {
        records.remove(signal.instanceId)
        transitions.onDestroyed(it, signal.changingConfigurations)
        stateChanged(it, ActivityState.DESTROYED, signal, signal.callbackDurationNanos)
        val wasForegroundCandidate = it.started ||
            (it.awaitingStartOrSuccessor && it.inferable && it.link != null)
        if (wasForegroundCandidate && !signal.changingConfigurations) {
            backgroundIfNothingStarted(signal.timestampNanos)
        }
    }

    private fun backgroundIfNothingStarted(timestampNanos: Long) {
        if (!foreground || records.values.any { it.started }) return
        // Below API 29 the previous screen can stop between a trampoline's creation and its
        // successor's creation. Keep that in-flight navigation until it starts, hands off or dies.
        if (records.values.any { it.awaitingStartOrSuccessor && it.inferable && it.link != null }) return
        foreground = false
        // A first frame drawn from now on would measure the time away, not the startup.
        coldStartResolved = true
        transitions.onBackgrounded(records.values)
        events.add(LifecycleEvent.AppBackgrounded(timestampNanos))
    }

    private fun onFirstFrame(signal: Signal.FirstFrame) = withRecord(signal.instanceId) {
        if (it.drewFirstFrame) return@withRecord
        it.drewFirstFrame = true
        val timestamp = signal.timestampNanos
        events.add(LifecycleEvent.FirstFrameDrawn(timestamp, it.ref, timestamp - it.createdAt))
        // A declared trampoline is only a step towards the screen that completes the launch.
        if (it.declaredTrampoline) return@withRecord
        if (!coldStartResolved) {
            coldStartResolved = true
            events.add(LifecycleEvent.AppStarted(timestamp, timestamp - processStartNanos, it.ref))
        }
        transitions.onFirstFrame(it, timestamp)?.let(events::add)
    }

    private fun onNewIntent(signal: Signal.NewIntent) = withRecord(signal.instanceId) {
        transitions.onNewIntent(it, signal.timestampNanos)
        events.add(
            LifecycleEvent.IntentReceived(
                signal.timestampNanos, it.ref, signal.intent, IntentSource.NEW_INTENT,
            ),
        )
    }

    private fun onLaunchRequested(signal: Signal.LaunchRequested) {
        transitions.onLaunchRequested(
            caller = signal.callerInstanceId?.let(records::get),
            componentClassName = signal.intent.componentClassName,
            timestampNanos = signal.timestampNanos,
            launchId = signal.launchId,
        )
        events.add(
            LifecycleEvent.ActivityLaunchRequested(
                timestampNanos = signal.timestampNanos,
                callerClassName = signal.callerClassName,
                callerMethodName = signal.callerMethodName,
                intent = signal.intent,
                threadName = signal.threadName,
                callDurationNanos = signal.callDurationNanos,
            ),
        )
    }

    private fun stateChanged(
        record: ActivityRecord,
        state: ActivityState,
        signal: Signal,
        callbackDurationNanos: Long?,
    ) {
        events.add(
            LifecycleEvent.ActivityStateChanged(
                signal.timestampNanos, record.ref, state, callbackDurationNanos,
            ),
        )
    }
}
