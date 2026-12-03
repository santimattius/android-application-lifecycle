package io.github.santimattius.app.lifecycle.core

/** Receives lifecycle events, in order and one at a time, outside of the main thread. */
fun interface LifecycleEventListener {

    fun onEvent(event: LifecycleEvent)
}
