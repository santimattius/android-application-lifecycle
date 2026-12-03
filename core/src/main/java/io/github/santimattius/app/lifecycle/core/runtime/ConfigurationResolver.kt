package io.github.santimattius.app.lifecycle.core.runtime

import io.github.santimattius.app.lifecycle.core.ActivityTrackerConfiguration
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Decides which configuration the tracker runs with, at most once.
 *
 * Automatic initialization happens before `Application.onCreate`, when the application cannot be
 * asked for its configuration yet. The resolution is therefore deferred: whoever notices that the
 * application is ready first (a posted message or the first activity callback) calls [resolve].
 *
 * The order of preference is the [explicit] configuration, then the one supplied by the
 * application when it implements [ActivityTrackerConfiguration.Provider], then the defaults.
 * It deliberately knows nothing about Android types so it can be tested on the JVM.
 *
 * @param application source of the application, read lazily and only when there is no [explicit]
 * configuration.
 */
internal class ConfigurationResolver(
    explicit: ActivityTrackerConfiguration?,
    private val application: () -> Any?,
    private val onResolved: (ActivityTrackerConfiguration) -> Unit,
    private val onError: (Throwable) -> Unit,
) {

    private val lock = Any()
    private var explicit = explicit
    private var done = false

    /**
     * Replaces the explicit configuration, which wins over the application's. Only possible
     * before the resolution; returns `false`, changing nothing, once it happened.
     */
    fun useExplicit(configuration: ActivityTrackerConfiguration): Boolean = synchronized(lock) {
        if (done) return false
        explicit = configuration
        true
    }

    /** Resolves the configuration and hands it over to `onResolved`. Later calls do nothing. */
    fun resolve() {
        val chosen = synchronized(lock) {
            if (done) return
            done = true
            explicit
        }
        val configuration = try {
            chosen ?: (application() as? ActivityTrackerConfiguration.Provider)
                ?.activityTrackerConfiguration
        } catch (error: Throwable) {
            onError(error)
            null
        }
        // Whatever fails here must not crash the activity callback that triggered the resolution.
        // A failing handover is reported and not retried: it would run listeners twice.
        try {
            onResolved(configuration ?: ActivityTrackerConfiguration.Builder().build())
        } catch (error: Throwable) {
            onError(error)
        }
    }
}
