package io.github.santimattius.app.lifecycle.core

import android.app.Application
import android.content.Context
import android.util.Log
import io.github.santimattius.app.lifecycle.core.capture.CaptureInstaller
import io.github.santimattius.app.lifecycle.core.runtime.ConfigurationResolver
import io.github.santimattius.app.lifecycle.core.runtime.DeferredExecutor

/**
 * Entry point of the library.
 *
 * It starts by itself through [ActivityTrackerInitializer]. To start it manually, remove the
 * `androidx.startup` entry of [ActivityTrackerInitializer] from the manifest and call [initialize]
 * from `Application.onCreate`.
 */
object ActivityTracker {

    private const val TAG = "ActivityTracker"

    private val lock = Any()
    private var resolver: ConfigurationResolver? = null
    private val eventExecutor = DeferredExecutor()
    private val dispatcher = EventDispatcher(eventExecutor, onError = { error ->
        Log.w(TAG, "An event listener failed", error)
    })

    /**
     * Starts tracking. Call it as early as possible, from `Application.onCreate`: activities that
     * already exist are not tracked. Further calls are ignored, except that an explicit
     * [configuration] still takes effect when the automatic initialization ran but the
     * configuration was not resolved yet.
     *
     * @param configuration used as is when given. Otherwise the application is asked for it when
     * it implements [ActivityTrackerConfiguration.Provider], and the defaults are used if not.
     */
    @JvmStatic
    @JvmOverloads
    fun initialize(context: Context, configuration: ActivityTrackerConfiguration? = null) {
        synchronized(lock) {
            resolver?.let { installed ->
                // Installed by the startup provider but not configured yet: the explicit
                // configuration wins. Once resolved, the tracker runs with what it has.
                if (configuration != null && installed.useExplicit(configuration)) {
                    installed.resolve()
                } else {
                    Log.w(TAG, "ActivityTracker is already initialized, ignoring this call")
                }
                return
            }
            val application = context.applicationContext as? Application
            if (application == null) {
                Log.w(TAG, "No Application available, ActivityTracker was not initialized")
                return
            }
            resolver = CaptureInstaller.install(application, configuration, dispatcher, eventExecutor) {
                Log.w(TAG, "ActivityTracker hit an internal error", it)
            }
        }
    }

    /**
     * Registers [listener] for the events produced from now on. Events that happened before are
     * not replayed, except while the configuration is still being resolved at startup. Listeners
     * run on the event executor, not on the main thread.
     *
     * Closing the result unregisters the listener.
     */
    @JvmStatic
    fun addEventListener(listener: LifecycleEventListener): AutoCloseable {
        dispatcher.addListener(listener)
        return AutoCloseable { dispatcher.removeListener(listener) }
    }

    @JvmStatic
    fun removeEventListener(listener: LifecycleEventListener) {
        dispatcher.removeListener(listener)
    }
}
