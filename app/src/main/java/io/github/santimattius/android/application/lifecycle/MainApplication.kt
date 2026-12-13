package io.github.santimattius.android.application.lifecycle

import android.app.Application
import android.util.Log
import io.github.santimattius.app.lifecycle.core.ActivityTrackerConfiguration

class MainApplication : Application(), ActivityTrackerConfiguration.Provider {

    override val activityTrackerConfiguration: ActivityTrackerConfiguration =
        ActivityTrackerConfiguration.Builder()
            .addEventListener { event -> Log.d("MainApplication", event.toString()) }
            .build()
}
