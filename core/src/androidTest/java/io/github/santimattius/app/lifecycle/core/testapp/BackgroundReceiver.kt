package io.github.santimattius.app.lifecycle.core.testapp

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Lets a shell command start the process without showing any activity. */
class BackgroundReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) = Unit
}
