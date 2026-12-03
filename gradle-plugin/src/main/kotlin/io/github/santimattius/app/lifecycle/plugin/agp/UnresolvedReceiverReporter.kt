package io.github.santimattius.app.lifecycle.plugin.agp

import io.github.santimattius.app.lifecycle.plugin.rewrite.RewriteDiagnostics
import io.github.santimattius.app.lifecycle.plugin.rewrite.UnresolvedCall
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Reports each distinct unresolved receiver owner once, up to [limit] owners, through [warn].
 * Thread-safe: AGP creates visitors concurrently. Not held by the factory (see [FilterMemo]).
 */
class UnresolvedReceiverReporter(
    private val limit: Int = DEFAULT_LIMIT,
    private val warn: (String) -> Unit,
) : RewriteDiagnostics {

    private val seen = ConcurrentHashMap.newKeySet<String>()
    private val reported = AtomicInteger()

    override fun unresolvedReceiver(call: UnresolvedCall) {
        if (!seen.add(call.owner)) return
        if (reported.incrementAndGet() > limit) return
        warn(
            "launch tracking: ${call.callerClass}.${call.callerMethod} calls ${call.name} on ${call.owner}, " +
                "whose supertypes are not all on the classpath; the call is left untouched and will not be tracked.",
        )
    }

    companion object {
        const val DEFAULT_LIMIT = 20
    }
}
