package io.github.santimattius.app.lifecycle.core

import android.content.Context
import androidx.startup.Initializer

/**
 * Starts [ActivityTracker] automatically, through App Startup, before `Application.onCreate`.
 *
 * The configuration is not read here: the application does not exist yet. It is resolved right
 * after `Application.onCreate`, see [ActivityTrackerConfiguration.Provider].
 */
class ActivityTrackerInitializer : Initializer<ActivityTracker> {

    override fun create(context: Context): ActivityTracker {
        ActivityTracker.initialize(context)
        return ActivityTracker
    }

    override fun dependencies(): List<Class<out Initializer<*>>> = emptyList()
}
