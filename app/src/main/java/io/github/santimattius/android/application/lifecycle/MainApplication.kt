package io.github.santimattius.android.application.lifecycle

import android.app.Application
import android.os.StrictMode
import android.util.Log
import io.github.santimattius.app.lifecycle.core.ActivityTrackerConfiguration
import io.github.santimattius.android.application.lifecycle.activities.ActivityBlocker
import io.github.santimattius.android.application.lifecycle.composite.DefaultActivityBehaviour

class MainApplication : Application(), ActivityTrackerConfiguration.Provider {

    override val activityTrackerConfiguration: ActivityTrackerConfiguration =
        ActivityTrackerConfiguration.Builder()
            .addEventListener { event -> Log.d("ActivityTracker", event.toString()) }
            .build()


    override fun onCreate() {
        super.onCreate()
        DefaultActivityBehaviour.addBehaviour(ActivityBlocker())
        //registerActivityLifecycleCallbacks(MyActivityLifecycleCallbacks())
        //ProcessLifecycleOwner.get().lifecycle.addObserver(MyAppLifecycleObserver())
        StrictMode.setThreadPolicy(
            StrictMode.ThreadPolicy.Builder()
                .detectAll()
                .penaltyDialog()
                .penaltyFlashScreen()
                .build()
        )
    }
}