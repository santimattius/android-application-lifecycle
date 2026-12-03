package io.github.santimattius.app.lifecycle.core.testapp

import android.app.Application
import android.util.Log
import io.github.santimattius.app.lifecycle.core.ActivityTrackerConfiguration
import io.github.santimattius.app.lifecycle.core.LifecycleEvent
import java.util.concurrent.CopyOnWriteArrayList

/** Supplies the configuration through [ActivityTrackerConfiguration.Provider]. */
class TestApplication : Application(), ActivityTrackerConfiguration.Provider {

    @Volatile
    private var onCreateFinished = false

    override fun onCreate() {
        super.onCreate()
        onCreateFinished = true
    }

    override val activityTrackerConfiguration: ActivityTrackerConfiguration
        get() {
            configurationReadAfterOnCreate = onCreateFinished
            configurationReads++
            return ActivityTrackerConfiguration.Builder()
                .addEventListener { event ->
                    providerEvents.add(event)
                    Log.i(TAG, event.toString())
                }
                .build()
        }

    companion object {
        const val TAG = "TrackerTest"

        /** Events received by the listener that came from the provider's configuration. */
        val providerEvents = CopyOnWriteArrayList<LifecycleEvent>()

        @Volatile
        var configurationReadAfterOnCreate = false

        @Volatile
        var configurationReads = 0
    }
}
