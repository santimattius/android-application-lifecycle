package io.github.santimattius.app.lifecycle.core.testapp

import android.app.Activity

/**
 * A [TestActivity] that lets a benchmark run code on the main thread inside `onStart`, before the
 * window is attached and drawn, which is where the library registers its first frame observer.
 */
class ProbeActivity : TestActivity() {

    override fun onStart() {
        super.onStart()
        onStartProbe?.invoke(this)
    }

    companion object {
        @Volatile
        var onStartProbe: ((Activity) -> Unit)? = null
    }
}
