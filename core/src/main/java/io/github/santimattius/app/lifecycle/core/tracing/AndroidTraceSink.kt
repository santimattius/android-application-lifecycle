package io.github.santimattius.app.lifecycle.core.tracing

import android.annotation.SuppressLint
import androidx.tracing.Trace

/**
 * Writes to the system trace through `androidx.tracing.Trace`, which falls back to reflection on
 * API 24-28 where the async and counter APIs are not public. The library never lets a tracing
 * failure reach the host app, so every call is a no-op if it throws.
 *
 * On API 24-28 `isEnabled` is a reflective call that allocates, which is accepted: those versions
 * have no public check.
 */
internal object AndroidTraceSink : TraceSink {

    override val isEnabled: Boolean
        get() = try {
            Trace.isEnabled()
        } catch (_: Throwable) {
            false
        }

    // The planner pairs this with endSection on every path, which lint cannot see across methods.
    @SuppressLint("UnclosedTrace")
    override fun beginSection(name: String) = guarded { Trace.beginSection(name) }

    override fun endSection() = guarded { Trace.endSection() }

    override fun beginAsync(name: String, cookie: Int) = guarded { Trace.beginAsyncSection(name, cookie) }

    override fun endAsync(name: String, cookie: Int) = guarded { Trace.endAsyncSection(name, cookie) }

    override fun counter(name: String, value: Long) = guarded {
        // The Int overload has the pre-29 fallback; the Long one is API 29+ without a check.
        Trace.setCounter(name, value.toInt())
    }

    private inline fun guarded(block: () -> Unit) {
        try {
            block()
        } catch (_: Throwable) {
            // Tracing is best effort.
        }
    }
}
