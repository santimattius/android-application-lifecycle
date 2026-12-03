package io.github.santimattius.app.lifecycle.core.engine

import io.github.santimattius.app.lifecycle.core.ActivityRef
import io.github.santimattius.app.lifecycle.core.OriginSource

/** Mutable state the engine keeps for an activity instance. */
internal class ActivityRecord(
    val ref: ActivityRef,
    val createdAt: Long,
    var recreated: Boolean,
    val declaredTrampoline: Boolean,
) {
    /** When the screen was navigated to. Kept across recreations, unlike [createdAt]. */
    var arrivedAt = createdAt

    var created = false
    var started = false

    /** Creation is still handing off to either this activity's start or a successor's creation. */
    var awaitingStartOrSuccessor = true
    var resumed = false
    var drewFirstFrame = false

    /** Time of the last pause, `null` while resumed or if it never paused. */
    var pausedAt: Long? = null

    /** Order of the last creation, resume or pause, used to infer origins. */
    var recency = 0L

    /** Order of the last pause. */
    var pauseSequence = 0L

    /** Cleared when the app goes to background, so the activity is not inferred as origin. */
    var inferable = true

    /** Navigation that led to this activity and is not completed yet. */
    var link: Link? = null

    /** Whether navigating through this activity counts as a hop rather than as a screen. */
    val isTrampoline: Boolean
        get() = declaredTrampoline || (!drewFirstFrame && !recreated)

    class Link(val parent: ActivityRecord, val startNanos: Long, val source: OriginSource)
}
