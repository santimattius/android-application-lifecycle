package io.github.santimattius.app.lifecycle.core.capture

import android.app.Activity
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.core.util.Consumer

/**
 * Observes `onNewIntent` of `ComponentActivity` instances. androidx.activity is a compile only
 * dependency, so nothing here may be loaded when the host app does not have it: [register] checks
 * for the class first and delegates to [ComponentActivityHooks], the only class that refers to it.
 */
internal object NewIntentSupport {

    private val available: Boolean = try {
        Class.forName("androidx.activity.ComponentActivity")
        true
    } catch (_: Throwable) {
        false
    }

    /** Set once ComponentActivity turned out to be unusable, so it is not retried per activity. */
    @Volatile
    private var unusable = false

    fun register(activity: Activity, onNewIntent: (Intent) -> Unit) {
        if (!available || unusable) return
        try {
            ComponentActivityHooks.register(activity, onNewIntent)
        } catch (_: LinkageError) {
            // An androidx.activity too old to have addOnNewIntentListener.
            unusable = true
        }
    }
}

private object ComponentActivityHooks {

    fun register(activity: Activity, onNewIntent: (Intent) -> Unit) {
        if (activity is ComponentActivity) {
            activity.addOnNewIntentListener(Consumer { onNewIntent(it) })
        }
    }
}
