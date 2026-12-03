package io.github.santimattius.app.lifecycle.core.engine

import io.github.santimattius.app.lifecycle.core.LifecycleEvent
import io.github.santimattius.app.lifecycle.core.OriginSource
import io.github.santimattius.app.lifecycle.core.TrampolineHop
import io.github.santimattius.app.lifecycle.core.TrampolineTag

/** Decides where each new activity comes from and builds the completed transitions. */
internal class TransitionTracker {

    private class PendingLaunch(
        var caller: ActivityRecord?,
        val componentClassName: String?,
        val timestampNanos: Long,
        val sequence: Long,
        val launchId: Long,
    ) {
        var callerDestroyed = false

        /** Some activity other than the caller resumed after the launch. */
        var otherResumed = false

        fun targets(className: String) =
            componentClassName == null || componentClassName == className
    }

    private val launches = ArrayList<PendingLaunch>()
    private var sequence = 0L

    /** Instances destroyed by a configuration change that wait to be created again. */
    private val relaunching = ArrayList<ActivityRecord>()

    val pendingLaunchCount: Int get() = launches.size

    fun onLaunchRequested(
        caller: ActivityRecord?,
        componentClassName: String?,
        timestampNanos: Long,
        launchId: Long = 0L,
    ) {
        expireLaunches(timestampNanos)
        launches.add(PendingLaunch(caller, componentClassName, timestampNanos, ++sequence, launchId))
        if (launches.size > MAX_PENDING_LAUNCHES) launches.removeAt(0)
    }

    /** Forgets the launch [launchId] if it is still pending; a no-op once it was consumed. */
    fun onLaunchRetracted(launchId: Long) {
        if (launchId != 0L) launches.removeAll { it.launchId == launchId }
    }

    /** [alive] are the other living activities. */
    fun onActivityCreated(record: ActivityRecord, alive: Collection<ActivityRecord>) {
        record.recency = ++sequence
        // A recreation is the same screen again, not a navigation.
        if (record.recreated) {
            resumeNavigation(record, alive)
            return
        }
        val launch = takeLaunch(record.ref.className, record.createdAt)
        val caller = launch?.caller
        record.link = if (caller != null) {
            ActivityRecord.Link(caller, launch.timestampNanos, OriginSource.INSTRUMENTED)
        } else {
            inferLink(record, alive)
        }
    }

    fun onDestroyed(record: ActivityRecord, changingConfigurations: Boolean) {
        if (changingConfigurations) {
            relaunching.add(record)
            return
        }
        // If another screen is already back, the launch did not lead to a new one. Otherwise its
        // target may still be created, as when a trampoline launches and finishes right away.
        launches.removeAll { it.caller === record && it.otherResumed }
        launches.forEach { if (it.caller === record) it.callerDestroyed = true }
    }

    fun onResumed(record: ActivityRecord) {
        // A caller that was paused by its launch and is back did not lead to a new activity.
        launches.removeAll {
            it.callerDestroyed || (it.caller === record && record.pauseSequence > it.sequence)
        }
        launches.forEach { if (it.caller !== record) it.otherResumed = true }
        record.resumed = true
        record.pausedAt = null
        record.inferable = true
        record.recency = ++sequence
    }

    fun onPaused(record: ActivityRecord, timestampNanos: Long) {
        record.resumed = false
        record.pausedAt = timestampNanos
        record.recency = ++sequence
        record.pauseSequence = sequence
    }

    /** The launch reached an existing instance, so no activity will be created for it. */
    fun onNewIntent(record: ActivityRecord, timestampNanos: Long) {
        takeLaunch(record.ref.className, timestampNanos)
    }

    fun onBackgrounded(alive: Collection<ActivityRecord>) {
        launches.clear()
        relaunching.clear()
        alive.forEach {
            it.link = null
            it.inferable = false
        }
    }

    /** Returns the transition that [destination] completes by drawing its first frame, if any. */
    fun onFirstFrame(
        destination: ActivityRecord,
        timestampNanos: Long,
    ): LifecycleEvent.TransitionCompleted? {
        val hops = ArrayDeque<TrampolineHop>()
        val traversed = mutableListOf(destination)
        var node = destination
        while (true) {
            val parent = node.link?.parent?.takeIf { it.isTrampoline } ?: break
            val tag = if (parent.declaredTrampoline) TrampolineTag.DECLARED else TrampolineTag.DETECTED
            hops.addFirst(TrampolineHop(parent.ref, node.arrivedAt - parent.arrivedAt, tag))
            traversed.add(parent)
            node = parent
        }
        val link = node.link
        // Releasing the links keeps the history of previous screens from piling up.
        traversed.forEach { it.link = null }
        if (link == null && hops.isEmpty()) return null
        // Without a link the app was entered through the trampoline held by node.
        return LifecycleEvent.TransitionCompleted(
            timestampNanos = timestampNanos,
            origin = link?.parent?.ref,
            destination = destination.ref,
            trampolines = hops.toList(),
            totalDurationNanos = timestampNanos - (link?.startNanos ?: node.arrivedAt),
            originSource = link?.source ?: OriginSource.INFERRED,
        )
    }

    /** Hands over to [record] what its previous instance had not finished. */
    private fun resumeNavigation(record: ActivityRecord, alive: Collection<ActivityRecord>) {
        val index = relaunching.indexOfFirst {
            it.ref.className == record.ref.className && it.ref.taskId == record.ref.taskId
        }
        if (index < 0) return
        val previous = relaunching.removeAt(index)
        launches.forEach { if (it.caller === previous) it.caller = record }
        // Once it led to another activity, the navigation belongs to that one.
        if (previous.drewFirstFrame || alive.any { it.link?.parent === previous }) return
        record.link = previous.link
        record.arrivedAt = previous.arrivedAt
        record.recreated = previous.recreated
    }

    private fun expireLaunches(nowNanos: Long) {
        launches.removeAll { nowNanos - it.timestampNanos > LAUNCH_TIMEOUT_NANOS }
    }

    private fun takeLaunch(className: String, nowNanos: Long): PendingLaunch? {
        expireLaunches(nowNanos)
        val index = launches.indexOfFirst { it.targets(className) }
        return if (index < 0) null else launches.removeAt(index)
    }

    private fun inferLink(
        record: ActivityRecord,
        alive: Collection<ActivityRecord>,
    ): ActivityRecord.Link? {
        val origin = alive
            .filter { it !== record && it.inferable }
            .maxByOrNull { it.recency }
            ?: return null
        // An origin that is still resumed has no pause time and its creation is long gone.
        val start = origin.pausedAt
            ?: if (origin.resumed) record.createdAt else origin.createdAt
        return ActivityRecord.Link(origin, start, OriginSource.INFERRED)
    }

    companion object {
        const val MAX_PENDING_LAUNCHES = 32

        /** A launch whose target was not created within this time is considered unresolved. */
        const val LAUNCH_TIMEOUT_NANOS = 10_000_000_000L
    }
}
