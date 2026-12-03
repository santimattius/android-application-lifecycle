package io.github.santimattius.app.lifecycle.core.runtime

import java.util.concurrent.Executor

/**
 * Executor whose target is known later: the event executor comes from the configuration, which is
 * resolved after the dispatcher exists. The dispatcher only executes once it has started, which
 * happens after [delegate] is set.
 */
internal class DeferredExecutor : Executor {

    @Volatile
    var delegate: Executor? = null

    override fun execute(command: Runnable) {
        val target = checkNotNull(delegate) { "The event executor is not set yet" }
        target.execute(command)
    }
}
