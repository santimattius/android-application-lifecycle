package io.github.santimattius.app.lifecycle.core.engine

import io.github.santimattius.app.lifecycle.core.ActivityRef
import io.github.santimattius.app.lifecycle.core.IntentSnapshot
import io.github.santimattius.app.lifecycle.core.LifecycleEvent

/** Drives the engine with readable signals and records what it emits. */
internal class EngineScenario(processStartNanos: Long = 0) {

    val engine = LifecycleEngine(processStartNanos)
    val events = mutableListOf<LifecycleEvent>()

    inline fun <reified T : LifecycleEvent> all(): List<T> = events.filterIsInstance<T>()

    fun transitions() = all<LifecycleEvent.TransitionCompleted>()

    fun send(signal: Signal) {
        events.addAll(engine.process(signal))
    }

    fun create(
        at: Long,
        id: Long,
        name: String = "Screen$id",
        recreated: Boolean = false,
        declared: Boolean = false,
        intent: IntentSnapshot? = null,
    ) = send(Signal.ActivityCreated(at, creation(id, name, recreated, declared, intent)))

    fun preCreate(at: Long, id: Long, name: String = "Screen$id") =
        send(Signal.ActivityPreCreated(at, creation(id, name)))

    fun start(at: Long, id: Long) = send(Signal.ActivityStarted(at, id))

    fun resume(at: Long, id: Long) = send(Signal.ActivityResumed(at, id))

    fun pause(at: Long, id: Long) = send(Signal.ActivityPaused(at, id))

    fun stop(at: Long, id: Long, changing: Boolean = false) =
        send(Signal.ActivityStopped(at, id, changing))

    fun destroy(at: Long, id: Long, changing: Boolean = false, finishing: Boolean = !changing) =
        send(Signal.ActivityDestroyed(at, id, changing, finishing))

    fun frame(at: Long, id: Long) = send(Signal.FirstFrame(at, id))

    fun newIntent(at: Long, id: Long, intent: IntentSnapshot) =
        send(Signal.NewIntent(at, id, intent))

    fun retract(at: Long, launchId: Long) = send(Signal.LaunchRetracted(at, launchId))

    fun launch(at: Long, caller: Long?, target: String?, launchId: Long = 0L, duration: Long = 3) = send(
        Signal.LaunchRequested(
            timestampNanos = at,
            callerInstanceId = caller,
            callerClassName = "Caller",
            callerMethodName = "open",
            intent = intent(target),
            threadName = "main",
            callDurationNanos = duration,
            launchId = launchId,
        ),
    )

    /** Creation to first frame of an activity, spread over four time units. */
    fun show(at: Long, id: Long, name: String = "Screen$id") {
        create(at, id, name)
        start(at + 1, id)
        resume(at + 2, id)
        frame(at + 3, id)
    }

    fun creation(
        id: Long,
        name: String = "Screen$id",
        recreated: Boolean = false,
        declared: Boolean = false,
        intent: IntentSnapshot? = null,
    ) = Signal.Creation(ref(id, name), intent, recreated, declared)

    /** Task id given to every activity; the capture reports [ActivityRef.UNKNOWN_TASK_ID]. */
    var taskId = 1

    fun ref(id: Long, name: String = "Screen$id") = ActivityRef(id, name, taskId)

    fun intent(component: String?) =
        IntentSnapshot("action", component, null, emptySet(), 0, emptySet())
}
