package io.github.santimattius.app.lifecycle.core.tracing

/**
 * Where trace sections go. A thin seam over the platform so [TracePlanner] can be tested on the
 * JVM; the real implementation is [AndroidTraceSink].
 *
 * Implementations must tolerate any thread. Async sections are identified by name and cookie.
 */
internal interface TraceSink {

    /** Cheap, allocation free check. Names must only be built after it returned `true`. */
    val isEnabled: Boolean

    /** Synchronous section on the calling thread. Must be paired with [endSection]. */
    fun beginSection(name: String)

    fun endSection()

    fun beginAsync(name: String, cookie: Int)

    fun endAsync(name: String, cookie: Int)

    fun counter(name: String, value: Long)
}
